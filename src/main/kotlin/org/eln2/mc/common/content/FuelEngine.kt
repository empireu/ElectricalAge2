package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.fluids.foundation.FillOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FluidFuel
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * What every engine that burns a fluid and turns a shaft has in common.
 * */
interface FuelEngineOptions {
    val node: FrictionNodeDescription
    val maxShaftTorque: Quantity<Torque>
    val breakdownAngularVelocity: Quantity<AngularVelocity>
    val breakdownTemperature: Quantity<Temperature>
    val thermalDefinition: ThermalMassDefinition
    val leakage: ConnectionParameters
    val tankCapacity: Double

    /**
     * The energy of the fuel that the engine takes out of its tank in advance.
     * */
    val fuelReserve: Quantity<Energy>
}

/**
 * Falls from 1 at [start] to 0 at [end].
 * */
fun fallingRamp(value: Double, start: Double, end: Double) = 1.0 - ((value - start) / (end - start)).coerceIn(0.0, 1.0)

//#region Cell

class EngineThrottleObject(cell: FuelEngineCell) : ElectricalObject<FuelEngineCell>(cell) {
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    val throttle: Double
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

enum class FuelEngineStatus(val translationKey: String) {
    Running("running"),
    TurningTooSlow("turning_too_slow"),
    NoFuel("no_fuel"),
    ThrottleClosed("throttle_closed"),
    Overheated("overheated");
}

abstract class FuelEngineCell(
    ci: CellCreateInfo,
    final override val kineticMap: MonopoleMap,
    final override val thermalMap: MonopoleMap,
    val throttleMap: MonopoleMap,
    options: FuelEngineOptions
) : Cell(ci),
    SidedKineticMonoMapped<FuelEngineCell>,
    SidedThermalMonoMapped<FuelEngineCell>,
    SidedElectrical<FuelEngineCell>
{
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    private val fuelReserve = options.fuelReserve

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxShaftTorque)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @SimObject
    val electrical = EngineThrottleObject(this)

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxShaftTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        thermal.thermalBody.temperature
    }

    var status = FuelEngineStatus.TurningTooSlow
        protected set

    var fuelEnergy = Quantity<Energy>(0.0)
        private set

    var fuelPower = Quantity<Power>(0.0)
        private set

    var fuelConsumption = 0.0
        private set

    /**
     * The torque that the engine puts on its shaft, with the sign of the direction in which it turns.
     * */
    var engineTorque = 0.0
        private set

    private var fuelHeatingValue = 0.0
    private var speedBeforeStep = 0.0

    /**
     * Gets the torque at the [speed], before each step. It is positive if the engine drives the shaft.
     * */
    protected abstract fun evaluateTorque(speed: Double): Double

    /**
     * Gets the heat of the fuel that burns in the time [dt], in which the engine did the [work].
     * */
    protected abstract fun evaluateFuelHeat(work: Double, dt: Double): Double

    /**
     * Gets the part of the [fuelHeat] that goes into the thermal body in the time [dt].
     * */
    protected abstract fun evaluateWasteHeat(fuelHeat: Double, dt: Double): Double

    protected open fun serverTick(dt: Double) { }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (throttleMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        speedBeforeStep = kinetic.node.angularVelocity
        engineTorque = evaluateTorque(abs(speedBeforeStep)) * sign(speedBeforeStep)
        kinetic.node.externalTorque += engineTorque
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val angularVelocity = kinetic.node.angularVelocity
        val work = engineTorque * 0.5 * (speedBeforeStep + angularVelocity) * dt
        val fuelHeat = min(evaluateFuelHeat(work, dt), !fuelEnergy)

        fuelEnergy -= Quantity(fuelHeat, JOULE)
        fuelPower = Quantity(fuelHeat / dt, WATT)

        thermal.thermalBody.energy += Quantity(
            evaluateWasteHeat(fuelHeat, dt) + kinetic.node.deltaHeatFromFriction,
            JOULE
        )

        if (!angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        serverTick(dt)

        val tank = (container as? FuelEngineBlockEntity<*, *>)?.tank
            ?: return

        val fuel = FluidFuelManager.getFuel(tank.fluid)

        if (fuel != null) {
            fuelHeatingValue = !fuel.heatingValue
        }

        fuelConsumption = if (fuelHeatingValue > 0.0) {
            !fuelPower / fuelHeatingValue
        }
        else {
            0.0
        }

        if (fuel == null || fuelEnergy >= fuelReserve) {
            return
        }

        val amount = tank.drainFractional(
            (!fuelReserve - !fuelEnergy) / !fuel.heatingValue,
            IFluidHandler.FluidAction.EXECUTE
        ).amount

        fuelEnergy += Quantity(!fuel.heatingValue * amount, JOULE)
        setChanged()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(FUEL_ENERGY, !fuelEnergy)
        it.putDouble(FUEL_HEATING_VALUE, fuelHeatingValue)
    }

    override fun loadCellData(tag: CompoundTag) {
        fuelEnergy = Quantity(tag.getDouble(FUEL_ENERGY), JOULE)
        fuelHeatingValue = tag.getDouble(FUEL_HEATING_VALUE)
    }

    companion object {
        const val THROTTLE_EPSILON = 0.01

        private const val FUEL_ENERGY = "fuelEnergy"
        private const val FUEL_HEATING_VALUE = "fuelHeatingValue"
    }
}

