package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.processing.LitCellMachineBlock
import org.eln2.mc.common.content.processing.MachineBlockEntity
import org.eln2.mc.common.content.processing.MachineSound
import org.eln2.mc.common.content.processing.createEffect
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

//#region Cell

data class GridConverterOptions(
    val rating: GridConverterRating,
    val lowBreakdownPotential: Quantity<Potential>,
    val highBreakdownPotential: Quantity<Potential>,
    val limitingTemperature: Quantity<Temperature>,
    val maxTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
) {
    fun thermalLimit(temperature: Quantity<Temperature>) =
        map(!temperature, !limitingTemperature, !maxTemperature, 1.0, 0.0).coerceIn(0.0, 1.0)
}

class GridConverterObject(
    cell: GridConverterCell,
    private val signalMap: MonopoleMap
) : ElectricalObject<GridConverterCell>(cell), PersistentObject {
    val regulator = GridConverterRegulator(cell.options.rating)
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    var isRemoteControlled = false
        private set

    val command: Double
        get() = if (isRemoteControlled) {
            (signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }
        else {
            1.0
        }

    override fun offerPolar(remote: ElectricalObject<*>): ElectricalPin? = if (signalMap.evaluates(cell, remote.cell)) {
        signalResistor.positive
    }
    else {
        null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) = when (m0.terminal) {
        LOW_NEGATIVE -> regulator.negativePin(regulator.low)
        LOW_POSITIVE -> regulator.positivePin(regulator.low)
        HIGH_NEGATIVE -> regulator.negativePin(regulator.high)
        HIGH_POSITIVE -> regulator.positivePin(regulator.high)
        else -> null
    }

    override fun addComponents(circuit: ElectricalComponentSet) {
        regulator.addComponents(circuit)
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        regulator.connectComponents(map)
        map.ground(signalResistor.negative)

        isRemoteControlled = connections.any { signalMap.evaluates(cell, it.cell) }
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.putBoolean(IS_STEPPING_DOWN, regulator.mode == GridConverterMode.StepDown)
        it.putDouble(ENERGY_BUFFER, regulator.energyBuffer)
        it.putDouble(LOW_POTENTIAL, regulator.low.setPotential)
        it.putDouble(HIGH_POTENTIAL, regulator.high.setPotential)
        it.put(INPUT_CAPACITOR, regulator.input.capacitor.saveNbt())
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        val mode = if (tag.getBoolean(IS_STEPPING_DOWN)) {
            GridConverterMode.StepDown
        }
        else {
            GridConverterMode.StepUp
        }

        regulator.restore(mode, tag.getDouble(ENERGY_BUFFER))
        regulator.low.setPotential = tag.getDouble(LOW_POTENTIAL)
        regulator.high.setPotential = tag.getDouble(HIGH_POTENTIAL)
        regulator.input.capacitor.loadNbt(tag.getCompound(INPUT_CAPACITOR))
    }

    companion object {
        const val LOW_NEGATIVE = 0
        const val LOW_POSITIVE = 1
        const val HIGH_NEGATIVE = 2
        const val HIGH_POSITIVE = 3

        private const val IS_STEPPING_DOWN = "isSteppingDown"
        private const val ENERGY_BUFFER = "energyBuffer"
        private const val LOW_POTENTIAL = "lowPotential"
        private const val HIGH_POTENTIAL = "highPotential"
        private const val INPUT_CAPACITOR = "inputCapacitor"
    }
}

class GridConverterCell(
    ci: CellCreateInfo,
    private val signalMap: MonopoleMap,
    val options: GridConverterOptions
) : Cell(ci), SidedElectrical<GridConverterCell> {
    override val isExclusivelyGridConnected: Boolean
        get() = false

    @SimObject
    val electrical = GridConverterObject(this, signalMap)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Node
    val grid = GridNode(this)

    val regulator get() = electrical.regulator

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        for ((port, limit) in listOf(
            regulator.low to !options.lowBreakdownPotential,
            regulator.high to !options.highBreakdownPotential
        )) {
            it.addPort(port.consumer, limit, limit)
            it.addPort(port.source, limit, limit)
        }
    }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    @OnServerThread
    fun switchMode() {
        graph.runSuspended {
            val dischargedEnergy = regulator.switchMode()

            thermal.thermalBody.energy += Quantity(dischargedEnergy, JOULE)
            graph.buildSolver()
        }

        setChanged()
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        regulator.prepare(electrical.command, options.thermalLimit(thermal.thermalBody.temperature), dt)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val heat = regulator.settle(dt)

        thermal.thermalBody.energy += Quantity(heat, JOULE)
        setChangedIf(!heat.approxEq(0.0))
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PoweredMachine)?.update()
    }
}

//#endregion

//#region Block

