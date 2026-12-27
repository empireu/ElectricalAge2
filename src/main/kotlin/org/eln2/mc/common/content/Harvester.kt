@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.LevelEvent
import net.minecraft.world.level.block.NetherWartBlock
import net.minecraft.world.level.block.StemGrownBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.wrapper.InvWrapper
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.AutomationItemHandler
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class HarvesterOptions(
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val shaftTurnsPerBoomTurn: Double,
    val radius: Double
)

//#region Field

/**
 * Finds the blocks that the two arms of the boom pass. The angle is counted around the vertical axis, starting at east.
 * */
class HarvesterField(radius: Double) {
    data class Spot(val offset: BlockPos, val angle: Double)

    val spots = run {
        val reach = radius.toInt()

        BlockPos.betweenClosed(-reach, 0, -reach, reach, 0, reach)
            .map { it.immutable() }
            .filter { it != BlockPos.ZERO && hypot(it.x.toDouble(), it.z.toDouble()) <= radius }
            .map { Spot(it, atan2(-it.z.toDouble(), it.x.toDouble())) }
    }

    fun findPassed(startAngle: Double, displacement: Double): List<BlockPos> {
        if (abs(displacement) >= PI) {
            return spots.map { it.offset }
        }

        return spots
            .filter {
                val distance = if (displacement > 0.0) {
                    (it.angle - startAngle).mod(PI)
                }
                else {
                    (startAngle - it.angle).mod(PI)
                }

                distance < abs(displacement)
            }
            .map { it.offset }
    }
}

object CropHarvesting {
    data class Harvest(val drops: List<ItemStack>, val remainingState: BlockState?)

    /**
     * Gets what a ripe crop at the [position] gives, or null if there is nothing to harvest.
     * One seed is taken out of the drops to plant the crop again.
     * */
    fun evaluate(level: ServerLevel, position: BlockPos): Harvest? {
        val state = level.getBlockState(position)

        val replanted = when (val block = state.block) {
            is CropBlock -> if (block.isMaxAge(state)) {
                block.getStateForAge(0)
            }
            else {
                return null
            }

            is NetherWartBlock -> if (state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE) {
                state.setValue(NetherWartBlock.AGE, 0)
            }
            else {
                return null
            }

            is StemGrownBlock -> null
            else -> return null
        }

        val drops = Block.getDrops(state, level, position, null).map { it.copy() }

        if (replanted == null) {
            return Harvest(drops, null)
        }

        val seed = state.block.getCloneItemStack(level, position, state)
        val seedStack = drops.firstOrNull { ItemStack.isSameItem(it, seed) }

        seedStack?.shrink(1)

        return Harvest(drops.filter { !it.isEmpty }, replanted.takeIf { seedStack != null })
    }
}

//#endregion

//#region Cell

class HarvesterCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val options: HarvesterOptions
) : Cell(ci), SidedKineticMapped<HarvesterCell> {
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

    var boomAngle = 0.0
        private set

    private var sweptAngle = 0.0

    val boomState
        get() = RotatingKineticState(boomAngle, kinetic.node.angularVelocity / options.shaftTurnsPerBoomTurn)

    @Replicator
    fun replicator(target: HarvesterBlockEntity) = MultiRotationReplicator(
        listOf(
            InternalKineticReplicatorBehavior(
                RotatingKineticState.accessor(kinetic.node),
                { target.sendRotation(HarvesterBlockEntity.SHAFT, it) },
                this,
                kinetic.node::simulation
            ),
            InternalKineticReplicatorBehavior(
                { boomState },
                { target.sendRotation(HarvesterBlockEntity.BOOM, it) },
                this,
                null
            )
        )
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val displacement = kinetic.node.angularVelocity * dt / options.shaftTurnsPerBoomTurn

        if (displacement.approxEq(0.0, DISPLACEMENT_EPSILON)) {
            return
        }

        sweptAngle += displacement
        boomAngle = (boomAngle + displacement).mod(2.0 * PI)
        setChanged()
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val displacement = sweptAngle

        sweptAngle = 0.0
        (container as? HarvesterBlockEntity)?.update(boomAngle - displacement, displacement)
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(BOOM_ANGLE, boomAngle)
    }

    override fun loadCellData(tag: CompoundTag) {
        boomAngle = tag.getDouble(BOOM_ANGLE)
    }

    companion object {
        private const val BOOM_ANGLE = "boomAngle"
        private const val DISPLACEMENT_EPSILON = 1e-9
    }
}

