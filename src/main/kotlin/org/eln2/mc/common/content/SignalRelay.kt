package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.Models
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.context.UseOnContext
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.ClientOnly
import org.eln2.mc.CrossThreadAccess
import org.eln2.mc.MonopoleMap
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.events.runPre
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d

class SignalRelayMaps(
    val restInput: MonopoleMap,
    val activeInput: MonopoleMap,
    val control: MonopoleMap,
    val output: MonopoleMap
)

class SignalRelayElectricalObject(
    cell: SignalRelayCell,
    val maps: SignalRelayMaps
) : ElectricalObject<SignalRelayCell>(cell) {
    val restResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }
    val activeResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }
    val controlResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }
    val signalSource = SignalSource()

    private var switchCooldown = 0

    override fun offerPort(neighbor: Locator): ElectricalPin? {
        if(maps.restInput.evaluates(cell.locator, neighbor)) {
            return restResistor.positive
        }

        if(maps.activeInput.evaluates(cell.locator, neighbor)) {
            return activeResistor.positive
        }

        if(maps.control.evaluates(cell.locator, neighbor)) {
            return controlResistor.positive
        }

        if(maps.output.evaluates(cell.locator, neighbor)) {
            return signalSource.offerOutput()
        }

        return null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo): ElectricalPin? {
        return when(m0.terminal) {
            SignalRelayCell.REST_TERMINAL -> restResistor.positive
            SignalRelayCell.ACTIVE_TERMINAL -> activeResistor.positive
            SignalRelayCell.CONTROL_TERMINAL -> controlResistor.positive
            SignalRelayCell.OUTPUT_TERMINAL -> signalSource.offerOutput()
            else -> null
        }
    }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(restResistor)
        circuit.add(activeResistor)
        circuit.add(controlResistor)
        circuit.add(signalSource)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(restResistor.negative)
        map.ground(activeResistor.negative)
        map.ground(controlResistor.negative)
        signalSource.build(map)
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::tick)
    }

    fun tick(dt: Double, phase: SimulationPhase) {
        val isActive = controlResistor.potential > cell.threshold

        if(switchCooldown > 0) {
            switchCooldown--
        }
        else if(isActive != cell.isActive) {
            cell.switchTo(isActive)
            switchCooldown = SWITCHING_INTERVAL
        }

        val input = if(cell.isActive) {
            activeResistor
        }
        else {
            restResistor
        }

        signalSource.signal = input.potential.coerceIn(-MAX_SIGNAL, MAX_SIGNAL)
    }

    companion object {
        private const val SWITCHING_INTERVAL = 10
    }
}

class SignalRelayCell(ci: CellCreateInfo, maps: SignalRelayMaps) : Cell(ci), SidedElectrical<SignalRelayCell> {
    companion object {
        const val REST_TERMINAL = 0
        const val ACTIVE_TERMINAL = 1
        const val CONTROL_TERMINAL = 2
        const val OUTPUT_TERMINAL = 3

        private const val THRESHOLD = "threshold"
        private const val IS_ACTIVE = "isActive"
        private const val DEFAULT_THRESHOLD = 50.0
    }

    @CrossThreadAccess
    var threshold = DEFAULT_THRESHOLD
        set(value) {
            field = value.coerceIn(-MAX_SIGNAL, MAX_SIGNAL)
            setChanged()
        }

    @CrossThreadAccess
    var isActive = false
        private set

    @CrossThreadAccess
    var onSwitched: (() -> Unit)? = null

    @SimObject
    val electrical = SignalRelayElectricalObject(this, maps)

    @Node
    val grid = GridNode(this)

    fun switchTo(isActive: Boolean) {
        this.isActive = isActive
        setChanged()
        onSwitched?.invoke()
    }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator): ElectricalSize? {
        val maps = electrical.maps
        val isPort = listOf(maps.restInput, maps.activeInput, maps.control, maps.output).any {
            it.evaluates(locator, neighbor)
        }

        return if(isPort) {
            ElectricalSize.Signal
        }
        else {
            null
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(THRESHOLD, threshold)
        it.putBoolean(IS_ACTIVE, isActive)
    }

    override fun loadCellData(tag: CompoundTag) {
        threshold = tag.getDouble(THRESHOLD)
        isActive = tag.getBoolean(IS_ACTIVE)
    }
}

