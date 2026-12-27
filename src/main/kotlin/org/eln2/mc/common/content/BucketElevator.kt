@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.AutomationItemHandler
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

/**
 * @param itemMass The mass that is lifted for each item.
 * */
data class BucketElevatorOptions(
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val travelPerRevolution: Quantity<Distance>,
    val itemMass: Quantity<Mass>,
    val efficiency: Double,
    val maxHeight: Int
) {
    val travelPerRadian get() = !travelPerRevolution / (2.0 * PI)

    fun liftingTorque(itemCount: Int) = itemCount * !itemMass * GRAVITY * travelPerRadian / efficiency

    companion object {
        private const val GRAVITY = 9.81
    }
}

/**
 * The buckets that move up. Bucket 0 is the lowest one.
 * All of them move together by one place when the [phase] reaches 1.
 * */
class BucketChain {
    private val stacksInternal = ArrayList<ItemStack>()

    val stacks: List<ItemStack> get() = stacksInternal

    var phase = 0.0
        private set

    val size get() = stacksInternal.size

    val itemCount get() = stacksInternal.sumOf { it.count }

    fun heightOf(index: Int, phase: Double) = (index + phase) * SPACING

    /**
     * Changes the number of buckets.
     * @return The contents of the buckets that were removed.
     * */
    fun resize(size: Int): List<ItemStack> {
        val removed = stacksInternal.drop(size).filter { !it.isEmpty }

        while (stacksInternal.size > size) {
            stacksInternal.removeLast()
        }

        while (stacksInternal.size < size) {
            stacksInternal.add(ItemStack.EMPTY)
        }

        return removed
    }

    fun peekTop(): ItemStack = stacksInternal.lastOrNull() ?: ItemStack.EMPTY

    fun setTop(stack: ItemStack) {
        stacksInternal[stacksInternal.lastIndex] = stack
    }

    fun advance(distance: Double) {
        phase = min(1.0, phase + distance / SPACING)
    }

    fun shift(loaded: ItemStack) {
        if (stacksInternal.isNotEmpty()) {
            stacksInternal.removeLast()
            stacksInternal.add(0, loaded)
        }

        phase = 0.0
    }

    fun load(stacks: List<ItemStack>, phase: Double) {
        stacksInternal.clear()
        stacksInternal.addAll(stacks)
        this.phase = phase
    }

    companion object {
        const val SPACING = 0.5
    }
}

//#region Cell

class BucketElevatorCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val options: BucketElevatorOptions
) : Cell(ci), SidedKineticMapped<BucketElevatorCell> {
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

    @CrossThreadAccess @Volatile
    var liftedItemCount = 0

    val loadTorque
        get() = options.liftingTorque(liftedItemCount)

    @Replicator
    fun replicator(target: BucketElevatorBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val friction = options.node.frictionDescription

        kinetic.node.coulombFriction = !friction.coulombFriction + loadTorque
        kinetic.node.staticFriction = !friction.staticThreshold + loadTorque
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val distance = abs(kinetic.node.angularVelocity) * options.travelPerRadian * dt

        (container as? BucketElevatorBlockEntity)?.serverTick(distance)
    }
}

//#endregion

//#region Blocks

class BucketElevatorFrameBlock : Block(
    BlockBehaviour.Properties.copy(Blocks.IRON_BARS)
        .strength(2.0f, 6.0f)
        .noOcclusion()
        .requiresCorrectToolForDrops()
) {
    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = extend(pLevel, pPos, pPlayer, pHand)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.bucket_elevator_frame.use").withStyle(ChatFormatting.GRAY))
    }

    companion object {
        /**
         * Puts the frame that the player holds on top of the elevator that contains the [position].
         * */
        fun extend(level: Level, position: BlockPos, player: Player, hand: InteractionHand): InteractionResult {
            val stack = player.getItemInHand(hand)
            val block = Eln2Kinetic.BUCKET_ELEVATOR_FRAME_BLOCK.block.get()

            if (!stack.`is`(Eln2Kinetic.BUCKET_ELEVATOR_FRAME_BLOCK.item.get())) {
                return InteractionResult.PASS
            }

            val base = position.mutable()

            while (level.getBlockState(base).`is`(block)) {
                base.move(Direction.DOWN)
            }

            val top = position.above().mutable()

            while (level.getBlockState(top).`is`(block)) {
                top.move(Direction.UP)
            }

            if (top.y - base.y > Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS.maxHeight) {
                return InteractionResult.PASS
            }

            if (level.isOutsideBuildHeight(top) || !level.getBlockState(top).canBeReplaced()) {
                return InteractionResult.PASS
            }

            if (!player.mayUseItemAt(top, Direction.UP, stack)) {
                return InteractionResult.PASS
            }

            if (!level.isClientSide) {
                val state = block.defaultBlockState()
                val sound = state.soundType

                level.setBlockAndUpdate(top, state)
                level.playSound(null, top, sound.placeSound, SoundSource.BLOCKS, 1.0f, sound.pitch * 0.8f)

                if (!player.abilities.instabuild) {
                    stack.shrink(1)
                }
            }

            return InteractionResult.sidedSuccess(level.isClientSide)
        }
    }
}

