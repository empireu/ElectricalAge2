@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.api.visual.ShaderLightVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Resistor
import org.ageseries.libage.sim.kinetic.ClutchPrototype
import org.ageseries.libage.sim.kinetic.KineticConstraintMap
import org.ageseries.libage.sim.kinetic.KineticDouble
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticMono
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.common.sounds.foundation.SimpleLoopingPartSoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min

//#region Shared

@ClientOnly
class ShaftSound<P : Part>(
    private val part: P,
    private val nominalAngularVelocity: Quantity<AngularVelocity>,
    private val event: RegistryObject<SoundEvent> = Eln2Kinetic.JOINT_SOUND,
    private val angularVelocity: () -> Double
) {
    private val smoother = FramerateIndependentSmoother1d(0.2)
    private var instance: SimpleLoopingPartSoundInstance<P>? = null

    fun tick() {
        if (instance != null) {
            return
        }

        instance = SimpleLoopingPartSoundInstance(part, event.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                smoother.update(abs(angularVelocity()))
                sound.soundInfo = SoundInfo.standardWithKineticScraping(smoother.value, !nominalAngularVelocity)
            }

            sound.registerOnAudioManager()
        }
    }

    companion object {
        val NOMINAL_ANGULAR_VELOCITY = Quantity(25.0, REVOLUTION_PER_SECOND)
    }
}

class ShaftEndObject<C : Cell>(
    cell: C,
    description: FrictionNodeDescription,
    maxTorque: Quantity<Torque>? = null
) : KineticObject<C>(cell), PersistentObject {
    val node = KineticMono()

    init {
        description.applyTo(node)

        if (maxTorque != null) {
            node.setSafeTorque(maxTorque)
        }
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension = node.extension

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

/**
 * A shaft that passes through the machine and connects on both ends of the [map].
 * */
class ThroughShaftObject<C : Cell>(
    cell: C,
    private val map: PoleMap,
    description: FrictionNodeDescription,
    maxTorque: Quantity<Torque>
) : KineticObject<C>(cell), PersistentObject {
    val node = KineticDouble(false)

    init {
        description.applyTo(node)
        node.setSafeTorque(maxTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? = node.chooseExtension(map, remote)

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

data class IndexedRotation(val index: Int, val state: RotatingKineticState) {
    companion object {
        fun serialize(rotation: IndexedRotation, buffer: FriendlyByteBuf) {
            buffer.writeByte(rotation.index)
            RotatingKineticState.serialize(rotation.state, buffer)
        }

        fun deserialize(buffer: FriendlyByteBuf) = IndexedRotation(
            buffer.readByte().toInt(),
            RotatingKineticState.deserialize(buffer)
        )
    }
}

/**
 * Replicates several rotations of one machine.
 * */
class MultiRotationReplicator(private val behaviors: List<InternalKineticReplicatorBehavior>) : ReplicatorBehavior {
    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        behaviors.forEach { it.subscribe(subscribers) }
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        behaviors.forEach { it.subscribeServerThread(subscribers) }
    }
}

class RotorInstance(
    private val visualizationContext: MultipartVisualizationContext,
    private val part: Part,
    model: PartialModel
) {
    private val instance: TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.SMOOTH_LIT))
        .createInstance()

    private val interpolator = KineticInterpolatorClient()
    private var version = 0

    fun update(state: BasicKineticPart.RenderState, axialDisplacement: Double = 0.0) {
        if (version != state.version) {
            version = state.version
            interpolator.applyServerState(state.angle, state.angularVelocity, state.timeStamp)
        }

        interpolator.update()

        instance.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(0.5, 0.5, axialDisplacement)
            .rotateZ(interpolator.clientRotation.ln().toFloat())
            .translate(-0.5, -0.5, 0.0)
            .setChanged()
    }

    fun delete() {
        instance.delete()
    }
}

class RotorPartVisual<P>(
    visualizationContext: MultipartVisualizationContext,
    part: P,
    bodyModel: PartialModel,
    rotorModel: PartialModel
) : AbstractPartVisual<P>(visualizationContext, part), SimpleDynamicVisual, ShaderLightVisual where P : Part, P : BasicKineticPart {
    private val body = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(bodyModel, FlwMaterials.SMOOTH_LIT))
        .createInstance()
        .also { it.partTransformation(visualizationContext.parent, part) }

    private val rotor = RotorInstance(visualizationContext, part, rotorModel).also {
        it.update(part.renderState!!)
    }

    override fun beginFrame(context: DynamicVisual.Context?) {
        rotor.update(part.renderState!!)
    }

    override fun updateLight(partialTick: Float) { }

    override fun _delete() {
        body.delete()
        rotor.delete()
    }
}

abstract class RotorPart<C : Cell>(
    ci: PartCreateInfo,
    provider: CellProvider<C>,
    pipelikeMask: Base6Direction3dMask
) : CellPart<C>(ci, provider, pipelikeMask),
    TickablePart,
    ComponentDisplay,
    BasicKineticPart,
    InternalKineticStateConsumer,
    WrenchRotatable
{
    private val renderStateImplementation = BasicKineticPart.RenderStateImpl.createFor(this)

    override val renderState: BasicKineticPart.RenderState?
        get() = renderStateImplementation

    @ClientOnly
    private val sound by lazy { createShaftSound { renderStateImplementation!!.angularVelocity } }

    abstract val rotorState: RotatingKineticState

    @ClientOnly
    protected open fun createShaftSound(angularVelocity: () -> Double) =
        ShaftSound(this, ShaftSound.NOMINAL_ANGULAR_VELOCITY, angularVelocity = angularVelocity)

    override fun onAdded() {
        if (placement.level.isClientSide) {
            placement.multipart.addTicker(this)
        }
    }

    @ClientOnly
    override fun clientTick() {
        sound.tick()
    }

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        builder.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            renderStateImplementation!!.load(it)
        }
    }

    @ServerOnly
    override fun onKineticStateChanged(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun onSyncSuggested() {
        if (hasCell) {
            onKineticStateChanged(rotorState)
        }
    }
}

