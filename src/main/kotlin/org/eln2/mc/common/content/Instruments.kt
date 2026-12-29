@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.api.visual.ShaderLightVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.Models
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.RedStoneWireBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.ScrewdriverUnit
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateCellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

//#region Shared

class SignalOutputObject(cell: SignalOutputCell) : ElectricalObject<SignalOutputCell>(cell) {
    val signalSource = SignalSource()

    override fun offerPolar(remote: ElectricalObject<*>): ElectricalPin? = if (cell.signalMap.evaluates(cell, remote.cell)) {
        signalSource.offerOutput()
    }
    else {
        null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) = signalSource.offerOutput()

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(signalSource)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        signalSource.build(map)
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tick)
    }

    private fun tick(dt: Double, phase: SimulationPhase) {
        signalSource.signal = cell.signal
    }
}

class SignalInputObject(
    cell: InstrumentCell,
    resistance: Double = SIGNAL_COMPARE_RESISTANCE
) : ElectricalObject<InstrumentCell>(cell) {
    val signalResistor = Resistor().also { it.resistance = resistance }

    override fun offerPolar(remote: ElectricalObject<*>): ElectricalPin? = if (cell.signalMap.evaluates(cell, remote.cell)) {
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

class MappedSignalInputObject<C : Cell>(
    cell: C,
    private val signalMap: MonopoleMap
) : ElectricalObject<C>(cell) {
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    override fun offerPolar(remote: ElectricalObject<*>): ElectricalPin? = if (signalMap.evaluates(cell, remote.cell)) {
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

abstract class InstrumentCell(
    ci: CellCreateInfo,
    val signalMap: MonopoleMap
) : Cell(ci), SidedElectrical<InstrumentCell> {
    @Node
    val grid = GridNode(self())

    abstract val gauge: Double

    @Replicator
    fun gaugeReplicator(target: InstrumentPart<*>) = GaugeReplicator(this, target)

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }
}

class GaugeReplicator(private val cell: InstrumentCell, private val part: InstrumentPart<*>) : ReplicatorBehavior {
    private var trackedGauge = Double.NaN

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
    }

    private fun scan(dt: Double, phase: SimulationPhase) {
        val gauge = cell.gauge

        if (!gauge.approxEq(trackedGauge, TOLERANCE)) {
            trackedGauge = gauge
            part.sendGauge(gauge)
        }
    }

    companion object {
        private const val INTERVAL = 10
        private const val TOLERANCE = 0.005
    }
}

abstract class SignalOutputCell(ci: CellCreateInfo, signalMap: MonopoleMap) : InstrumentCell(ci, signalMap) {
    @SimObject
    val electrical = SignalOutputObject(this)

    abstract val signal: Double

    override val gauge: Double
        get() = signal / MAX_SIGNAL
}

data class InstrumentRange(val low: Double, val high: Double) {
    fun getSignal(measurement: Double): Double {
        val signal = map(measurement, low, high, 0.0, MAX_SIGNAL)

        return if (signal.isNaN()) {
            0.0
        }
        else {
            signal.coerceIn(0.0, MAX_SIGNAL)
        }
    }

    fun getMeasurement(signal: Double) = low + (high - low) * signal / MAX_SIGNAL

    fun toNbt() = CompoundTag().also {
        it.putDouble(LOW, low)
        it.putDouble(HIGH, high)
    }

    companion object {
        private const val LOW = "low"
        private const val HIGH = "high"

        fun fromNbt(tag: CompoundTag) = InstrumentRange(tag.getDouble(LOW), tag.getDouble(HIGH))
    }
}

interface RangedInstrument {
    var range: InstrumentRange
}

abstract class RangedInstrumentCell(
    ci: CellCreateInfo,
    signalMap: MonopoleMap,
    defaultRange: InstrumentRange
) : SignalOutputCell(ci, signalMap), RangedInstrument {
    @CrossThreadAccess @Volatile
    override var range = defaultRange
        set(value) {
            field = value
            setChanged()
        }

    abstract val measurement: Double

    override val signal: Double
        get() = range.getSignal(measurement)

    override fun saveCellData() = range.toNbt()

    override fun loadCellData(tag: CompoundTag) {
        range = InstrumentRange.fromNbt(tag)
    }
}

/**
 * Finds the machine that the [blockEntity] belongs to if it is one of the outer blocks of a multiblock.
 * */
internal fun findMultiblockRepresentative(level: Level, blockEntity: BlockEntity): BlockEntity? {
    val position = when (blockEntity) {
        is MultiblockDelegateBlockEntity -> blockEntity.representativePos
        is MultiblockDelegateCellBlockEntity<*> -> blockEntity.representativePos
        else -> null
    }

    if (position == null || !level.isLoaded(position)) {
        return null
    }

    return level.getBlockEntity(position)
}

data class InstrumentModels(
    val body: PartialModel,
    val needle: PartialModel,
    val pivotX: Double,
    val pivotZ: Double,
    val connections: Map<Base6Direction3d, WireConnectionModelPartial>
)

abstract class InstrumentPart<C : InstrumentCell>(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<C>>,
    pipelikeMask: Base6Direction3dMask = Base6Direction3dMask.EMPTY
) : GridCellPart<C>(ci, provider.get(), pipelikeMask),
    ComponentDisplay,
    PartWithKnobs,
    ConnectedPart
{
    final override val knobMap = KnobMap(this::onKnobMapChanged)

    @ClientOnly
    private val connectedRenderStateImplementation = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState
        get() = connectedRenderStateImplementation!!

    @ClientOnly
    var renderGauge = 0.0
        private set

    protected fun defineSignalTerminal(x: Double, y: Double, z: Double, color: MyColor) = defineCellBoxTerminalBB(
        x, y, z,
        1.0, 1.0, 1.0,
        highlightColor = color,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    override fun getSyncTag() = ConnectedPart.pack(this)

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        connectedRenderStateImplementation!!.set(getConnectedPartsFromTag(tag))
    }

    override fun onConnectivityChanged() = this.setSyncDirty()

    protected open fun onKnobMapChanged() { }

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        builder.withHandler<GaugePacket>(GaugePacket::deserialize) {
            renderGauge = it.gauge
        }

        builder.withHandler<KnobMap.SyncPacket>(KnobMap.SyncPacket::deserialize) {
            knobMap.loadSyncPacket(it)
        }
    }

    @ServerOnly
    fun sendGauge(gauge: Double) {
        sendBulkPacket(GaugePacket::serialize, GaugePacket(gauge))
    }

    @ServerOnly
    override fun onSyncSuggested() {
        super.onSyncSuggested()

        if (hasCell) {
            sendGauge(cell.gauge)
        }

        sendBulkPacket(KnobMap.SyncPacket::serialize, knobMap.getSyncPacket())
    }

    private data class GaugePacket(val gauge: Double) {
        companion object {
            fun serialize(packet: GaugePacket, buffer: FriendlyByteBuf) {
                buffer.writeDouble(packet.gauge)
            }

            fun deserialize(buffer: FriendlyByteBuf) = GaugePacket(buffer.readDouble())
        }
    }
}

data class InstrumentKnobs(
    val lowModel: PartialModel,
    val highModel: PartialModel,
    val lowX: Double,
    val highX: Double,
    val y: Double,
    val z: Double,
    val lowerLimit: Double,
    val upperLimit: Double,
    val translationKey: String,
    val unit: ScrewdriverUnit = ScrewdriverUnit.Number
)

abstract class AdjustableInstrumentPart<C : InstrumentCell>(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<C>>,
    pipelikeMask: Base6Direction3dMask = Base6Direction3dMask.EMPTY
) : InstrumentPart<C>(ci, provider, pipelikeMask), ScrewdriverScrollable, ScrewdriverInteractable {
    protected fun addInstrumentKnob(
        model: PartialModel,
        name: String,
        x: Double, y: Double, z: Double,
        lowerLimit: Double, upperLimit: Double,
        translationKey: String,
        unit: ScrewdriverUnit = ScrewdriverUnit.Number
    ) = knobMap.addKnobBB(
        this,
        model,
        Vector3d.unitY,
        name,
        x, y, z,
        KNOB_SIZE, KNOB_HEIGHT, KNOB_SIZE
    ).configure {
        setLimits(lowerLimit, upperLimit)
        makeInteractable("waila.eln2.$translationKey", unit)
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double) = knobMap.screwdriverInteraction(player, delta)

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        knobMap.screwdriverConfigure(context.player as ServerPlayer, configValue)
    }

    companion object {
        private const val KNOB_SIZE = 1.5
        private const val KNOB_HEIGHT = 0.75
    }
}