class BucketElevatorBlock : UprightHorizontalDirectionCellBlock<BucketElevatorCell>() {
    override val pipelikeMask get() = Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT

    override fun getCellProvider() = Eln2Kinetic.BUCKET_ELEVATOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = BucketElevatorBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.bucket_elevator.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.bucket_elevator.drive").withStyle(ChatFormatting.GRAY))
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
            (blockEntity as? BucketElevatorBlockEntity)?.clientTick()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = BucketElevatorFrameBlock.extend(pLevel, pPos, pPlayer, pHand)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? BucketElevatorBlockEntity)?.dropContents()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

//#endregion

//#region Block Entity

class BucketElevatorSnapshot(val stacks: List<ItemStack>, val phase: Float) {
    companion object {
        fun serialize(snapshot: BucketElevatorSnapshot, buffer: FriendlyByteBuf) {
            buffer.writeFloat(snapshot.phase)
            buffer.writeCollection(snapshot.stacks) { target, stack -> target.writeItem(stack) }
        }

        fun deserialize(buffer: FriendlyByteBuf): BucketElevatorSnapshot {
            val phase = buffer.readFloat()

            return BucketElevatorSnapshot(buffer.readList { it.readItem() }, phase)
        }
    }
}

/**
 * Tells the client that all buckets moved up by one place, and what the lowest one contains now.
 * */
class BucketElevatorShift(val loaded: ItemStack) {
    companion object {
        fun serialize(shift: BucketElevatorShift, buffer: FriendlyByteBuf) {
            buffer.writeItem(shift.loaded)
        }

        fun deserialize(buffer: FriendlyByteBuf) = BucketElevatorShift(buffer.readItem())
    }
}

class BucketElevatorBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<BucketElevatorCell>(pos, state, Eln2Kinetic.BUCKET_ELEVATOR_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    enum class Status(val translationKey: String) {
        NoFrame("no_frame"),
        Stopped("stopped"),
        Blocked("blocked"),
        Working("working");
    }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    val chain = BucketChain()

    val height
        get() = chain.size / BUCKETS_PER_BLOCK

    val outputPosition: BlockPos
        get() = blockPos.above(height).relative(facing)

    var status = Status.NoFrame
        private set

    val inventory = object : ItemStackHandler(1) {
        override fun onContentsChanged(slot: Int) = setChanged()
    }

    private val itemLazy = LazyOptional.of { AutomationItemHandler(inventory) }

    private var ticksUntilScan = 0

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var previousPhase = 0.0
        private set

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            itemLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemLazy.invalidate()
    }

    //#region Movement

    @ServerOnly
    fun serverTick(distance: Double) {
        if (ticksUntilScan-- <= 0) {
            ticksUntilScan = SCAN_INTERVAL
            updateHeight()
        }

        status = when {
            height == 0 -> Status.NoFrame
            distance < MIN_DISTANCE -> Status.Stopped
            else -> move(distance)
        }

        cell.liftedItemCount = if (status == Status.Blocked) {
            0
        }
        else {
            chain.itemCount
        }
    }

    private fun updateHeight() {
        val frame = Eln2Kinetic.BUCKET_ELEVATOR_FRAME_BLOCK.block.get()
        val position = blockPos.above().mutable()
        var frameCount = 0

        while (frameCount < cell.options.maxHeight && level!!.getBlockState(position).`is`(frame)) {
            frameCount++
            position.move(Direction.UP)
        }

        if (frameCount == height) {
            return
        }

        val dropPosition = blockPos.above(frameCount + 1)

        chain.resize(frameCount * BUCKETS_PER_BLOCK).forEach { drop(dropPosition, it) }
        sendContents()
        setChanged()
    }

    private fun move(distance: Double): Status {
        chain.advance(distance)

        if (chain.phase < 1.0) {
            level!!.blockEntityChanged(blockPos)

            return Status.Working
        }

        val top = chain.peekTop()

        if (!top.isEmpty) {
            val remainder = deliver(top)

            if (!remainder.isEmpty) {
                if (remainder.count != top.count) {
                    chain.setTop(remainder)
                    sendContents()
                    setChanged()
                }

                return Status.Blocked
            }
        }

        val loaded = inventory.extractItem(0, MAX_STACK_SIZE, false)

        chain.shift(loaded)
        sendBulkPacket(BucketElevatorShift::serialize, BucketElevatorShift(loaded))
        setChanged()

        return Status.Working
    }

    /**
     * Puts the [stack] onto the belt or into the inventory at the [outputPosition], or drops it if there is nothing.
     * @return The items that did not fit.
     * */
    private fun deliver(stack: ItemStack): ItemStack {
        val position = outputPosition

        if (!level!!.isLoaded(position)) {
            return stack
        }

        val receiver = level!!.getBlockEntity(position)
            ?.getCapability(ForgeCapabilities.ITEM_HANDLER, facing.opposite)
            ?.resolve()
            ?.orElse(null)

        if (receiver != null) {
            return ItemHandlerHelper.insertItemStacked(receiver, stack.copy(), false)
        }

        val center = Vec3.atCenterOf(position)

        if (!level!!.noCollision(AABB.ofSize(center, DROP_SIZE, DROP_SIZE, DROP_SIZE))) {
            return stack
        }

        val entity = ItemEntity(
            level!!, center.x, center.y, center.z, stack,
            facing.stepX * DROP_SPEED, 0.0, facing.stepZ * DROP_SPEED
        )

        entity.setDefaultPickUpDelay()
        level!!.addFreshEntity(entity)

        return ItemStack.EMPTY
    }

    private fun drop(position: BlockPos, stack: ItemStack) = Containers.dropItemStack(
        level!!, position.x.toDouble(), position.y.toDouble(), position.z.toDouble(), stack
    )

    @ServerOnly
    fun dropContents() {
        drop(blockPos, inventory.getStackInSlot(0))
        chain.stacks.forEach { drop(blockPos, it) }
        chain.resize(0)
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

        handler.withHandler<BucketElevatorSnapshot>(BucketElevatorSnapshot::deserialize) {
            chain.load(it.stacks, it.phase.toDouble())
            previousPhase = chain.phase
        }

        handler.withHandler<BucketElevatorShift>(BucketElevatorShift::deserialize) {
            chain.shift(it.loaded)
            previousPhase = 0.0
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    private fun sendContents() {
        val snapshot = BucketElevatorSnapshot(chain.stacks.map { it.copy() }, chain.phase.toFloat())

        sendBulkPacket(BucketElevatorSnapshot::serialize, snapshot)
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
        val options = Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS

        previousPhase = chain.phase
        chain.advance(abs(rotation.angularVelocity) * options.travelPerRadian * SECONDS_PER_TICK)
    }

    @ClientOnly
    fun phaseAt(partialTick: Double) = previousPhase + (chain.phase - previousPhase) * partialTick

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).expandTowards(0.0, height + 1.0, 0.0)

    //#endregion

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)

        val list = ListTag()

        chain.stacks.forEach { list.add(it.save(CompoundTag())) }
        pTag.put(BUCKETS, list)
        pTag.putDouble(PHASE, chain.phase)
        pTag.put(INVENTORY, inventory.serializeNBT())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)

        val stacks = pTag.getList(BUCKETS, Tag.TAG_COMPOUND.toInt()).map { ItemStack.of(it as CompoundTag) }

        chain.load(stacks, pTag.getDouble(PHASE))
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val speed = cell.kinetic.node.angularVelocity
        val torque = cell.kinetic.node.coulombFriction + cell.kinetic.node.viscousDamping * abs(speed)

        builder.add(Component.translatable("waila.$MODID.bucket_elevator_status.${status.translationKey}"))
        builder.translateRow("lifting_height", "$height m")
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityInput(Quantity<Power>(abs(torque * speed), WATT))
    }

    companion object {
        const val BUCKETS_PER_BLOCK = 2

        private const val BUCKETS = "buckets"
        private const val PHASE = "phase"
        private const val INVENTORY = "inventory"

        private const val SCAN_INTERVAL = 20
        private const val MIN_DISTANCE = 1e-4
        private const val MAX_STACK_SIZE = 64
        private const val DROP_SIZE = 0.3
        private const val DROP_SPEED = 0.1
        private const val SECONDS_PER_TICK = 0.05
    }
}

//#endregion

//#region Rendering

