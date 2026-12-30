package org.eln2.mc.common.content.fluid

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.classify
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.MAX_SIGNAL
import org.eln2.mc.common.content.ScrewdriverInteractable
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.ScrewdriverScrollable
import org.eln2.mc.common.content.modules.Eln2FlowControl
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.parts.foundation.incrementFromForwardUp
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.toHorizontalFacing
import kotlin.math.PI

class FlowSignalObject(cell: FlowDeviceCell) : ElectricalObject<FlowDeviceCell>(cell) {
    val inputResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }
    val outputSource = SignalSource()

    var isInputConnected = false
        private set

    override fun clear() {
        super.clear()
        isInputConnected = false
    }

    override fun offerPort(neighbor: Locator): ElectricalPin? {
        if (cell.inputMap?.evaluates(cell.locator, neighbor) == true) {
            isInputConnected = true
            return inputResistor.positive
        }

        if (cell.outputMap?.evaluates(cell.locator, neighbor) == true) {
            return outputSource.offerOutput()
        }

        return null
    }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(inputResistor)
        circuit.add(outputSource)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(inputResistor.negative)
        outputSource.build(map)
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tickPre)
        subscribers.addPost(this::tickPost)
    }

    private fun tickPre(dt: Double, phase: SimulationPhase) {
        outputSource.signal = cell.outputSignal
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        cell.updateLimit(dt)
    }
}

/**
 * @param inputMap The sides that take a signal, or null if the device has no input.
 * @param outputMap The sides that give a signal, or null if the device has no output.
 * */
abstract class FlowDeviceCell(
    ci: CellCreateInfo,
    val inputMap: MonopoleMap?,
    val outputMap: MonopoleMap?
) : Cell(ci), SidedElectrical<FlowDeviceCell> {
    @SimObject
    val signals = FlowSignalObject(this)

    /**
     * The measured flow in kg/s.
     * */
    @CrossThreadAccess @Volatile
    var massFlow = 0.0

    /**
     * The highest flow that can pass, in kg/s.
     * */
    @CrossThreadAccess @Volatile
    var maxMassFlow = 0.0
        protected set

    abstract val outputSignal: Double

    /**
     * Shown by the needle, between 0 and 1.
     * */
    abstract val gauge: Double

    /**
     * Shown by the stem of the valve, between 0 and 1.
     * */
    abstract val opening: Double

    abstract fun updateLimit(dt: Double)

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator) =
        if (inputMap?.evaluates(locator, neighbor) == true || outputMap?.evaluates(locator, neighbor) == true) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? FlowDeviceBlockEntity<*>)?.update(dt)
    }

    override fun onContainerUnloading() {
        super.onContainerUnloading()
        massFlow = 0.0
    }
}

class SignalValveCell(ci: CellCreateInfo, inputMap: MonopoleMap) : FlowDeviceCell(ci, inputMap, null) {
    @CrossThreadAccess @Volatile
    var threshold = DEFAULT_THRESHOLD
        set(value) {
            field = value.coerceIn(-MAX_SIGNAL, MAX_SIGNAL)
            setChanged()
        }

    @CrossThreadAccess @Volatile
    var inverted = false
        set(value) {
            field = value
            setChanged()
        }

    @CrossThreadAccess @Volatile
    var isOpen = false
        private set

    private var switchingTime = 0.0

    override val outputSignal get() = 0.0

    override val gauge get() = opening

    override val opening: Double
        get() = if (isOpen) {
            1.0
        }
        else {
            0.0
        }

