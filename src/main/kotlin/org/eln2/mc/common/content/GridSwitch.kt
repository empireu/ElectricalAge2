package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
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
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Chemistry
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
import org.eln2.mc.extensions.plus
import org.eln2.mc.extensions.times
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

//#region Arc

data class SwitchArcOptions(
    val electrodePotential: Quantity<Potential>,
    val potentialPerMeter: Quantity<Potential>,
    val growth: Double,
    val maxLength: Quantity<Distance>,
    val minCurrent: Quantity<Current>
)

class SwitchArc(val options: SwitchArcOptions) {
    var length = 0.0
        private set

    val isBurning get() = length > 0.0

    val potential get() = !options.electrodePotential + !options.potentialPerMeter * length

    fun strike(current: Double) {
        if (abs(current) >= !options.minCurrent) {
            length = INITIAL_LENGTH
        }
    }

    fun grow(current: Double, dt: Double) {
        if (abs(current) < !options.minCurrent) {
            extinguish()
        }
        else {
            length = min(length + options.growth * dt, !options.maxLength)
        }
    }

    fun extinguish() {
        length = 0.0
    }

    fun resistance(current: Double) = potential / max(abs(current), !options.minCurrent)

    companion object {
        private const val INITIAL_LENGTH = 0.01
    }
}

//#endregion

//#region Cell

data class GridSwitchOptions(
    val closedResistance: Quantity<Resistance>,
    val openResistance: Quantity<Resistance>,
    val arc: SwitchArcOptions,
    val contactHeatShare: Double,
    val breakdownPotential: Quantity<Potential>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
)

class GridSwitchObject(cell: GridSwitchCell, private val signalMap: MonopoleMap) :
    ElectricalObject<GridSwitchCell>(cell)
{
    val contacts = Resistor().also { it.resistance = !cell.options.openResistance }
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    var isRemoteControlled = false
        private set

    override fun offerPolar(remote: ElectricalObject<*>): ElectricalPin? = if (signalMap.evaluates(cell, remote.cell)) {
        signalResistor.positive
    }
    else {
        null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) = when (m0.terminal) {
        LEFT -> contacts.positive
        RIGHT -> contacts.negative
        else -> null
    }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(contacts)
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(signalResistor.negative)

        isRemoteControlled = connections.any { signalMap.evaluates(cell, it.cell) }
    }

    companion object {
        const val LEFT = 0
        const val RIGHT = 1
    }
}

class GridSwitchCell(
    ci: CellCreateInfo,
    private val signalMap: MonopoleMap,
    val options: GridSwitchOptions
) : Cell(ci), SidedElectrical<GridSwitchCell> {
    override val isExclusivelyGridConnected: Boolean
        get() = false

    @SimObject
    val electrical = GridSwitchObject(this, signalMap)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Node
    val grid = GridNode(this)

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.contacts, !options.breakdownPotential, !options.breakdownPotential)
    }

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        thermal.thermalBody.temperature
    }

    val arc = SwitchArc(options.arc)

    @CrossThreadAccess
    var isClosed = false
        private set

    private var bladePosition = 0.0
    private var isTouching = false

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    @OnServerThread
    fun toggle() = graph.runSuspended {
        if (electrical.isRemoteControlled) {
            false
        }
        else {
            isClosed = !isClosed
            setChanged()

            true
        }
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::simulationPost)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val current = electrical.contacts.current
        val heat = electrical.contacts.power * dt

        val heatShare = if (arc.isBurning) {
            options.contactHeatShare
        }
        else {
            1.0
        }

        thermal.thermalBody.energy += Quantity(heat * heatShare, JOULE)
        setChangedIf(!heat.approxEq(0.0))

        if (electrical.isRemoteControlled) {
            followSignal()
        }

        moveBlade(dt)
        updateContacts(current, dt)
    }

    private fun followSignal() {
        val signal = electrical.signalResistor.potential

        val threshold = if (isClosed) {
            OPENING_SIGNAL
        }
        else {
            CLOSING_SIGNAL
        }

        val shouldClose = signal > threshold

        if (shouldClose != isClosed) {
            isClosed = shouldClose
            setChanged()
        }
    }

    private fun moveBlade(dt: Double) {
        bladePosition = if (isClosed) {
            min(bladePosition + BLADE_SPEED * dt, 1.0)
        }
        else {
            max(bladePosition - BLADE_SPEED * dt, 0.0)
        }
    }

    private fun updateContacts(current: Double, dt: Double) {
        val wasTouching = isTouching

        isTouching = bladePosition >= 1.0

        if (isTouching) {
            arc.extinguish()
            electrical.contacts.updateResistance(!options.closedResistance)

            return
        }

        if (arc.isBurning) {
            arc.grow(current, dt)
        }
        else if (wasTouching) {
            arc.strike(current)
        }

        electrical.contacts.updateResistance(
            if (arc.isBurning) {
                arc.resistance(current)
            }
            else {
                !options.openResistance
            }
        )
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PoweredMachine)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putBoolean(IS_CLOSED, isClosed)
    }

    override fun loadCellData(tag: CompoundTag) {
        isClosed = tag.getBoolean(IS_CLOSED)
        isTouching = isClosed

        if (isClosed) {
            bladePosition = 1.0
            electrical.contacts.resistance = !options.closedResistance
        }
    }

    companion object {
        private const val IS_CLOSED = "isClosed"
        private const val CLOSING_SIGNAL = 0.55 * MAX_SIGNAL
        private const val OPENING_SIGNAL = 0.45 * MAX_SIGNAL
        private const val BLADE_SPEED = 2.5
    }
}