//#endregion

//#region Block

class HarvesterBlock : UprightHorizontalDirectionCellBlock<HarvesterCell>() {
    override val pipelikeMask get() = Eln2Kinetic.INLINE_SHAFT_MASK

    override fun getCellProvider() = Eln2Kinetic.HARVESTER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = HarvesterBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.harvester.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.harvester.placement").withStyle(ChatFormatting.GRAY))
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
            (blockEntity as? HarvesterBlockEntity)?.clientTick()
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
    ): InteractionResult {
        val harvester = pLevel.getBlockEntity(pPos) as? HarvesterBlockEntity
            ?: return InteractionResult.PASS

        return harvester.openMenu(pPlayer)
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
            (pLevel.getBlockEntity(pPos) as? HarvesterBlockEntity)?.also {
                Containers.dropContents(pLevel, pPos, it.container)
                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class HarvesterBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<HarvesterCell>(pos, state, Eln2Kinetic.HARVESTER_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<HarvesterBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Kinetic.HARVESTER_DELEGATE_MAP.value

    private val field = HarvesterField(Eln2Kinetic.HARVESTER_OPTIONS.radius)

    val container = object : SimpleContainer(SLOT_COUNT) {
        override fun setChanged() {
            super.setChanged()
            this@HarvesterBlockEntity.setChanged()
        }

        override fun stillValid(pPlayer: Player) =
            !isRemoved && pPlayer.distanceToSqr(blockPos.center) <= MAX_DISTANCE * MAX_DISTANCE
    }

    private val items = InvWrapper(container)
    private val itemLazy = LazyOptional.of { AutomationItemHandler(items, acceptsItems = false) { true } }

    val isFull
        get() = (0 until SLOT_COUNT).count { container.getItem(it).isEmpty } < MIN_FREE_SLOTS

    @ClientOnly
    val rotations = Array(ROTATION_COUNT) { BasicKineticPart.RenderStateImpl() }

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<HarvesterBlockEntity>? = null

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

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = openMenu(pPlayer)

    fun openMenu(player: Player): InteractionResult {
        if (level!!.isClientSide) {
            return InteractionResult.SUCCESS
        }

        player.openMenu(
            SimpleMenuProvider(
                { id, playerInventory, _ -> ChestMenu(MenuType.GENERIC_9x2, id, playerInventory, container, ROW_COUNT) },
                Component.translatable("block.$MODID.harvester")
            )
        )

        return InteractionResult.CONSUME
    }

    @ServerOnly
    fun update(startAngle: Double, displacement: Double) {
        val level = this.level as ServerLevel

        if (!displacement.approxEq(0.0)) {
            harvest(level, field.findPassed(startAngle, displacement))
        }

        if (level.gameTime % DELIVERY_INTERVAL == 0L) {
            val side = representativeFacing.clockWise

            items.deliverItems(level, blockPos.relative(side), side, 0 until SLOT_COUNT)
        }
    }

    private fun harvest(level: ServerLevel, offsets: List<BlockPos>) {
        offsets.forEach { offset ->
            val position = blockPos.offset(offset)

            if (isFull || !level.isLoaded(position)) {
                return@forEach
            }

            val harvest = CropHarvesting.evaluate(level, position)
                ?: return@forEach

            if (!BlockProtection.allowsBreaking(level, position)) {
                return@forEach
            }

            val state = level.getBlockState(position)

            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, position, Block.getId(state))

            if (harvest.remainingState != null) {
                level.setBlock(position, harvest.remainingState, Block.UPDATE_CLIENTS)
            }
            else {
                level.removeBlock(position, false)
            }

            harvest.drops.forEach { Block.popResource(level, position, container.addItem(it)) }
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<IndexedRotation>(IndexedRotation::deserialize) {
            rotations[it.index].load(it.state)
        }
    }

    @ServerOnly
    fun sendRotation(index: Int, state: RotatingKineticState) {
        sendBulkPacket(IndexedRotation::serialize, IndexedRotation(index, state))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(SHAFT, RotatingKineticState.accessor(cell.kinetic.node).get())
            sendRotation(BOOM, cell.boomState)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    fun clientTick() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Kinetic.JOINT_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = SoundInfo.standardWithKineticScraping(
                    rotations[SHAFT].angularVelocity,
                    !ShaftSound.NOMINAL_ANGULAR_VELOCITY
                )
            }

            sound.registerOnAudioManager()
        }
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).inflate(field.spots.maxOf { it.offset.x.toDouble() })

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(ITEMS, container.createTag())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        container.fromTag(pTag.getList(ITEMS, Tag.TAG_COMPOUND.toInt()))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val speed = cell.kinetic.node.angularVelocity

        builder.add(
            Component.translatable(
                when {
                    abs(speed) < MIN_SPEED -> "waila.$MODID.harvester_stopped"
                    isFull -> "waila.$MODID.harvester_full"
                    else -> "waila.$MODID.harvester_working"
                }
            )
        )

        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val SHAFT = 0
        const val BOOM = 1
        const val ROTATION_COUNT = 2
        const val SLOT_COUNT = 18
        private const val MIN_FREE_SLOTS = 3
        private const val ROW_COUNT = 2
        private const val ITEMS = "items"
        private const val DELIVERY_INTERVAL = 4L
        private const val MAX_DISTANCE = 8.0
        private const val MIN_SPEED = 0.05
    }
}

