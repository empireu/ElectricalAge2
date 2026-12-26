package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.FluidUtil
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.mathematics.smoothstep
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.processing.HeatGlow
import org.eln2.mc.common.fluids.foundation.*
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

//#region Model

/**
 * @param coveredFill The water level that covers all tubes. The tubes give off less heat below it.
 * @param superheat How far the steam gets from the temperature of the water to the temperature of the tubes.
 * @param dryFill The water level below which the tubes are bare.
 * @param shockTemperature Bare tubes above this temperature crack when water hits them.
 * @param crackDuration The time from the crack to the explosion, in seconds.
 * @param blastEnergy The energy of an explosion with the [maxBlastRadius].
 */
data class PressureBoilerOptions(
    val tubes: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val boilingConductance: Quantity<ThermalConductance>,
    val waterCapacity: Double,
    val steamCapacity: Double,
    val coveredFill: Double,
    val dryFill: Double,
    val superheat: Double,
    val workingPressure: Quantity<Pressure>,
    val burstPressure: Quantity<Pressure>,
    val softeningTemperature: Quantity<Temperature>,
    val meltingTemperature: Quantity<Temperature>,
    val shockTemperature: Quantity<Temperature>,
    val crackDuration: Double,
    val safetyValveTemperature: Quantity<Temperature>,
    val safetyValveOpenTemperature: Quantity<Temperature>,
    val safetyValveFlow: Double,
    val minBlastRadius: Double,
    val maxBlastRadius: Double,
    val blastEnergy: Quantity<Energy>
) {
    val tubeHeatCapacity = !tubes.mass * !tubes.material.specificHeat

    fun strength(tubeTemperature: Double) = !burstPressure * (
        1.0 - smoothstep(
            (tubeTemperature - !softeningTemperature) / (!meltingTemperature - !softeningTemperature)
        )
    )
}

enum class PressureBoilerStatus(val translationKey: String) {
    NoWater("no_water"),
    HeatingUp("heating_up"),
    Boiling("boiling"),
    Venting("venting"),
    LowWater("low_water"),
    Overheated("overheated"),
    Cracked("cracked")
}

/**
 * The water and the steam in the boiler. Water is measured in mB and steam in gas mB.
 */
class PressureBoilerDrum(val options: PressureBoilerOptions) {
    /**
     * @param tubeHeat The energy that the tubes gave to the water and the steam.
     */
    class Step(val tubeHeat: Double, val steamMade: Double, val waterVented: Double)

    var water = 0.0
        private set

    var waterTemperature = 0.0
        private set

    var steam = 0.0
        private set

    var steamTemperature = 0.0
        private set

    private var fuse = Double.POSITIVE_INFINITY

    val fill get() = water / options.waterCapacity
    val isDry get() = fill < options.dryFill
    val isCracked get() = fuse.isFinite()

    fun addWater(amount: Double, temperature: Double, tubeTemperature: Double) {
        if (amount <= 0.0) {
            return
        }

        if (isDry && tubeTemperature > !options.shockTemperature && !isCracked) {
            fuse = options.crackDuration
        }

        waterTemperature = (water * waterTemperature + amount * temperature) / (water + amount)
        water += amount
    }

    fun takeSteam(amount: Double) {
        steam = (steam - amount).coerceAtLeast(0.0)
    }

    fun pressure(properties: SteamProperties): Quantity<Pressure> {
        if (water <= 0.0) {
            return Quantity(0.0)
        }

        val slope = properties.latentHeat / STEAM_GAS_CONSTANT

        return Quantity(
            !options.workingPressure * exp(slope * (1.0 / properties.boilingPoint - 1.0 / waterTemperature))
        )
    }

    fun update(properties: SteamProperties, expansionFactor: Double, tubeTemperature: Double, dt: Double): Step {
        fuse -= dt

        if (water <= 0.0) {
            return Step(0.0, 0.0, 0.0)
        }

        val heatCapacity = properties.waterHeatCapacity * expansionFactor
        val covered = min(1.0, fill / options.coveredFill)
        val boilingHeat = !options.boilingConductance * covered * (tubeTemperature - waterTemperature) * dt

        waterTemperature += boilingHeat / (water * heatCapacity)

        val superheat = options.superheat * max(0.0, tubeTemperature - waterTemperature)
        val space = (options.steamCapacity - steam) / expansionFactor
        val made = evaporate(properties, expansionFactor, min(boilingExcess(properties), space)) * expansionFactor

        if (made > 0.0) {
            steamTemperature = (steam * steamTemperature + made * (waterTemperature + superheat)) / (steam + made)
            steam += made
        }

        val valve = smoothstep(
            (waterTemperature - !options.safetyValveTemperature) /
                (!options.safetyValveOpenTemperature - !options.safetyValveTemperature)
        )

        val vented = evaporate(
            properties,
            expansionFactor,
            min(boilingExcess(properties), options.safetyValveFlow * valve * dt)
        )

        return Step(
            boilingHeat + made * properties.steamHeatCapacity * superheat,
            made,
            vented
        )
    }

