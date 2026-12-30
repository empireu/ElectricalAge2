package org.eln2.mc.common.content

import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.context.UseOnContext
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.Capacitance
import org.ageseries.libage.data.FARAD
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Potential
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.electrical.Capacitor
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.eln2.mc.ClientOnly
import org.eln2.mc.MonopoleMap
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.ScrewdriverUnit
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow

object CapacitanceDial : ScrewdriverUnit {
    private const val FARADS_PER_MICROFARAD = 1e-6

    const val MIN_POSITION = -1.0
    const val MAX_POSITION = 2.0

    fun capacitanceAt(position: Double): Quantity<Capacitance> =
        Quantity(FARADS_PER_MICROFARAD * 10.0.pow(position), FARAD)

    override fun interpret(player: Player, typedValue: Double): Double {
        if(typedValue <= 0.0) {
            return MIN_POSITION
        }

        return log10(typedValue)
    }

    override fun format(player: Player, value: Double) = UnitPreferences.classify(player, capacitanceAt(value))
}

class SignalCapacitorElectricalObject(
    cell: SignalCapacitorCell,
    val signalMap: MonopoleMap
) : ElectricalObject<SignalCapacitorCell>(cell) {
    val capacitor = Capacitor().also { it.capacitance = !cell.capacitance }

    override fun offerPort(neighbor: Locator) = if(signalMap.evaluates(cell.locator, neighbor)) {
        capacitor.positive
    }
    else {
        null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) = capacitor.positive

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(capacitor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(capacitor.negative)
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::simulationPost)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        cell.setChangedIf(!capacitor.lastDv.approxEq(0.0))
    }

    fun changeCapacitance(capacitance: Quantity<Capacitance>) {
        val potential = capacitor.lastPotential * min(1.0, capacitor.capacitance / !capacitance)

        capacitor.capacitance = !capacitance
        capacitor.charge = !capacitance * potential
        capacitor.lastPotential = potential
        capacitor.lastDv = 0.0
    }
}

class SignalCapacitorCell(ci: CellCreateInfo, signalMap: MonopoleMap) : Cell(ci), SidedElectrical<SignalCapacitorCell> {
    companion object {
        private const val DIAL_POSITION = "dialPosition"
        private const val CAPACITOR = "capacitor"
    }

    var dialPosition = 0.0
        private set

    val capacitance get() = CapacitanceDial.capacitanceAt(dialPosition)

    @SimObject
    val electrical = SignalCapacitorElectricalObject(this, signalMap)

    @Node
    val grid = GridNode(this)

    fun changeDialPosition(position: Double) {
        dialPosition = position.coerceIn(CapacitanceDial.MIN_POSITION, CapacitanceDial.MAX_POSITION)
        electrical.changeCapacitance(capacitance)
        setChanged()
    }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator): ElectricalSize? {
        if(electrical.signalMap.evaluates(locator, neighbor)) {
            return ElectricalSize.Signal
        }

        return null
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(DIAL_POSITION, dialPosition)
        it.put(CAPACITOR, electrical.capacitor.saveNbt())
    }

    override fun loadCellData(tag: CompoundTag) {
        dialPosition = tag.getDouble(DIAL_POSITION)
        electrical.capacitor.capacitance = !capacitance
        electrical.capacitor.loadNbt(tag.getCompound(CAPACITOR))
    }
}

class SignalCapacitorPart(ci: PartCreateInfo, provider: CellProvider<SignalCapacitorCell>) :
    GridCellPart<SignalCapacitorCell>(ci, provider),
    ComponentDisplay,
    PartWithKnobs,
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    ConnectedPart {

    companion object {
        private const val DECADES_PER_SCROLL = 0.1
    }

    override val knobMap = KnobMap(this::onKnobMapChanged)

    val dial = knobMap.addKnobBB(
        this,
        FlwModels.SIGNAL_CAPACITOR_DIAL,
        -Vector3d.unitY,
        "dial",
        6.7, 2.2, 8.3,
        2.6, 1.0, 2.6
    ).configure {
        setLimits(CapacitanceDial.MIN_POSITION, CapacitanceDial.MAX_POSITION)
        makeInteractable("waila.eln2.Capacitance_implicit", CapacitanceDial)
    }

    val signalTerminal = defineCellBoxTerminalBB(
        10.3, 2.2, 7.5,
        0.4, 1.0, 0.4,
        highlightColor = MyColor.GREEN,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    @ClientOnly
    private var renderStateImpl = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState get() = renderStateImpl!!

    override fun getSyncTag() = ConnectedPart.pack(this)

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        renderStateImpl!!.set(getConnectedPartsFromTag(tag))
    }

    override fun onConnectivityChanged() = this.setSyncDirty()

    override fun createVisual(ctx: MultipartVisualizationContext) = ConnectedPartWithKnobsVisual(
        ctx, this, FlwModels.SIGNAL_CAPACITOR_BODY, Eln2Signal.SIGNAL_CAPACITOR_MODELS
    )

    override fun onCellAcquired() {
        knobMap.loadChanges {
            dial.rotation = cell.dialPosition
        }
    }

    private fun onKnobMapChanged() {
        if(!placement.level.isClientSide) {
            if(hasCell) {
                if(dial.rotation != cell.dialPosition) {
                    cell.graph.runSuspended {
                        cell.changeDialPosition(dial.rotation)
                    }
                }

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
        return knobMap.screwdriverInteraction(player, delta * DECADES_PER_SCROLL)
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        knobMap.screwdriverConfigure(context.player as ServerPlayer, configValue)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.capacitance, eps = 0.0)
        builder.quantity<Potential>(Quantity(cell.electrical.capacitor.lastPotential, VOLT))
    }
}