//#endregion

//#region Block

data class GridSwitchState(val isClosed: Boolean, val arcLength: Double) {
    val isArcing get() = arcLength > 0.0

    companion object {
        val EMPTY = GridSwitchState(false, 0.0)

        fun serialize(state: GridSwitchState, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(state.isClosed)
            buffer.writeFloat(state.arcLength.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = GridSwitchState(
            buffer.readBoolean(),
            buffer.readFloat().toDouble()
        )
    }
}

class GridSwitchBlock : LitCellMachineBlock<GridSwitchCell>(15) {
    override fun getCellProvider() = Eln2PowerDevices.GRID_SWITCH_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GridSwitchBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val options = Eln2PowerDevices.GRID_SWITCH_OPTIONS

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.grid_switch.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose", options.breakdownPotential.classify())
        line("control")
        line("arc")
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
            (pLevel.getBlockEntity(pPos) as? GridSwitchBlockEntity)?.toggle(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }
}

class GridSwitchBlockEntity(pos: BlockPos, state: BlockState) :
    GridCellBlockEntity<GridSwitchCell>(pos, state, Eln2PowerDevices.GRID_SWITCH_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<GridSwitchBlockEntity>,
    MachineBlockEntity,
    PoweredMachine,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private var sentState = GridSwitchState.EMPTY

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2PowerDevices.GRID_SWITCH_DELEGATE_MAP.value

    @ClientOnly
    var state = GridSwitchState.EMPTY
        private set

    @ClientOnly
    val arcs = ElectricArcs()

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Chemistry.BIRKELAND_EYDE_SOUND.get() }) {
        if (this.state.isArcing) {
            SoundInfo(pitch = SOUND_PITCH, volume = SOUND_VOLUME)
        }
        else {
            SoundInfo.QUIET
        }
    }

    override fun createTerminals() {
        fun terminal(x: Double, color: MyColor) = defineCellBoxTerminalBB(
            x, 25.0, 6.0,
            3.6, 3.6, 4.0,
            highlightColor = color,
            categories = listOf(GridMaterialCategory.PowerGrid)
        )

        terminal(0.0, MyColor.BLUE)
        terminal(28.4, MyColor.RED)
    }

    @ServerOnly
    fun toggle(player: Player) {
        if (hasCell && !cell.toggle()) {
            player.displayClientMessage(Component.translatable("waila.$MODID.grid_switch_remote"), true)
        }
    }

