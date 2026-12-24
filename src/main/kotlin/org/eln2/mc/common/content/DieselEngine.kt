@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.templates.FluidTank
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.lerp
import org.ageseries.libage.mathematics.smoothstep
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Resistor
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticMono
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

//#region Options

data class DieselEngineOptions(
    val node: FrictionNodeDescription,
    val maxShaftTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val peakTorque: Quantity<Torque>,
    val peakTorqueAngularVelocity: Quantity<AngularVelocity>,
    val torqueFalloff: Double,
    val ignitionAngularVelocity: Quantity<AngularVelocity>,
    val ignitionQuality: Double,
    val idleAngularVelocity: Quantity<AngularVelocity>,
    val governedAngularVelocity: Quantity<AngularVelocity>,
    val cutoffAngularVelocity: Quantity<AngularVelocity>,
    val combustionEfficiency: Double,
    val coolantHeatFraction: Double,
    val regulatorOpenTemperature: Quantity<Temperature>,
    val regulatorClosedTemperature: Quantity<Temperature>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val tankCapacity: Int
) {
    val fuelReserve = Quantity(
        !peakTorque * !cutoffAngularVelocity / combustionEfficiency * FUEL_RESERVE_DURATION,
        JOULE
    )

    fun combustionQuality(speed: Double): Double {
        val progress = (speed - !ignitionAngularVelocity) / (!idleAngularVelocity - !ignitionAngularVelocity)

        return lerp(ignitionQuality, 1.0, smoothstep(progress.coerceIn(0.0, 1.0)))
    }

    fun fullTorque(speed: Double): Double {
        if (speed < !ignitionAngularVelocity) {
            return 0.0
        }

        val deviation = (speed - !peakTorqueAngularVelocity) / !governedAngularVelocity
        val shape = max(0.0, 1.0 - torqueFalloff * deviation * deviation)

        return !peakTorque * shape * combustionQuality(speed)
    }

    fun coolantPower(speed: Double): Quantity<Power> {
        val friction = !node.frictionDescription.coulombFriction + node.frictionDescription.damping * speed
        val combustionPower = fullTorque(speed) * speed / combustionEfficiency

        return Quantity(combustionPower * coolantHeatFraction + friction * speed, WATT)
    }

    fun governorOpening(speed: Double) = fallingRamp(speed, !governedAngularVelocity, !cutoffAngularVelocity)

    fun regulatorOpening(temperature: Double) =
        fallingRamp(temperature, !regulatorOpenTemperature, !regulatorClosedTemperature)

    private fun fallingRamp(value: Double, start: Double, end: Double) =
        1.0 - ((value - start) / (end - start)).coerceIn(0.0, 1.0)

    companion object {
        private const val FUEL_RESERVE_DURATION = 0.2
    }
}

//#endregion

//#region Cell

class DieselEngineKineticObject(cell: DieselEngineCell) : KineticObject<DieselEngineCell>(cell), PersistentObject {
    val node = KineticMono()

