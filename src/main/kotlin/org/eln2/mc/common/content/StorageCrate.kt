@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.MenuProvider
import net.minecraft.world.Nameable
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemUtils
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.ShulkerBoxBlock
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.items.SlotItemHandler
import net.minecraftforge.network.NetworkHooks
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.containers.notifyHandler
import org.eln2.mc.common.content.modules.Eln2Storage
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

data class StorageCrateOptions(
    val rows: Int,
    val blastResistant: Boolean,
    val destroyTime: Float,
    val explosionResistance: Float
) {
    val slotCount get() = rows * COLUMNS

    companion object {
        const val COLUMNS = 9
    }
}

class StorageCrateBlock(val options: StorageCrateOptions) :
    HorizontalDirectionalBlock(
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .sound(SoundType.METAL)
            .strength(options.destroyTime, options.explosionResistance)
    ),
    EntityBlock
{
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection.opposite)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = StorageCrateBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        if (pLevel.isClientSide) {
            return InteractionResult.SUCCESS
        }

        val blockEntity = pLevel.getBlockEntity(pPos) as? StorageCrateBlockEntity
            ?: return InteractionResult.PASS

        if (pPlayer is ServerPlayer) {
            pLevel.playSound(null, pPos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5f, 1.1f)
            NetworkHooks.openScreen(pPlayer, blockEntity) { buffer ->
                buffer.writeBlockPos(pPos)
                buffer.writeVarInt(options.rows)
            }
        }

        return InteractionResult.CONSUME
    }

    override fun setPlacedBy(
        pLevel: Level,
        pPos: BlockPos,
        pState: BlockState,
        pPlacer: LivingEntity?,
        pStack: ItemStack
    ) {
        super.setPlacedBy(pLevel, pPos, pState, pPlacer, pStack)

        if (pStack.hasCustomHoverName()) {
            (pLevel.getBlockEntity(pPos) as? StorageCrateBlockEntity)?.setCustomName(pStack.hoverName)
        }
    }

    override fun playerWillDestroy(pLevel: Level, pPos: BlockPos, pState: BlockState, pPlayer: Player) {
        val blockEntity = pLevel.getBlockEntity(pPos) as? StorageCrateBlockEntity

        if (!pLevel.isClientSide && pPlayer.isCreative && blockEntity != null && blockEntity.shouldDropInCreative()) {
            val drop = ItemStack(this)
            blockEntity.writeToItemStack(drop)

            val entity = ItemEntity(
                pLevel,
                pPos.x + 0.5,
                pPos.y + 0.5,
                pPos.z + 0.5,
                drop
            )
            entity.setDefaultPickUpDelay()
            pLevel.addFreshEntity(entity)
        }

        super.playerWillDestroy(pLevel, pPos, pState, pPlayer)
    }

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun getDrops(pState: BlockState, pParams: LootParams.Builder): MutableList<ItemStack> {
        val drops = ArrayList(super.getDrops(pState, pParams))
        val blockEntity = pParams.getOptionalParameter(LootContextParams.BLOCK_ENTITY) as? StorageCrateBlockEntity
            ?: return drops

        if (blockEntity.countFilledSlots() > 0 && drops.none { it.`is`(asItem()) }) {
            drops.add(ItemStack(this))
        }

        drops.firstOrNull { it.`is`(asItem()) }?.let { blockEntity.writeToItemStack(it) }

        return drops
    }

    @Deprecated("Deprecated in Java")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)

        if (!pState.`is`(pNewState.block)) {
            pLevel.updateNeighbourForOutputSignal(pPos, this)
        }
    }

    override fun getCloneItemStack(
        state: BlockState,
        target: HitResult,
        level: BlockGetter,
        pos: BlockPos,
        player: Player
    ): ItemStack = ItemStack(this).also {
        (level.getBlockEntity(pos) as? StorageCrateBlockEntity)?.writeToItemStack(it)
    }

    @Deprecated("Deprecated in Java")
    override fun hasAnalogOutputSignal(pState: BlockState) = true

    @Deprecated("Deprecated in Java")
    override fun getAnalogOutputSignal(pState: BlockState, pLevel: Level, pPos: BlockPos): Int {
        val blockEntity = pLevel.getBlockEntity(pPos) as? StorageCrateBlockEntity
            ?: return 0

        return ItemHandlerHelper.calcRedstoneFromInventory(blockEntity.inventory)
    }
}

