@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.ChatFormatting
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.items.ItemHandlerHelper
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.integration.ComponentDisplayList

class SortingBeltState(val filter: ItemStack, val side: Direction) {
    companion object {
        fun serialize(state: SortingBeltState, buffer: FriendlyByteBuf) {
            buffer.writeItem(state.filter)
            buffer.writeEnum(state.side)
        }

        fun deserialize(buffer: FriendlyByteBuf) = SortingBeltState(
            buffer.readItem(),
            buffer.readEnum(Direction::class.java)
        )
    }
}

class SortingBeltBlock : ConveyorBeltBlock() {
    override fun newBlockEntity(pPos: BlockPos, pState: BlockState): BlockEntity = SortingBeltBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        val held = pPlayer.getItemInHand(pHand)

        if (held.isEmpty && !pPlayer.isSecondaryUseActive) {
            @Suppress("DEPRECATION")
            return super.use(pState, pLevel, pPos, pPlayer, pHand, pHit)
        }

        if (!pLevel.isClientSide) {
            val blockEntity = pLevel.getBlockEntity(pPos) as? SortingBeltBlockEntity
                ?: return InteractionResult.PASS

            blockEntity.changeFilter(held)

            pPlayer.displayClientMessage(
                Component.translatable("waila.$MODID.sorted_item").append(": ").append(blockEntity.filterName),
                true
            )
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.sorting_belt.filter").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.sorting_belt.side").withStyle(ChatFormatting.GRAY))
    }
}

class SortingBeltBlockEntity(pos: BlockPos, state: BlockState) :
    ConveyorBeltBlockEntity(pos, state, Eln2Kinetic.SORTING_BELT_BLOCK_ENTITY.get())
{
    var filter: ItemStack = ItemStack.EMPTY
        private set

    private var side: Direction = facing.clockWise

    override val diversionSide: Direction?
        get() = if (filter.isEmpty) {
            null
        }
        else {
            side
        }

    val filterName: Component
        get() = if (filter.isEmpty) {
            Component.translatable("waila.$MODID.sorted_item.none")
        }
        else {
            filter.hoverName
        }

    override fun isDiverted(stack: ItemStack) = ItemStack.isSameItem(stack, filter)

    @ServerOnly
    fun changeFilter(stack: ItemStack) {
        filter = ItemHandlerHelper.copyStackWithSize(stack, 1)
        side = findSide()
        setChanged()
        sendState()
    }

    @ServerOnly
    override fun serverTick(distance: Double) {
        if (!filter.isEmpty && track.items.any { isDiverted(it.stack) }) {
            val side = findSide()

            if (side != this.side) {
                this.side = side
                sendState()
            }
        }

        super.serverTick(distance)
    }

    /**
     * Prefers the right side if both sides or none of them can take items.
     * */
    private fun findSide(): Direction {
        val right = facing.clockWise

        return if (!canReceive(right) && canReceive(right.opposite)) {
            right.opposite
        }
        else {
            right
        }
    }

    private fun canReceive(direction: Direction): Boolean {
        val belt = beltAt(direction)

        if (belt != null) {
            return belt.facing.axis != direction.axis || (belt.facing == direction) == (belt.beltSpeed >= 0.0)
        }

        val position = blockPos.relative(direction)

        if (!level!!.isLoaded(position)) {
            return false
        }

        return level!!.getBlockEntity(position)
            ?.getCapability(ForgeCapabilities.ITEM_HANDLER, direction.opposite)
            ?.isPresent == true
    }

    @ServerOnly
    private fun sendState() {
        sendBulkPacket(SortingBeltState::serialize, SortingBeltState(filter, side))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendState()
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(handler)

        handler.withHandler<SortingBeltState>(SortingBeltState::deserialize) {
            filter = it.filter
            side = it.side
        }
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).expandTowards(0.0, 1.0, 0.0)

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(FILTER, filter.save(CompoundTag()))
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        filter = ItemStack.of(pTag.getCompound(FILTER))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)
        builder.add(Component.translatable("waila.$MODID.sorted_item").append(": ").append(filterName))
    }

    companion object {
        private const val FILTER = "filter"
    }
}

class SortingBeltRenderer(context: BlockEntityRendererProvider.Context) : ConveyorBeltRenderer(context) {
    override fun render(
        pBlockEntity: ConveyorBeltBlockEntity,
        pPartialTick: Float,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        super.render(pBlockEntity, pPartialTick, pPoseStack, pBuffer, pPackedLight, pPackedOverlay)

        val filter = (pBlockEntity as SortingBeltBlockEntity).filter

        if (filter.isEmpty) {
            return
        }

        val model = itemRenderer.getModel(filter, pBlockEntity.level, null, 0)

        listOf(0.0f, 180.0f).forEach { angle ->
            pPoseStack.pushPose()
            pPoseStack.translate(0.5, SCREEN_HEIGHT, 0.5)
            pPoseStack.mulPose(Axis.YP.rotationDegrees(180.0f - pBlockEntity.facing.toYRot() + angle))
            pPoseStack.translate(0.0, 0.0, SCREEN_DISTANCE)
            pPoseStack.scale(ICON_SIZE, ICON_SIZE, ICON_THICKNESS)

            itemRenderer.render(
                filter, ItemDisplayContext.GUI, false,
                pPoseStack, pBuffer, FULL_BRIGHTNESS, pPackedOverlay, model
            )

            pPoseStack.popPose()
        }
    }

    companion object {
        private const val SCREEN_HEIGHT = 21.0 / 16.0
        private const val SCREEN_DISTANCE = 1.75 / 16.0
        private const val ICON_SIZE = 0.3f
        private const val ICON_THICKNESS = 0.02f
        private const val FULL_BRIGHTNESS = 0xF000F0
    }
}
