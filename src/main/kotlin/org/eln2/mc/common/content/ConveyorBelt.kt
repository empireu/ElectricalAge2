@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.Mth
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.kinetic.KineticDouble
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

//#region Model

data class ConveyorBeltOptions(
    val node: FrictionNodeDescription,
    val torquePerStack: Quantity<Torque>,
    val travelPerRevolution: Quantity<Distance>,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>
) {
    fun beltSpeed(angularVelocity: Double) =
        Quantity(angularVelocity / (2.0 * PI) * !travelPerRevolution, METER_PER_SECOND)
}

class ConveyorItem(val id: Int, var stack: ItemStack, var position: Double, var offset: Double) {
    var previousPosition = position
        private set

    var previousOffset = offset
        private set

    var lastMoveTick = Long.MIN_VALUE

    fun progress(isForward: Boolean) = if (isForward) {
        position
    }
    else {
        1.0 - position
    }

    fun moveTo(progress: Double, isForward: Boolean) {
        position = if (isForward) {
            progress
        }
        else {
            1.0 - progress
        }
    }

    fun approachOffset(target: Double, step: Double) {
        offset += (target - offset).coerceIn(-step, step)
    }

    fun rememberPosition() {
        previousPosition = position
        previousOffset = offset
    }

    companion object {
        private val NEXT_ID = AtomicInteger()

        fun create(stack: ItemStack, position: Double, offset: Double) =
            ConveyorItem(NEXT_ID.getAndIncrement(), stack, position, offset)
    }
}

/**
 * Holds the items on one belt, sorted by their position.
 * Positions range from 0 at the back of the belt to 1 at its front.
 * */
class ConveyorTrack {
    private val itemsInternal = ArrayList<ConveyorItem>()

    val items: List<ConveyorItem> get() = itemsInternal

    fun leading(isForward: Boolean) = if (isForward) {
        itemsInternal.lastOrNull()
    }
    else {
        itemsInternal.firstOrNull()
    }

    fun hasSpaceAt(position: Double) = itemsInternal.none {
        abs(it.position - position) < SPACING - SPACING_TOLERANCE
    }

    fun clearanceFromFront() = 1.0 - (itemsInternal.lastOrNull()?.position ?: 0.0)

    fun clearanceFromBack() = itemsInternal.firstOrNull()?.position ?: 1.0

    fun nearest(position: Double) = itemsInternal.minByOrNull { abs(it.position - position) }

    fun add(item: ConveyorItem) {
        val index = itemsInternal.indexOfFirst { it.position > item.position }

        if (index == -1) {
            itemsInternal.add(item)
        }
        else {
            itemsInternal.add(index, item)
        }
    }

    fun remove(item: ConveyorItem) {
        itemsInternal.remove(item)
    }

    fun clear() {
        itemsInternal.clear()
    }

    /**
     * Moves the items by [distance], which is negative if the belt runs backwards.
     * The leading item stops at [exitLimit], which is its progress towards the end it moves to.
     * Items that match the [diversion] stop in the middle of the belt and move to the side from there.
     * */
    fun advance(distance: Double, exitLimit: Double, tick: Long, diversion: ConveyorDiversion? = null) {
        val isForward = distance > 0.0
        val step = abs(distance)

        val sequence = if (isForward) {
            itemsInternal.asReversed()
        }
        else {
            itemsInternal
        }

        var limit = exitLimit

        for (item in sequence) {
            val progress = item.progress(isForward)

            if (item.lastMoveTick != tick) {
                item.lastMoveTick = tick

                val isDiverted = diversion != null &&
                    progress < CENTER + SPACING_TOLERANCE &&
                    diversion.accepts(item.stack)

                if (isDiverted && progress > CENTER - SPACING_TOLERANCE) {
                    val target = diversion!!.offset

                    if (item.offset * target <= 0.0 || abs(item.offset) < abs(target)) {
                        item.approachOffset(target, step)
                    }
                }
                else {
                    val stop = if (isDiverted) {
                        min(limit, CENTER)
                    }
                    else {
                        limit
                    }

                    item.moveTo(min(progress + step, max(stop, progress)), isForward)
                    item.approachOffset(0.0, step)
                }
            }

            limit = item.progress(isForward) - SPACING
        }
    }

    fun findDiverted(diversion: ConveyorDiversion) = itemsInternal.firstOrNull {
        abs(it.position - CENTER) < SPACING_TOLERANCE && diversion.accepts(it.stack)
    }