class BucketElevatorRenderer(
    context: BlockEntityRendererProvider.Context
) : BlockEntityRenderer<BucketElevatorBlockEntity> {
    private val itemRenderer = context.itemRenderer

    override fun render(
        pBlockEntity: BucketElevatorBlockEntity,
        pPartialTick: Float,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        val level = pBlockEntity.level
            ?: return

        val phase = pBlockEntity.phaseAt(pPartialTick.toDouble())

        pPoseStack.pushPose()
        pPoseStack.translate(0.5, 0.0, 0.5)
        pPoseStack.mulPose(Axis.YP.rotationDegrees(180.0f - pBlockEntity.facing.toYRot()))

        pBlockEntity.chain.stacks.forEachIndexed { index, stack ->
            if (!stack.isEmpty) {
                val height = pBlockEntity.chain.heightOf(index, phase) + ITEM_HEIGHT
                val light = LevelRenderer.getLightColor(level, pBlockEntity.blockPos.above(height.toInt()))

                pPoseStack.pushPose()
                pPoseStack.translate(0.0, height, ITEM_DEPTH)
                pPoseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE)

                itemRenderer.renderStatic(
                    stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                    pPoseStack, pBuffer, level, index
                )

                pPoseStack.popPose()
            }
        }

        pPoseStack.popPose()
    }

    override fun shouldRenderOffScreen(pBlockEntity: BucketElevatorBlockEntity) = true

    companion object {
        private const val ITEM_HEIGHT = 0.62
        private const val ITEM_DEPTH = -0.32
        private const val ITEM_SCALE = 0.36f
    }
}

class BucketElevatorVisual(
    ctx: VisualizationContext,
    blockEntity: BucketElevatorBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<BucketElevatorBlockEntity>(ctx, blockEntity, partialTick) {
    override val facing: Direction
        get() = blockEntity.facing

    private val shaftRotation = InterpolatedRotation(blockEntity.rotation)
    private val shaft = createInstance(FlwModels.BUCKET_ELEVATOR_SHAFT)
    private val head = createInstance(FlwModels.BUCKET_ELEVATOR_HEAD)
    private val chains = ArrayList<TransformedInstance>()
    private val risingBuckets = ArrayList<TransformedInstance>()
    private val sinkingBuckets = ArrayList<TransformedInstance>()

    init {
        createInstance(FlwModels.BUCKET_ELEVATOR_BASE).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val sections = LongOpenHashSet()
        val top = pos.y + Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS.maxHeight + 1

        for (y in SectionPos.blockToSectionCoord(pos.y - 1)..SectionPos.blockToSectionCoord(top)) {
            for (x in SectionPos.blockToSectionCoord(pos.x - 1)..SectionPos.blockToSectionCoord(pos.x + 1)) {
                for (z in SectionPos.blockToSectionCoord(pos.z - 1)..SectionPos.blockToSectionCoord(pos.z + 1)) {
                    sections.add(SectionPos.asLong(x, y, z))
                }
            }
        }

        return sections
    }

    private fun ArrayList<TransformedInstance>.show(
        count: Int,
        create: () -> TransformedInstance,
        place: (Int, TransformedInstance) -> Unit
    ) {
        while (size < count) {
            add(create())
        }

        forEachIndexed { index, instance ->
            if (index < count) {
                place(index, instance.toMachineFrame())
            }
            else {
                instance.setZeroTransform()
            }

            instance.setChanged()
        }
    }

    override fun pose() {
        val height = blockEntity.height
        val bucketCount = blockEntity.chain.size
        val phase = blockEntity.phaseAt(Minecraft.getInstance().partialTick.toDouble())

        shaft.toMachineFrame()
            .translate(0.0, SHAFT_HEIGHT, 0.5)
            .rotateX(shaftRotation.update().toFloat())
            .translate(0.0, -SHAFT_HEIGHT, -0.5)
            .setChanged()

        if (height == 0) {
            head.setZeroTransform().setChanged()
        }
        else {
            head.toMachineFrame().translate(0.0, height.toDouble(), 0.0).setChanged()
        }

        chains.show(height, { createInstance(FlwModels.BUCKET_ELEVATOR_CHAIN) }) { index, instance ->
            instance.translate(0.0, index + 0.5, 0.0)
        }

        risingBuckets.show(bucketCount, { createInstance(FlwModels.BUCKET_ELEVATOR_BUCKET) }) { index, instance ->
            instance.translate(0.0, blockEntity.chain.heightOf(index, phase), 0.0)
        }

        sinkingBuckets.show(bucketCount, { createInstance(FlwModels.BUCKET_ELEVATOR_BUCKET) }) { index, instance ->
            instance
                .translate(0.0, height - blockEntity.chain.heightOf(index, phase), 0.0)
                .translate(0.5, SHAFT_HEIGHT, 0.5)
                .rotateX(PI.toFloat())
                .translate(-0.5, -SHAFT_HEIGHT, -0.5)
        }
    }

    companion object {
        private const val SHAFT_HEIGHT = 0.5
    }
}

//#endregion