    init {
        cell.options.node.applyTo(node)
        node.setSafeTorque(cell.options.maxShaftTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension = node.extension

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

class DieselEngineThrottleObject(cell: DieselEngineCell) : ElectricalObject<DieselEngineCell>(cell) {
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

class DieselEngineCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    override val thermalMap: MonopoleMap,
    val throttleMap: MonopoleMap,
    val options: DieselEngineOptions
) : Cell(ci),
    SidedKineticMonoMapped<DieselEngineCell>,
    SidedThermalMonoMapped<DieselEngineCell>,
    SidedElectrical<DieselEngineCell>
{
    enum class Status(val translationKey: String) {
        Running("running"),
        TurningTooSlow("turning_too_slow"),
        NoFuel("no_fuel"),
        ThrottleClosed("throttle_closed"),
        Overheated("overheated");
    }

    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val kinetic = DieselEngineKineticObject(this)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @SimObject
    val electrical = DieselEngineThrottleObject(this)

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

    var status = Status.TurningTooSlow
        private set

    var fuelEnergy = Quantity<Energy>(0.0)
        private set

    var combustionTorque = 0.0
        private set

    var fuelPower = Quantity<Power>(0.0)
        private set

    var fuelConsumption = 0.0
        private set

    private val runningMilestone = SustainedMilestone(this, Milestone.DieselEngineRunning, RUNNING_MILESTONE_TIME)
    private val loadedMilestone = SustainedMilestone(this, Milestone.DieselEngineLoaded, LOADED_MILESTONE_TIME)
    private var fuelHeatingValue = 0.0
    private var speedBeforeStep = 0.0

    val combustionState: DieselCombustionState
        get() {
            val speed = abs(kinetic.node.angularVelocity)

            if (combustionTorque.approxEq(0.0)) {
                return DieselCombustionState.STOPPED
            }

            val load = (abs(combustionTorque) / !options.peakTorque).coerceIn(0.0, 1.0)
            val soot = load * (1.0 - options.combustionQuality(speed))

            return DieselCombustionState(load, soot)
        }

    @Replicator
    fun replicator(target: DieselEngineBlockEntity) = DieselEngineReplicator(this, target)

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

    private fun evaluateFuelRack(speed: Double): Double {
        val throttle = electrical.throttle
        val regulator = options.regulatorOpening(!thermal.thermalBody.temperature)

        status = when {
            fuelEnergy <= Quantity(0.0) -> Status.NoFuel
            throttle.approxEq(0.0, THROTTLE_EPSILON) -> Status.ThrottleClosed
            regulator.approxEq(0.0) -> Status.Overheated
            speed < !options.ignitionAngularVelocity -> Status.TurningTooSlow
            else -> Status.Running
        }

        return if (status == Status.Running) {
            throttle * regulator * options.governorOpening(speed)
        }
        else {
            0.0
        }
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        speedBeforeStep = kinetic.node.angularVelocity

        val speed = abs(speedBeforeStep)

        combustionTorque = evaluateFuelRack(speed) * options.fullTorque(speed) * sign(speedBeforeStep)
        kinetic.node.externalTorque += combustionTorque
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val angularVelocity = kinetic.node.angularVelocity
        val work = max(0.0, combustionTorque * 0.5 * (speedBeforeStep + angularVelocity) * dt)
        val heatReleased = min(work / options.combustionEfficiency, !fuelEnergy)

        fuelEnergy -= Quantity(heatReleased, JOULE)
        fuelPower = Quantity(heatReleased / dt, WATT)

        thermal.thermalBody.energy += Quantity(
            heatReleased * options.coolantHeatFraction + kinetic.node.deltaHeatFromFriction,
            JOULE
        )

        if (!angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        runningMilestone.update(dt, status == Status.Running)
        loadedMilestone.update(dt, !fuelPower * options.combustionEfficiency > LOADED_MILESTONE_POWER)

        val tank = (container as? DieselEngineBlockEntity)?.tank
            ?: return

        val fuel = FluidFuelManager.getFuel(tank.fluid.fluid)

        if (fuel != null) {
            fuelHeatingValue = !fuel.heatingValue
        }

        fuelConsumption = if (fuelHeatingValue > 0.0) {
            !fuelPower / fuelHeatingValue
        }
        else {
            0.0
        }

        if (fuel == null || fuelEnergy >= options.fuelReserve) {
            return
        }

        val amount = tank.drain(1, IFluidHandler.FluidAction.EXECUTE).amount

        fuelEnergy += fuel.heatingValue.let { Quantity<Energy>(!it * amount, JOULE) }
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

    class DieselEngineReplicator(
        private val cell: DieselEngineCell,
        private val blockEntity: DieselEngineBlockEntity
    ) : ReplicatorBehavior {
        private val shaft = InternalKineticReplicatorBehavior(
            RotatingKineticState.accessor(cell.kinetic.node),
            { blockEntity.sendRotation(it) },
            cell,
            cell.kinetic.node::simulation
        )

        private var tracked = DieselCombustionState.STOPPED

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            shaft.subscribe(subscribers)
            subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
        }

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            shaft.subscribeServerThread(subscribers)
        }

        private fun scan(dt: Double, phase: SimulationPhase) {
            val state = cell.combustionState

            if (!state.approxEq(tracked)) {
                tracked = state
                blockEntity.sendCombustion(state)
            }
        }

        companion object {
            private const val INTERVAL = 10
        }
    }

    companion object {
        private const val FUEL_ENERGY = "fuelEnergy"
        private const val FUEL_HEATING_VALUE = "fuelHeatingValue"
        private const val THROTTLE_EPSILON = 0.01
        private const val RUNNING_MILESTONE_TIME = 5.0
        private const val LOADED_MILESTONE_TIME = 30.0
        private const val LOADED_MILESTONE_POWER = 20000.0
    }
}

data class DieselCombustionState(val load: Double, val soot: Double) {
    val isFiring get() = load > 0.0

    fun approxEq(other: DieselCombustionState) = isFiring == other.isFiring &&
        load.approxEq(other.load, TOLERANCE) &&
        soot.approxEq(other.soot, TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.02

        val STOPPED = DieselCombustionState(0.0, 0.0)

        fun serialize(state: DieselCombustionState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.load.toFloat())
            buffer.writeFloat(state.soot.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = DieselCombustionState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble()
        )
    }
}

//#endregion

//#region Block

class FillOnlyFluidHandler(private val tank: IFluidHandler) : IFluidHandler by tank {
    override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

    override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY
}

class DieselEngineBlock : UprightHorizontalDirectionCellBlock<DieselEngineCell>() {
    override fun getCellProvider() = Eln2Petroleum.DIESEL_ENGINE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = DieselEngineBlockEntity(pPos, pState)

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
            (blockEntity as? DieselEngineBlockEntity)?.clientTick()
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
            (pLevel.getBlockEntity(pPos) as? DieselEngineBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class DieselEngineBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<DieselEngineCell>(pos, state, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<DieselEngineBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Petroleum.DIESEL_ENGINE_DELEGATE_MAP.value

    val fuelPortPos: BlockPos
        get() = MultiblockTransformations.transformMultiblockWorld(representativeFacing, blockPos, FUEL_PORT)

    val tank = object : FluidTank(
        Eln2Petroleum.DIESEL_ENGINE_OPTIONS.tankCapacity,
        { FluidFuelManager.getFuel(it.fluid)?.isCompressionIgnited == true }
    ) {
        override fun onContentsChanged() {
            setChanged()
        }
    }

    private val fluidLazy = LazyOptional.of { FillOnlyFluidHandler(tank) }

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var combustion = DieselCombustionState.STOPPED
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<DieselEngineBlockEntity>? = null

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

        handler.withHandler<DieselCombustionState>(DieselCombustionState::deserialize) {
            combustion = it
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    fun sendCombustion(state: DieselCombustionState) {
        sendBulkPacket(DieselCombustionState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendCombustion(cell.combustionState)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    private val exhaustPosition: Vec3
        get() {
            val forward = representativeFacing.normal
            val right = representativeFacing.clockWise.normal

            return Vec3(
                blockPos.x + 0.5 + right.x * EXHAUST_RIGHT + forward.x * EXHAUST_FORWARD,
                blockPos.y + EXHAUST_HEIGHT,
                blockPos.z + 0.5 + right.z * EXHAUST_RIGHT + forward.z * EXHAUST_FORWARD
            )
        }

    @ClientOnly
    fun clientTick() {
        startSound()

        if (combustion.isFiring) {
            emitSmoke()
        }
    }

    @ClientOnly
    private fun emitSmoke() {
        val level = this.level!!
        val random = level.random
        val position = exhaustPosition

        if (random.nextDouble() < 0.15 + 0.5 * combustion.load) {
            level.addParticle(ParticleTypes.SMOKE, position.x, position.y, position.z, 0.0, 0.06, 0.0)
        }

        if (random.nextDouble() < SOOT_PARTICLE_RATE * combustion.soot) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, position.x, position.y, position.z, 0.0, 0.08, 0.0)
        }
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Petroleum.DIESEL_ENGINE_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (combustion.isFiring) {
                    SoundInfo(
                        pitch = (abs(rotation.angularVelocity) / SOUND_ANGULAR_VELOCITY).coerceIn(0.5, 1.5),
                        volume = 0.6 + 0.6 * combustion.load
                    )
                }
                else {
                    SoundInfo.QUIET
                }
            }

            sound.registerOnAudioManager()
        }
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
            Component.translatable("waila.$MODID.diesel_engine_status").append(": ").append(
                Component.translatable("waila.$MODID.diesel_engine_status.${cell.status.translationKey}")
            )
        )

        builder.translateRow("diesel_stored", "${tank.fluidAmount} / ${tank.capacity} mB")
        builder.translateRow("diesel_consumption", "%.1f mB/h".format(cell.fuelConsumption * SECONDS_PER_HOUR))
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityOutput(Quantity<Torque>(abs(cell.combustionTorque), NEWTON_METER))
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        val FUEL_PORT = BlockPos(0, 0, -2)

        private const val TANK = "tank"
        private const val SECONDS_PER_HOUR = 3600.0
        private const val EXHAUST_RIGHT = -0.306
        private const val EXHAUST_FORWARD = 1.719
        private const val EXHAUST_HEIGHT = 1.95
        private const val SOOT_PARTICLE_RATE = 3.0
        private const val SOUND_ANGULAR_VELOCITY = 104.72
    }
}

//#endregion

//#region Visual

class DieselEngineBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: DieselEngineBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<DieselEngineBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)

    private val frame = createInstance(FlwModels.DIESEL_ENGINE_FRAME)
    private val engine = createInstance(FlwModels.DIESEL_ENGINE_ENGINE)
    private val flywheel = createInstance(FlwModels.DIESEL_ENGINE_FLYWHEEL)
    private val flap = createInstance(FlwModels.DIESEL_ENGINE_FLAP)

    init {
        frame.toMachineFrame().toModelFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toModelFrame() = this.translate(0.0, 0.0, MODEL_OFFSET)

    override fun pose() {
        val angle = rotation.update()
        val combustion = blockEntity.combustion

        val shake = if (combustion.isFiring) {
            SHAKE_AMPLITUDE * (0.4 + 0.6 * combustion.load)
        }
        else {
            0.0
        }

        engine.toMachineFrame()
            .translate(shake * sin(angle * 1.5), 0.5 * shake * sin(angle * 3.0), 0.0)
            .toModelFrame()
            .setChanged()

        flywheel.toMachineFrame()
            .translate(0.5, 0.5, 0.0)
            .rotateZ(-angle.toFloat())
            .translate(-0.5, -0.5, 0.0)
            .toModelFrame()
            .setChanged()

        val flapAngle = if (combustion.isFiring) {
            FLAP_OPEN_ANGLE * (0.35 + 0.55 * combustion.load + 0.1 * sin(angle * 1.5))
        }
        else {
            0.0
        }

        flap.toMachineFrame()
            .translate(0.0, FLAP_HINGE_Y, FLAP_HINGE_Z)
            .rotateX(flapAngle.toFloat())
            .translate(0.0, -FLAP_HINGE_Y, -FLAP_HINGE_Z)
            .toModelFrame()
            .setChanged()
    }

    companion object {
        private const val MODEL_OFFSET = -1.0
        private const val SHAKE_AMPLITUDE = 0.006
        private const val FLAP_OPEN_ANGLE = 0.4 * PI
        private const val FLAP_HINGE_Y = 30.1 / 16.0
        private const val FLAP_HINGE_Z = (-3.5 + 1.5) / 16.0 - 1.0
    }
}

//#endregion
