@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.RandomSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.templates.FluidTank
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.ceil
import kotlin.math.min

data class FuelBurnerOptions(
    val ratedPower: Quantity<Power>,
    val flameTemperature: Quantity<Temperature>,
    val thermostatBand: Quantity<Temperature>,
    val minSetpoint: Quantity<Temperature>,
    val maxSetpoint: Quantity<Temperature>,
    val defaultSetpoint: Quantity<Temperature>,
    val breakdownTemperature: Quantity<Temperature>,
    val hullDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val tankCapacity: Int
) {
    val fuelReserve = Quantity<Energy>(!ratedPower * FUEL_RESERVE_DURATION)

    fun thermostatOpening(temperature: Double, setpoint: Double) =
        ((setpoint - temperature) / !thermostatBand).coerceIn(0.0, 1.0)

    fun efficiency(hullTemperature: Double, ambientTemperature: Double) =
        ((!flameTemperature - hullTemperature) / (!flameTemperature - ambientTemperature)).coerceIn(0.0, 1.0)

    companion object {
        private const val FUEL_RESERVE_DURATION = 0.2
    }
}

class FuelBurnerSignalObject(cell: FuelBurnerCell) : ElectricalObject<FuelBurnerCell>(cell) {
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    val limit: Double
        get() = if (connections.isEmpty()) {
            1.0
        }
        else {
            (signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }

    override fun offerPolar(remote: ElectricalObject<*>) = signalResistor.positive

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(signalResistor.negative)
    }
}

class FuelBurnerCell(
    ci: CellCreateInfo,
    override val thermalMap: MonopoleMap,
    val signalMap: MonopoleMap,
    val options: FuelBurnerOptions
) : Cell(ci),
    SidedThermalMonoMapped<FuelBurnerCell>,
    SidedElectrical<FuelBurnerCell>
{
    enum class Status(val translationKey: String) {
        Burning("burning"),
        AtSetpoint("at_setpoint"),
        NoFuel("no_fuel"),
        SwitchedOff("switched_off");
    }

    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, options.hullDefinition(), options.leakage)

    @SimObject
    val electrical = FuelBurnerSignalObject(this)

    @Behavior
    val breakdown = ThermalBreakdownBehavior.create(
        options.breakdownTemperature,
        this,
        thermal.thermalBody::temperature
    )

    var setpoint = options.defaultSetpoint
        private set

    var status = Status.NoFuel
        private set

    var fuelEnergy = Quantity<Energy>(0.0)
        private set

    var fuelPower = Quantity<Power>(0.0)
        private set

    var heatOutput = Quantity<Power>(0.0)
        private set

    val firingRate get() = fuelPower / options.ratedPower

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    fun changeSetpoint(value: Quantity<Temperature>) {
        setpoint = Quantity((!value).coerceIn(!options.minSetpoint, !options.maxSetpoint))
        setChanged()
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val temperature = !thermal.thermalBody.temperature
        val opening = options.thermostatOpening(temperature, !setpoint)
        val limit = electrical.limit

        status = when {
            limit.approxEq(0.0, SIGNAL_EPSILON) -> Status.SwitchedOff
            fuelEnergy <= Quantity(0.0) -> Status.NoFuel
            opening.approxEq(0.0) -> Status.AtSetpoint
            else -> Status.Burning
        }

        val fuelBurned = if (status == Status.Burning) {
            min(!options.ratedPower * opening * limit * dt, !fuelEnergy)
        }
        else {
            0.0
        }

        val heat = fuelBurned * options.efficiency(temperature, !environmentData.ambientTemperature)

        fuelEnergy -= Quantity(fuelBurned)
        fuelPower = Quantity(fuelBurned / dt)
        heatOutput = Quantity(heat / dt)

        if (heat > 0.0) {
            thermal.thermalBody.energy += Quantity(heat)
            setChanged()
        }
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        val blockEntity = container as? FuelBurnerBlockEntity
            ?: return

        refuel(blockEntity.tank)
        blockEntity.updateFlame(status == Status.Burning)
    }

    private fun refuel(tank: IFluidHandler) {
        if (fuelEnergy >= options.fuelReserve) {
            return
        }

        val fuel = FluidFuelManager.getFuel(tank.getFluidInTank(0).fluid)
            ?: return

        val missing = !(options.fuelReserve - fuelEnergy) / !fuel.heatingValue
        val amount = tank.drain(ceil(missing).toInt(), IFluidHandler.FluidAction.EXECUTE).amount

        fuelEnergy += Quantity(!fuel.heatingValue * amount)
        setChanged()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(FUEL_ENERGY, !fuelEnergy)
        it.putQuantity(SETPOINT, setpoint)
    }

    override fun loadCellData(tag: CompoundTag) {
        fuelEnergy = Quantity(tag.getDouble(FUEL_ENERGY))
        setpoint = tag.getQuantity(SETPOINT)
    }

    companion object {
        private const val FUEL_ENERGY = "fuelEnergy"
        private const val SETPOINT = "setpoint"
        private const val SIGNAL_EPSILON = 0.01
    }
}

