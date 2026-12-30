package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.api.visual.ShaderLightVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.Models
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.context.UseOnContext
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.kinetic.ClutchPrototype
import org.ageseries.libage.sim.kinetic.KineticConstraintMap
import org.ageseries.libage.sim.kinetic.KineticDouble
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticMono
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.extensions.formattedPercentNormalized
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class ShaftBrakeOptions(
    val shaft: FrictionNodeDescription,
    val holdingTorque: Quantity<Torque>,
    val slidingTorque: Quantity<Torque>,
    val maxSlipCoefficient: Double,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
)

class ShaftBrakeKineticObject(cell: ShaftBrakeCell) : KineticObject<ShaftBrakeCell>(cell), PersistentObject {
    val shaft = KineticDouble(false)
    private val caliper = KineticMono()

    val prototype = ClutchPrototype(shaft, caliper).also {
        it.slipTorqueLimit = !cell.options.holdingTorque
        it.viscousFrictionCoefficient = cell.options.maxSlipCoefficient
        it.pressure = 0.0
    }

    init {
        cell.options.shaft.applyTo(shaft)
        caliper.inertia = CALIPER_INERTIA
    }

    fun holdCaliper() {
        caliper.angularVelocity = 0.0
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(shaft)
        builder.add(caliper)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? =
        shaft.chooseExtension(cell.kineticMap, remote)

    override fun build(map: KineticConstraintMap) {
        super.build(map)
        map.createClutch(prototype)
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.put(SHAFT, shaft.saveNbt())
        it.putBoolean(LOCKED, prototype.locked)
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        shaft.loadNbt(tag.getCompound(SHAFT))
        prototype.locked = tag.getBoolean(LOCKED)
    }

    companion object {
        private const val CALIPER_INERTIA = 1e9
        private const val SHAFT = "shaft"
        private const val LOCKED = "locked"
    }
}

class ShaftBrakeCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    override val thermalMap: MonopoleMap,
    val signalMap: MonopoleMap,
    val options: ShaftBrakeOptions
) : Cell(ci),
    SidedKineticMapped<ShaftBrakeCell>,
    SidedThermalMonoMapped<ShaftBrakeCell>,
    SidedElectrical<ShaftBrakeCell>
{
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    override val thermalSize: ThermalSize
        get() = ThermalSize.Standard

    @SimObject
    val kinetic = ShaftBrakeKineticObject(this)

    @SimObject
    val electrical = MappedSignalInputObject(this, signalMap)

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
        abs(kinetic.shaft.angularVelocity)
    }

    @CrossThreadAccess
    var isApplied = false
        set(value) {
            field = value
            setChanged()
        }

    @CrossThreadAccess
    var force = 1.0
        private set

    var brakingPower = 0.0
        private set

    @Replicator
    fun replicator(target: ShaftBrakePart) = ShaftBrakeReplicator(this, target)

    fun changeForce(value: Double) {
        force = value.coerceIn(MIN_FORCE, 1.0)
        setChanged()
    }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator) =
        if (signalMap.evaluates(locator, neighbor)) {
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

        val share = if (isApplied) {
            1.0 - command
        }
        else {
            command
        }

        kinetic.holdCaliper()
        kinetic.prototype.pressure = share * force

        kinetic.prototype.viscousFrictionCoefficient = min(
            options.maxSlipCoefficient,
            !options.slidingTorque / max(abs(kinetic.shaft.angularVelocity), VELOCITY_EPSILON)
        )
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        val brakingHeat = kinetic.prototype.deltaHeat

        brakingPower = brakingHeat / dt
        thermal.thermalBody.energy += Quantity(brakingHeat + kinetic.shaft.deltaHeatFromFriction, JOULE)

        if (!kinetic.shaft.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putBoolean(IS_APPLIED, isApplied)
        it.putDouble(FORCE, force)
    }

    override fun loadCellData(tag: CompoundTag) {
        isApplied = tag.getBoolean(IS_APPLIED)
        force = tag.getDouble(FORCE).coerceIn(MIN_FORCE, 1.0)
    }

    class ShaftBrakeReplicator(
        private val cell: ShaftBrakeCell,
        private val part: ShaftBrakePart
    ) : ReplicatorBehavior {
        private val shaft = InternalKineticReplicatorBehavior(
            RotatingKineticState.accessor(cell.kinetic.shaft),
            part::sendShaftState,
            cell,
            cell.kinetic.shaft::simulation
        )

        private var trackedPressure = 0.0

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            shaft.subscribe(subscribers)
            subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
        }

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            shaft.subscribeServerThread(subscribers)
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
        private const val IS_APPLIED = "isApplied"
        private const val FORCE = "force"
        private const val MIN_FORCE = 0.05
        private const val VELOCITY_EPSILON = 1e-3
    }
}