//#endregion

//#region Visual

class HarvesterBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: HarvesterBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<HarvesterBlockEntity>(ctx, blockEntity, partialTick) {
    private val shaftRotation = InterpolatedRotation(blockEntity.rotations[HarvesterBlockEntity.SHAFT])
    private val boomRotation = InterpolatedRotation(blockEntity.rotations[HarvesterBlockEntity.BOOM])

    private val shaft = createInstance(FlwModels.HARVESTER_SHAFT)
    private val head = createInstance(FlwModels.HARVESTER_HEAD)

    private class Segment(val arm: Int, val index: Int, val truss: TransformedInstance, val reel: TransformedInstance)

    private val segments = List(ARM_COUNT * SEGMENTS_PER_ARM) {
        Segment(
            it / SEGMENTS_PER_ARM,
            it % SEGMENTS_PER_ARM,
            createInstance(FlwModels.HARVESTER_TRUSS),
            createInstance(FlwModels.HARVESTER_REEL)
        )
    }

    init {
        createInstance(FlwModels.HARVESTER_BASE).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val sections = LongOpenHashSet()

        for (x in SectionPos.blockToSectionCoord(pos.x - REACH)..SectionPos.blockToSectionCoord(pos.x + REACH)) {
            for (y in SectionPos.blockToSectionCoord(pos.y - 1)..SectionPos.blockToSectionCoord(pos.y + 2)) {
                for (z in SectionPos.blockToSectionCoord(pos.z - REACH)..SectionPos.blockToSectionCoord(pos.z + REACH)) {
                    sections.add(SectionPos.asLong(x, y, z))
                }
            }
        }

        return sections
    }

    private fun TransformedInstance.toBoomFrame(angle: Double) = this.setIdentityTransform()
        .translate(visualPosition)
        .translate(0.5, 0.0, 0.5)
        .rotateY(angle.toFloat())
        .translate(-0.5, 0.0, -0.5)

    override fun pose() {
        val boomAngle = boomRotation.update()

        shaft.toMachineFrame()
            .turnWithShaft(Direction.NORTH, shaftRotation.update())
            .setChanged()

        head.toBoomFrame(boomAngle).setChanged()

        segments.forEach { segment ->
            val armAngle = boomAngle + segment.arm * PI

            segment.truss.toBoomFrame(armAngle)
                .translate(segment.index.toDouble(), 0.0, 0.0)
                .setChanged()

            segment.reel.toBoomFrame(armAngle)
                .translate(segment.index.toDouble(), REEL_HEIGHT, 0.5)
                .rotateX((REEL_TURNS * boomAngle).toFloat())
                .translate(0.0, -REEL_HEIGHT, -0.5)
                .setChanged()
        }
    }

    companion object {
        private const val ARM_COUNT = 2
        private const val SEGMENTS_PER_ARM = 5
        private const val REEL_TURNS = 16
        private const val REEL_HEIGHT = 17.5 / 16.0
        private const val REACH = 7
    }
}

//#endregion