    private fun boilingExcess(properties: SteamProperties): Double {
        val boilingEnthalpy = properties.waterEnthalpy(properties.boilingPoint)
        val excess = properties.waterEnthalpy(waterTemperature) - boilingEnthalpy

        return water * excess / (properties.steamEnthalpy(waterTemperature) - boilingEnthalpy)
    }

    private fun evaporate(properties: SteamProperties, expansionFactor: Double, amount: Double): Double {
        val evaporated = amount.coerceIn(0.0, water * MAX_EVAPORATED_SHARE)

        if (evaporated <= 0.0) {
            return 0.0
        }

        val heatCapacity = properties.waterHeatCapacity * expansionFactor
        val energy = water * heatCapacity * waterTemperature
        val remaining = energy - evaporated * expansionFactor * properties.steamEnthalpy(waterTemperature)

        water -= evaporated
        waterTemperature = remaining / (water * heatCapacity)

        return evaporated
    }

    fun isBursting(properties: SteamProperties, tubeTemperature: Double) =
        fuse <= 0.0 || pressure(properties) > Quantity(options.strength(tubeTemperature))

    /**
     * Only the heat that can turn water into steam drives the explosion.
     */
    fun blastRadius(exhaust: SteamProperties, expansionFactor: Double, tubeTemperature: Double): Double {
        val waterHeat = water * expansionFactor * exhaust.waterHeatCapacity *
            max(0.0, waterTemperature - exhaust.boilingPoint)

        val tubeHeat = options.tubeHeatCapacity * max(0.0, tubeTemperature - exhaust.boilingPoint)
        val energy = min(waterHeat + tubeHeat, water * expansionFactor * exhaust.latentHeat)

        return (options.maxBlastRadius * cbrt(energy / !options.blastEnergy))
            .coerceIn(options.minBlastRadius, options.maxBlastRadius)
    }

    fun evaluateStatus(properties: SteamProperties, tubeTemperature: Double, isVenting: Boolean) = when {
        isCracked -> PressureBoilerStatus.Cracked
        tubeTemperature > !options.softeningTemperature && fill < options.coveredFill -> PressureBoilerStatus.Overheated
        isDry -> PressureBoilerStatus.NoWater
        fill < options.coveredFill -> PressureBoilerStatus.LowWater
        isVenting -> PressureBoilerStatus.Venting
        waterTemperature < properties.boilingPoint - BOILING_TOLERANCE -> PressureBoilerStatus.HeatingUp
        else -> PressureBoilerStatus.Boiling
    }

    fun save() = CompoundTag().also {
        it.putDouble(WATER, water)
        it.putDouble(WATER_TEMPERATURE, waterTemperature)
        it.putDouble(STEAM, steam)
        it.putDouble(STEAM_TEMPERATURE, steamTemperature)

        if (isCracked) {
            it.putDouble(FUSE, fuse)
        }
    }

    fun load(tag: CompoundTag) {
        water = tag.getDouble(WATER)
        waterTemperature = tag.getDouble(WATER_TEMPERATURE)
        steam = tag.getDouble(STEAM)
        steamTemperature = tag.getDouble(STEAM_TEMPERATURE)

        fuse = if (tag.contains(FUSE)) {
            tag.getDouble(FUSE)
        }
        else {
            Double.POSITIVE_INFINITY
        }
    }

    companion object {
        private const val WATER = "water"
        private const val WATER_TEMPERATURE = "waterTemperature"
        private const val STEAM = "steam"
        private const val STEAM_TEMPERATURE = "steamTemperature"
        private const val FUSE = "fuse"
        private const val MAX_EVAPORATED_SHARE = 0.5
        private const val BOILING_TOLERANCE = 2.0

        // In J/(g K), one gas mB of steam weighs one gram.
        private const val STEAM_GAS_CONSTANT = 0.4615
    }
}