class ShaftBrakePart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<ShaftBrakeCell>>,
    pipelikeMask: Base6Direction3dMask
) : GridCellPart<ShaftBrakeCell>(ci, provider.get(), pipelikeMask),
    TickablePart,
    ComponentDisplay,
    ConnectedPart,
    WrenchRotatable,
    ScrewdriverScrollable,
    ScrewdriverInteractable
{
    val signalTerminal = defineCellBoxTerminalBB(
        11.4, 3.6, 11.9,
        1.0, 0.6, 1.0,
        highlightColor = MyColor.BLUE,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    @ClientOnly
    private val connectedRenderStateImplementation = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState
        get() = connectedRenderStateImplementation!!

    @ClientOnly
    private val shaftRenderStateImplementation = BasicKineticPart.RenderStateImpl.createFor(this)

    @ClientOnly
    val shaftRenderState: BasicKineticPart.RenderState
        get() = shaftRenderStateImplementation!!

    @ClientOnly
    var renderPressure = 0.0
        private set

    private val sound = if (placement.level.isClientSide) {
        ShaftSound(this, ShaftSound.NOMINAL_ANGULAR_VELOCITY) {
            abs(shaftRenderStateImplementation!!.angularVelocity)
        }
    }
    else {
        null
    }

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

    override fun createVisual(ctx: MultipartVisualizationContext) = ShaftBrakePartVisual(ctx, this)

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        builder.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            shaftRenderStateImplementation!!.load(it)
        }

        builder.withHandler<PressurePacket>(PressurePacket::deserialize) {
            renderPressure = it.pressure
        }
    }

    @ServerOnly
    fun sendShaftState(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    fun sendPressure(pressure: Double) {
        sendBulkPacket(PressurePacket::serialize, PressurePacket(pressure))
    }

    @ServerOnly
    override fun onSyncSuggested() {
        super.onSyncSuggested()

        if (hasCell) {
            sendShaftState(RotatingKineticState.accessor(cell.kinetic.shaft).get())
            sendPressure(cell.kinetic.prototype.pressure)
        }
    }

    override fun onUsedBy(context: PartUseInfo): InteractionResult {
        if (context.hand != InteractionHand.MAIN_HAND || !context.player.mainHandItem.isEmpty) {
            return InteractionResult.PASS
        }

        if (placement.level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        cell.isApplied = !cell.isApplied

        return InteractionResult.SUCCESS
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.force

        cell.changeForce((round(previous / FORCE_STEP) + delta) * FORCE_STEP)

        return cell.force != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        if (configValue.isPresent) {
            cell.changeForce(configValue.unwrap() / 100.0)
        }

        context.player?.sendSystemMessage(
            Component.translatable("waila.eln2.brake_force")
                .append(": ")
                .append(cell.force.formattedPercentNormalized())
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.signalInput(cell.electrical.signalResistor.potential)
        builder.translateBoolean("brake_applied", cell.isApplied)
        builder.translatePercent("brake_force", cell.force)
        builder.translatePercent("clutch_pressure", cell.kinetic.prototype.pressure)
        builder.quantity(cell.kinetic.shaft.angularVelocityQuantity)
        builder.quantity(Quantity<Power>(cell.brakingPower, WATT), ComponentDisplayList.Domain.Thermal)
        builder.quantity(cell.thermal.thermalBody.temperature)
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
        private const val FORCE_STEP = 0.05
    }
}

class ShaftBrakePartVisual(ctx: MultipartVisualizationContext, part: ShaftBrakePart) :
    ConnectedPartVisual<ShaftBrakePart>(
        ctx,
        part,
        FlwModels.SHAFT_BRAKE_BODY,
        Eln2Kinetic.SHAFT_BRAKE_CONNECTION_MODELS
    ),
    ShaderLightVisual
{
    private val disc = RotorInstance(ctx, part, FlwModels.SHAFT_BRAKE_DISC)
    private val frontPad = createPad(FlwModels.SHAFT_BRAKE_FRONT_PAD)
    private val backPad = createPad(FlwModels.SHAFT_BRAKE_BACK_PAD)
    private val pressureSmoother = FramerateIndependentSmoother1d(0.1)

    init {
        update()
    }

    private fun createPad(model: PartialModel) = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, Models.partial(model))
        .createInstance()

    private fun posePad(pad: TransformedInstance, displacement: Double) {
        pad.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(0.0, 0.0, displacement)
            .setChanged()
    }

    private fun update() {
        pressureSmoother.update(part.renderPressure)

        val displacement = PAD_TRAVEL * min(1.0, pressureSmoother.value.coerceAtLeast(0.0) * PAD_SPEED)

        disc.update(part.shaftRenderState)
        posePad(frontPad, displacement)
        posePad(backPad, -displacement)
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        update()
    }

    override fun _delete() {
        super._delete()
        disc.delete()
        frontPad.delete()
        backPad.delete()
    }

    companion object {
        private const val PAD_TRAVEL = 0.48 / 16.0
        private const val PAD_SPEED = 4.0
    }
}