    companion object {
        const val SPACING = 1.0 / 3.0
        const val CAPACITY = 3
        const val CENTER = 0.5
        private const val SPACING_TOLERANCE = 1e-4
    }
}

/**
 * Describes which items leave the belt at its side, and how far they may move from its center line.
 * */
class ConveyorDiversion(val offset: Double, val accepts: (ItemStack) -> Boolean)

class ConveyorSnapshot(val entries: List<Entry>, val isExitBlocked: Boolean, val isSideBlocked: Boolean) {
    class Entry(val id: Int, val stack: ItemStack, val position: Float, val offset: Float)

    companion object {
        fun serialize(snapshot: ConveyorSnapshot, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(snapshot.isExitBlocked)
            buffer.writeBoolean(snapshot.isSideBlocked)

            buffer.writeCollection(snapshot.entries) { target, entry ->
                target.writeVarInt(entry.id)
                target.writeItem(entry.stack)
                target.writeFloat(entry.position)
                target.writeFloat(entry.offset)
            }
        }

        fun deserialize(buffer: FriendlyByteBuf): ConveyorSnapshot {
            val isExitBlocked = buffer.readBoolean()
            val isSideBlocked = buffer.readBoolean()

            val entries = buffer.readList {
                Entry(it.readVarInt(), it.readItem(), it.readFloat(), it.readFloat())
            }

            return ConveyorSnapshot(entries, isExitBlocked, isSideBlocked)
        }
    }
}

//#endregion

//#region Cell

class ConveyorBeltCell(ci: CellCreateInfo, val options: ConveyorBeltOptions) : Cell(ci), SidedKinetic<ConveyorBeltCell> {
    @SimObject
    val kinetic = ConveyorBeltKineticObject(this)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this, kinetic.node)

    @CrossThreadAccess @Volatile
    var stackCount = 0

    /**
     * Shafts connect at the sides of the belt, and other belts also at its ends.
     * */
    override fun getKineticSizeOnSide(side: Base6Direction3d, targetCell: Cell) = when (side) {
        Base6Direction3d.Left, Base6Direction3d.Right -> KineticSize.Standard

        Base6Direction3d.Front, Base6Direction3d.Back -> if (targetCell is ConveyorBeltCell) {
            KineticSize.Standard
        }
        else {
            null
        }

        else -> null
    }

    @Replicator
    fun replicator(target: ConveyorBeltBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val friction = options.node.frictionDescription
        val load = stackCount * !options.torquePerStack

        kinetic.node.coulombFriction = !friction.coulombFriction + load
        kinetic.node.staticFriction = !friction.staticThreshold + load
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? ConveyorBeltBlockEntity)?.serverTick(!options.beltSpeed(kinetic.node.angularVelocity) * dt)
    }
}

class ConveyorBeltKineticObject(cell: ConveyorBeltCell) : KineticObject<ConveyorBeltCell>(cell), PersistentObject {
    val node = KineticDouble()