abstract class RangedInstrumentPart<C>(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<C>>,
    knobs: InstrumentKnobs,
    pipelikeMask: Base6Direction3dMask = Base6Direction3dMask.EMPTY
) : AdjustableInstrumentPart<C>(ci, provider, pipelikeMask) where C : InstrumentCell, C : RangedInstrument {
    val knobLow = addKnob(knobs, knobs.lowModel, knobs.lowX, "low")
    val knobHigh = addKnob(knobs, knobs.highModel, knobs.highX, "high")

    private fun addKnob(knobs: InstrumentKnobs, model: PartialModel, x: Double, name: String) = addInstrumentKnob(
        model,
        "knob_$name",
        x, knobs.y, knobs.z,
        knobs.lowerLimit, knobs.upperLimit,
        "${knobs.translationKey}_${name}_knob",
        knobs.unit
    )

    override fun onCellAcquired() {
        knobMap.loadChanges {
            knobLow.rotation = cell.range.low
            knobHigh.rotation = cell.range.high
        }
    }

    override fun onKnobMapChanged() {
        if (placement.level.isClientSide) {
            return
        }

        if (hasCell) {
            cell.range = InstrumentRange(knobLow.rotation, knobHigh.rotation)
        }

        sendBulkPacket(KnobMap.SyncPacket::serialize, knobMap.getSyncPacket())
    }
}