    override fun updateLimit(dt: Double) {
        val shouldOpen = (signals.inputResistor.potential > threshold) != inverted

        switchingTime = (switchingTime - dt).coerceAtLeast(0.0)

        if (shouldOpen != isOpen && switchingTime == 0.0) {
            isOpen = shouldOpen
            switchingTime = SWITCHING_TIME
            setChanged()
        }

        maxMassFlow = if (isOpen) {
            Double.POSITIVE_INFINITY
        }
        else {
            0.0
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(THRESHOLD, threshold)
        it.putBoolean(INVERTED, inverted)
        it.putBoolean(IS_OPEN, isOpen)
    }

    override fun loadCellData(tag: CompoundTag) {
        threshold = tag.getDouble(THRESHOLD)
        inverted = tag.getBoolean(INVERTED)
        isOpen = tag.getBoolean(IS_OPEN)
    }

    companion object {
        private const val DEFAULT_THRESHOLD = 50.0
        private const val SWITCHING_TIME = 0.25
        private const val THRESHOLD = "threshold"
        private const val INVERTED = "inverted"
        private const val IS_OPEN = "isOpen"
    }
}

/**
 * Relates the flow to signals, where the [fullScale] is the flow at the highest signal.
 * */
abstract class ScaledFlowCell(ci: CellCreateInfo, inputMap: MonopoleMap?, outputMap: MonopoleMap) :
    FlowDeviceCell(ci, inputMap, outputMap)
{
    @CrossThreadAccess @Volatile
    var fullScale = DEFAULT_FULL_SCALE
        set(value) {
            field = value.coerceIn(MIN_FULL_SCALE, MAX_FULL_SCALE)
            setChanged()
        }

    override val gauge get() = (massFlow / fullScale).coerceIn(0.0, 1.0)

    override val outputSignal get() = gauge * MAX_SIGNAL

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(FULL_SCALE, fullScale)
    }

    override fun loadCellData(tag: CompoundTag) {
        fullScale = tag.getDouble(FULL_SCALE)
    }

    companion object {
        const val DEFAULT_FULL_SCALE = 50.0
        const val MIN_FULL_SCALE = 0.1
        const val MAX_FULL_SCALE = 1000.0
        private const val FULL_SCALE = "fullScale"
    }
}

class FlowMeterCell(ci: CellCreateInfo, outputMap: MonopoleMap) : ScaledFlowCell(ci, null, outputMap) {
    init {
        maxMassFlow = Double.POSITIVE_INFINITY
    }

    override val opening get() = 1.0

    override fun updateLimit(dt: Double) { }
}

class FlowControllerCell(ci: CellCreateInfo, inputMap: MonopoleMap, outputMap: MonopoleMap) :
    ScaledFlowCell(ci, inputMap, outputMap)
{
    override val opening get() = (maxMassFlow / fullScale).coerceIn(0.0, 1.0)

    override fun updateLimit(dt: Double) {
        maxMassFlow = if (signals.isInputConnected) {
            map(signals.inputResistor.potential.coerceIn(0.0, MAX_SIGNAL), 0.0, MAX_SIGNAL, 0.0, fullScale)
        }
        else {
            fullScale
        }
    }
}