//#endregion

//#region Flywheel

data class FlywheelOptions(
    val mass: Quantity<Mass>,
    val radius: Quantity<Distance>,
    val friction: NodeFrictionDescription,
    val maxTorque: Quantity<Torque>,
    val burstAngularVelocity: Quantity<AngularVelocity>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
) {
    val inertia = Quantity(0.5 * !mass * !radius * !radius, KILOGRAM_METER2)

    fun explosionRadius(energy: Quantity<Energy>): Float {
        val radius = EXPLOSION_REFERENCE_RADIUS * cbrt(!energy / EXPLOSION_REFERENCE_ENERGY)

        return min(radius, EXPLOSION_MAX_RADIUS).toFloat()
    }

    companion object {
        private const val EXPLOSION_REFERENCE_ENERGY = 4.2e6
        private const val EXPLOSION_REFERENCE_RADIUS = 4.0
        private const val EXPLOSION_MAX_RADIUS = 6.0
    }
}

class FlywheelObject(cell: FlywheelCell) : KineticObject<FlywheelCell>(cell), PersistentObject {
    val node = KineticDouble(false)

    init {
        FrictionNodeDescription(cell.options.inertia, cell.options.friction).applyTo(node)
        node.setSafeTorque(cell.options.maxTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? = node.chooseExtension(cell.kineticMap, remote)

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

class FlywheelCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val options: FlywheelOptions
) : Cell(ci), SidedKineticMapped<FlywheelCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    override val isExclusivelyKineticConnected: Boolean
        get() = true

    @SimObject
    val kinetic = FlywheelObject(this)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Behavior
    val burst = KineticBreakdownBehavior.create(
        options.burstAngularVelocity,
        ExplosionConsumer { explode() },
        kinetic.node::angularVelocity
    )

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this, kinetic.node)

    val rimStress: Double
        get() {
            val relativeSpeed = kinetic.node.angularVelocity / !options.burstAngularVelocity

            return relativeSpeed * relativeSpeed
        }