open class InstrumentPartVisual<P : InstrumentPart<*>>(
    ctx: MultipartVisualizationContext,
    part: P,
    private val models: InstrumentModels
) : ConnectedPartWithKnobsVisual<P>(ctx, part, models.body, models.connections) {
    private val needle: TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, Models.partial(models.needle))
        .createInstance()

    private val smoother = FramerateIndependentSmoother1d(0.1)
    private var trackedGauge = Double.NaN

    init {
        updateNeedle()
    }

    private fun updateNeedle() {
        smoother.update(part.renderGauge)

        val gauge = smoother.value.coerceIn(0.0, 1.0)

        if (gauge.approxEq(trackedGauge, TOLERANCE)) {
            return
        }

        trackedGauge = gauge

        val pivotX = models.pivotX / 16.0
        val pivotZ = models.pivotZ / 16.0

        needle.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(pivotX, 0.0, pivotZ)
            .rotateY((SWEEP * (0.5 - gauge)).toFloat())
            .translate(-pivotX, 0.0, -pivotZ)
            .setChanged()
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        updateNeedle()
    }

    override fun updateLight(partialTick: Float) {
        super.updateLight(partialTick)
        visualizationContext.parent.relightInstances(needle)
    }

    override fun _delete() {
        super._delete()
        needle.delete()
    }

    companion object {
        private const val SWEEP = 1.5 * PI
        private const val TOLERANCE = 1e-4
    }
}

//#endregion

//#region Pyrometer

data class PyrometerOptions(val reach: Int, val defaultRange: InstrumentRange)

interface InternallyHeated {
    val internalTemperature: Quantity<Temperature>
}

object Pyrometry {
    fun measure(level: ServerLevel, origin: BlockPos, direction: Direction, reach: Int): Measurement {
        for (distance in 1..reach) {
            val position = origin.relative(direction, distance)

            if (!level.isLoaded(position)) {
                return Measurement.Unknown
            }

            val temperature = getTemperature(level, position)

            if (temperature != null) {
                return Measurement.Target(temperature)
            }

            if (level.getBlockState(position).isCollisionShapeFullBlock(level, position)) {
                return Measurement.Nothing
            }
        }

        return Measurement.Nothing
    }