/**
 * Sends the rotation of the shaft, and the state of the combustion if it has changed.
 * */
class FuelEngineReplicator<S>(
    cell: FuelEngineCell,
    blockEntity: FuelEngineBlockEntity<*, *>,
    private var tracked: S,
    private val evaluate: () -> S,
    private val isUnchanged: (S, S) -> Boolean,
    private val send: (S) -> Unit
) : ReplicatorBehavior {
    private val shaft = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(cell.kinetic.node),
        { blockEntity.sendRotation(it) },
        cell,
        cell.kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        shaft.subscribe(subscribers)
        subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        shaft.subscribeServerThread(subscribers)
    }

    private fun scan(dt: Double, phase: SimulationPhase) {
        val state = evaluate()

        if (!isUnchanged(state, tracked)) {
            tracked = state
            send(state)
        }
    }

    companion object {
        private const val INTERVAL = 10
    }
}

//#endregion

//#region Block

abstract class FuelEngineBlock<C : FuelEngineCell>(private val engineName: String) :
    UprightHorizontalDirectionCellBlock<C>()
{
    override val pipelikeMask get() = Base6Direction3dMask.BACK

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.$engineName.start").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.$engineName.throttle").withStyle(ChatFormatting.GRAY))
    }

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
            (blockEntity as? FuelEngineBlockEntity<*, *>)?.clientTick()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? FuelEngineBlockEntity<*, *>)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

abstract class FuelEngineBlockEntity<Self : FuelEngineBlockEntity<Self, C>, C : FuelEngineCell>(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    tankCapacity: Double,
    private val fuelPort: BlockPos,
    private val soundEvent: () -> SoundEvent,
    private val takesFuel: (FluidFuel) -> Boolean
) : CellBlockEntity<C>(pos, state, type),
    BigBlockRepresentativeBlockEntity<Self>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    val fuelPortPos: BlockPos
        get() = MultiblockTransformations.transformMultiblockWorld(representativeFacing, blockPos, fuelPort)

    val tank = SingleFractionalFluidTank(
        tankCapacity,
        { fluid -> FluidFuelManager.getFuel(fluid)?.let { takesFuel(it) } == true },
        ::setChanged
    )

    private val fluidLazy = LazyOptional.of { FillOnlyFluidHandler(tank) }

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<FuelEngineBlockEntity<Self, C>>? = null

    @ClientOnly
    protected abstract fun evaluateSound(): SoundInfo

    @ClientOnly
    protected abstract fun emitExhaust(level: Level)

    @ServerOnly
    protected abstract fun sendState()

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
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendState()
        }

        return super.getUpdateTag()
    }

    /**
     * Gets a position in the world from a [height] and the distances to the [right] and [forward] from the middle.
     * */
    @ClientOnly
    protected fun positionOf(right: Double, height: Double, forward: Double): Vec3 {
        val forwardNormal = representativeFacing.normal
        val rightNormal = representativeFacing.clockWise.normal

        return Vec3(
            blockPos.x + 0.5 + rightNormal.x * right + forwardNormal.x * forward,
            blockPos.y + height,
            blockPos.z + 0.5 + rightNormal.z * right + forwardNormal.z * forward
        )
    }

    @ClientOnly
    fun clientTick() {
        startSound()
        emitExhaust(level!!)
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, soundEvent()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = evaluateSound()
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.loadNbt(pTag.getCompound(TANK))
    }

    protected fun submitEngine(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.$MODID.engine_status").append(": ").append(
                Component.translatable("waila.$MODID.engine_status.${cell.status.translationKey}")
            )
        )

        builder.translateRow("engine_fuel_stored", tank.describeAmount())
        builder.translateRow("engine_fuel_consumption", "%.1f mB/h".format(cell.fuelConsumption * SECONDS_PER_HOUR))
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityOutput(Quantity<Torque>(abs(cell.engineTorque), NEWTON_METER))
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val TANK = "tank"
        private const val SECONDS_PER_HOUR = 3600.0
    }
}

//#endregion