abstract class FlowDeviceBlock<C : FlowDeviceCell>(private val tooltipKeys: List<String>) :
    UprightHorizontalDirectionCellBlock<C>(eln2StandardBlockProperties().noOcclusion())
{
    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = if (pState.getValue(HorizontalDirectionalBlock.FACING).axis == Direction.Axis.Z) {
        SHAPE_ALONG_X
    }
    else {
        SHAPE_ALONG_Z
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        tooltipKeys.forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    companion object {
        private val SHAPE_ALONG_X = Shapes.box(0.0, 0.0, 0.1875, 1.0, 0.9375, 0.8125)
        private val SHAPE_ALONG_Z = Shapes.box(0.1875, 0.0, 0.0, 0.8125, 0.9375, 1.0)
    }
}

class SignalValveBlock : FlowDeviceBlock<SignalValveCell>(
    listOf("signal_valve.purpose", "signal_valve.invert", "flow_device.sides")
) {
    override fun getCellProvider() = Eln2FlowControl.SIGNAL_VALVE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = SignalValveBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        if (pHand != InteractionHand.MAIN_HAND || !pPlayer.getItemInHand(pHand).isEmpty) {
            return InteractionResult.PASS
        }

        val valve = pLevel.getBlockEntity(pPos) as? SignalValveBlockEntity
            ?: return InteractionResult.PASS

        if (!pLevel.isClientSide) {
            valve.invert(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }
}

class FlowMeterBlock : FlowDeviceBlock<FlowMeterCell>(
    listOf("flow_meter.purpose", "flow_device.scale", "flow_device.sides")
) {
    override fun getCellProvider() = Eln2FlowControl.FLOW_METER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FlowMeterBlockEntity(pPos, pState)
}

class FlowControllerBlock : FlowDeviceBlock<FlowControllerCell>(
    listOf("flow_controller.purpose", "flow_controller.signals", "flow_device.scale", "flow_device.sides")
) {
    override fun getCellProvider() = Eln2FlowControl.FLOW_CONTROLLER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FlowControllerBlockEntity(pPos, pState)
}

abstract class FlowDeviceBlockEntity<C : FlowDeviceCell>(pos: BlockPos, state: BlockState, type: BlockEntityType<*>) :
    CellBlockEntity<C>(pos, state, type),
    BulkPacketHandlerBlockEntity,
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    ComponentDisplay
{
    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    private val inletSide get() = findSide(Base6Direction3d.Left)
    private val outletSide get() = findSide(Base6Direction3d.Right)

    private val passage = FluidPassage(
        findSource = { findHandler(inletSide) },
        findDestination = { findHandler(outletSide) },
        findAmbientTemperature = { !cell.environmentData.ambientTemperature }
    )

    private val inletLazy = LazyOptional.of { passage.inlet }
    private val outletLazy = LazyOptional.of { passage.outlet }

    /**
     * The measured flow in mB/s.
     * */
    @ServerOnly
    private var volumeFlow = 0.0

    @ServerOnly
    private var sentState = StatePacket(0.0, 0.0)

    @ClientOnly
    var renderState = StatePacket(0.0, 0.0)
        private set

    private fun findSide(side: Base6Direction3d) =
        incrementFromForwardUp(facing.toHorizontalFacing(), Direction.UP, side)

    private fun findHandler(side: Direction): IFluidHandler? {
        val level = this.level!!
        val position = blockPos.relative(side)

        if (!level.isLoaded(position)) {
            return null
        }

        return level.getBlockEntity(position)
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, side.opposite)
            ?.resolve()
            ?.orElse(null)
    }

    @ServerOnly
    fun update(dt: Double) {
        val passed = passage.advance(cell.maxMassFlow * dt)

        cell.massFlow = smooth(cell.massFlow, passed.mass / dt)
        volumeFlow = smooth(volumeFlow, passed.volume / dt)

        val state = StatePacket(cell.gauge, cell.opening)

        if (!state.approxEq(sentState)) {
            sentState = state
            sendState()
        }
    }

    private fun smooth(average: Double, value: Double): Double {
        val result = average + (value - average) * SMOOTHING

        return if (value == 0.0 && result < MIN_FLOW) {
            0.0
        }
        else {
            result
        }
    }

    @ServerOnly
    private fun sendState() {
        sendBulkPacket(StatePacket::serialize, sentState)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendState()

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<StatePacket>(StatePacket::deserialize) {
            renderState = it
        }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            when (side) {
                inletSide -> inletLazy.cast()
                outletSide -> outletLazy.cast()
                else -> LazyOptional.empty()
            }
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        inletLazy.invalidate()
        outletLazy.invalidate()
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateRow("mass_flow", formatMassFlow(cell.massFlow))
        builder.translateRow("volume_flow", "%.1f mB/s".format(volumeFlow))
    }

    data class StatePacket(val gauge: Double, val opening: Double) {
        fun approxEq(other: StatePacket) =
            gauge.approxEq(other.gauge, TOLERANCE) && opening.approxEq(other.opening, TOLERANCE)

        companion object {
            fun serialize(packet: StatePacket, buffer: FriendlyByteBuf) {
                buffer.writeFloat(packet.gauge.toFloat())
                buffer.writeFloat(packet.opening.toFloat())
            }

            fun deserialize(buffer: FriendlyByteBuf) = StatePacket(
                buffer.readFloat().toDouble(),
                buffer.readFloat().toDouble()
            )
        }
    }

    companion object {
        private const val SMOOTHING = 0.15
        private const val MIN_FLOW = 1e-3
        private const val TOLERANCE = 0.005

        fun formatMassFlow(massFlow: Double) = "%.2f kg/s".format(massFlow)
    }
}

class SignalValveBlockEntity(pos: BlockPos, state: BlockState) :
    FlowDeviceBlockEntity<SignalValveCell>(pos, state, Eln2FlowControl.SIGNAL_VALVE_BLOCK_ENTITY.get())
{
    @ServerOnly
    fun invert(player: Player) {
        cell.inverted = !cell.inverted

        player.displayClientMessage(
            Component.translatable(
                if (cell.inverted) {
                    "waila.$MODID.signal_valve_opens_below"
                }
                else {
                    "waila.$MODID.signal_valve_opens_above"
                },
                Quantity(cell.threshold, VOLT).classify()
            ),
            true
        )

        level!!.playSound(null, blockPos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, 1.2f)
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.threshold

        cell.threshold += delta

        return cell.threshold != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        if (configValue.isPresent) {
            cell.threshold = configValue.unwrap()
        }

        context.player?.sendSystemMessage(
            Component.translatable("waila.$MODID.relay_threshold")
                .append(": ")
                .append(Quantity(cell.threshold, VOLT).classify())
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateQuantityRow("relay_threshold", Quantity(cell.threshold, VOLT))
        builder.signalInput(cell.signals.inputResistor.potential)
        builder.translateBoolean("signal_valve_open", cell.isOpen)
        builder.translateBoolean("relay_inverted", cell.inverted)
        super.submitDisplay(builder)
    }
}

abstract class ScaledFlowBlockEntity<C : ScaledFlowCell>(pos: BlockPos, state: BlockState, type: BlockEntityType<*>) :
    FlowDeviceBlockEntity<C>(pos, state, type)
{
    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.fullScale

        cell.fullScale = if (delta > 0.0) {
            SCALES.firstOrNull { it > previous } ?: previous
        }
        else {
            SCALES.lastOrNull { it < previous } ?: previous
        }

        return cell.fullScale != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        if (configValue.isPresent) {
            cell.fullScale = configValue.unwrap()
        }

        context.player?.sendSystemMessage(
            Component.translatable("waila.$MODID.flow_full_scale")
                .append(": ")
                .append(formatMassFlow(cell.fullScale))
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)
        builder.translateRow("flow_full_scale", formatMassFlow(cell.fullScale))
        builder.signalOutput(cell.outputSignal)
    }

    companion object {
        private val SCALES = doubleArrayOf(
            0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0
        )
    }
}

class FlowMeterBlockEntity(pos: BlockPos, state: BlockState) :
    ScaledFlowBlockEntity<FlowMeterCell>(pos, state, Eln2FlowControl.FLOW_METER_BLOCK_ENTITY.get())

class FlowControllerBlockEntity(pos: BlockPos, state: BlockState) :
    ScaledFlowBlockEntity<FlowControllerCell>(pos, state, Eln2FlowControl.FLOW_CONTROLLER_BLOCK_ENTITY.get())
{
    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateRow("flow_limit", formatMassFlow(cell.maxMassFlow))

        if (cell.signals.isInputConnected) {
            builder.signalInput(cell.signals.inputResistor.potential)
        }

        super.submitDisplay(builder)
    }
}

