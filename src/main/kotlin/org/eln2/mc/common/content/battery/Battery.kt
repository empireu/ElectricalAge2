package org.eln2.mc.common.content.battery

import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.Material
import org.eln2.mc.CrossThreadAccess
import org.eln2.mc.Eln2Config
import org.eln2.mc.ItemPersistent
import org.eln2.mc.ItemPersistentLoadOrder
import org.eln2.mc.Locators
import org.eln2.mc.OnServerThread
import org.eln2.mc.PoleMap
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.content.WrenchRotatable
import org.eln2.mc.common.events.AtomicUpdate
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.parts.foundation.CellPart
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.common.specs.foundation.CellSpec
import org.eln2.mc.common.specs.foundation.SpecContainerPart
import org.eln2.mc.common.specs.foundation.SpecCreateInfo
import org.eln2.mc.extensions.useSubTagIfPreset
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

object BatterySpecificHeats {
    // https://www.batterydesign.net/thermal/
    val PB_ACID_VENTED_FLOODED = 1080.0
    val PB_ACID_VRLA_GEL = 900.0
    val VRLA_AGM = 792.0
    val LI_ION_NCA = 830.0
    val LI_ION_NMC = 1040.0
    val LI_ION_NFP = 1145.0
}

object BatteryMaterials {
    val LEAD_ACID_BATTERY = Material(
        "LEAD ACID TEST",
        Quantity(Double.POSITIVE_INFINITY),
        Material.LATEX_RUBBER.thermalConductivity,
        Quantity(BatterySpecificHeats.PB_ACID_VENTED_FLOODED, JOULE_PER_KILOGRAM_KELVIN),
        // https://www.measuringknowhow.com/12v-car-batteries-sizes-weight/
        Quantity(22.7 / (0.26 * 0.173 * 0.225), KILOGRAM_PER_METER3)
    )
}

abstract class BatteryCell(ci: CellCreateInfo, val model: BatteryModel, initialCharge: Double) : Cell(ci) {
    abstract val generator: VRGObject<*>

    @SimObject
    val thermalWire = ThermalWireObject(self(), model.thermal(), model.leakage)

    val simulation = BatterySimulation(
        model,
        BatteryState.rested(model.chemistry, initialCharge, thermalWire.thermalBody.temperature),
        thermalWire.thermalBody.temperature
    )

    @Behavior
    val heater = PowerHeatingBehavior({ generator.resistor.power }, thermalWire.thermalBody)

    @Behavior
    val explosion = ThermalBreakdownBehavior.create(BURST_TEMPERATURE, this, this::burst) {
        thermalWire.thermalBody.temperature
    }

    private val stateUpdate = AtomicUpdate<BatteryState>()

    @CrossThreadAccess @Volatile
    private var isVenting = false

    fun setCharge(charge: Double) {
        simulation.state = BatteryState.rested(model.chemistry, charge, thermalWire.thermalBody.temperature)
        setChanged()
    }

    fun deserializeNbt(tag: CompoundTag) {
        if (!tag.contains(AVAILABLE)) {
            return
        }

        stateUpdate.setLatest(
            BatteryState(
                available = tag.getDouble(AVAILABLE),
                bound = tag.getDouble(BOUND),
                layerPotential = tag.getDouble(LAYER_POTENTIAL),
                cyclingWear = tag.getDouble(CYCLING_WEAR),
                corrosionWear = tag.getDouble(CORROSION_WEAR),
                water = tag.getDouble(WATER)
            )
        )
    }

    fun serializeNbt() = CompoundTag().also {
        val state = simulation.state

        it.putDouble(AVAILABLE, state.available)
        it.putDouble(BOUND, state.bound)
        it.putDouble(LAYER_POTENTIAL, state.layerPotential)
        it.putDouble(CYCLING_WEAR, state.cyclingWear)
        it.putDouble(CORROSION_WEAR, state.corrosionWear)
        it.putDouble(WATER, state.water)
    }

    override fun saveCellData() = serializeNbt()