/**
 * @param steam The steam that is made, in gas mB per second.
 * @param vented The share of the highest flow through the safety valve.
 */
data class PressureBoilerState(val temperature: Double, val steam: Double, val vented: Double, val isCracked: Boolean) {
    companion object {
        val COLD = PressureBoilerState(0.0, 0.0, 0.0, false)

        fun serialize(state: PressureBoilerState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeFloat(state.steam.toFloat())
            buffer.writeFloat(state.vented.toFloat())
            buffer.writeBoolean(state.isCracked)
        }

        fun deserialize(buffer: FriendlyByteBuf) = PressureBoilerState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cells

class PressureBoilerBurstBehavior(
    private val isBursting: () -> Boolean,
    consumer: ExplosionConsumer
) : ExplosionBehavior(consumer) {
    init {
        interval = 0
    }

    override fun updateScore(dt: Double, phase: SimulationPhase) {
        score = if (isBursting()) {
            1.0
        }
        else {
            0.0
        }
    }

    companion object {
        fun create(isBursting: () -> Boolean, consumer: ExplosionConsumer) =
            if (Eln2Config.serverConfig.explodeWhenHot.get()) {
                PressureBoilerBurstBehavior(isBursting, consumer)
            }
            else {
                null
            }
    }
}

class PressureBoilerCell(ci: CellCreateInfo, val options: PressureBoilerOptions) : Cell(ci) {
    @SimObject
    val thermal = ThermalWireObject(this, options.tubes(), options.leakage)

    @CrossThreadAccess @Volatile
    var heatDemand = Quantity<Power>(0.0)

    @CrossThreadAccess @Volatile
    var isBursting = false

    @Behavior
    val burst = PressureBoilerBurstBehavior.create({ isBursting }) {
        (container as? PressureBoilerBlockEntity)?.explode() ?: false
    }

    val temperature get() = thermal.thermalBody.temperature

    override fun thermalObjectPredicate(remote: ThermalObject<*>) = remote.cell is PressureBoilerHeatPortCell

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        thermal.thermalBody.energy = Quantity(!thermal.thermalBody.energy - !heatDemand * dt)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PressureBoilerBlockEntity)?.update(dt)
    }
}

class PressureBoilerHeatPortCell(
    ci: CellCreateInfo,
    definition: ThermalMassDefinition,
    override val thermalMap: MonopoleMap
) : Cell(ci), SidedThermalMonoMapped<PressureBoilerHeatPortCell> {
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, definition())

    override fun thermalObjectPredicate(remote: ThermalObject<*>) =
        remote.cell is PressureBoilerCell || super.thermalObjectPredicate(remote)
}

//#endregion

//#region Blocks

class PressureBoilerBlock : UprightHorizontalDirectionCellBlock<PressureBoilerCell>() {
    override fun getCellProvider() = Eln2SteamTurbine.PRESSURE_BOILER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = PressureBoilerBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? PressureBoilerBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides", "ports").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.pressure_boiler.$it").withStyle(ChatFormatting.GRAY))
        }

        pTooltip.add(
            Component.translatable("tooltip.$MODID.pressure_boiler.danger").withStyle(ChatFormatting.RED)
        )
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        val boiler = pLevel.getBlockEntity(pPos) as? PressureBoilerBlockEntity
            ?: return InteractionResult.PASS

        return boiler.interact(pPlayer, pHand)
    }

    @Deprecated("Deprecated in Java")
    override fun hasAnalogOutputSignal(pState: BlockState) = true

    @Deprecated("Deprecated in Java")
    override fun getAnalogOutputSignal(pState: BlockState, pLevel: Level, pPos: BlockPos) =
        (pLevel.getBlockEntity(pPos) as? PressureBoilerBlockEntity)?.waterSignal ?: 0

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? PressureBoilerBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    override fun spatialNeighborScan(level: Level, results: HashSet<CellAndContainerHandle>, cell: Cell) {
        val position = cell.locator.requireLocator(Locators.BLOCK)
        val facing = cell.locator.requireLocator(Locators.CONVENTIONAL_FACING)
        val boiler = level.getBlockEntity(position) as? PressureBoilerBlockEntity
            ?: return

        boiler.delegateMap.forEachDelegateInWorld(facing.direction, position) {
            val port = level.getBlockEntity(it) as? PressureBoilerHeatPortBlockEntity
                ?: return@forEachDelegateInWorld

            results.add(CellAndContainerHandle.captureInScope(port.cell))
        }
    }
}