class StorageCrateBlockItem(private val crateBlock: StorageCrateBlock) : BlockItem(crateBlock, Properties()) {
    val options get() = crateBlock.options

    override fun getMaxStackSize(stack: ItemStack) = if (hasStoredItems(stack)) {
        1
    }
    else {
        MAX_EMPTY_STACK_SIZE
    }

    override fun canFitInsideContainerItems() = false

    override fun onDestroyed(pItemEntity: ItemEntity) {
        ItemUtils.onContainerDestroyed(pItemEntity, readStoredStacks(pItemEntity.item, options.slotCount).stream())
    }

    override fun updateCustomBlockEntityTag(
        pPos: BlockPos,
        pLevel: Level,
        pPlayer: Player?,
        pStack: ItemStack,
        pState: BlockState
    ): Boolean {
        val blockEntity = pLevel.getBlockEntity(pPos) as? StorageCrateBlockEntity

        if (blockEntity != null) {
            blockEntity.readFromItemStack(pStack)
        }

        return super.updateCustomBlockEntityTag(pPos, pLevel, pPlayer, pStack, pState)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val storedStacks = readStoredStacks(pStack, options.slotCount)

        if (storedStacks.isNotEmpty()) {
            pTooltip.add(
                Component.translatable(
                    "tooltip.$MODID.storage_crate.slots_used",
                    storedStacks.size,
                    options.slotCount
                ).withStyle(ChatFormatting.AQUA)
            )

            storedStacks.take(MAX_PREVIEW_LINES).forEach { stored ->
                pTooltip.add(
                    Component.translatable(
                        "tooltip.$MODID.storage_crate.entry",
                        stored.hoverName,
                        stored.count
                    ).withStyle(ChatFormatting.GRAY)
                )
            }

            if (storedStacks.size > MAX_PREVIEW_LINES) {
                pTooltip.add(
                    Component.translatable(
                        "tooltip.$MODID.storage_crate.more",
                        storedStacks.size - MAX_PREVIEW_LINES
                    ).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)
                )
            }
        }
        else {
            pTooltip.add(
                Component.translatable(
                    "tooltip.$MODID.storage_crate.capacity",
                    options.slotCount
                ).withStyle(ChatFormatting.GRAY)
            )
        }

        pTooltip.add(Component.translatable("tooltip.$MODID.storage_crate.retains").withStyle(ChatFormatting.GRAY))

        if (options.blastResistant) {
            pTooltip.add(
                Component.translatable("tooltip.$MODID.storage_crate.blast_resistant").withStyle(ChatFormatting.GRAY)
            )
        }
    }

    companion object {
        const val CONTENTS_KEY = "crateContents"

        private const val ITEMS_KEY = "Items"
        private const val MAX_EMPTY_STACK_SIZE = 64
        private const val MAX_PREVIEW_LINES = 6

        fun canStore(stack: ItemStack): Boolean {
            if (stack.isEmpty) {
                return true
            }

            if (stack.item is StorageCrateBlockItem) {
                return false
            }

            if (Block.byItem(stack.item) is ShulkerBoxBlock) {
                return false
            }

            if (!stack.item.canFitInsideContainerItems()) {
                return false
            }

            return true
        }

        fun hasStoredItems(stack: ItemStack): Boolean {
            val tag = stack.getTagElement(CONTENTS_KEY)
                ?: return false

            return !tag.getList(ITEMS_KEY, Tag.TAG_COMPOUND.toInt()).isEmpty()
        }

        fun readStoredStacks(stack: ItemStack, slotCount: Int): List<ItemStack> {
            val tag = stack.getTagElement(CONTENTS_KEY)
                ?: return emptyList()

            val handler = ItemStackHandler(slotCount)
            handler.deserializeNBT(tag)

            val result = ArrayList<ItemStack>()

            for (slot in 0 until handler.slots) {
                val entry = handler.getStackInSlot(slot)

                if (!entry.isEmpty) {
                    result.add(entry)
                }
            }

            return result
        }
    }
}

class StorageCrateBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Storage.STORAGE_CRATE_BLOCK_ENTITY.get(), pos, state),
    MenuProvider,
    Nameable,
    ComponentDisplay
{
    val options get() = (blockState.block as StorageCrateBlock).options

    val inventory = object : ItemStackHandler(options.slotCount) {
        override fun isItemValid(slot: Int, stack: ItemStack) = StorageCrateBlockItem.canStore(stack)

        override fun onContentsChanged(slot: Int) {
            setChanged()
        }
    }

    private val inventoryLazy = LazyOptional.of { inventory }

    private var customNameComponent: Component? = null

    fun setCustomName(name: Component) {
        customNameComponent = name
        setChanged()
    }

    override fun getName(): Component = customNameComponent ?: blockState.block.name

    override fun getCustomName(): Component? = customNameComponent

    override fun getDisplayName(): Component = name

    fun countFilledSlots(): Int {
        var filled = 0

        for (slot in 0 until inventory.slots) {
            if (!inventory.getStackInSlot(slot).isEmpty) {
                filled++
            }
        }

        return filled
    }

    fun shouldDropInCreative() = countFilledSlots() > 0 || customNameComponent != null

    fun writeToItemStack(stack: ItemStack) {
        if (countFilledSlots() > 0) {
            stack.orCreateTag.put(StorageCrateBlockItem.CONTENTS_KEY, inventory.serializeNBT())
        }
        else {
            stack.removeTagKey(StorageCrateBlockItem.CONTENTS_KEY)
        }

        val custom = customNameComponent

        if (custom != null) {
            stack.setHoverName(custom)
        }
    }

    fun readFromItemStack(stack: ItemStack) {
        val tag = stack.getTagElement(StorageCrateBlockItem.CONTENTS_KEY)

        if (tag != null) {
            inventory.deserializeNBT(tag)
            ensureSlotCount()
            setChanged()
        }
    }

    private fun ensureSlotCount() {
        if (inventory.slots == options.slotCount) {
            return
        }

        val savedStacks = ArrayList<ItemStack>(options.slotCount)

        for (slot in 0 until minOf(inventory.slots, options.slotCount)) {
            savedStacks.add(inventory.getStackInSlot(slot).copy())
        }

        inventory.setSize(options.slotCount)

        savedStacks.forEachIndexed { index, stack ->
            inventory.setStackInSlot(index, stack)
        }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return inventoryLazy.cast()
        }

        return super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        inventoryLazy.invalidate()
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY_KEY, inventory.serializeNBT())

        val custom = customNameComponent

        if (custom != null) {
            pTag.putString(CUSTOM_NAME_KEY, Component.Serializer.toJson(custom))
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)

        if (pTag.contains(INVENTORY_KEY)) {
            inventory.deserializeNBT(pTag.getCompound(INVENTORY_KEY))
            ensureSlotCount()
        }

        if (pTag.contains(CUSTOM_NAME_KEY)) {
            customNameComponent = Component.Serializer.fromJson(pTag.getString(CUSTOM_NAME_KEY))
        }
    }

    override fun createMenu(pContainerId: Int, pPlayerInventory: Inventory, pPlayer: Player) =
        StorageCrateMenu(pContainerId, pPlayerInventory, this)

    override fun submitDisplay(builder: ComponentDisplayList) {
        val filled = countFilledSlots()
        builder.add(Component.translatable("waila.$MODID.storage_crate.slots", filled, options.slotCount))

        var shown = 0

        for (slot in 0 until inventory.slots) {
            val stack = inventory.getStackInSlot(slot)

            if (stack.isEmpty) {
                continue
            }

            builder.add(
                Component.translatable("tooltip.$MODID.storage_crate.entry", stack.hoverName, stack.count)
                    .withStyle(ChatFormatting.GRAY)
            )
            shown++

            if (shown >= MAX_WAILA_ITEMS) {
                break
            }
        }
    }

    companion object {
        private const val INVENTORY_KEY = "inventory"
        private const val CUSTOM_NAME_KEY = "customName"
        private const val MAX_WAILA_ITEMS = 3
    }
}