data class GridConverterState(val mode: GridConverterMode, val isEnergized: Boolean, val load: Double) {
    fun isCloseTo(other: GridConverterState) = mode == other.mode &&
        isEnergized == other.isEnergized &&
        load.approxEq(other.load, LOAD_TOLERANCE)

    companion object {
        private const val LOAD_TOLERANCE = 0.02

        val EMPTY = GridConverterState(GridConverterMode.StepUp, false, 0.0)

        fun serialize(state: GridConverterState, buffer: FriendlyByteBuf) {
            buffer.writeEnum(state.mode)
            buffer.writeBoolean(state.isEnergized)
            buffer.writeFloat(state.load.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = GridConverterState(
            buffer.readEnum(GridConverterMode::class.java),
            buffer.readBoolean(),
            buffer.readFloat().toDouble()
        )
    }
}

class GridConverterBlock : LitCellMachineBlock<GridConverterCell>(9) {
    override fun getCellProvider() = Eln2PowerDevices.GRID_CONVERTER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GridConverterBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val rating = Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.grid_converter.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose")
        line("rating", Quantity(rating.power, WATT).classify(), Quantity(rating.high.maxPotential, VOLT).classify())
        line("sides")
        line("settings")
        line("signal")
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
        if (pHand != InteractionHand.MAIN_HAND || !pPlayer.mainHandItem.isEmpty) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? GridConverterBlockEntity)?.switchMode(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }
}

class GridConverterBlockEntity(pos: BlockPos, state: BlockState) :
    GridCellBlockEntity<GridConverterCell>(pos, state, Eln2PowerDevices.GRID_CONVERTER_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<GridConverterBlockEntity>,
    MachineBlockEntity,
    PoweredMachine,
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private var sentState = GridConverterState.EMPTY

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2PowerDevices.GRID_CONVERTER_DELEGATE_MAP.value

    @ClientOnly
    var state = GridConverterState.EMPTY
        private set

    @ClientOnly
    private val sound = MachineSound(this, { Eln2PowerDevices.POWER_ELECTROMAGNETIC_SOUND.get() }) {
        SoundInfo.electromagnetic(this.state.load, 1.0, SOUND_PITCH, SOUND_PITCH_RANGE)
    }

    override fun createTerminals() {
        val categories = listOf(GridMaterialCategory.PowerGrid)

        fun lowTerminal(z: Double, color: MyColor) = defineCellBoxTerminalBB(
            0.0, 7.6, z - 1.7,
            1.4, 3.6, 3.4,
            highlightColor = color,
            categories = categories
        )

        fun highTerminal(x: Double, color: MyColor) = defineCellBoxTerminalBB(
            x - 2.6, 43.8, -10.6,
            5.2, 4.0, 5.2,
            highlightColor = color,
            categories = categories
        )

        lowTerminal(4.5, MyColor.BLUE)
        lowTerminal(11.5, MyColor.RED)
        highTerminal(8.0, MyColor.BLUE)
        highTerminal(24.0, MyColor.RED)
    }

    @ServerOnly
    fun switchMode(player: Player) {
        if (!hasCell) {
            return
        }

        cell.switchMode()

        level!!.playSound(
            null,
            blockPos,
            Eln2BasicComponents.SWITCH_SOUND.get(),
            SoundSource.BLOCKS,
            1.3f,
            0.6f
        )

        player.displayClientMessage(describe(cell.regulator.mode), true)
    }

    private fun describe(mode: GridConverterMode) =
        Component.translatable("waila.$MODID.grid_converter_mode.${mode.translationKey}")

    private fun portAt(position: BlockPos) = if (position.y > blockPos.y) {
        cell.regulator.high
    }
    else {
        cell.regulator.low
    }

    private fun labelKey(port: GridConverterPort) = if (port === cell.regulator.low) {
        "low_side_potential"
    }
    else {
        "high_side_potential"
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        if (!hasCell) {
            return false
        }

        val port = portAt(getPlayerPOVHitResult(player.level(), player).blockPos)
        val previous = port.setPotential

        val step = if (port === cell.regulator.low) {
            LOW_STEP
        }
        else {
            HIGH_STEP
        }

        port.setPotential = previous + delta * step
        cell.setChanged()

        return !port.setPotential.approxEq(previous)
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        val player = context.player
            ?: return

        if (!hasCell) {
            return
        }

        val port = portAt(context.clickedPos)

        if (configValue.isPresent) {
            port.setPotential = !UnitPreferences.interpret<Potential>(player, configValue.unwrap())
            cell.setChanged()
        }

        player.sendSystemMessage(
            Component.translatable("waila.$MODID.${labelKey(port)}")
                .append(": ")
                .append(UnitPreferences.classify(player, Quantity(port.setPotential, VOLT)))
        )
    }

    @OnServerThread
    override fun update() {
        val isEnergized = isEnergized()

        if (blockState.getValue(BlockStateProperties.LIT) != isEnergized) {
            level!!.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isEnergized))
        }