class SignalRelayPart(ci: PartCreateInfo, provider: CellProvider<SignalRelayCell>) :
    GridCellPart<SignalRelayCell>(ci, provider),
    ComponentDisplay,
    PartWithKnobs,
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    ConnectedPart {

    companion object {
        private const val IS_ACTIVE = "isActive"
        private const val PIN_SIZE = 0.4
        private const val PIN_HEIGHT = 0.9
        private const val PIN_BOTTOM = 0.6
    }

    override val knobMap = KnobMap(this::onKnobMapChanged)

    val knobThreshold = knobMap.addKnobBB(
        this,
        FlwModels.SIGNAL_RELAY_KNOB,
        Vector3d.unitY,
        "knob_threshold",
        9.68, 0.6, 5.08,
        1.24, 0.82, 1.24
    ).configure {
        setLimits(-MAX_SIGNAL, MAX_SIGNAL)
        makeInteractable("waila.eln2.relay_threshold")
    }

    val restTerminal = definePin(4.9, 7.8, MyColor.BLUE)
    val activeTerminal = definePin(10.7, 7.8, MyColor.RED)
    val controlTerminal = definePin(5.0, 10.9, MyColor.WHITE)
    val outputTerminal = definePin(7.8, 4.7, MyColor.GREEN)

    @ClientOnly
    var isActive = false
        private set

    @ClientOnly
    private var renderStateImpl = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState get() = renderStateImpl!!

    private fun definePin(x: Double, z: Double, color: MyColor) = defineCellBoxTerminalBB(
        x, PIN_BOTTOM, z,
        PIN_SIZE, PIN_HEIGHT, PIN_SIZE,
        highlightColor = color,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    override fun getSyncTag() = ConnectedPart.pack(this).also {
        it.putBoolean(IS_ACTIVE, cell.isActive)
    }

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        renderStateImpl!!.set(getConnectedPartsFromTag(tag))
        isActive = tag.getBoolean(IS_ACTIVE)
    }

    override fun onConnectivityChanged() = this.setSyncDirty()

    override fun createVisual(ctx: MultipartVisualizationContext) = SignalRelayPartVisual(ctx, this)

    override fun onCellAcquired() {
        cell.onSwitched = {
            runPre {
                setSyncDirty()
            }
        }

        knobMap.loadChanges {
            knobThreshold.rotation = cell.threshold
        }
    }

    override fun onCellReleased() {
        cell.onSwitched = null
    }

    private fun onKnobMapChanged() {
        if(!placement.level.isClientSide) {
            if(hasCell) {
                cell.threshold = knobThreshold.rotation
                sendBulkPacket(KnobMap.SyncPacket::serialize, knobMap.getSyncPacket())
            }
        }
    }

    @ServerOnly
    override fun onSyncSuggested() {
        super.onSyncSuggested()
        sendBulkPacket(KnobMap.SyncPacket::serialize, knobMap.getSyncPacket())
    }

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        builder.withHandler<KnobMap.SyncPacket>(KnobMap.SyncPacket::deserialize) {
            knobMap.loadSyncPacket(it)
        }
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        return knobMap.screwdriverInteraction(player, delta)
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        knobMap.screwdriverConfigure(context.player as ServerPlayer, configValue)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val electrical = cell.electrical

        builder.translateQuantityRow("relay_threshold", Quantity(cell.threshold, VOLT))
        builder.signalInput(electrical.controlResistor.potential)
        builder.translateQuantityRow("signal_relay_rest", Quantity(electrical.restResistor.potential, VOLT))
        builder.translateQuantityRow("signal_relay_active", Quantity(electrical.activeResistor.potential, VOLT))
        builder.signalOutput(electrical.signalSource.signal)
    }
}

class SignalRelayPartVisual(ctx: MultipartVisualizationContext, part: SignalRelayPart) :
    ConnectedPartWithKnobsVisual<SignalRelayPart>(
        ctx, part, FlwModels.SIGNAL_RELAY_BODY, Eln2Signal.SIGNAL_RELAY_MODELS
    ) {
    private val arm: TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, Models.partial(FlwModels.SIGNAL_RELAY_ARM))
        .createInstance()

    private var trackedIsActive = part.isActive

    init {
        poseArm()
    }

    private fun poseArm() {
        val angle = if(part.isActive) {
            ARM_ANGLE
        }
        else {
            -ARM_ANGLE
        }

        arm.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(PIVOT_X, 0.0, PIVOT_Z)
            .rotateY(angle)
            .translate(-PIVOT_X, 0.0, -PIVOT_Z)
            .setChanged()
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)

        if(part.isActive != trackedIsActive) {
            trackedIsActive = part.isActive
            poseArm()
        }
    }

    override fun updateLight(partialTick: Float) {
        super.updateLight(partialTick)
        visualizationContext.parent.relightInstances(arm)
    }

    override fun _delete() {
        super._delete()
        arm.delete()
    }

    companion object {
        private const val ARM_ANGLE = 0.6f
        private const val PIVOT_X = 8.0 / 16.0
        private const val PIVOT_Z = 5.9 / 16.0
    }
}
