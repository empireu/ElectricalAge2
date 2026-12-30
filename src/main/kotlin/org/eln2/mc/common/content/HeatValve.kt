package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.Models
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMass
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class HeatValveOptions(
    val conductance: Quantity<ThermalConductance>,
    val halfDefinition: ThermalMassDefinition,
    val halfLeakage: ConnectionParameters,
    val breakdownTemperature: Quantity<Temperature>
)

class HeatValveCell(
    ci: CellCreateInfo,
    override val thermalMap: PoleMap,
    val signalMap: MonopoleMap,
    val options: HeatValveOptions
) : Cell(ci), SidedThermalMapped<HeatValveCell>, SidedElectrical<HeatValveCell> {
    override val thermalSize: ThermalSize
        get() = ThermalSize.Standard

    @SimObject
    val thermal = ThermalBipoleObject(
        this,
        thermalMap,
        options.halfDefinition(),
        options.halfDefinition(),
        options.halfLeakage,
        options.halfLeakage
    )

    @SimObject
    val electrical = MappedSignalInputObject(this, signalMap)

    @Node
    val grid = GridNode(this)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        Quantity(max(!thermal.b1.temperature, !thermal.b2.temperature), KELVIN)
    }

    @CrossThreadAccess
    var isNormallyOpen = false
        set(value) {
            field = value
            setChanged()
        }

    var opening = 0.0
        private set

    var heatFlow = Quantity<Power>(0.0)
        private set

    @Replicator
    fun openingReplicator(target: HeatValvePart) = OpeningReplicator(this, target)

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator) =
        if (signalMap.evaluates(locator, neighbor)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tickPre)
    }

    private fun tickPre(dt: Double, phase: SimulationPhase) {
        val command = (electrical.signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)

        opening = if (isNormallyOpen) {
            1.0 - command
        }
        else {
            command
        }

        val capacity1 = capacityOf(thermal.b1)
        val capacity2 = capacityOf(thermal.b2)
        val equalizing = capacity1 * capacity2 / (capacity1 + capacity2)
        val transfer = min(!options.conductance * opening * dt, equalizing)
        val energy = transfer * (!thermal.b1.temperature - !thermal.b2.temperature)

        thermal.b1.energy -= Quantity(energy, JOULE)
        thermal.b2.energy += Quantity(energy, JOULE)
        heatFlow = Quantity(energy / dt, WATT)
    }

    private fun capacityOf(body: ThermalMass) = !body.mass * !body.material.specificHeat

    override fun saveCellData() = CompoundTag().also {
        it.putBoolean(IS_NORMALLY_OPEN, isNormallyOpen)
    }

    override fun loadCellData(tag: CompoundTag) {
        isNormallyOpen = tag.getBoolean(IS_NORMALLY_OPEN)
    }

    class OpeningReplicator(private val cell: HeatValveCell, private val part: HeatValvePart) : ReplicatorBehavior {
        private var trackedOpening = 0.0

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
        }

        private fun scan(dt: Double, phase: SimulationPhase) {
            val opening = cell.opening

            if (!opening.approxEq(trackedOpening, TOLERANCE)) {
                trackedOpening = opening
                part.sendOpening(opening)
            }
        }

        companion object {
            private const val INTERVAL = 5
            private const val TOLERANCE = 0.02
        }
    }

    companion object {
        private const val IS_NORMALLY_OPEN = "isNormallyOpen"
    }
}

class HeatValvePart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<HeatValveCell>>) :
    GridCellPart<HeatValveCell>(ci, provider.get()),
    ComponentDisplay,
    ConnectedPart,
    WrenchRotatable
{
    val signalTerminal = defineCellBoxTerminalBB(
        7.5, 10.5, 7.5,
        1.0, 0.8, 1.0,
        highlightColor = MyColor.BLUE,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    @ClientOnly
    private val connectedRenderStateImplementation = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState
        get() = connectedRenderStateImplementation!!

    @ClientOnly
    var renderOpening = 0.0
        private set

    override fun getSyncTag() = ConnectedPart.pack(this)

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        connectedRenderStateImplementation!!.set(getConnectedPartsFromTag(tag))
    }

    override fun onConnectivityChanged() = this.setSyncDirty()

    override fun createVisual(ctx: MultipartVisualizationContext) = HeatValvePartVisual(ctx, this)

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        builder.withHandler<OpeningPacket>(OpeningPacket::deserialize) {
            renderOpening = it.opening
        }
    }

    @ServerOnly
    fun sendOpening(opening: Double) {
        sendBulkPacket(OpeningPacket::serialize, OpeningPacket(opening))
    }

    @ServerOnly
    override fun onSyncSuggested() {
        super.onSyncSuggested()

        if (hasCell) {
            sendOpening(cell.opening)
        }
    }

    override fun onUsedBy(context: PartUseInfo): InteractionResult {
        if (context.hand != InteractionHand.MAIN_HAND || !context.player.mainHandItem.isEmpty) {
            return InteractionResult.PASS
        }

        if (placement.level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        cell.isNormallyOpen = !cell.isNormallyOpen

        return InteractionResult.SUCCESS
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.signalInput(cell.electrical.signalResistor.potential)
        builder.translateBoolean("heat_valve_normally_open", cell.isNormallyOpen)
        builder.translatePercent("heat_valve_opening", cell.opening)
        builder.quantity(Quantity<Power>(abs(!cell.heatFlow)), ComponentDisplayList.Domain.Thermal)
        builder.translateQuantityRow("heat_valve_back", cell.thermal.b1.temperature)
        builder.translateQuantityRow("heat_valve_front", cell.thermal.b2.temperature)
    }

    private data class OpeningPacket(val opening: Double) {
        companion object {
            fun serialize(packet: OpeningPacket, buffer: FriendlyByteBuf) {
                buffer.writeDouble(packet.opening)
            }

            fun deserialize(buffer: FriendlyByteBuf) = OpeningPacket(buffer.readDouble())
        }
    }
}

class HeatValvePartVisual(ctx: MultipartVisualizationContext, part: HeatValvePart) :
    ConnectedPartVisual<HeatValvePart>(ctx, part, FlwModels.HEAT_VALVE_BODY, Eln2Wires.HEAT_VALVE_CONNECTION_MODELS)
{
    private val bridge: TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, Models.partial(FlwModels.HEAT_VALVE_BRIDGE))
        .createInstance()

    private val smoother = FramerateIndependentSmoother1d(0.15)

    init {
        update()
    }

    private fun update() {
        smoother.update(part.renderOpening)

        bridge.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(0.0, BRIDGE_TRAVEL * (1.0 - smoother.value.coerceIn(0.0, 1.0)), 0.0)
            .setChanged()
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        update()
    }

    override fun updateLight(partialTick: Float) {
        super.updateLight(partialTick)
        visualizationContext.parent.relightInstances(bridge)
    }

    override fun _delete() {
        super._delete()
        bridge.delete()
    }

    companion object {
        private const val BRIDGE_TRAVEL = 3.0 / 16.0
    }
}