    init {
        cell.options.node.applyTo(node)
        node.setSafeTorque(cell.options.maxTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    /**
     * Belts in one line and belts next to each other move the same way in the world.
     * A belt which meets the side of another one runs forwards if the other one does.
     * */
    override fun offerExtension(remote: KineticObject<*>): KineticExtension? {
        val direction = cell.locator.findDirActualSpecificFrameOrNull(remote.cell.locator)
            ?: return null

        if (remote.cell is ConveyorBeltCell) {
            val remoteDirection = remote.cell.locator.findDirActualSpecificFrameOrNull(cell.locator)
                ?: return null

            if (isAlongBelt(direction) != isAlongBelt(remoteDirection)) {
                return if (isAlongBelt(direction)) {
                    node.e1
                }
                else {
                    node.e2
                }
            }
        }

        return when (direction) {
            Base6Direction3d.Front, Base6Direction3d.Right -> node.e1
            Base6Direction3d.Back, Base6Direction3d.Left -> node.e2
            else -> null
        }
    }

    private fun isAlongBelt(direction: Base6Direction3d) =
        direction == Base6Direction3d.Front || direction == Base6Direction3d.Back

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

//#endregion

//#region Block

open class ConveyorBeltBlock : UprightHorizontalDirectionCellBlock<ConveyorBeltCell>() {
    init {
        @Suppress("LeakingThis")
        registerDefaultState(defaultBlockState().setValue(FRONT_END, true).setValue(BACK_END, true))
    }

    override val pipelikeMask get() = Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT

    override fun getCellProvider() = Eln2Kinetic.CONVEYOR_BELT_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState): BlockEntity = ConveyorBeltBlockEntity(pPos, pState)

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(FRONT_END, BACK_END)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState? {
        val state = super.getStateForPlacement(pContext)
            ?: return null

        val facing = state.getValue(HorizontalDirectionalBlock.FACING)
        val position = pContext.clickedPos

        return state
            .setValue(FRONT_END, !continuesInto(pContext.level.getBlockState(position.relative(facing)), facing))
            .setValue(BACK_END, !continuesInto(pContext.level.getBlockState(position.relative(facing.opposite)), facing))
    }

    @Deprecated("Deprecated in Java")
    override fun updateShape(
        pState: BlockState,
        pDirection: Direction,
        pNeighborState: BlockState,
        pLevel: LevelAccessor,
        pPos: BlockPos,
        pNeighborPos: BlockPos
    ): BlockState = when (pDirection) {
        pState.getValue(HorizontalDirectionalBlock.FACING) ->
            pState.setValue(FRONT_END, !continuesInto(pNeighborState, pDirection))

        pState.getValue(HorizontalDirectionalBlock.FACING).opposite ->
            pState.setValue(BACK_END, !continuesInto(pNeighborState, pDirection))

        else -> pState
    }

    private fun continuesInto(neighbor: BlockState, direction: Direction) =
        neighbor.block is ConveyorBeltBlock &&
            neighbor.getValue(HorizontalDirectionalBlock.FACING).axis == direction.axis

    @Deprecated("Deprecated in Java")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = if (pState.getValue(HorizontalDirectionalBlock.FACING).axis == Direction.Axis.Z) {
        SHAPE_ALONG_Z
    }
    else {
        SHAPE_ALONG_X
    }

    override fun stepOn(pLevel: Level, pPos: BlockPos, pState: BlockState, pEntity: Entity) {
        super.stepOn(pLevel, pPos, pState, pEntity)
        (pLevel.getBlockEntity(pPos) as? ConveyorBeltBlockEntity)?.carry(pEntity)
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
        if (!pPlayer.getItemInHand(pHand).isEmpty) {
            return InteractionResult.PASS
        }

        val blockEntity = pLevel.getBlockEntity(pPos) as? ConveyorBeltBlockEntity
            ?: return InteractionResult.PASS

        if (blockEntity.track.items.isEmpty()) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            blockEntity.giveNearestStack(pPlayer, pHit.location)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    @Deprecated("Deprecated in Java")
    override fun hasAnalogOutputSignal(pState: BlockState) = true

    @Deprecated("Deprecated in Java")
    override fun getAnalogOutputSignal(pState: BlockState, pLevel: Level, pPos: BlockPos): Int {
        val blockEntity = pLevel.getBlockEntity(pPos) as? ConveyorBeltBlockEntity
            ?: return 0

        return min(MAX_REDSTONE_LEVEL, blockEntity.track.items.size * MAX_REDSTONE_LEVEL / ConveyorTrack.CAPACITY)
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
            (pLevel.getBlockEntity(pPos) as? ConveyorBeltBlockEntity)?.dropContents()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.conveyor_belt.drive").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.conveyor_belt.ends").withStyle(ChatFormatting.GRAY))
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? ConveyorBeltBlockEntity)?.clientTick()
        }
    }

    companion object {
        val FRONT_END: BooleanProperty = BooleanProperty.create("front_end")
        val BACK_END: BooleanProperty = BooleanProperty.create("back_end")

        private const val SURFACE_HEIGHT_PIXELS = 10.95
        const val SURFACE_HEIGHT = SURFACE_HEIGHT_PIXELS / 16.0

        private const val MAX_REDSTONE_LEVEL = 15

        private val SHAPE_ALONG_Z = Shapes.or(
            box(0.0, 5.0, 0.0, 16.0, SURFACE_HEIGHT_PIXELS, 16.0),
            box(0.0, 0.0, 5.8, 16.0, 5.0, 10.2)
        )

        private val SHAPE_ALONG_X = Shapes.or(
            box(0.0, 5.0, 0.0, 16.0, SURFACE_HEIGHT_PIXELS, 16.0),
            box(5.8, 0.0, 0.0, 10.2, 5.0, 16.0)
        )
    }
}