/**
 * @param pivotX The middle of the dial in pixels.
 * @param pivotZ The middle of the dial in pixels.
 * */
data class FlowDeviceModels(
    val body: PartialModel,
    val needle: PartialModel? = null,
    val stem: PartialModel? = null,
    val pivotX: Double = 8.0,
    val pivotZ: Double = 8.0
)

class FlowDeviceVisual(
    ctx: VisualizationContext,
    blockEntity: FlowDeviceBlockEntity<*>,
    partialTick: Float,
    private val models: FlowDeviceModels
) : AnimatedMachineVisual<FlowDeviceBlockEntity<*>>(ctx, blockEntity, partialTick) {
    private val body = createInstance(models.body)
    private val needle = models.needle?.let { createInstance(it) }
    private val stem = models.stem?.let { createInstance(it) }
    private val gauge = FramerateIndependentSmoother1d(GAUGE_SMOOTHING)
    private val opening = FramerateIndependentSmoother1d(OPENING_SMOOTHING)

    init {
        body.toMachineFrame().setChanged()
        pose()
    }

    override val facing: Direction
        get() = blockEntity.facing

    override fun spannedSections(): LongSet = LongOpenHashSet.of(SectionPos.asLong(pos))

    override fun pose() {
        if (needle != null) {
            gauge.update(blockEntity.renderState.gauge)

            needle.toMachineFrame()
                .translate(models.pivotX / 16.0, 0.0, models.pivotZ / 16.0)
                .rotateY((NEEDLE_SWEEP * (0.5 - gauge.value)).toFloat())
                .translate(-models.pivotX / 16.0, 0.0, -models.pivotZ / 16.0)
                .setChanged()
        }

        if (stem != null) {
            opening.update(blockEntity.renderState.opening)

            stem.toMachineFrame()
                .translate(0.0, opening.value * STEM_TRAVEL, 0.0)
                .setChanged()
        }
    }

    companion object {
        private const val GAUGE_SMOOTHING = 0.1
        private const val OPENING_SMOOTHING = 0.08
        private const val NEEDLE_SWEEP = 1.5 * PI
        private const val STEM_TRAVEL = 2.0 / 16.0
    }
}