    private fun getTemperature(level: ServerLevel, position: BlockPos): Quantity<Temperature>? {
        val blockEntity = level.getBlockEntity(position)

        val machines = listOfNotNull(blockEntity, blockEntity?.let { findMultiblockRepresentative(level, it) })
        val cells = machines.filterIsInstance<CellContainer>().flatMap { it.getCells() }

        val temperatures = cells.mapNotNull { getTemperature(it) } +
            (machines + cells).filterIsInstance<InternallyHeated>().map { it.internalTemperature }

        val hottest = temperatures.maxByOrNull { !it }

        if (hottest != null) {
            return hottest
        }

        val fluidState = level.getFluidState(position)

        if (fluidState.isEmpty) {
            return null
        }

        return Quantity(fluidState.fluidType.getTemperature(fluidState, level, position).toDouble(), KELVIN)
    }

    private fun getTemperature(cell: Cell): Quantity<Temperature>? =
        when (val thermal = cell.objects.getObjectOrNull(SimulationObjectType.Thermal)) {
            is ThermalWireObject -> thermal.thermalBody.temperature
            is ThermalBipole -> Quantity(maxOf(!thermal.b1.temperature, !thermal.b2.temperature), KELVIN)
            else -> null
        }

    sealed interface Measurement {
        data class Target(val temperature: Quantity<Temperature>) : Measurement
        data object Nothing : Measurement
        data object Unknown : Measurement
    }
}

class PyrometerCell(
    ci: CellCreateInfo,
    signalMap: MonopoleMap,
    val options: PyrometerOptions
) : RangedInstrumentCell(ci, signalMap, options.defaultRange) {
    @CrossThreadAccess @Volatile
    var temperature = environmentData.ambientTemperature
        private set

    @OnServerThread
    var hasTarget = false
        private set

    override val measurement: Double
        get() = temperature .. CELSIUS

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(SubscriberOptions(INTERVAL, ServerPhase.End), this::measure)
    }

    @OnServerThread
    private fun measure(dt: Double, phase: ServerPhase) {
        val level = (container as? BlockEntity)?.level as? ServerLevel
            ?: return

        val position = locator.requireLocator(Locators.BLOCK)
        val direction = locator.transformPartWorld(Base6Direction3d.Front)

        val newTemperature = when (val result = Pyrometry.measure(level, position, direction, options.reach)) {
            is Pyrometry.Measurement.Target -> {
                hasTarget = true
                result.temperature
            }

            Pyrometry.Measurement.Nothing -> {
                hasTarget = false
                environmentData.ambientTemperature
            }

            Pyrometry.Measurement.Unknown -> {
                return
            }
        }

        if (!(!newTemperature).approxEq(!temperature)) {
            temperature = newTemperature
            setChanged()
        }
    }

    override fun saveCellData() = super.saveCellData().also {
        it.putDouble(TEMPERATURE, !temperature)
    }

    override fun loadCellData(tag: CompoundTag) {
        super.loadCellData(tag)
        temperature = Quantity(tag.getDouble(TEMPERATURE), KELVIN)
    }

    companion object {
        private const val INTERVAL = 2
        private const val TEMPERATURE = "temperature"
    }
}

class PyrometerPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<PyrometerCell>>) :
    RangedInstrumentPart<PyrometerCell>(ci, provider, Eln2Signal.PYROMETER_KNOBS)
{
    val signalTerminal = defineSignalTerminal(11.75, 1.0, 7.5, MyColor.GREEN)

    override fun createVisual(ctx: MultipartVisualizationContext) =
        InstrumentPartVisual(ctx, this, Eln2Signal.PYROMETER_MODELS)

    override fun submitDisplay(builder: ComponentDisplayList) {
        if (cell.hasTarget) {
            builder.quantity(cell.temperature)
        }
        else {
            builder.add(Component.translatable("waila.eln2.pyrometer_no_target"))
        }

        builder.signalOutput(cell.signal)
        builder.translateQuantityRow("pyrometer_low", Quantity(cell.range.low, CELSIUS))
        builder.translateQuantityRow("pyrometer_high", Quantity(cell.range.high, CELSIUS))
    }
}

//#endregion

//#region Tachometer