open class ConveyorBeltBlockEntity(pos: BlockPos, state: BlockState, targetType: BlockEntityType<*>) :
    CellBlockEntity<ConveyorBeltCell>(pos, state, targetType),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    constructor(pos: BlockPos, state: BlockState) : this(pos, state, Eln2Kinetic.CONVEYOR_BELT_BLOCK_ENTITY.get())

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    val track = ConveyorTrack()

    var isExitBlocked = false
        private set

    var isSideBlocked = false
        private set

    /**
     * The side towards which the items accepted by [isDiverted] leave the belt, or null if it has no such exit.
     * */
    protected open val diversionSide: Direction? = null

    var beltSpeed = 0.0
        private set

    private var needsSync = false

    protected open fun isDiverted(stack: ItemStack) = false

    private fun diversion(openLimit: Double): ConveyorDiversion? {
        val side = diversionSide
            ?: return null

        val limit = if (isSideBlocked) {
            EDGE_STOP
        }
        else {
            openLimit
        }

        val direction = if (side == facing.clockWise) {
            1.0
        }
        else {
            -1.0
        }

        return ConveyorDiversion((limit - CENTER) * direction, this::isDiverted)
    }

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    //#region Item Access

    private inner class Inlet(private val position: Double, private val offset: Double) : IItemHandler {
        override fun getSlots() = 1

        override fun getStackInSlot(slot: Int): ItemStack = ItemStack.EMPTY

        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
            insert(position, offset, stack, simulate)

        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = ItemStack.EMPTY

        override fun getSlotLimit(slot: Int) = MAX_STACK_SIZE

        override fun isItemValid(slot: Int, stack: ItemStack) = true
    }

    private val topInlet = LazyOptional.of<IItemHandler> { Inlet(CENTER, 0.0) }
    private val frontInlet = LazyOptional.of<IItemHandler> { Inlet(1.0 - END_INLET_DISTANCE, 0.0) }
    private val backInlet = LazyOptional.of<IItemHandler> { Inlet(END_INLET_DISTANCE, 0.0) }
    private val rightInlet = LazyOptional.of<IItemHandler> { Inlet(CENTER, SIDE_INLET_OFFSET) }
    private val leftInlet = LazyOptional.of<IItemHandler> { Inlet(CENTER, -SIDE_INLET_OFFSET) }

    private val inlets
        get() = listOf(topInlet, frontInlet, backInlet, rightInlet, leftInlet)

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap != ForgeCapabilities.ITEM_HANDLER) {
            return super.getCapability(cap, side)
        }

        return when (side) {
            null, Direction.UP -> topInlet.cast()
            Direction.DOWN -> super.getCapability(cap, side)
            facing -> frontInlet.cast()
            facing.opposite -> backInlet.cast()
            facing.clockWise -> rightInlet.cast()
            else -> leftInlet.cast()
        }
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        inlets.forEach { it.invalidate() }
    }

    /**
     * Puts [stack] on the belt or merges it with the stack that is already there.
     * @return The items that didn't fit.
     * */
    @ServerOnly
    fun insert(position: Double, offset: Double, stack: ItemStack, simulate: Boolean): ItemStack {
        if (stack.isEmpty) {
            return ItemStack.EMPTY
        }

        val limit = min(stack.maxStackSize, MAX_STACK_SIZE)

        if (track.hasSpaceAt(position)) {
            if (!simulate) {
                track.add(ConveyorItem.create(ItemHandlerHelper.copyStackWithSize(stack, min(stack.count, limit)), position, offset))
                contentsChanged()
            }

            return ItemHandlerHelper.copyStackWithSize(stack, max(0, stack.count - limit))
        }

        val existing = track.nearest(position)

        if (existing == null || !ItemHandlerHelper.canItemStacksStack(existing.stack, stack)) {
            return stack
        }

        val accepted = min(stack.count, limit - existing.stack.count)

        if (accepted <= 0) {
            return stack
        }

        if (!simulate) {
            existing.stack.grow(accepted)
            contentsChanged()
        }

        return ItemHandlerHelper.copyStackWithSize(stack, stack.count - accepted)
    }

    @ServerOnly
    fun giveNearestStack(player: Player, location: Vec3) {
        val item = track.nearest(positionAlongBelt(location))
            ?: return

        track.remove(item)
        contentsChanged()
        ItemHandlerHelper.giveItemToPlayer(player, item.stack)
    }

    @ServerOnly
    fun dropContents() {
        val height = blockPos.y + ConveyorBeltBlock.SURFACE_HEIGHT

        track.items.forEach {
            Containers.dropItemStack(level!!, blockPos.x + 0.5, height, blockPos.z + 0.5, it.stack)
        }

        track.clear()
    }

    private fun contentsChanged() {
        needsSync = true
        cell.stackCount = track.items.size
        setChanged()
    }

    private fun positionAlongBelt(location: Vec3): Double {
        val relative = location.subtract(Vec3.atCenterOf(blockPos))

        return CENTER + relative.x * facing.stepX + relative.z * facing.stepZ
    }

    //#endregion

    //#region Movement

    private fun exitDirection(isForward: Boolean) = if (isForward) {
        facing
    }
    else {
        facing.opposite
    }

    protected fun beltAt(direction: Direction): ConveyorBeltBlockEntity? {
        val position = blockPos.relative(direction)

        if (!level!!.isLoaded(position)) {
            return null
        }

        return level!!.getBlockEntity(position) as? ConveyorBeltBlockEntity
    }

    private fun ConveyorBeltBlockEntity.isInLineWith(direction: Direction) = this.facing.axis == direction.axis

    /**
     * Gets the free distance on this belt for items that arrive while moving in the [direction].
     * */
    private fun entryClearance(direction: Direction) = if (direction == facing) {
        track.clearanceFromBack()
    }
    else {
        track.clearanceFromFront()
    }

    private fun exitLimit(isForward: Boolean, openLimit: Double): Double {
        val direction = exitDirection(isForward)
        val next = beltAt(direction)

        if (next != null && next.isInLineWith(direction)) {
            if (next.track.items.isEmpty()) {
                return openLimit
            }

            return min(openLimit, 1.0 + next.entryClearance(direction) - ConveyorTrack.SPACING)
        }

        return if (isExitBlocked) {
            EDGE_STOP
        }
        else {
            openLimit
        }
    }

    @ServerOnly
    open fun serverTick(distance: Double) {
        beltSpeed = distance

        if (track.items.isNotEmpty() && !distance.approxEq(0.0)) {
            val isForward = distance > 0.0
            val tick = level!!.gameTime

            releaseLeadingItem(isForward, abs(distance), tick)
            releaseDivertedItem(abs(distance), tick)
            track.advance(distance, exitLimit(isForward, 1.0), tick, diversion(1.0))
            level!!.blockEntityChanged(blockPos)
        }

        if (needsSync) {
            needsSync = false
            sendContents()
        }
    }

    private fun releaseLeadingItem(isForward: Boolean, step: Double, tick: Long) {
        val item = track.leading(isForward)
            ?: return

        val reached = if (item.lastMoveTick == tick) {
            item.progress(isForward)
        }
        else {
            item.progress(isForward) + step
        }

        val direction = exitDirection(isForward)

        val isBlocked = reached >= EDGE_STOP &&
            !handOver(item, direction, reached, isExitBlocked, tick) &&
            beltAt(direction)?.isInLineWith(direction) != true

        if (isExitBlocked != isBlocked) {
            isExitBlocked = isBlocked
            needsSync = true
        }
    }

    private fun releaseDivertedItem(step: Double, tick: Long) {
        val side = diversionSide
            ?: return

        val diversion = diversion(1.0)
            ?: return

        val item = track.findDiverted(diversion)
        val reached = CENTER + abs(item?.offset ?: 0.0) + step

        val isBlocked = item != null &&
            item.offset * diversion.offset > 0.0 &&
            reached >= EDGE_STOP &&
            !handOver(item, side, reached, isSideBlocked, tick)

        if (isSideBlocked != isBlocked) {
            isSideBlocked = isBlocked
            needsSync = true
        }
    }

    /**
     * Gives the [item] to whatever is next to the belt in the [direction].
     * @param reached How far the item gets in this tick, where 1 is the edge of the belt.
     * @return True, if the item was given away or can move on to the edge. False, if it must wait.
     * */
    private fun handOver(
        item: ConveyorItem,
        direction: Direction,
        reached: Double,
        wasBlocked: Boolean,
        tick: Long
    ): Boolean {
        val position = blockPos.relative(direction)

        if (!level!!.isLoaded(position)) {
            return false
        }

        val next = level!!.getBlockEntity(position)

        if (next is ConveyorBeltBlockEntity) {
            return if (next.isInLineWith(direction)) {
                moveOntoNextBelt(item, next, direction, reached - 1.0, tick)
            }
            else {
                moveOntoSideOfBelt(item, next, direction, reached, tick)
            }
        }

        val inventory = next
            ?.getCapability(ForgeCapabilities.ITEM_HANDLER, direction.opposite)
            ?.resolve()
            ?.orElse(null)
            ?: return dropOffTheEdge(item, direction, reached)

        if (wasBlocked && tick % INVENTORY_RETRY_INTERVAL != 0L) {
            return false
        }

        return moveIntoInventory(item, inventory)
    }

    private fun moveOntoNextBelt(
        item: ConveyorItem,
        next: ConveyorBeltBlockEntity,
        direction: Direction,
        overshoot: Double,
        tick: Long
    ): Boolean {
        val clearance = next.entryClearance(direction) - max(overshoot, 0.0)

        if (next.track.items.isNotEmpty() && clearance < ConveyorTrack.SPACING) {
            return false
        }

        if (overshoot < 0.0) {
            return true
        }

        item.moveTo(overshoot, direction == next.facing)

        item.offset = when {
            direction.axis != facing.axis -> 0.0
            next.facing == facing -> item.offset
            else -> -item.offset
        }

        transfer(item, next, tick)

        return true
    }

    private fun moveOntoSideOfBelt(
        item: ConveyorItem,
        next: ConveyorBeltBlockEntity,
        direction: Direction,
        reached: Double,
        tick: Long
    ): Boolean {
        if (!next.track.hasSpaceAt(CENTER)) {
            return false
        }

        if (reached < 1.0) {
            return true
        }

        item.position = CENTER

        item.offset = if (direction.opposite == next.facing.clockWise) {
            0.5
        }
        else {
            -0.5
        }

        transfer(item, next, tick)

        return true
    }

    private fun transfer(item: ConveyorItem, next: ConveyorBeltBlockEntity, tick: Long) {
        track.remove(item)
        item.lastMoveTick = tick
        next.track.add(item)
        next.contentsChanged()
        contentsChanged()
    }

    private fun moveIntoInventory(item: ConveyorItem, inventory: IItemHandler): Boolean {
        val remainder = ItemHandlerHelper.insertItemStacked(inventory, item.stack, false)

        if (remainder.isEmpty) {
            track.remove(item)
            contentsChanged()
            return true
        }

        if (remainder.count != item.stack.count) {
            item.stack = remainder.copy()
            contentsChanged()
        }

        return false
    }

    private fun dropOffTheEdge(item: ConveyorItem, direction: Direction, reached: Double): Boolean {
        val lateralOffset = if (direction.axis == facing.axis) {
            item.offset
        }
        else {
            0.0
        }

        val center = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, ConveyorBeltBlock.SURFACE_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(direction.normal).scale(DROP_DISTANCE))
            .add(Vec3.atLowerCornerOf(facing.clockWise.normal).scale(lateralOffset))

        if (!level!!.noCollision(AABB.ofSize(center.add(0.0, DROP_SIZE, 0.0), DROP_SIZE, DROP_SIZE, DROP_SIZE))) {
            return false
        }

        if (reached < 1.0) {
            return true
        }

        val velocity = Vec3.atLowerCornerOf(direction.normal).scale(abs(beltSpeed))
        val entity = ItemEntity(level!!, center.x, center.y, center.z, item.stack, velocity.x, 0.0, velocity.z)

        entity.setDefaultPickUpDelay()
        level!!.addFreshEntity(entity)
        track.remove(item)
        contentsChanged()

        return true
    }

    /**
     * Takes over the speed of the belt for the entities that stand on it, and picks up items.
     * */
    fun carry(entity: Entity) {
        if (entity is ItemEntity) {
            if (!level!!.isClientSide) {
                pickUp(entity)
            }

            return
        }

        if (beltSpeed.approxEq(0.0)) {
            return
        }

        val friction = if (entity is LivingEntity) {
            LIVING_FRICTION
        }
        else {
            OTHER_FRICTION
        }

        val push = beltSpeed * (1.0 - friction) / friction

        entity.deltaMovement = entity.deltaMovement.add(facing.stepX * push, 0.0, facing.stepZ * push)
    }

    @ServerOnly
    private fun pickUp(entity: ItemEntity) {
        if (!entity.isAlive) {
            return
        }

        val position = positionAlongBelt(entity.position()).coerceIn(0.0, 1.0)
        val remainder = insert(position, 0.0, entity.item, false)

        if (remainder.count == entity.item.count) {
            return
        }

        level!!.playSound(null, blockPos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.3f, 1.0f)

        if (remainder.isEmpty) {
            entity.discard()
        }
        else {
            entity.item = remainder
        }
    }

    //#endregion

    //#region Synchronization

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<ConveyorSnapshot>(ConveyorSnapshot::deserialize, this::loadContents)
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    private fun sendContents() {
        val entries = track.items.map {
            ConveyorSnapshot.Entry(it.id, it.stack.copy(), it.position.toFloat(), it.offset.toFloat())
        }

        sendBulkPacket(ConveyorSnapshot::serialize, ConveyorSnapshot(entries, isExitBlocked, isSideBlocked))
    }

    @ClientOnly
    private fun loadContents(snapshot: ConveyorSnapshot) {
        val known = track.items.associateBy { it.id }

        isExitBlocked = snapshot.isExitBlocked
        isSideBlocked = snapshot.isSideBlocked
        track.clear()

        snapshot.entries.forEach { entry ->
            val existing = known[entry.id]

            if (existing != null && abs(existing.position - entry.position) < SNAP_DISTANCE) {
                existing.stack = entry.stack
                track.add(existing)
            }
            else {
                track.add(ConveyorItem(entry.id, entry.stack, entry.position.toDouble(), entry.offset.toDouble()))
            }
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendContents()
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    fun clientTick() {
        val distance = !Eln2Kinetic.CONVEYOR_BELT_OPTIONS.beltSpeed(rotation.angularVelocity) * SECONDS_PER_TICK

        beltSpeed = distance

        if (track.items.isEmpty()) {
            return
        }

        track.items.forEach { it.rememberPosition() }

        if (!distance.approxEq(0.0)) {
            track.advance(
                distance,
                exitLimit(distance > 0.0, CLIENT_OPEN_LIMIT),
                level!!.gameTime,
                diversion(CLIENT_OPEN_LIMIT)
            )
        }
    }

    //#endregion

    override fun onCellAcquired() {
        cell.stackCount = track.items.size
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)

        val list = ListTag()

        track.items.forEach { item ->
            val itemTag = item.stack.save(CompoundTag())

            itemTag.putDouble(POSITION, item.position)
            itemTag.putDouble(OFFSET, item.offset)
            list.add(itemTag)
        }

        pTag.put(ITEMS, list)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        track.clear()

        pTag.getList(ITEMS, Tag.TAG_COMPOUND.toInt()).forEach {
            val itemTag = it as CompoundTag
            val stack = ItemStack.of(itemTag)

            if (!stack.isEmpty) {
                track.add(ConveyorItem.create(stack, itemTag.getDouble(POSITION), itemTag.getDouble(OFFSET)))
            }
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val speed = cell.kinetic.node.angularVelocity
        val torque = cell.kinetic.node.coulombFriction + cell.kinetic.node.viscousDamping * abs(speed)

        builder.translateRow("belt_speed", "%.2f m/s".format(abs(!cell.options.beltSpeed(speed))))
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityInput(Quantity<Power>(abs(torque * speed), WATT))
    }

    companion object {
        private const val ITEMS = "items"
        private const val POSITION = "position"
        private const val OFFSET = "offset"

        private const val MAX_STACK_SIZE = 64
        private const val CENTER = ConveyorTrack.CENTER
        private const val EDGE_STOP = 0.8
        private const val END_INLET_DISTANCE = 0.1
        private const val SIDE_INLET_OFFSET = 0.4
        private const val INVENTORY_RETRY_INTERVAL = 8L
        private const val DROP_DISTANCE = 0.7
        private const val DROP_SIZE = 0.25
        private const val SNAP_DISTANCE = 0.15
        private const val CLIENT_OPEN_LIMIT = 1.15
        private const val SECONDS_PER_TICK = 0.05
        private const val LIVING_FRICTION = 0.6 * 0.91
        private const val OTHER_FRICTION = 0.6 * 0.98
    }
}

//#endregion

//#region Rendering

open class ConveyorBeltRenderer(
    context: BlockEntityRendererProvider.Context
) : BlockEntityRenderer<ConveyorBeltBlockEntity> {
    protected val itemRenderer = context.itemRenderer

    override fun render(
        pBlockEntity: ConveyorBeltBlockEntity,
        pPartialTick: Float,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        val facing = pBlockEntity.facing
        val right = facing.clockWise

        pBlockEntity.track.items.forEach { item ->
            val along = Mth.lerp(pPartialTick.toDouble(), item.previousPosition, item.position) - 0.5
            val across = Mth.lerp(pPartialTick.toDouble(), item.previousOffset, item.offset)

            pPoseStack.pushPose()

            pPoseStack.translate(
                0.5 + facing.stepX * along + right.stepX * across,
                ConveyorBeltBlock.SURFACE_HEIGHT,
                0.5 + facing.stepZ * along + right.stepZ * across
            )

            pPoseStack.mulPose(Axis.YP.rotationDegrees(180.0f - facing.toYRot()))
            renderStack(pBlockEntity, item.stack, pPoseStack, pBuffer, pPackedLight, pPackedOverlay)
            pPoseStack.popPose()
        }
    }

    private fun renderStack(
        blockEntity: ConveyorBeltBlockEntity,
        stack: ItemStack,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        light: Int,
        overlay: Int
    ) {
        val model = itemRenderer.getModel(stack, blockEntity.level, null, 0)

        if (model.isGui3d) {
            poseStack.translate(0.0, BLOCK_SIZE * 0.25, 0.0)
            poseStack.scale(BLOCK_SIZE, BLOCK_SIZE, BLOCK_SIZE)
            itemRenderer.render(stack, ItemDisplayContext.FIXED, false, poseStack, buffer, light, overlay, model)
            return
        }

        val copies = when {
            stack.count > 32 -> 4
            stack.count > 16 -> 3
            stack.count > 1 -> 2
            else -> 1
        }

        repeat(copies) { index ->
            poseStack.pushPose()
            poseStack.translate(0.0, FLAT_SIZE / 16.0 * (index + 0.5), 0.0)
            poseStack.mulPose(Axis.YP.rotationDegrees(index * COPY_ROTATION))
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f))
            poseStack.scale(FLAT_SIZE, FLAT_SIZE, FLAT_SIZE)
            itemRenderer.render(stack, ItemDisplayContext.FIXED, false, poseStack, buffer, light, overlay, model)
            poseStack.popPose()
        }
    }

    companion object {
        private const val BLOCK_SIZE = 0.65f
        private const val FLAT_SIZE = 0.42f
        private const val COPY_ROTATION = 17.0f
    }
}

class ConveyorBeltBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: ConveyorBeltBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<ConveyorBeltBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)

    private val hasFrontEnd = blockState.getValue(ConveyorBeltBlock.FRONT_END)
    private val hasBackEnd = blockState.getValue(ConveyorBeltBlock.BACK_END)

    private val shaft = createInstance(FlwModels.CONVEYOR_BELT_SHAFT)

    private val ribs = createInstance(
        when {
            hasFrontEnd && hasBackEnd -> FlwModels.CONVEYOR_BELT_RIBS_SINGLE
            hasFrontEnd -> FlwModels.CONVEYOR_BELT_RIBS_FRONT
            hasBackEnd -> FlwModels.CONVEYOR_BELT_RIBS_BACK
            else -> FlwModels.CONVEYOR_BELT_RIBS_MIDDLE
        }
    )

    private val ends = listOfNotNull(
        END_DISTANCE.takeIf { hasFrontEnd },
        (1.0 - END_DISTANCE).takeIf { hasBackEnd }
    ).map { Pair(createInstance(FlwModels.CONVEYOR_BELT_RIBS_END), it) }

    private var posedAngle = Double.NaN

    override val facing: Direction
        get() = blockEntity.facing

    init {
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        result.add(SectionPos.asLong(pos))

        Direction.entries.forEach {
            result.add(SectionPos.asLong(pos.relative(it)))
        }

        return result
    }

    override fun pose() {
        val angle = rotation.update()

        if (angle == posedAngle) {
            return
        }

        posedAngle = angle

        val travel = Mth.positiveModulo(angle / (2.0 * PI), 1.0) * !Eln2Kinetic.CONVEYOR_BELT_OPTIONS.travelPerRevolution

        shaft.toMachineFrame()
            .translate(0.0, 0.5, 0.5)
            .rotateX(-angle.toFloat())
            .translate(0.0, -0.5, -0.5)
            .setChanged()

        ribs.toMachineFrame()
            .translate(0.0, 0.0, -travel)
            .setChanged()

        ends.forEach { (instance, distance) ->
            instance.toMachineFrame()
                .translate(0.0, 0.5, distance)
                .rotateX(-(travel / END_RADIUS).toFloat())
                .translate(0.0, -0.5, -0.5)
                .setChanged()
        }
    }

    companion object {
        private const val END_DISTANCE = 3.0 / 16.0
        private const val END_RADIUS = 8.0 / PI / 16.0
    }
}

//#endregion