class PressureBoilerHeatPortBlock(private val isRight: Boolean) :
    MultiblockDelegateUprightHorizontalDirectionCellBlock<PressureBoilerHeatPortCell>()
{
    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun getCellProvider() = if (isRight) {
        Eln2SteamTurbine.PRESSURE_BOILER_RIGHT_HEAT_PORT_CELL.get()
    }
    else {
        Eln2SteamTurbine.PRESSURE_BOILER_LEFT_HEAT_PORT_CELL.get()
    }

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = PressureBoilerHeatPortBlockEntity(pPos, pState)

    override fun spatialNeighborScan(level: Level, results: HashSet<CellAndContainerHandle>, cell: Cell) {
        val port = level.getBlockEntity(cell.locator.requireLocator(Locators.BLOCK))
            as? PressureBoilerHeatPortBlockEntity
            ?: return

        val boiler = getRepresentativeFromDelegateBlockEntity<PressureBoilerBlockEntity>(port, port.representativePos)

        val outwards = if (isRight) {
            boiler.representativeFacing.clockWise
        }
        else {
            boiler.representativeFacing.counterClockWise
        }

        planarCellScan(level, cell, outwards, results::add)
        results.add(CellAndContainerHandle.captureInScope(boiler.cell))
    }
}

class PressureBoilerHeatPortBlockEntity(pos: BlockPos, state: BlockState) :
    MultiblockDelegateCellBlockEntity<PressureBoilerHeatPortCell>(
        pos, state, Eln2SteamTurbine.PRESSURE_BOILER_HEAT_PORT_BLOCK_ENTITY.get()
    )
{
    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.thermal.thermalBody.temperature)
    }
}

class PressureBoilerBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<PressureBoilerCell>(pos, state, Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<PressureBoilerBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2SteamTurbine.PRESSURE_BOILER_DELEGATE_MAP.value

    private val options get() = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS

    val drum = PressureBoilerDrum(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS)

    val feedHandler = FeedHandler()
    val steamHandler = SteamHandler()

    private val feedLazy = LazyOptional.of { feedHandler }
    private val steamLazy = LazyOptional.of { steamHandler }

    private var sentState = PressureBoilerState.COLD

    var status = PressureBoilerStatus.NoWater
        private set

    var steamFlow = 0.0
        private set

    var waterSignal = 0
        private set

    @ClientOnly
    var state = PressureBoilerState.COLD
        private set

    @ClientOnly
    private var boilingSound: SimpleLoopingBlockEntitySoundInstance<PressureBoilerBlockEntity>? = null

    @ClientOnly
    private var ventingSound: SimpleLoopingBlockEntitySoundInstance<PressureBoilerBlockEntity>? = null

    //#region Fluids

    abstract class Port(private val fluid: () -> FractionalFluidStack, private val capacity: Double) :
        IThermalFluidHandler
    {
        override fun getTanks() = 1

        override fun getFractionalFluidInTank(tank: Int) = fluid()

        override fun getFractionalTankCapacity(tank: Int) = capacity

        override fun getFluidInTank(tank: Int): FluidStack = fluid().quantized()

        override fun getTankCapacity(tank: Int) = capacity.toInt()

        override fun isFluidValid(tank: Int, stack: FluidStack) = false

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0

        override fun fillThermal(
            resource: FractionalFluidStack,
            temperature: OptionalDouble,
            action: IFluidHandler.FluidAction
        ) = 0.0

        override fun drain(resource: FluidStack?, action: IFluidHandler.FluidAction?): FluidStack = FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction?): FluidStack = FluidStack.EMPTY

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            drainThermal(resource, action)?.packet ?: FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) =
            drainThermal(maxDrain, action)?.packet ?: FractionalFluidStack.EMPTY

        override fun drainThermal(
            resource: FractionalFluidStack,
            action: IFluidHandler.FluidAction
        ): ThermalFluidStack? = null

        override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction): ThermalFluidStack? = null
    }

    inner class FeedHandler : Port({ FractionalFluidStack(Fluids.WATER, drum.water) }, options.waterCapacity) {
        override fun isFluidValid(tank: Int, stack: FluidStack) = stack.fluid == Fluids.WATER

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            val accepted = floor(
                fillThermal(resource.fractional(), OptionalDouble.EMPTY, IFluidHandler.FluidAction.SIMULATE)
            )

            if (accepted > 0.0 && action == IFluidHandler.FluidAction.EXECUTE) {
                fillThermal(FractionalFluidStack(Fluids.WATER, accepted), OptionalDouble.EMPTY, action)
            }

            return accepted.toInt()
        }

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            fillThermal(resource, OptionalDouble.EMPTY, action)

        override fun fillThermal(
            resource: FractionalFluidStack,
            temperature: OptionalDouble,
            action: IFluidHandler.FluidAction
        ): Double {
            if (resource.isEmpty || resource.fluid != Fluids.WATER || !hasCell) {
                return 0.0
            }

            val accepted = min(resource.amount, options.waterCapacity - drum.water)

            if (accepted < FractionalFluidStack.EPSILON) {
                return 0.0
            }

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                addWater(
                    accepted,
                    if (temperature.isPresent) {
                        temperature.unwrap()
                    }
                    else {
                        !cell.environmentData.ambientTemperature
                    }
                )
            }

            return accepted
        }
    }

    inner class SteamHandler : Port(
        { FractionalFluidStack(Eln2ForgeFluids.PRESSURE_STEAM.get(), drum.steam) }, options.steamCapacity
    ) {
        override fun drain(resource: FluidStack?, action: IFluidHandler.FluidAction?): FluidStack {
            if (resource == null || resource.fluid != Eln2ForgeFluids.PRESSURE_STEAM.get()) {
                return FluidStack.EMPTY
            }

            return drain(resource.amount, action)
        }

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction?): FluidStack {
            if (action == null) {
                return FluidStack.EMPTY
            }

            return drainThermal(floor(min(maxDrain.toDouble(), drum.steam)), action)?.packet?.quantized()
                ?: FluidStack.EMPTY
        }

        override fun drainThermal(
            resource: FractionalFluidStack,
            action: IFluidHandler.FluidAction
        ): ThermalFluidStack? {
            if (resource.fluid != Eln2ForgeFluids.PRESSURE_STEAM.get()) {
                return null
            }

            return drainThermal(resource.amount, action)
        }

        override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction): ThermalFluidStack? {
            val drained = min(maxDrain, drum.steam)

            if (drained < FractionalFluidStack.EPSILON) {
                return null
            }

            val packet = FractionalFluidStack(Eln2ForgeFluids.PRESSURE_STEAM.get(), drained)
            val temperature = drum.steamTemperature

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                drum.takeSteam(drained)
                setChanged()
            }

            return ThermalFluidStack(packet, temperature)
        }
    }

    @ServerOnly
    private fun addWater(amount: Double, temperature: Double) {
        val wasCracked = drum.isCracked

        drum.addWater(amount, temperature, !cell.temperature)
        setChanged()

        if (drum.isCracked && !wasCracked) {
            level!!.playSound(null, blockPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 2.0f, 0.5f)
            level!!.playSound(null, blockPos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.0f, 0.5f)
        }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            LazyOptional.empty()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun <T> getPortCapability(capability: Capability<T>, side: Direction?): LazyOptional<T> = when {
        capability != ForgeCapabilities.FLUID_HANDLER -> getCapability(capability, side)
        side == Direction.UP -> steamLazy.cast()
        side == representativeFacing -> feedLazy.cast()
        else -> LazyOptional.empty()
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        feedLazy.invalidate()
        steamLazy.invalidate()
    }

    //#endregion

    fun interact(player: Player, hand: InteractionHand): InteractionResult {
        if (!FluidUtil.getFluidHandler(player.getItemInHand(hand)).isPresent) {
            return InteractionResult.PASS
        }

        if (!level!!.isClientSide) {
            FluidUtil.interactWithFluidHandler(player, hand, feedHandler)
        }

        return InteractionResult.sidedSuccess(level!!.isClientSide)
    }

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = interact(pPlayer, pHand)

    @ServerOnly
    fun update(dt: Double) {
        val steam = SteamProperties.load(Eln2ForgeFluids.PRESSURE_STEAM.get())
            ?: return

        val tubeTemperature = !cell.temperature
        val step = drum.update(steam, expansionFactor, tubeTemperature, dt)
        val vented = step.waterVented / (options.safetyValveFlow * dt)

        cell.heatDemand = Quantity(step.tubeHeat / dt)
        cell.isBursting = drum.isBursting(steam, tubeTemperature)
        status = drum.evaluateStatus(steam, tubeTemperature, vented > VENTING_THRESHOLD)
        steamFlow = step.steamMade / dt

        if (step.tubeHeat != 0.0) {
            setChanged()
        }

        updateWaterSignal()
        sendState(PressureBoilerState(tubeTemperature, steamFlow, vented, drum.isCracked))
    }

    private val expansionFactor
        get() = PhysicalFluidManager.requireProperties(Eln2ForgeFluids.PRESSURE_STEAM.get()).gasExpansionFactor

    @ServerOnly
    private fun updateWaterSignal() {
        val signal = floor(drum.fill * MAX_REDSTONE_SIGNAL).toInt().coerceIn(0, MAX_REDSTONE_SIGNAL)

        if (signal != waterSignal) {
            waterSignal = signal
            level!!.updateNeighbourForOutputSignal(blockPos, blockState.block)
        }
    }

    @ServerOnly @OnServerThread
    fun explode(): Boolean {
        val level = this.level as? ServerLevel
            ?: return false

        val exhaust = SteamProperties.load()
        val radius = if (exhaust == null) {
            options.minBlastRadius
        }
        else {
            drum.blastRadius(exhaust, expansionFactor, !cell.temperature)
        }

        val center = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, DRUM_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(representativeFacing.normal).scale(HALF_LENGTH))

        if (!defaultNotifier(cell)) {
            return false
        }

        Milestone.BoilerBurst.reachNear(level, center)
        level.explode(null, center.x, center.y, center.z, radius.toFloat(), Level.ExplosionInteraction.BLOCK)
        level.sendParticles(
            ParticleTypes.CLOUD,
            center.x, center.y, center.z,
            (CLOUD_PARTICLES * radius).toInt(),
            radius * 0.4, radius * 0.3, radius * 0.4,
            0.15
        )

        return true
    }

    //#region Sync

    @ServerOnly
    private fun sendState(state: PressureBoilerState) {
        if (state.isCracked != sentState.isCracked ||
            !state.temperature.approxEq(sentState.temperature, TEMPERATURE_TOLERANCE) ||
            !state.steam.approxEq(sentState.steam, FLOW_TOLERANCE) ||
            !state.vented.approxEq(sentState.vented, VENT_TOLERANCE)
        ) {
            sentState = state
            sendBulkPacket(PressureBoilerState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(PressureBoilerState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<PressureBoilerState>(PressureBoilerState::deserialize) {
            state = it
        }
    }

    //#endregion

    //#region Effects

    @ClientOnly
    fun clientTick() {
        startSounds()

        val random = level!!.random

        fun spread(size: Double) = (random.nextDouble() - 0.5) * size

        repeat(floor(state.vented * VENT_PARTICLE_RATE + random.nextDouble()).toInt()) {
            addScaledParticle(
                ParticleTypes.CLOUD,
                modelPosition(VALVE_HEIGHT, VALVE_DISTANCE),
                Vec3(spread(0.12), 0.35 + 0.25 * state.vented, spread(0.12)),
                (1.0 + 1.2 * state.vented).toFloat()
            )
        }

        if (state.isCracked) {
            repeat(CRACK_PARTICLES) {
                addScaledParticle(
                    ParticleTypes.CLOUD,
                    modelPosition(DRUM_HEIGHT, HALF_LENGTH).add(spread(3.0), spread(2.0), spread(3.0)),
                    Vec3(spread(0.6), spread(0.4), spread(0.6)),
                    1.4f
                )
            }
        }
    }

    private val warmth
        get() = map(state.temperature, SILENT_TEMPERATURE, LOUD_TEMPERATURE, 0.0, 1.0).coerceIn(0.0, 1.0)

    private fun modelPosition(height: Double, distance: Double) = Vec3.atBottomCenterOf(blockPos)
        .add(0.0, height, 0.0)
        .add(Vec3.atLowerCornerOf(representativeFacing.normal).scale(distance))

    @ClientOnly
    private fun startSounds() {
        if (boilingSound == null) {
            boilingSound = createSound(
                SimpleLoopingBlockEntitySoundInstance(this, Eln2SteamTurbine.PRESSURE_BOILER_SOUND.get())
            ) {
                val load = state.steam / LOUD_STEAM_FLOW

                if (warmth > 0.0) {
                    SoundInfo(
                        pitch = 0.85 + 0.2 * load.coerceIn(0.0, 1.0),
                        volume = 0.25 * warmth + 0.75 * load.coerceIn(0.0, 1.0)
                    )
                }
                else {
                    SoundInfo.QUIET
                }
            }
        }

        if (ventingSound == null) {
            ventingSound = createSound(
                SimpleLoopingBlockEntitySoundInstance(this, Eln2SteamTurbine.SAFETY_VALVE_SOUND.get())
            ) {
                when {
                    state.isCracked -> SoundInfo(pitch = 1.3, volume = 2.0)
                    state.vented > VENTING_THRESHOLD -> SoundInfo(
                        pitch = 0.9 + 0.2 * state.vented,
                        volume = 0.4 + 1.2 * state.vented
                    )

                    else -> SoundInfo.QUIET
                }
            }
        }
    }

    @ClientOnly
    private fun createSound(
        sound: SimpleLoopingBlockEntitySoundInstance<PressureBoilerBlockEntity>,
        info: () -> SoundInfo
    ) = sound.also {
        it.events.registerHandler<SoundInstanceTickEvent> { _ ->
            it.soundInfo = info()
        }

        it.registerOnAudioManager()
    }

    //#endregion

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(DRUM, drum.save())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        drum.load(pTag.getCompound(DRUM))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val steam = SteamProperties.load(Eln2ForgeFluids.PRESSURE_STEAM.get())
            ?: return

        builder.add(Component.translatable("waila.$MODID.pressure_boiler_status.${status.translationKey}"))
        builder.translateRow("boiler_water", "%.0f / %.0f mB".format(drum.water, options.waterCapacity))

        if (drum.water > 0.0) {
            builder.translateQuantityRow(
                "boiler_water_temperature", Quantity<Temperature>(drum.waterTemperature)
            )
        }

        builder.translateQuantityRow("boiler_pressure", drum.pressure(steam))
        builder.translateQuantityRow("boiler_strength", Quantity<Pressure>(options.strength(!cell.temperature)))
        builder.translateQuantityRow("boiler_tubes", cell.temperature)
        builder.translateRow("steam_flow", "%.0f mB/s".format(steamFlow))

        if (drum.steam > 0.0) {
            builder.translateQuantityRow("steam_temperature", Quantity<Temperature>(drum.steamTemperature))
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val HALF_LENGTH = 2.0
        const val DRUM_HEIGHT = 1.7

        private const val DRUM = "drum"
        private const val MAX_REDSTONE_SIGNAL = 15
        private const val VENTING_THRESHOLD = 0.01
        private const val TEMPERATURE_TOLERANCE = 4.0
        private const val FLOW_TOLERANCE = 2.0
        private const val VENT_TOLERANCE = 0.02
        private const val CLOUD_PARTICLES = 60
        private const val CRACK_PARTICLES = 6
        private const val VENT_PARTICLE_RATE = 3.0
        private const val VALVE_HEIGHT = 3.1
        private const val VALVE_DISTANCE = 1.0
        private const val SILENT_TEMPERATURE = 330.0
        private const val LOUD_TEMPERATURE = 650.0
        private const val LOUD_STEAM_FLOW = 200.0
    }
}

//#endregion

//#region Visual

class PressureBoilerBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: PressureBoilerBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<PressureBoilerBlockEntity>(ctx, blockEntity, partialTick) {
    private var shownTemperature = blockEntity.state.temperature

    private val tubes = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.PRESSURE_BOILER_TUBES, FlwMaterials.GLOWING)
        )
        .createInstance()

    init {
        createInstance(FlwModels.PRESSURE_BOILER_BODY).toMachineFrame().toModelFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toModelFrame() = this
        .translate(MODEL_X, 0.0, MODEL_Z)
        .scale(MODEL_SCALE)

    override fun pose() {
        shownTemperature += (blockEntity.state.temperature - shownTemperature) * GLOW_SMOOTHING

        val color = HeatGlow.evaluate(shownTemperature)

        tubes.toMachineFrame()
            .toModelFrame()
            .color(color.x.toInt(), color.y.toInt(), color.z.toInt(), 0xFF)
            .setChanged()
    }

    override fun _delete() {
        super._delete()
        tubes.delete()
    }

    companion object {
        private const val GLOW_SMOOTHING = 0.05
        private const val MODEL_X = -1.0
        private const val MODEL_Z = -3.0
        private const val MODEL_SCALE = 2.0f
    }
}

//#endregion
