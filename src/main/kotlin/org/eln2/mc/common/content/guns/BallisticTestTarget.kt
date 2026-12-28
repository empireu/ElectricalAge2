package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.extensions.eln2Consume
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

data class BallisticTestTargetOptions(val plates: PlateOptions, val maximumPlates: Int, val maximumMarks: Int) {
    fun materialOf(stack: ItemStack) = plates.kindOf(stack)?.material
}

/**
 * Trace of a hit, with the position on the plate as seen from the front of the target.
 * */
class StrikeMark(val x: Float, val y: Float, val isBehind: Boolean, val outcome: StrikeOutcome, val energy: Float) {
    fun save() = CompoundTag().also {
        it.putFloat(X, x)
        it.putFloat(Y, y)
        it.putBoolean(BEHIND, isBehind)
        it.putInt(OUTCOME, outcome.ordinal)
        it.putFloat(ENERGY, energy)
    }

    companion object {
        private const val X = "x"
        private const val Y = "y"
        private const val BEHIND = "behind"
        private const val OUTCOME = "outcome"
        private const val ENERGY = "energy"

        fun load(tag: CompoundTag) = StrikeMark(
            tag.getFloat(X),
            tag.getFloat(Y),
            tag.getBoolean(BEHIND),
            StrikeOutcome.byIndex(tag.getInt(OUTCOME)),
            tag.getFloat(ENERGY)
        )
    }
}

class BallisticTestTargetBlock : HorizontalDirectionalBlock(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection.opposite)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = BallisticTestTargetBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        pTooltip.add(
            Component.translatable("tooltip.$MODID.ballistic_test_target.purpose").withStyle(ChatFormatting.GRAY)
        )
    }

    @Deprecated("Deprecated in Java")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = if (pState.getValue(FACING).axis == Direction.Axis.Z) {
        SHAPE_Z
    }
    else {
        SHAPE_X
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
        val target = pLevel.getBlockEntity(pPos) as? BallisticTestTargetBlockEntity
            ?: return InteractionResult.PASS

        val stack = pPlayer.getItemInHand(pHand)

        if (stack.isEmpty) {
            if (pHand != InteractionHand.MAIN_HAND) {
                return InteractionResult.PASS
            }

            if (!pLevel.isClientSide) {
                target.takePlates(pPlayer, pPlayer.isShiftKeyDown)
            }

            return InteractionResult.sidedSuccess(pLevel.isClientSide)
        }

        if (!target.canInsert(stack)) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            target.insertPlate(stack)
            stack.eln2Consume(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    @Deprecated("Deprecated in Java")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block)) {
            (pLevel.getBlockEntity(pPos) as? BallisticTestTargetBlockEntity)?.removePlates()?.forEach {
                Containers.dropItemStack(pLevel, pPos.x.toDouble(), pPos.y.toDouble(), pPos.z.toDouble(), it)
            }
        }

        @Suppress("DEPRECATION")
        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        private val SHAPE_Z = Shapes.or(
            box(0.0, 0.0, 2.0, 16.0, 1.5, 14.0),
            box(0.0, 1.5, 6.0, 16.0, 16.0, 10.0)
        )

        private val SHAPE_X = Shapes.or(
            box(2.0, 0.0, 0.0, 14.0, 1.5, 16.0),
            box(6.0, 1.5, 0.0, 10.0, 16.0, 16.0)
        )
    }
}

class BallisticTestTargetBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Tools.BALLISTIC_TEST_TARGET_BLOCK_ENTITY.get(), pos, state),
    ArmoredBlockEntity,
    ComponentDisplay
{
    private val options get() = Eln2Tools.BALLISTIC_TEST_TARGET_OPTIONS

    val facing: Direction get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    var plates: ItemStack = ItemStack.EMPTY
        private set

    /**
     * Hits on the front plate, the others are whole.
     * */
    private var frontHits = 0

    var lastStrike: SurfaceStrike? = null
        private set

    private val mutableMarks = ArrayDeque<StrikeMark>()

    val marks: List<StrikeMark> get() = mutableMarks

    val material get() = options.materialOf(plates) ?: ArmorMaterial.Paper

    private val strength get() = material.strengthAfter(frontHits)

    private val thickness get() = if (plates.isEmpty) {
        PAPER_THICKNESS
    }
    else {
        Quantity(!options.plates.thickness * plates.count, METER)
    }

    fun canInsert(stack: ItemStack) = options.materialOf(stack) != null &&
        (plates.isEmpty || ItemStack.isSameItemSameTags(plates, stack)) &&
        plates.count < options.maximumPlates

    @OnServerThread
    fun insertPlate(stack: ItemStack) {
        if (plates.isEmpty) {
            frontHits = stack.plateHits
        }

        plates = stack.copyWithCount(plates.count + 1).also { it.plateHits = 0 }
        level!!.playSound(null, blockPos, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.BLOCKS, 0.8f, 0.9f)
        clearMarks()
    }

    @OnServerThread
    fun takePlates(player: Player, takesAll: Boolean) {
        val count = if (takesAll) {
            plates.count
        }
        else {
            1
        }

        val taken = removePlates(count)

        if (taken.isNotEmpty()) {
            level!!.playSound(null, blockPos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4f, 1.0f)
            taken.forEach { player.inventory.placeItemBackInInventory(it) }
        }

        clearMarks()
    }

    /**
     * Takes plates out from the front. The first one keeps its cracks, so it is a stack of its own.
     * */
    @OnServerThread
    fun removePlates(count: Int = plates.count): List<ItemStack> {
        val others = plates.split(count)
        val front = others.split(1)

        front.plateHits = frontHits
        frontHits = 0

        return listOf(front, others).filter { !it.isEmpty }
    }

    private fun clearMarks() {
        mutableMarks.clear()
        lastStrike = null
        synchronize()
    }

    private fun synchronize() {
        setChanged()
        level!!.sendBlockUpdated(blockPos, blockState, blockState, Block.UPDATE_CLIENTS)
    }

    @OnServerThread
    override fun findSurface(hit: BlockHitResult, shooter: ServerPlayer): SurfaceHit? {
        val height = hit.location.y - blockPos.y

        if (hit.direction.axis != facing.axis || height < FOOT_HEIGHT) {
            return null
        }

        val plate = ArmorPlate(material, thickness, Vec3.atLowerCornerOf(hit.direction.normal), strength)

        return SurfaceHit(hit.location, plate) { strike ->
            record(hit, strike)
            shooter.displayClientMessage(strike.describe(), true)
        }
    }

    private fun record(hit: BlockHitResult, strike: SurfaceStrike) {
        val right = Vec3.atLowerCornerOf(facing.clockWise.normal)
        val offset = hit.location.subtract(Vec3.atBottomCenterOf(blockPos))

        lastStrike = strike

        mutableMarks.addLast(
            StrikeMark(
                (offset.dot(right) + 0.5).toFloat(),
                offset.y.toFloat(),
                hit.direction != facing,
                strike.outcome,
                (!strike.energy).toFloat()
            )
        )

        while (mutableMarks.size > options.maximumMarks) {
            mutableMarks.removeFirst()
        }

        if (material.isBrittle) {
            frontHits++

            if (material.isShatteredAfter(frontHits)) {
                shatterPlate()
            }
        }

        synchronize()
    }

    private fun shatterPlate() {
        plates.shrink(1)
        frontHits = 0
        mutableMarks.clear()
        level!!.playSound(null, blockPos, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1.0f, 1.3f)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        if (!plates.isEmpty) {
            builder.translateRow("target_plates", "${plates.count} x ${plates.hoverName.string}")
        }

        if (material.isBrittle) {
            builder.translateRow("target_strength", "%.0f %%".format(strength * 100.0))
        }

        val strike = lastStrike

        if (strike == null) {
            builder.add(Component.translatable("waila.$MODID.target_waiting"))
            return
        }

        builder.add(Component.translatable(strike.outcome.translationKey).withStyle(strike.outcome.color))
        builder.translateRow("target_speed", strike.speed.classify())
        builder.translateRow("target_energy", strike.energy.classify())
        builder.translateRow("target_angle", strike.angleText)
        builder.translateRow("target_penetration", millimeters(strike.penetration))
        builder.translateRow("target_resistance", millimeters(strike.resistance))
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(PLATES, plates.save(CompoundTag()))
        pTag.putInt(FRONT_HITS, frontHits)
        pTag.put(MARKS, mutableMarks.mapTo(ListTag()) { it.save() })
        lastStrike?.let { pTag.put(LAST_STRIKE, it.save()) }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        plates = ItemStack.of(pTag.getCompound(PLATES))
        frontHits = pTag.getInt(FRONT_HITS)
        mutableMarks.clear()

        pTag.getList(MARKS, Tag.TAG_COMPOUND.toInt()).forEach {
            mutableMarks.addLast(StrikeMark.load(it as CompoundTag))
        }

        lastStrike = if (pTag.contains(LAST_STRIKE)) {
            SurfaceStrike.load(pTag.getCompound(LAST_STRIKE))
        }
        else {
            null
        }
    }

    override fun getUpdateTag(): CompoundTag = saveWithoutMetadata()

    override fun getUpdatePacket(): Packet<ClientGamePacketListener> = ClientboundBlockEntityDataPacket.create(this)

    companion object {
        private const val PLATES = "plates"
        private const val FRONT_HITS = "frontHits"
        private const val MARKS = "marks"
        private const val LAST_STRIKE = "lastStrike"
        private const val FOOT_HEIGHT = 1.5 / 16.0
        private val PAPER_THICKNESS = Quantity(0.2, MILLI * METER)
    }
}