class StorageCrateMenu(
    containerId: Int,
    playerInventory: Inventory,
    val crateInventory: IItemHandler,
    val rows: Int,
    private val access: ContainerLevelAccess,
    private val validBlock: Block?
) : AbstractContainerMenu(Eln2Storage.STORAGE_CRATE_MENU.get(), containerId) {
    val crateSlotCount = rows * StorageCrateOptions.COLUMNS

    constructor(containerId: Int, playerInventory: Inventory, blockEntity: StorageCrateBlockEntity) : this(
        containerId,
        playerInventory,
        blockEntity.inventory,
        blockEntity.options.rows,
        ContainerLevelAccess.create(blockEntity.level!!, blockEntity.blockPos),
        blockEntity.blockState.block
    )

    init {
        for (row in 0 until rows) {
            for (column in 0 until StorageCrateOptions.COLUMNS) {
                val index = row * StorageCrateOptions.COLUMNS + column
                addSlot(
                    StorageCrateSlot(
                        crateInventory,
                        index,
                        SLOT_LEFT + column * SLOT_STEP,
                        CRATE_TOP + row * SLOT_STEP
                    )
                )
            }
        }

        val playerTop = playerInventoryTop(rows)

        for (row in 0 until PLAYER_ROWS) {
            for (column in 0 until StorageCrateOptions.COLUMNS) {
                val index = column + row * StorageCrateOptions.COLUMNS + StorageCrateOptions.COLUMNS
                addSlot(
                    Slot(
                        playerInventory,
                        index,
                        SLOT_LEFT + column * SLOT_STEP,
                        playerTop + row * SLOT_STEP
                    )
                )
            }
        }

        val hotbarTop = hotbarTop(rows)

        for (column in 0 until StorageCrateOptions.COLUMNS) {
            addSlot(
                Slot(
                    playerInventory,
                    column,
                    SLOT_LEFT + column * SLOT_STEP,
                    hotbarTop
                )
            )
        }
    }

    override fun stillValid(pPlayer: Player): Boolean {
        val block = validBlock
            ?: return true

        return stillValid(access, pPlayer, block)
    }

    override fun removed(pPlayer: Player) {
        super.removed(pPlayer)
        access.execute { level, pos ->
            level.playSound(null, pos, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.5f, 1.1f)
        }
    }

    override fun quickMoveStack(pPlayer: Player, pIndex: Int): ItemStack {
        val slot = slots.getOrNull(pIndex)
            ?: return ItemStack.EMPTY

        if (!slot.hasItem()) {
            return ItemStack.EMPTY
        }

        val original = slot.item
        val copy = original.copy()

        if (pIndex < crateSlotCount) {
            if (!moveItemStackTo(original, crateSlotCount, slots.size, true)) {
                return ItemStack.EMPTY
            }
        }
        else {
            if (!StorageCrateBlockItem.canStore(original)) {
                return ItemStack.EMPTY
            }

            if (!moveItemStackTo(original, 0, crateSlotCount, false)) {
                return ItemStack.EMPTY
            }
        }

        if (original.isEmpty) {
            slot.setByPlayer(ItemStack.EMPTY)
        }
        else {
            slot.setChanged()
        }

        slot.onTake(pPlayer, original)
        return copy
    }

    private class StorageCrateSlot(
        handler: IItemHandler,
        index: Int,
        xPosition: Int,
        yPosition: Int
    ) : SlotItemHandler(handler, index, xPosition, yPosition) {
        override fun mayPlace(stack: ItemStack) = StorageCrateBlockItem.canStore(stack)

        override fun setChanged() {
            notifyHandler()
        }
    }

    companion object {
        const val PANEL_WIDTH = 176
        const val SLOT_LEFT = 8
        const val SLOT_STEP = 18
        const val CRATE_TOP = 18
        const val PLAYER_ROWS = 3

        fun playerLabelTop(rows: Int) = CRATE_TOP + rows * SLOT_STEP + 2

        fun playerInventoryTop(rows: Int) = CRATE_TOP + rows * SLOT_STEP + 13

        fun hotbarTop(rows: Int) = playerInventoryTop(rows) + PLAYER_ROWS * SLOT_STEP + 4

        fun panelHeight(rows: Int) = hotbarTop(rows) + SLOT_STEP + 7

        @ClientOnly
        fun read(containerId: Int, inventory: Inventory, buffer: FriendlyByteBuf): StorageCrateMenu {
            val pos = buffer.readBlockPos()
            val rows = buffer.readVarInt().coerceIn(1, 6)
            val blockState = inventory.player.level().getBlockState(pos)

            return StorageCrateMenu(
                containerId,
                inventory,
                ItemStackHandler(rows * StorageCrateOptions.COLUMNS),
                rows,
                ContainerLevelAccess.NULL,
                blockState.block
            )
        }
    }
}