data class TachometerOptions(
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val defaultRange: InstrumentRange
)

class TachometerCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    signalMap: MonopoleMap,
    val options: TachometerOptions
) : RangedInstrumentCell(ci, signalMap, options.defaultRange), SidedKineticMapped<TachometerCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ThroughShaftObject(this, kineticMap, options.node, options.maxTorque)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this, kinetic.node)

    override val measurement: Double
        get() = abs(kinetic.node.angularVelocityQuantity .. REVOLUTION_PER_SECOND)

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
        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }
}

class TachometerPart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<TachometerCell>>,
    pipelikeMask: Base6Direction3dMask
) : RangedInstrumentPart<TachometerCell>(ci, provider, Eln2Signal.TACHOMETER_KNOBS, pipelikeMask),
    TickablePart,
    BasicKineticPart,
    InternalKineticStateConsumer
{
    val signalTerminal = defineSignalTerminal(12.0, 1.0, 9.5, MyColor.GREEN)

    private val renderStateImplementation = BasicKineticPart.RenderStateImpl.createFor(this)

    override val renderState: BasicKineticPart.RenderState?
        get() = renderStateImplementation

    private val sound = if (placement.level.isClientSide) {
        ShaftSound(this, ShaftSound.NOMINAL_ANGULAR_VELOCITY) { renderStateImplementation!!.angularVelocity }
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

    override fun createVisual(ctx: MultipartVisualizationContext) = TachometerPartVisual(ctx, this)

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(builder)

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
        super.onSyncSuggested()

        if (hasCell) {
            onKineticStateChanged(RotatingKineticState.accessor(cell.kinetic.node).get())
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.signalOutput(cell.signal)
        builder.translateQuantityRow("tachometer_low", Quantity(cell.range.low, REVOLUTION_PER_SECOND))
        builder.translateQuantityRow("tachometer_high", Quantity(cell.range.high, REVOLUTION_PER_SECOND))
    }
}

class TachometerPartVisual(ctx: MultipartVisualizationContext, part: TachometerPart) :
    InstrumentPartVisual<TachometerPart>(ctx, part, Eln2Signal.TACHOMETER_MODELS),
    ShaderLightVisual
{
    private val shaft = RotorInstance(ctx, part, FlwModels.TACHOMETER_SHAFT).also {
        it.update(part.renderState!!)
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        shaft.update(part.renderState!!)
    }

    override fun _delete() {
        super._delete()
        shaft.delete()
    }
}

//#endregion

//#region Redstone

const val MAX_REDSTONE_LEVEL = 15

class RedstoneReceiverCell(ci: CellCreateInfo, signalMap: MonopoleMap) : SignalOutputCell(ci, signalMap) {
    @CrossThreadAccess @Volatile
    var redstoneLevel = 0
        set(value) {
            field = value
            setChanged()
        }

    override val signal: Double
        get() = redstoneLevel * MAX_SIGNAL / MAX_REDSTONE_LEVEL

    override fun saveCellData() = CompoundTag().also {
        it.putInt(REDSTONE_LEVEL, redstoneLevel)
    }

    override fun loadCellData(tag: CompoundTag) {
        redstoneLevel = tag.getInt(REDSTONE_LEVEL)
    }

    companion object {
        private const val REDSTONE_LEVEL = "redstoneLevel"
    }
}

class RedstoneEmitterCell(ci: CellCreateInfo, signalMap: MonopoleMap) : InstrumentCell(ci, signalMap) {
    @SimObject
    val electrical = SignalInputObject(this)

    @CrossThreadAccess @Volatile
    var redstoneLevel = 0
        private set

    override val gauge: Double
        get() = redstoneLevel.toDouble() / MAX_REDSTONE_LEVEL

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::tickPost)
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        val exactLevel = (electrical.signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0) * MAX_REDSTONE_LEVEL

        if (abs(exactLevel - redstoneLevel) > SWITCHING_DISTANCE) {
            redstoneLevel = exactLevel.roundToInt()
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putInt(REDSTONE_LEVEL, redstoneLevel)
    }

    override fun loadCellData(tag: CompoundTag) {
        redstoneLevel = tag.getInt(REDSTONE_LEVEL)
    }

    companion object {
        private const val REDSTONE_LEVEL = "redstoneLevel"
        private const val SWITCHING_DISTANCE = 0.6
    }
}