    @OnServerThread
    override fun update() {
        val state = GridSwitchState(cell.isClosed, cell.arc.length)

        if (state.isArcing) {
            hurtEntities()
        }

        if (blockState.getValue(BlockStateProperties.LIT) != state.isArcing) {
            level!!.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, state.isArcing))
        }

        if (state == sentState) {
            return
        }

        if (state.isClosed != sentState.isClosed) {
            level!!.playSound(
                null,
                blockPos,
                Eln2BasicComponents.SWITCH_SOUND.get(),
                SoundSource.BLOCKS,
                1.6f,
                0.5f
            )
        }

        sentState = state
        sendBulkPacket(GridSwitchState::serialize, state)
    }

    private fun hurtEntities() {
        val start = framePosition(0.0, HORN_BASE_Y, HORN_Z)
        val end = framePosition(FRAME_WIDTH, HORN_BASE_Y + ARC_REACH, HORN_Z)
        val area = AABB(start, end).inflate(DANGER_DISTANCE).move(blockPos)

        level!!.getEntitiesOfClass(LivingEntity::class.java, area).forEach {
            it.hurt(level!!.damageSources().lightningBolt(), ARC_DAMAGE)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(GridSwitchState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<GridSwitchState>(GridSwitchState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    override fun clientTick() {
        val time = level!!.gameTime

        sound.tick()
        arcs.removeExpired(time)

        if (state.isArcing) {
            arcs.add(ElectricArc(createArc(state.arcLength), ARC_THICKNESS, time, ARC_LIFETIME, ARC_SUBDIVISIONS))
        }
    }

    @ClientOnly
    private fun createArc(length: Double): List<Vec3> {
        val climb = (length / CLIMBING_LENGTH).coerceIn(0.0, 1.0)
        val height = HORN_BASE_Y + HORN_HEIGHT * climb
        val spread = HORN_SPREAD * climb * climb
        val right = HORN_BASE_RIGHT + spread
        val left = HORN_BASE_LEFT - spread
        val width = right - left
        val slack = length * PIXELS_PER_BLOCK
        val bow = (0.5 * sqrt(max(slack * slack - width * width, 0.0))).coerceAtMost(MAX_BOW)

        return List(ARC_POINTS) {
            val share = it.toDouble() / (ARC_POINTS - 1)

            framePosition(left + width * share, height + bow * 4.0 * share * (1.0 - share), HORN_Z)
        }
    }

    private fun framePosition(x: Double, y: Double, z: Double): Vec3 {
        val right = Vec3.atLowerCornerOf(representativeFacing.clockWise.normal)
        val back = Vec3.atLowerCornerOf(representativeFacing.normal)

        return Vec3(0.5, y / PIXELS_PER_BLOCK, 0.5) +
            right * ((x - BLOCK_CENTER) / PIXELS_PER_BLOCK) +
            back * ((BLOCK_CENTER - z) / PIXELS_PER_BLOCK)
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).inflate(RENDER_RADIUS)

    override fun submitDisplay(builder: ComponentDisplayList) {
        val contacts = cell.electrical.contacts

        val status = when {
            cell.arc.isBurning -> "arc"
            cell.isClosed -> "closed"
            else -> "open"
        }

        builder.add(Component.translatable("waila.$MODID.grid_switch_state.$status"))
        builder.quantity(contacts.readouts.potential)
        builder.quantity(contacts.readouts.current)
        builder.quantity(cell.thermal.thermalBody.temperature)

        if (cell.electrical.isRemoteControlled) {
            builder.signalInput(cell.electrical.signalResistor.potential)
        }
    }

    companion object {
        private const val PIXELS_PER_BLOCK = 16.0
        private const val BLOCK_CENTER = 8.0
        private const val FRAME_WIDTH = 32.0

        // The shape of the horns in the model:
        private const val HORN_BASE_LEFT = 9.5
        private const val HORN_BASE_RIGHT = 22.5
        private const val HORN_BASE_Y = 27.5
        private const val HORN_HEIGHT = 18.0
        private const val HORN_SPREAD = 6.5
        private const val HORN_Z = 4.0

        private const val CLIMBING_LENGTH = 2.2
        private const val MAX_BOW = 28.0
        private const val ARC_POINTS = 9
        private const val ARC_THICKNESS = 0.045
        private const val ARC_LIFETIME = 2
        private const val ARC_SUBDIVISIONS = 2
        private const val ARC_REACH = 36.0
        private const val ARC_DAMAGE = 4.0f
        private const val DANGER_DISTANCE = 1.0
        private const val SOUND_PITCH = 0.7
        private const val SOUND_VOLUME = 1.4
        private const val RENDER_RADIUS = 4.0
    }
}

class GridSwitchBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: GridSwitchBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<GridSwitchBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))
    private val blade = createInstance(FlwModels.GRID_SWITCH_BLADE)
    private val closedLamp = createEffect(ctx, FlwModels.GRID_SWITCH_CLOSED_LAMP, FlwMaterials.GLOWING)
    private val openLamp = createEffect(ctx, FlwModels.GRID_SWITCH_OPEN_LAMP, FlwMaterials.GLOWING)
    private val angle = FramerateIndependentSmoother1d(BLADE_SMOOTHING)

    init {
        createInstance(FlwModels.GRID_SWITCH_BODY).toLiftedFrame().setChanged()
        closedLamp.toLiftedFrame().setChanged()
        openLamp.toLiftedFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toLiftedFrame() = this.toMachineFrame().translate(0.0, 1.0, 0.0)

    private fun TransformedInstance.shine(isShining: Boolean) {
        val level = if (isShining) {
            BRIGHT_LAMP
        }
        else {
            DARK_LAMP
        }

        this.color(level, level, level, 0xFF).setChanged()
    }

    override fun pose() {
        val state = blockEntity.state

        angle.update(
            if (state.isClosed) {
                0.0
            }
            else {
                OPEN_ANGLE
            }
        )

        blade.setIdentityTransform()
            .toLiftedFrame()
            .translate(HINGE_X, HINGE_Y, 0.0)
            .rotateZ(angle.value.toFloat())
            .translate(-HINGE_X, -HINGE_Y, 0.0)
            .setChanged()

        closedLamp.shine(state.isClosed)
        openLamp.shine(!state.isClosed)
        arcs.pose(blockEntity.arcs.active, level.gameTime)
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
        closedLamp.delete()
        openLamp.delete()
    }

    companion object {
        private const val BLADE_SMOOTHING = 0.12
        private const val OPEN_ANGLE = 1.25
        private const val HINGE_X = 5.5 / 16.0
        private const val HINGE_Y = (28.0 - 16.0) / 16.0
        private const val BRIGHT_LAMP = 0xFF
        private const val DARK_LAMP = 0x38
    }
}

//#endregion