    @Replicator
    fun kineticReplicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::tickPost)
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        thermal.thermalBody.energy += Quantity(kinetic.node.deltaHeatFromFriction, JOULE)

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun explode(): Boolean {
        val blockEntity = container as? BlockEntity
            ?: return false

        val level = blockEntity.level as? ServerLevel
            ?: return false

        val center = blockEntity.blockPos.center
        val radius = options.explosionRadius(kinetic.node.kineticEnergyQuantity)

        if (!defaultNotifier(this)) {
            return false
        }

        Milestone.FlywheelBurst.reachNear(level, center)
        level.explode(null, center.x, center.y, center.z, radius, Level.ExplosionInteraction.BLOCK)

        return true
    }
}

class FlywheelPart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<FlywheelCell>>,
    pipelikeMask: Base6Direction3dMask,
    private val rotorModel: PartialModel
) : RotorPart<FlywheelCell>(ci, provider.get(), pipelikeMask) {
    override val rotorState: RotatingKineticState
        get() = RotatingKineticState(cell.kinetic.node.angle, cell.kinetic.node.angularVelocity)

    override fun createVisual(ctx: MultipartVisualizationContext) =
        RotorPartVisual(ctx, this, FlwModels.IRON_FLYWHEEL_BODY, rotorModel)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.kinetic.node.kineticEnergyQuantity)
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.translatePercent("rim_stress", cell.rimStress)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }
}

//#endregion

//#region Hand Crank

data class HandCrankOptions(
    val node: FrictionNodeDescription,
    val stallTorque: Quantity<Torque>,
    val freeAngularVelocity: Quantity<AngularVelocity>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val pushDuration: Quantity<Time>,
    val exhaustionPerPush: Float
)

class HandCrankCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    val options: HandCrankOptions
) : Cell(ci), SidedKineticMonoMapped<HandCrankCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ShaftEndObject(this, options.node)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @CrossThreadAccess @Volatile
    private var requestedDirection = 0.0

    private var direction = 0.0
    private var remainingTime = 0.0

    var appliedTorque = 0.0
        private set

    @Replicator
    fun kineticReplicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    @OnServerThread
    fun push(reversed: Boolean) {
        requestedDirection = if (reversed) {
            -1.0
        }
        else {
            1.0
        }
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tickPre)
    }

    private fun tickPre(dt: Double, phase: SimulationPhase) {
        val request = requestedDirection

        if (request != 0.0) {
            requestedDirection = 0.0
            direction = request
            remainingTime = !options.pushDuration
        }

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }

        if (remainingTime <= 0.0) {
            appliedTorque = 0.0
            return
        }

        remainingTime -= dt

        val relativeSpeed = kinetic.node.angularVelocity * direction / !options.freeAngularVelocity
        val effort = (1.0 - relativeSpeed).coerceIn(0.0, 1.0)

        appliedTorque = direction * effort * !options.stallTorque
        kinetic.node.externalTorque += appliedTorque
    }
}