        val regulator = cell.regulator
        val load = (regulator.outputPower / regulator.rating.power).coerceIn(0.0, 1.0)
        val state = GridConverterState(regulator.mode, isEnergized, load)

        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(GridConverterState::serialize, state)
        }
    }

    private fun isEnergized(): Boolean {
        val regulator = cell.regulator

        val threshold = if (blockState.getValue(BlockStateProperties.LIT)) {
            LIT_INPUT
        }
        else {
            GridConverterRegulator.EMPTY_INPUT
        }

        return regulator.status != GridConverterStatus.SwitchedOff &&
            regulator.inputPotential > regulator.input.setPotential * threshold
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(GridConverterState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<GridConverterState>(GridConverterState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    override fun clientTick() = sound.tick()

    override fun submitDisplay(builder: ComponentDisplayList) {
        val regulator = cell.regulator

        builder.add(describe(regulator.mode))
        builder.add(Component.translatable("waila.$MODID.grid_converter_status.${regulator.status.translationKey}"))
        builder.translateQuantityRow(labelKey(regulator.low), Quantity(regulator.low.setPotential, VOLT))
        builder.translateQuantityRow(labelKey(regulator.high), Quantity(regulator.high.setPotential, VOLT))
        builder.quantityInput(Quantity(regulator.inputPotential, VOLT))
        builder.quantityInput(Quantity(max(regulator.inputPower, 0.0), WATT))
        builder.quantityOutput(Quantity(regulator.outputPotential, VOLT))
        builder.quantityOutput(Quantity(max(regulator.outputPower, 0.0), WATT))
        builder.quantity(cell.thermal.thermalBody.temperature)

        if (cell.electrical.isRemoteControlled) {
            builder.signalInput(cell.electrical.signalResistor.potential)
        }
    }

    companion object {
        private const val LOW_STEP = 5.0
        private const val HIGH_STEP = 100.0
        private const val LIT_INPUT = 0.5
        private const val SOUND_PITCH = 0.55
        private const val SOUND_PITCH_RANGE = 0.5
    }
}

class GridConverterBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: GridConverterBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<GridConverterBlockEntity>(ctx, blockEntity, partialTick) {
    private val glow = createEffect(ctx, FlwModels.GRID_CONVERTER_GLOW, FlwMaterials.GLOWING)
    private val stepUpLamp = createEffect(ctx, FlwModels.GRID_CONVERTER_STEP_UP_LAMP, FlwMaterials.GLOWING)
    private val stepDownLamp = createEffect(ctx, FlwModels.GRID_CONVERTER_STEP_DOWN_LAMP, FlwMaterials.GLOWING)
    private val glass = createEffect(ctx, FlwModels.GRID_CONVERTER_GLASS, FlwMaterials.GLASS)
    private val effects = listOf(glow, stepUpLamp, stepDownLamp, glass)
    private val load = FramerateIndependentSmoother1d(LOAD_SMOOTHING)

    init {
        createInstance(FlwModels.GRID_CONVERTER_BODY).toLiftedFrame().setChanged()
        effects.forEach { it.toLiftedFrame().setChanged() }
        pose()
    }

    private fun TransformedInstance.toLiftedFrame() = this.toMachineFrame().translate(0.0, 1.0, 0.0)

    private fun TransformedInstance.shine(brightness: Double) {
        val level = (brightness.coerceIn(0.0, 1.0) * 255.0).toInt()

        this.color(level, level, level, 0xFF).setChanged()
    }

    override fun pose() {
        val state = blockEntity.state

        load.update(state.load)

        val glowBrightness = if (state.isEnergized) {
            IDLE_GLOW + LOAD_GLOW * sqrt(load.value.coerceIn(0.0, 1.0)) * (1.0 - FLICKER * Random.nextDouble())
        }
        else {
            DARK_GLOW
        }

        fun lampBrightness(mode: GridConverterMode) = if (state.isEnergized && state.mode == mode) {
            1.0
        }
        else {
            DARK_LAMP
        }

        glow.shine(glowBrightness)
        stepUpLamp.shine(lampBrightness(GridConverterMode.StepUp))
        stepDownLamp.shine(lampBrightness(GridConverterMode.StepDown))
    }

    override fun _delete() {
        super._delete()
        effects.forEach { it.delete() }
    }

    companion object {
        private const val LOAD_SMOOTHING = 0.5
        private const val IDLE_GLOW = 0.4
        private const val LOAD_GLOW = 0.6
        private const val FLICKER = 0.12
        private const val DARK_GLOW = 0.1
        private const val DARK_LAMP = 0.25
    }
}

//#endregion