class FuelBurnerBlock : UprightHorizontalDirectionCellBlock<FuelBurnerCell>(
    eln2StandardBlockProperties().noOcclusion().lightLevel {
        if (it.getValue(BlockStateProperties.LIT)) {
            LIGHT_LEVEL
        }
        else {
            0
        }
    }
) {
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.LIT)
    }

    override fun getCellProvider() = Eln2HeatGenerators.FUEL_BURNER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FuelBurnerBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.fuel_burner.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.fuel_burner.signal").withStyle(ChatFormatting.GRAY))
    }

    override fun animateTick(pState: BlockState, pLevel: Level, pPos: BlockPos, pRandom: RandomSource) {
        if (!pState.getValue(BlockStateProperties.LIT)) {
            return
        }

        val facing = pState.getValue(HorizontalDirectionalBlock.FACING)
        val flue = FLUE_OFFSET.yRot(Math.toRadians(180.0 - facing.toYRot()).toFloat())
        val center = pPos.center

        pLevel.addParticle(
            ParticleTypes.SMOKE,
            center.x + flue.x, center.y + flue.y, center.z + flue.z,
            0.0, 0.04, 0.0
        )
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? FuelBurnerBlockEntity)?.clientTick()
        }
    }

    companion object {
        private const val LIGHT_LEVEL = 11
        private val FLUE_OFFSET = Vec3(0.0, 0.55, -0.1875)
    }
}

class FuelBurnerBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<FuelBurnerCell>(pos, state, Eln2HeatGenerators.FUEL_BURNER_BLOCK_ENTITY.get()),
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    ComponentDisplay
{
    val tank = object : FluidTank(
        Eln2HeatGenerators.FUEL_BURNER_OPTIONS.tankCapacity,
        { FluidFuelManager.getFuel(it.fluid) != null }
    ) {
        override fun onContentsChanged() {
            setChanged()
        }
    }

    private val fluidLazy = LazyOptional.of { tank }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            fluidLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
    }

    @ClientOnly
    private val draftSmoother = FramerateIndependentSmoother1d(0.3)

    @ClientOnly
    private var draftSound: SimpleLoopingBlockEntitySoundInstance<FuelBurnerBlockEntity>? = null

    @ClientOnly
    fun clientTick() {
        if (draftSound != null) {
            return
        }

        draftSound = SimpleLoopingBlockEntitySoundInstance(this, Eln2HeatGenerators.BURNER_DRAFT_SOUND.get()).also {
            it.events.registerHandler<SoundInstanceTickEvent> { _ ->
                val draft = if (blockState.getValue(BlockStateProperties.LIT)) {
                    SOUND_DRAFT
                }
                else {
                    0.0
                }

                draftSmoother.update(draft)
                it.soundInfo = SoundInfo.draft(draftSmoother.value, Eln2HeatGenerators.PRIMITIVE_BURNER_MAX_DRAFT)
            }

            it.registerOnAudioManager()
        }
    }

    @ServerOnly
    fun updateFlame(isBurning: Boolean) {
        val level = this.level
            ?: return

        if (blockState.getValue(BlockStateProperties.LIT) != isBurning) {
            level.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isBurning))
        }
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.setpoint

        cell.changeSetpoint(Quantity(!previous + delta * SETPOINT_STEP))

        return cell.setpoint != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        if (configValue.isPresent) {
            cell.changeSetpoint(Quantity(configValue.unwrap()))
        }

        context.player?.sendSystemMessage(
            Component.translatable("waila.eln2.fuel_burner_setpoint").append(": ").append(cell.setpoint.classify())
        )
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.writeToNBT(CompoundTag()))
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.readFromNBT(pTag.getCompound(TANK))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.eln2.fuel_burner_status")
                .append(": ")
                .append(Component.translatable("waila.eln2.fuel_burner_status.${cell.status.translationKey}"))
        )

        builder.quantity(cell.thermal.thermalBody.temperature)
        builder.translateQuantityRow("fuel_burner_setpoint", cell.setpoint)
        builder.quantityOutput(cell.heatOutput)

        val fluid = tank.fluid

        if (!fluid.isEmpty) {
            builder.add(fluid.displayName.copy().append(": ${fluid.amount} / ${tank.capacity} mB"))
        }
    }

    companion object {
        private const val TANK = "tank"
        private const val SETPOINT_STEP = 5.0
        private const val SOUND_DRAFT = 0.6 * Eln2HeatGenerators.PRIMITIVE_BURNER_MAX_DRAFT
    }
}