class HandCrankPart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<HandCrankCell>>,
    pipelikeMask: Base6Direction3dMask
) : RotorPart<HandCrankCell>(ci, provider.get(), pipelikeMask) {
    override val rotorState: RotatingKineticState
        get() = RotatingKineticState(cell.kinetic.node.angle, cell.kinetic.node.angularVelocity)

    override fun createVisual(ctx: MultipartVisualizationContext) =
        RotorPartVisual(ctx, this, FlwModels.HAND_CRANK_BODY, FlwModels.HAND_CRANK_CRANK)

    override fun onUsedBy(context: PartUseInfo): InteractionResult {
        if (placement.level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        if (!context.player.abilities.instabuild) {
            if (context.player.foodData.foodLevel <= 0) {
                return InteractionResult.FAIL
            }

            context.player.causeFoodExhaustion(cell.options.exhaustionPerPush)
        }

        cell.push(context.player.isShiftKeyDown)

        (context.player as? ServerPlayer)?.also {
            Milestone.HandCrankTurned.reach(it)
        }

        return InteractionResult.SUCCESS
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityOutput(Quantity<Torque>(cell.appliedTorque, NEWTON_METER))
        builder.quantityOutput(Quantity<Power>(cell.appliedTorque * cell.kinetic.node.angularVelocity, WATT))
    }
}

//#endregion

//#region Clutch

data class ClutchOptions(
    val halfNode: FrictionNodeDescription,
    val holdingTorque: Quantity<Torque>,
    val kineticTorque: Quantity<Torque>,
    val maxSlipCoefficient: Double,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
)

class ClutchKineticObject(cell: ClutchCell) : KineticObject<ClutchCell>(cell), PersistentObject {
    val front = KineticDouble(false)
    val back = KineticDouble(false)

    val prototype = ClutchPrototype(front, back).also {
        it.slipTorqueLimit = !cell.options.holdingTorque
        it.viscousFrictionCoefficient = cell.options.maxSlipCoefficient
        it.pressure = 0.0
    }

    init {
        cell.options.halfNode.applyTo(front)
        cell.options.halfNode.applyTo(back)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(front)
        builder.add(back)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? =
        when (cell.kineticMap.evaluateOrNull(cell, remote.cell)) {
            Pole.Negative -> front.minus()
            Pole.Positive -> back.plus()
            null -> null
        }

    override fun build(map: KineticConstraintMap) {
        super.build(map)
        map.createClutch(prototype)
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.put(FRONT, front.saveNbt())
        it.put(BACK, back.saveNbt())
        it.putBoolean(LOCKED, prototype.locked)
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        front.loadNbt(tag.getCompound(FRONT))
        back.loadNbt(tag.getCompound(BACK))
        prototype.locked = tag.getBoolean(LOCKED)
    }

    companion object {
        private const val FRONT = "front"
        private const val BACK = "back"
        private const val LOCKED = "locked"
    }
}

class ClutchElectricalObject(cell: ClutchCell) : ElectricalObject<ClutchCell>(cell) {
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    override fun offerPolar(remote: ElectricalObject<*>) = if (cell.signalMap.evaluates(cell, remote.cell)) {
        signalResistor.positive
    }
    else {
        null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) = signalResistor.positive

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(signalResistor.negative)
    }
}

class ClutchCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val signalMap: MonopoleMap,
    val options: ClutchOptions
) : Cell(ci), SidedKineticMapped<ClutchCell>, SidedElectrical<ClutchCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ClutchKineticObject(this)

    @SimObject
    val electrical = ClutchElectricalObject(this)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Node
    val grid = GridNode(this)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        thermal.thermalBody.temperature
    }

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        maxOf(abs(kinetic.front.angularVelocity), abs(kinetic.back.angularVelocity))
    }

    @CrossThreadAccess
    var normallyEngaged = false
        set(value) {
            field = value
            setChanged()
        }

    var slipPower = 0.0
        private set

    @Replicator
    fun replicator(target: ClutchPart) = ClutchReplicator(this, target)

    override fun thermalObjectPredicate(remote: ThermalObject<*>) = false

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tickPre)
        subscribers.addPost(this::tickPost)
    }

    private fun tickPre(dt: Double, phase: SimulationPhase) {
        val command = (electrical.signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)

        kinetic.prototype.pressure = if (normallyEngaged) {
            1.0 - command
        }
        else {
            command
        }

        val slipVelocity = abs(kinetic.front.angularVelocity - kinetic.back.angularVelocity)

        kinetic.prototype.viscousFrictionCoefficient = min(
            options.maxSlipCoefficient,
            !options.kineticTorque / max(slipVelocity, SLIP_VELOCITY_EPSILON)
        )
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        val slipHeat = kinetic.prototype.deltaHeat
        val frictionHeat = kinetic.front.deltaHeatFromFriction + kinetic.back.deltaHeatFromFriction

        slipPower = slipHeat / dt
        thermal.thermalBody.energy += Quantity(slipHeat + frictionHeat, JOULE)

        if (!kinetic.front.angularVelocity.approxEq(0.0) || !kinetic.back.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putBoolean(NORMALLY_ENGAGED, normallyEngaged)
    }

    override fun loadCellData(tag: CompoundTag) {
        normallyEngaged = tag.getBoolean(NORMALLY_ENGAGED)
    }

    class ClutchReplicator(val cell: ClutchCell, val part: ClutchPart) : ReplicatorBehavior {
        private val front = createShaftReplicator(cell.kinetic.front, ClutchPart.FRONT_SHAFT)
        private val back = createShaftReplicator(cell.kinetic.back, ClutchPart.BACK_SHAFT)
        private var trackedPressure = 0.0

        private fun createShaftReplicator(node: KineticDouble, shaft: Int) = InternalKineticReplicatorBehavior(
            RotatingKineticState.accessor(node),
            { part.sendShaftState(shaft, it) },
            cell,
            node::simulation
        )

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            front.subscribe(subscribers)
            back.subscribe(subscribers)
            subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
        }

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            front.subscribeServerThread(subscribers)
            back.subscribeServerThread(subscribers)
        }

        private fun scan(dt: Double, phase: SimulationPhase) {
            val pressure = cell.kinetic.prototype.pressure

            if (!pressure.approxEq(trackedPressure, TOLERANCE)) {
                trackedPressure = pressure
                part.sendPressure(pressure)
            }
        }

        companion object {
            private const val INTERVAL = 5
            private const val TOLERANCE = 0.02
        }
    }

    companion object {
        private const val NORMALLY_ENGAGED = "normallyEngaged"
        private const val SLIP_VELOCITY_EPSILON = 1e-3
    }
}

