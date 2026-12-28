package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Container
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.phys.BlockHitResult
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.resource

class GunTableBlock : HorizontalDirectionalBlock(
    Properties.of()
        .mapColor(MapColor.METAL)
        .strength(2.5f)
        .sound(SoundType.METAL)
        .noOcclusion()
) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection.opposite)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        pTooltip.add(Component.translatable("tooltip.$MODID.gun_table.purpose").withStyle(ChatFormatting.GRAY))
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
        if (!pLevel.isClientSide) {
            pPlayer.openMenu(
                SimpleMenuProvider(
                    { id, inventory, _ -> GunTableMenu(id, inventory, ContainerLevelAccess.create(pLevel, pPos)) },
                    Component.translatable("block.$MODID.gun_table")
                )
            )
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }
}

class GunAttachmentContainer(private val gunContainer: Container) : Container {
    private val gun get() = gunContainer.getItem(0)

    override fun getContainerSize() = AttachmentSlot.entries.size

    override fun isEmpty() = AttachmentSlot.entries.all { GunAttachments.get(gun, it).isEmpty }

    override fun getItem(pSlot: Int): ItemStack = GunAttachments.get(gun, AttachmentSlot.entries[pSlot])

    override fun removeItem(pSlot: Int, pAmount: Int): ItemStack {
        if (pAmount <= 0) {
            return ItemStack.EMPTY
        }

        return removeItemNoUpdate(pSlot)
    }

    override fun removeItemNoUpdate(pSlot: Int): ItemStack {
        val attachment = getItem(pSlot)

        if (!attachment.isEmpty) {
            setItem(pSlot, ItemStack.EMPTY)
        }

        return attachment
    }

    override fun setItem(pSlot: Int, pStack: ItemStack) {
        if (gun.item !is GunItem) {
            return
        }

        GunAttachments.set(gun, AttachmentSlot.entries[pSlot], pStack)
        setChanged()
    }

    override fun getMaxStackSize() = 1

    override fun setChanged() = gunContainer.setChanged()

    override fun stillValid(pPlayer: Player) = gunContainer.stillValid(pPlayer)

    override fun clearContent() = AttachmentSlot.entries.indices.forEach { setItem(it, ItemStack.EMPTY) }
}

class GunTableMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    private val access: ContainerLevelAccess
) : AbstractContainerMenu(Eln2Tools.GUN_TABLE_MENU.get(), pContainerId) {
    private val gunContainer = SimpleContainer(1)
    private val attachments = GunAttachmentContainer(gunContainer)

    val gun: ItemStack get() = gunContainer.getItem(0)

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId, playerInventory, ContainerLevelAccess.NULL
    )

    init {
        addSlot(object : Slot(gunContainer, 0, GUN_X, GUN_Y) {
            override fun mayPlace(pStack: ItemStack) = pStack.item is GunItem

            override fun getMaxStackSize() = 1
        })

        AttachmentSlot.entries.forEach {
            addSlot(AttachmentMenuSlot(it))
        }

        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    inner class AttachmentMenuSlot(val attachmentSlot: AttachmentSlot) : Slot(
        attachments, attachmentSlot.ordinal, findX(attachmentSlot), findY(attachmentSlot)
    ) {
        override fun mayPlace(pStack: ItemStack) = GunAttachments.canInstall(gun, attachmentSlot, pStack)

        override fun isActive() = (gun.item as? GunItem)?.options?.slots?.contains(attachmentSlot) == true

        override fun setByPlayer(pStack: ItemStack) {
            super.setByPlayer(pStack)
            playSound()
        }

        override fun onTake(pPlayer: Player, pStack: ItemStack) {
            super.onTake(pPlayer, pStack)
            playSound()
        }
    }

    private fun playSound() = access.execute { level, position ->
        level.playSound(null, position, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.4f, 1.5f)
    }

    override fun quickMoveStack(pPlayer: Player, pIndex: Int): ItemStack {
        val slot = slots[pIndex]
        val stack = slot.item

        if (stack.isEmpty) {
            return ItemStack.EMPTY
        }

        val original = stack.copy()

        val isMoved = if (pIndex < TABLE_SLOTS) {
            moveItemStackTo(stack, TABLE_SLOTS, slots.size, true)
        }
        else {
            moveItemStackTo(stack, 0, TABLE_SLOTS, false)
        }

        if (!isMoved) {
            return ItemStack.EMPTY
        }

        slot.set(
            if (stack.isEmpty) {
                ItemStack.EMPTY
            }
            else {
                stack
            }
        )

        slot.onTake(pPlayer, original)

        return original
    }

    override fun removed(pPlayer: Player) {
        super.removed(pPlayer)
        access.execute { _, _ -> clearContainer(pPlayer, gunContainer) }
    }

    override fun stillValid(pPlayer: Player) = stillValid(access, pPlayer, Eln2Tools.GUN_TABLE.block.get())

    companion object {
        const val GUN_X = 17
        const val GUN_Y = 35
        const val ATTACHMENT_X = 143
        const val ATTACHMENT_Y = 17
        const val MUZZLE_Y = 59
        val TABLE_SLOTS = 1 + AttachmentSlot.entries.size

        private fun findX(slot: AttachmentSlot) = if (slot == AttachmentSlot.Muzzle) {
            GUN_X
        }
        else {
            ATTACHMENT_X
        }

        private fun findY(slot: AttachmentSlot) = if (slot == AttachmentSlot.Muzzle) {
            MUZZLE_Y
        }
        else {
            ATTACHMENT_Y + 18 * slot.ordinal
        }
    }
}

@ClientOnly
class GunTableScreen(menu: GunTableMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<GunTableMenu>(menu, playerInventory, title)
{
    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)

        menu.slots.filterIsInstance<GunTableMenu.AttachmentMenuSlot>().filter { it.isActive }.forEach {
            pGuiGraphics.blit(TEXTURE, leftPos + it.x - 1, topPos + it.y - 1, imageWidth, 0, 18, 18)
        }

        if (!menu.gun.isEmpty) {
            renderGun(pGuiGraphics)
        }
    }

    private fun renderGun(graphics: GuiGraphics) {
        val pose = graphics.pose()

        pose.pushPose()
        pose.translate(leftPos + PREVIEW_CENTER_X, topPos + PREVIEW_CENTER_Y, 0.0f)
        pose.scale(PREVIEW_SCALE, PREVIEW_SCALE, 1.0f)
        graphics.renderFakeItem(menu.gun, -8, -8)
        pose.popPose()
    }

    override fun renderTooltip(pGuiGraphics: GuiGraphics, pX: Int, pY: Int) {
        val slot = hoveredSlot as? GunTableMenu.AttachmentMenuSlot

        if (slot != null && !slot.hasItem() && menu.carried.isEmpty) {
            pGuiGraphics.renderTooltip(font, slot.attachmentSlot.component, pX, pY)
            return
        }

        super.renderTooltip(pGuiGraphics, pX, pY)
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/gun_table.png")
        private const val PREVIEW_CENTER_X = 87.0f
        private const val PREVIEW_CENTER_Y = 43.0f
        private const val PREVIEW_SCALE = 4.4f
    }
}