    override fun loadCellData(tag: CompoundTag) = deserializeNbt(tag)

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationTick)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(SubscriberOptions(VENTING_INTERVAL, ServerPhase.End), this::showVenting)
    }

    private fun simulationTick(dt: Double, phase: SimulationPhase) {
        setChangedIf(stateUpdate.consume { simulation.state = it })

        val current = generator.source.current
        val thermalBody = thermalWire.thermalBody
        val wearMultiplier = Eln2Config.serverConfig.batteryWearMultiplier.get()

        thermalBody.energy += simulation.step(-current, thermalBody.temperature, dt, wearMultiplier)
        thermalBody.energy -= simulation.boil(
            thermalBody.temperature,
            !thermalBody.mass * !thermalBody.material.specificHeat
        )

        isVenting = simulation.isVenting
        generator.source.potential = simulation.potential

        if (!generator.resistor.resistance.approxEq(
                simulation.resistance, simulation.resistance * RESISTANCE_TOLERANCE
            )
        ) {
            generator.resistor.resistance = simulation.resistance
        }

        setChangedIf(isVenting || !current.approxEq(0.0))
    }

    @OnServerThread
    private fun getServerLevel() = when (val container = this.container) {
        is BlockEntity -> container.level
        is SpecContainerPart -> container.placement.level
        else -> null
    } as? ServerLevel

    @OnServerThread
    private fun showVenting(dt: Double, phase: ServerPhase) {
        if (!isVenting) {
            return
        }

        val level = getServerLevel()
            ?: return

        val center = Vec3.atCenterOf(locator.requireLocator(Locators.BLOCK))

        level.sendParticles(ParticleTypes.CLOUD, center.x, center.y + 0.3, center.z, 6, 0.3, 0.1, 0.3, 0.03)
        level.playSound(
            null, center.x, center.y, center.z,
            SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.25f, 1.6f + level.random.nextFloat() * 0.3f
        )
    }

    @OnServerThread
    private fun burst(): Boolean {
        val level = getServerLevel()
            ?: return false

        if (!defaultNotifier(this)) {
            return false
        }

        val center = Vec3.atCenterOf(locator.requireLocator(Locators.BLOCK))

        level.explode(
            null, center.x, center.y, center.z,
            model.blastRadius.toFloat(), Level.ExplosionInteraction.BLOCK
        )

        return true
    }

    fun submitDisplay(builder: ComponentDisplayList) {
        builder.charge(simulation.charge)
        builder.integrity(simulation.remainingCapacity)
        builder.quantity(thermalWire.thermalBody.temperature)
        builder.quantityOutput(generator.source.readouts.potential)
        builder.quantityOutput(generator.source.readouts.current)
        builder.quantityOutput(generator.source.readouts.power)
    }

    companion object {
        const val RESISTANCE_TOLERANCE = 0.01

        private const val AVAILABLE = "available"
        private const val BOUND = "bound"
        private const val LAYER_POTENTIAL = "layerPotential"
        private const val CYCLING_WEAR = "cyclingWear"
        private const val CORROSION_WEAR = "corrosionWear"
        private const val WATER = "water"
        private const val VENTING_INTERVAL = 8
        private val BURST_TEMPERATURE = Quantity(140.0, CELSIUS)
    }
}

class PolarBatteryCell(
    ci: CellCreateInfo,
    model: BatteryModel,
    initialCharge: Double,
    override val electricalMap: PoleMap,
    override val electricalSize: ElectricalSize
) : BatteryCell(ci, model, initialCharge), SidedElectricalMapped<PolarBatteryCell> {
    @SimObject
    override val generator = PolarVRGObject(this, electricalMap).also {
        it.source.potential = simulation.potential
        it.resistor.resistance = simulation.resistance
    }
}

class TerminalBatteryCell(
    ci: CellCreateInfo,
    model: BatteryModel,
    initialCharge: Double
) : BatteryCell(ci, model, initialCharge) {
    override val isExclusivelyElectricalConnected: Boolean
        get() = true

    @SimObject
    override val generator = TerminalVRGObject(this).also {
        it.source.potential = simulation.potential
        it.resistor.resistance = simulation.resistance
    }

    @Node
    val grid = GridNode(this)
}

private const val BATTERY = "battery"

class BatteryPart(ci: PartCreateInfo, provider: CellProvider<BatteryCell>, ) : CellPart<BatteryCell>(ci, provider), ItemPersistent, WrenchRotatable, ComponentDisplay {
    override val order get() = ItemPersistentLoadOrder.AfterSim
    override fun saveToItemNbt(tag: CompoundTag) { tag.put(BATTERY, cell.serializeNbt()) }
    override fun loadFromItemNbt(tag: CompoundTag?) { tag?.useSubTagIfPreset(BATTERY, cell::deserializeNbt) }
    override fun submitDisplay(builder: ComponentDisplayList) { cell.submitDisplay(builder) }
}

class BatterySpec(
    ci: SpecCreateInfo,
    provider: CellProvider<TerminalBatteryCell>,
    negX: Double, negY: Double, negZ: Double, negSX: Double, negSY: Double, negSZ: Double,
    posX: Double, posY: Double, posZ: Double, posSX: Double, posSY: Double, posSZ: Double,
) : CellSpec<TerminalBatteryCell>(ci, provider), ItemPersistent, ComponentDisplay {
    val negative = defineCellBoxTerminalBB(
        negX, negY, negZ,
        negSX, negSY, negSZ,
        highlightColor = MyColor(1f, 0f, 0f, 1f)
    )

    val positive = defineCellBoxTerminalBB(
        posX, posY, posZ,
        posSX, posSY, posSZ,
        highlightColor = MyColor(1f, 1f, 0f, 0f)
    )

    override val order get() = ItemPersistentLoadOrder.AfterSim
    override fun saveToItemNbt(tag: CompoundTag) { tag.put(BATTERY, cell.serializeNbt()) }
    override fun loadFromItemNbt(tag: CompoundTag?) { tag?.useSubTagIfPreset(BATTERY, cell::deserializeNbt) }
    override fun submitDisplay(builder: ComponentDisplayList) { cell.submitDisplay(builder) }
}