class ClutchPart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<ClutchCell>>,
    pipelikeMask: Base6Direction3dMask
) : GridCellPart<ClutchCell>(ci, provider.get(), pipelikeMask),
    TickablePart,
    ComponentDisplay,
    ConnectedPart,
    WrenchRotatable
{
    val signalTerminal = defineCellBoxTerminalBB(
        13.0, 2.5, 10.5,
        0.75, 1.0, 1.0,
        highlightColor = MyColor.BLUE,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    @ClientOnly
    private val connectedRenderStateImplementation = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState
        get() = connectedRenderStateImplementation!!

    @ClientOnly
    private val shaftRenderStates = Array(SHAFT_COUNT) { BasicKineticPart.RenderStateImpl.createFor(this) }

    @ClientOnly
    var renderPressure = 0.0
        private set

    private val sound = if (placement.level.isClientSide) {
        ShaftSound(this, ShaftSound.NOMINAL_ANGULAR_VELOCITY) {
            shaftRenderStates.maxOf { abs(it!!.angularVelocity) }
        }
    }
    else {
        null
    }

    @ClientOnly
    fun getShaftRenderState(shaft: Int): BasicKineticPart.RenderState = shaftRenderStates[shaft]!!

    override fun onAdded() {
        if (placement.level.isClientSide) {
            placement.multipart.addTicker(this)
        }
    }

    @ClientOnly
    override fun clientTick() {
        sound!!.tick()
    }

    override fun getSyncTag() = ConnectedPart.pack(this)

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        connectedRenderStateImplementation!!.set(getConnectedPartsFromTag(tag))
    }

    override fun onConnectivityChanged() = this.setSyncDirty()

    override fun createVisual(ctx: MultipartVisualizationContext) = ClutchPartVisual(ctx, this)

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        builder.withHandler<ShaftPacket>(ShaftPacket::deserialize) {
            shaftRenderStates[it.shaft]!!.load(it.state)
        }

        builder.withHandler<PressurePacket>(PressurePacket::deserialize) {
            renderPressure = it.pressure
        }
    }

    @ServerOnly
    fun sendShaftState(shaft: Int, state: RotatingKineticState) {
        sendBulkPacket(ShaftPacket::serialize, ShaftPacket(shaft, state))
    }

    @ServerOnly
    fun sendPressure(pressure: Double) {
        sendBulkPacket(PressurePacket::serialize, PressurePacket(pressure))
    }

    @ServerOnly
    override fun onSyncSuggested() {
        super.onSyncSuggested()

        if (hasCell) {
            sendShaftState(FRONT_SHAFT, RotatingKineticState.accessor(cell.kinetic.front).get())
            sendShaftState(BACK_SHAFT, RotatingKineticState.accessor(cell.kinetic.back).get())
            sendPressure(cell.kinetic.prototype.pressure)
        }
    }

    override fun onUsedBy(context: PartUseInfo): InteractionResult {
        if (placement.level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        cell.normallyEngaged = !cell.normallyEngaged

        return InteractionResult.SUCCESS
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.signalInput(cell.electrical.signalResistor.potential)
        builder.translateBoolean("clutch_normally_engaged", cell.normallyEngaged)
        builder.translatePercent("clutch_pressure", cell.kinetic.prototype.pressure)
        builder.translateBoolean("clutch_locked", cell.kinetic.prototype.locked)
        builder.translateQuantityRow("clutch_front_speed", cell.kinetic.front.angularVelocityQuantity)
        builder.translateQuantityRow("clutch_back_speed", cell.kinetic.back.angularVelocityQuantity)
        builder.quantity(Quantity<Power>(cell.slipPower, WATT), ComponentDisplayList.Domain.Thermal)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    private data class ShaftPacket(val shaft: Int, val state: RotatingKineticState) {
        companion object {
            fun serialize(packet: ShaftPacket, buffer: FriendlyByteBuf) {
                buffer.writeByte(packet.shaft)
                RotatingKineticState.serialize(packet.state, buffer)
            }

            fun deserialize(buffer: FriendlyByteBuf) = ShaftPacket(
                buffer.readByte().toInt(),
                RotatingKineticState.deserialize(buffer)
            )
        }
    }

    private data class PressurePacket(val pressure: Double) {
        companion object {
            fun serialize(packet: PressurePacket, buffer: FriendlyByteBuf) {
                buffer.writeDouble(packet.pressure)
            }

            fun deserialize(buffer: FriendlyByteBuf) = PressurePacket(buffer.readDouble())
        }
    }

    companion object {
        const val FRONT_SHAFT = 0
        const val BACK_SHAFT = 1
        const val SHAFT_COUNT = 2
    }
}

class ClutchPartVisual(ctx: MultipartVisualizationContext, part: ClutchPart) :
    ConnectedPartVisual<ClutchPart>(ctx, part, FlwModels.FRICTION_CLUTCH_BODY, Eln2Kinetic.FRICTION_CLUTCH_CONNECTION_MODELS),
    ShaderLightVisual
{
    private val frontShaft = RotorInstance(ctx, part, FlwModels.FRICTION_CLUTCH_FRONT_SHAFT)
    private val backShaft = RotorInstance(ctx, part, FlwModels.FRICTION_CLUTCH_BACK_SHAFT)
    private val pressurePlate = RotorInstance(ctx, part, FlwModels.FRICTION_CLUTCH_PRESSURE_PLATE)
    private val pressureSmoother = FramerateIndependentSmoother1d(0.1)

    init {
        updateShafts()
    }

    private fun updateShafts() {
        pressureSmoother.update(part.renderPressure)

        frontShaft.update(part.getShaftRenderState(ClutchPart.FRONT_SHAFT))
        backShaft.update(part.getShaftRenderState(ClutchPart.BACK_SHAFT))
        pressurePlate.update(
            part.getShaftRenderState(ClutchPart.BACK_SHAFT),
            -PLATE_TRAVEL * pressureSmoother.value.coerceIn(0.0, 1.0)
        )
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        updateShafts()
    }

    override fun _delete() {
        super._delete()
        frontShaft.delete()
        backShaft.delete()
        pressurePlate.delete()
    }

    companion object {
        private const val PLATE_TRAVEL = 0.74 / 16.0
    }
}

//#endregion