abstract class RedstoneInstrumentPart<C : InstrumentCell>(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<C>>,
    redstoneSide: Base6Direction3d
) : InstrumentPart<C>(ci, provider), RedstonePart {
    protected val redstoneDirection = incrementFromForwardUp(placement.facing, placement.face, redstoneSide)
    protected val redstonePosition: BlockPos = placement.position.relative(redstoneDirection)

    override fun connectsToRedstone(directionWorld: Direction) = directionWorld == redstoneDirection

    override fun onPlaced() {
        super.onPlaced()
        updateRedstoneNeighbors()
    }

    override fun onBroken() {
        super.onBroken()
        updateRedstoneNeighbors()
    }

    @ServerOnly
    protected fun updateRedstoneNeighbors() {
        val level = placement.level
        val state = level.getBlockState(placement.position)

        state.updateNeighbourShapes(level, placement.position, Block.UPDATE_ALL)
        level.neighborChanged(redstonePosition, state.block, placement.position)
        level.updateNeighborsAtExceptFromFacing(redstonePosition, state.block, redstoneDirection.opposite)
    }
}

class RedstoneReceiverPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<RedstoneReceiverCell>>) :
    RedstoneInstrumentPart<RedstoneReceiverCell>(ci, provider, Eln2Signal.REDSTONE_RECEIVER_SIDE)
{
    val signalTerminal = defineSignalTerminal(11.75, 1.0, 7.5, MyColor.GREEN)

    override fun onPlaced() {
        super.onPlaced()
        onRedstoneChanged()
    }

    @ServerOnly
    override fun onRedstoneChanged() {
        if (!hasCell) {
            return
        }

        val redstoneLevel = readRedstoneLevel()

        if (redstoneLevel != cell.redstoneLevel) {
            cell.redstoneLevel = redstoneLevel
        }
    }

    private fun readRedstoneLevel(): Int {
        val level = placement.level

        if (!level.isLoaded(redstonePosition)) {
            return cell.redstoneLevel
        }

        val signal = level.getSignal(redstonePosition, redstoneDirection)
        val state = level.getBlockState(redstonePosition)

        return if (state.`is`(Blocks.REDSTONE_WIRE)) {
            maxOf(signal, state.getValue(RedStoneWireBlock.POWER))
        }
        else {
            signal
        }
    }

    override fun createVisual(ctx: MultipartVisualizationContext) =
        InstrumentPartVisual(ctx, this, Eln2Signal.REDSTONE_RECEIVER_MODELS)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateRow("redstone_level", cell.redstoneLevel.toString())
        builder.signalOutput(cell.signal)
    }
}

class RedstoneEmitterPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<RedstoneEmitterCell>>) :
    RedstoneInstrumentPart<RedstoneEmitterCell>(ci, provider, Eln2Signal.REDSTONE_EMITTER_SIDE),
    TickablePart
{
    val signalTerminal = defineSignalTerminal(11.75, 1.0, 7.5, MyColor.BLUE)

    private var notifiedLevel = -1

    override fun getRedstoneLevel(directionWorld: Direction) = if (hasCell && directionWorld == redstoneDirection) {
        cell.redstoneLevel
    }
    else {
        0
    }

    override fun onAdded() {
        if (!placement.level.isClientSide) {
            placement.multipart.addTicker(this)
        }
    }

    @ServerOnly
    override fun serverTick() {
        if (!hasCell) {
            return
        }

        val redstoneLevel = cell.redstoneLevel

        if (redstoneLevel != notifiedLevel) {
            notifiedLevel = redstoneLevel
            updateRedstoneNeighbors()
        }
    }

    override fun createVisual(ctx: MultipartVisualizationContext) =
        InstrumentPartVisual(ctx, this, Eln2Signal.REDSTONE_EMITTER_MODELS)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.signalInput(cell.electrical.signalResistor.potential)
        builder.translateRow("redstone_level", cell.redstoneLevel.toString())
    }
}

//#endregion
