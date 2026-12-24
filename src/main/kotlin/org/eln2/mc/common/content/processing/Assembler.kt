@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.processing

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.Util
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.CraftingContainer
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.inventory.TransientCraftingContainer
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.CraftingRecipe
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.RemoteControlledLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

//#region Model

data class AssemblerOptions(
    val load: RemoteControlledLoadOptions,
    val energyPerProduct: Quantity<Energy>
)

enum class AssemblerStatus(val translationKey: String) {
    NoRecipe("no_recipe"),
    MissingParts("missing_parts"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Working("working");

    val component: Component get() = Component.translatable("waila.$MODID.assembler_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

class AssemblerState(val isWorking: Boolean, val product: ItemStack) {
    fun isSameAs(other: AssemblerState) =
        isWorking == other.isWorking && ItemStack.isSameItemSameTags(product, other.product)

    companion object {
        val IDLE = AssemblerState(false, ItemStack.EMPTY)

        fun serialize(state: AssemblerState, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(state.isWorking)
            buffer.writeItem(state.product)
        }

        fun deserialize(buffer: FriendlyByteBuf) = AssemblerState(buffer.readBoolean(), buffer.readItem())
    }
}

//#endregion

//#region Cell

class AssemblerCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: AssemblerOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load) {
    @CrossThreadAccess @Volatile
    var isReady = false

    @CrossThreadAccess
    var absorbedEnergy = Quantity<Energy>(0.0)
        private set

    val isFinished get() = absorbedEnergy >= options.energyPerProduct
    val progress get() = (!absorbedEnergy / !options.energyPerProduct).coerceIn(0.0, 1.0)

    override val demandedPower: Double
        get() = if (isReady && !isFinished) {
            !loadOptions.ratedPower * powerCommand
        }
        else {
            0.0
        }

    override fun consume(energy: Double, dt: Double) {
        if (isReady) {
            absorbedEnergy = Quantity(!absorbedEnergy + energy)
        }
    }

    @OnServerThread
    fun startOver() {
        absorbedEnergy = Quantity(0.0)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? AssemblerBlockEntity)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(ABSORBED_ENERGY, !absorbedEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        absorbedEnergy = Quantity(tag.getDouble(ABSORBED_ENERGY))
    }

    companion object {
        private const val ABSORBED_ENERGY = "absorbedEnergy"
    }
}

//#endregion

//#region Inventory

class AssemblerInventory(
    private val levelSupplier: () -> Level?,
    private val onChanged: () -> Unit
) : ItemStackHandler(SLOT_COUNT) {
    private object DetachedMenu : AbstractContainerMenu(null, -1) {
        override fun quickMoveStack(pPlayer: Player, pIndex: Int): ItemStack = ItemStack.EMPTY

        override fun stillValid(pPlayer: Player) = false
    }

    /**
     * Holds one of each part of the memorized recipe.
     * */
    val pattern = object : ItemStackHandler(GRID_SIZE) {
        override fun onContentsChanged(slot: Int) {
            isRecipeOutdated = true
        }

        override fun onLoad() {
            isRecipeOutdated = true
        }
    }

    /**
     * Shows what the recipe in the grid or the memorized one makes.
     * */
    val preview = ItemStackHandler(1)

    private var isRecipeOutdated = true
    private var memorizedRecipe: CraftingRecipe? = null

    val hasPattern get() = (0 until GRID_SIZE).any { !pattern.getStackInSlot(it).isEmpty }

    private val parts get() = List(GRID_SIZE) { getStackInSlot(it) }
    private val patternParts get() = List(GRID_SIZE) { pattern.getStackInSlot(it) }

    val recipe: CraftingRecipe?
        get() {
            if (isRecipeOutdated) {
                isRecipeOutdated = false
                memorizedRecipe = findRecipe(patternParts)
            }

            return memorizedRecipe
        }

    private fun createContainer(stacks: List<ItemStack>): CraftingContainer {
        val container = TransientCraftingContainer(DetachedMenu, GRID_WIDTH, GRID_WIDTH)

        stacks.forEachIndexed { index, stack ->
            container.setItem(index, ItemHandlerHelper.copyStackWithSize(stack, 1))
        }

        return container
    }

    private fun findRecipe(stacks: List<ItemStack>): CraftingRecipe? {
        val level = levelSupplier()
            ?: return null

        if (stacks.all { it.isEmpty }) {
            return null
        }

        return level.recipeManager
            .getRecipeFor(RecipeType.CRAFTING, createContainer(stacks), level)
            .orElse(null)
    }

    fun togglePattern() {
        if (hasPattern) {
            repeat(GRID_SIZE) { pattern.setStackInSlot(it, ItemStack.EMPTY) }
        }
        else if (findRecipe(parts) != null) {
            repeat(GRID_SIZE) {
                pattern.setStackInSlot(it, ItemHandlerHelper.copyStackWithSize(getStackInSlot(it), 1))
            }
        }

        onChanged()
    }

    fun updatePreview() {
        val level = levelSupplier()
            ?: return

        val product = if (hasPattern) {
            recipe?.assemble(createContainer(patternParts), level.registryAccess())
        }
        else {
            findRecipe(parts)?.assemble(createContainer(parts), level.registryAccess())
        }

        preview.setStackInSlot(0, product ?: ItemStack.EMPTY)
    }

    /**
     * Checks if the [stack] can take the place of the memorized part in the [slot].
     * */
    fun acceptsPart(slot: Int, stack: ItemStack): Boolean {
        val expected = pattern.getStackInSlot(slot)

        if (expected.isEmpty || stack.isEmpty) {
            return false
        }

        if (ItemStack.isSameItemSameTags(expected, stack)) {
            return true
        }

        val level = levelSupplier()
            ?: return false

        val alternative = patternParts.toMutableList().also { it[slot] = stack }

        return recipe?.matches(createContainer(alternative), level) == true
    }

    override fun isItemValid(slot: Int, stack: ItemStack) = when {
        slot in OUTPUT_SLOTS -> false
        hasPattern -> acceptsPart(slot, stack)
        else -> true
    }

    override fun getSlotLimit(slot: Int) = if (slot in OUTPUT_SLOTS) {
        super.getSlotLimit(slot)
    }
    else {
        PART_LIMIT
    }

    override fun onContentsChanged(slot: Int) = onChanged()

    /**
     * Spreads the [stack] evenly over all the places of the memorized recipe that need it.
     * @return The items that didn't fit.
     * */
    fun insertParts(stack: ItemStack, simulate: Boolean): ItemStack {
        val limit = min(PART_LIMIT, stack.maxStackSize)

        val counts = (0 until GRID_SIZE)
            .filter {
                val current = getStackInSlot(it)

                (current.isEmpty || ItemHandlerHelper.canItemStacksStack(current, stack)) && acceptsPart(it, stack)
            }
            .associateWithTo(LinkedHashMap()) { getStackInSlot(it).count }

        var remaining = stack.count

        while (remaining > 0) {
            val (slot, count) = counts.minByOrNull { it.value }
                ?: break

            if (count >= limit) {
                break
            }

            counts[slot] = count + 1
            remaining--
        }

        if (!simulate && remaining != stack.count) {
            counts.forEach { (slot, count) ->
                setStackInSlot(slot, ItemHandlerHelper.copyStackWithSize(stack, count))
            }
        }

        return ItemHandlerHelper.copyStackWithSize(stack, remaining)
    }

    /**
     * Gets everything that comes out if the parts in the grid are put together, or null if some are missing.
     * */
    fun evaluateProducts(): List<ItemStack>? {
        val level = levelSupplier()
            ?: return null

        val recipe = this.recipe
            ?: return null

        val container = createContainer(parts)

        if (!recipe.matches(container, level)) {
            return null
        }

        val product = recipe.assemble(container, level.registryAccess())

        if (product.isEmpty) {
            return null
        }

        return listOf(product) + recipe.getRemainingItems(container).filter { !it.isEmpty }
    }

    fun hasSpaceFor(products: List<ItemStack>): Boolean {
        val outputs = ItemStackHandler(OUTPUT_SLOTS.count())

        OUTPUT_SLOTS.forEachIndexed { index, slot ->
            outputs.setStackInSlot(index, getStackInSlot(slot).copy())
        }

        return products.all { ItemHandlerHelper.insertItemStacked(outputs, it.copy(), false).isEmpty }
    }

    fun assemble(products: List<ItemStack>) {
        repeat(GRID_SIZE) { extractItem(it, 1, false) }

        products.forEach { product ->
            var remainder = product.copy()

            OUTPUT_SLOTS.sortedBy { getStackInSlot(it).isEmpty }.forEach { slot ->
                remainder = storeProduct(slot, remainder)
            }

            check(remainder.isEmpty)
        }
    }

    private fun storeProduct(slot: Int, product: ItemStack): ItemStack {
        val current = getStackInSlot(slot)

        if (product.isEmpty || (!current.isEmpty && !ItemHandlerHelper.canItemStacksStack(current, product))) {
            return product
        }

        val accepted = min(product.count, product.maxStackSize - current.count)

        if (accepted > 0) {
            setStackInSlot(slot, ItemHandlerHelper.copyStackWithSize(product, current.count + accepted))
        }

        return ItemHandlerHelper.copyStackWithSize(product, product.count - max(accepted, 0))
    }

    companion object {
        const val GRID_WIDTH = 3
        const val GRID_SIZE = GRID_WIDTH * GRID_WIDTH
        val OUTPUT_SLOTS = GRID_SIZE until GRID_SIZE + 3
        val SLOT_COUNT = OUTPUT_SLOTS.last + 1
        private const val PART_LIMIT = 16
    }
}

class AssemblerItemHandler(private val inventory: AssemblerInventory, private val takesParts: Boolean) : IItemHandler {
    override fun getSlots() = 1 + AssemblerInventory.OUTPUT_SLOTS.count()

    private fun outputSlot(slot: Int) = AssemblerInventory.OUTPUT_SLOTS.first + slot - 1

    override fun getStackInSlot(slot: Int): ItemStack = if (slot == PART_SLOT) {
        ItemStack.EMPTY
    }
    else {
        inventory.getStackInSlot(outputSlot(slot))
    }

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
        if (slot == PART_SLOT && takesParts) {
            inventory.insertParts(stack, simulate)
        }
        else {
            stack
        }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = if (slot == PART_SLOT) {
        ItemStack.EMPTY
    }
    else {
        inventory.extractItem(outputSlot(slot), amount, simulate)
    }

    override fun getSlotLimit(slot: Int) = MAX_STACK_SIZE

    override fun isItemValid(slot: Int, stack: ItemStack) =
        slot == PART_SLOT && takesParts && inventory.insertParts(stack, true).count < stack.count

    companion object {
        private const val PART_SLOT = 0
        private const val MAX_STACK_SIZE = 64
    }
}

//#endregion

//#region Block

class AssemblerBlock : UprightHorizontalDirectionCellBlock<AssemblerCell>() {
    override fun getCellProvider() = Eln2Processing.ASSEMBLER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = AssemblerBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(Component.translatable("tooltip.$MODID.assembler.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.assembler.sides").withStyle(ChatFormatting.GRAY))
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult = openMenu(pLevel, pPos, pPlayer)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? AssemblerBlockEntity)?.also {
                it.dropContents()
                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        fun openMenu(level: Level, position: BlockPos, player: Player) =
            level.constructMenuHelper2<AssemblerBlockEntity>(
                position,
                player,
                Component.translatable("block.$MODID.assembler"),
                ::AssemblerMenu
            )
    }
}

class AssemblerBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<AssemblerCell>(pos, state, Eln2Processing.ASSEMBLER_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<AssemblerBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.ASSEMBLER_DELEGATE_MAP.value

    private var isInventoryChanged = true
    private var products: List<ItemStack>? = null
    private var sentState = AssemblerState.IDLE

    val inventory = AssemblerInventory({ level }) {
        isInventoryChanged = true
        setChanged()
    }

    val menuData = AssemblerMenuData()

    var status = AssemblerStatus.NoRecipe
        private set

    private val inputLazy = LazyOptional.of { AssemblerItemHandler(inventory, true) }
    private val outputLazy = LazyOptional.of { AssemblerItemHandler(inventory, false) }

    @ClientOnly
    var state = AssemblerState.IDLE
        private set

    private val outputSide get() = representativeFacing.clockWise

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap != ForgeCapabilities.ITEM_HANDLER -> super.getCapability(cap, side)
        side == outputSide -> outputLazy.cast()
        else -> inputLazy.cast()
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        inputLazy.invalidate()
        outputLazy.invalidate()
    }

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = AssemblerBlock.openMenu(level!!, blockPos, pPlayer)

    @ServerOnly
    fun togglePattern() {
        inventory.togglePattern()
        cell.startOver()
    }

    @ServerOnly
    fun update() {
        if (isInventoryChanged) {
            isInventoryChanged = false
            products = inventory.evaluateProducts()
            inventory.updatePreview()
        }

        finishProduct()
        deliverProducts()
        updateStatus()

        menuData.progress = cell.progress
        menuData.status = status

        sendState()
    }

    private fun finishProduct() {
        val products = this.products

        if (products == null || !cell.isFinished || !inventory.hasSpaceFor(products)) {
            return
        }

        inventory.assemble(products)
        cell.startOver()
        this.products = inventory.evaluateProducts()

        level!!.playSound(null, blockPos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.25f, 1.4f)
    }

    private fun deliverProducts() {
        if (level!!.gameTime % DELIVERY_INTERVAL != 0L) {
            return
        }

        val slots = AssemblerInventory.OUTPUT_SLOTS.filter { !inventory.getStackInSlot(it).isEmpty }

        if (slots.isEmpty()) {
            return
        }

        val position = blockPos.relative(representativeFacing).relative(outputSide)

        if (!level!!.isLoaded(position)) {
            return
        }

        val receiver = level!!.getBlockEntity(position)
            ?.getCapability(ForgeCapabilities.ITEM_HANDLER, outputSide.opposite)
            ?.resolve()
            ?.orElse(null)
            ?: return

        slots.forEach { slot ->
            val stack = inventory.getStackInSlot(slot)
            val remainder = ItemHandlerHelper.insertItemStacked(receiver, stack.copy(), false)

            if (remainder.count != stack.count) {
                inventory.setStackInSlot(slot, remainder)
            }
        }
    }

    private fun updateStatus() {
        val products = this.products

        val obstacle = when {
            !inventory.hasPattern -> AssemblerStatus.NoRecipe
            products == null -> AssemblerStatus.MissingParts
            !inventory.hasSpaceFor(products) -> AssemblerStatus.OutputFull
            else -> null
        }

        cell.isReady = obstacle == null

        status = obstacle
            ?: cell.fault?.let { AssemblerStatus.of(it) }
            ?: AssemblerStatus.Working
    }

    @ServerOnly
    private fun sendState() {
        val state = AssemblerState(
            status == AssemblerStatus.Working,
            if (inventory.hasPattern) {
                inventory.preview.getStackInSlot(0).copy()
            }
            else {
                ItemStack.EMPTY
            }
        )

        if (!state.isSameAs(sentState)) {
            sentState = state
            sendBulkPacket(AssemblerState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendBulkPacket(AssemblerState::serialize, sentState)

        return super.getUpdateTag()
    }

    @ServerOnly
    fun dropContents() {
        for (slot in 0 until inventory.slots) {
            Containers.dropItemStack(
                level!!,
                blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(),
                inventory.getStackInSlot(slot)
            )
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<AssemblerState>(AssemblerState::deserialize) {
            state = it
        }
    }

    override fun getRenderBoundingBox(): AABB =
        AABB(blockPos).minmax(AABB(blockPos.relative(representativeFacing).above()))

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.put(PATTERN, inventory.pattern.serializeNBT())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        inventory.pattern.deserializeNBT(pTag.getCompound(PATTERN))
        isInventoryChanged = true
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)

        inventory.preview.getStackInSlot(0).takeIf { inventory.hasPattern && !it.isEmpty }?.also {
            builder.add(it.hoverName)
        }

        builder.quantityInput(cell.inputPower)

        if (status == AssemblerStatus.Working) {
            builder.progress(cell.progress)
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val INVENTORY = "inventory"
        private const val PATTERN = "pattern"
        private const val DELIVERY_INTERVAL = 4L
    }
}

//#endregion

//#region Menu

class AssemblerMenuData : SimpleContainerData(2) {
    var progress: Double
        get() = this.get(PROGRESS) / RESOLUTION
        set(value) { this.set(PROGRESS, (value * RESOLUTION).toInt()) }

    var status: AssemblerStatus
        get() = AssemblerStatus.entries[this.get(STATUS)]
        set(value) { this.set(STATUS, value.ordinal) }

    companion object {
        private const val PROGRESS = 0
        private const val STATUS = 1
        private const val RESOLUTION = 16384.0
    }
}

class AssemblerMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    val inventory: AssemblerInventory,
    val data: AssemblerMenuData,
    val access: ContainerLevelAccess,
    private val onToggle: () -> Unit
) : AbstractContainerMenu(Eln2Processing.ASSEMBLER_MENU.get(), pContainerId) {
    /**
     * Never shown, only used to send its item to the client.
     * */
    private class HiddenSlot(handler: IItemHandler, index: Int) : SlotItemHandler(handler, index, 0, 0) {
        override fun mayPlace(stack: ItemStack) = false

        override fun mayPickup(playerIn: Player) = false

        override fun isActive() = false
    }

    @ServerOnly
    constructor(entity: AssemblerBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        entity::togglePattern
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        AssemblerInventory({ playerInventory.player.level() }) { },
        AssemblerMenuData(),
        ContainerLevelAccess.NULL,
        { }
    )

    init {
        repeat(AssemblerInventory.GRID_SIZE) {
            addSlot(SlotItemHandler(inventory, it, gridX(it), gridY(it)))
        }

        AssemblerInventory.OUTPUT_SLOTS.forEachIndexed { index, slot ->
            addSlot(SlotItemHandler(inventory, slot, OUTPUT_X, GRID_Y + SLOT_PITCH * index))
        }

        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)

        repeat(AssemblerInventory.GRID_SIZE) {
            addSlot(HiddenSlot(inventory.pattern, it))
        }

        addSlot(HiddenSlot(inventory.preview, 0))
        addDataSlots(data)
    }

    override fun clickMenuButton(pPlayer: Player, pId: Int): Boolean {
        if (pId != TOGGLE_BUTTON) {
            return false
        }

        onToggle()

        return true
    }

    override fun stillValid(pPlayer: Player) = stillValid(access, pPlayer, Eln2Processing.ASSEMBLER_BLOCK.get())

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex) {
        slots[pIndex].container === pPlayer.inventory && slots[it] is HiddenSlot
    }

    companion object {
        const val TOGGLE_BUTTON = 0
        const val PLAYER_SLOT_COUNT = 36
        val FIRST_PLAYER_SLOT = AssemblerInventory.SLOT_COUNT
        const val SLOT_PITCH = 18
        const val GRID_Y = 17
        private const val GRID_X = 26
        private const val OUTPUT_X = 146

        fun gridX(index: Int) = GRID_X + SLOT_PITCH * (index % AssemblerInventory.GRID_WIDTH)

        fun gridY(index: Int) = GRID_Y + SLOT_PITCH * (index / AssemblerInventory.GRID_WIDTH)
    }
}

class AssemblerScreen(menu: AssemblerMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<AssemblerMenu>(menu, playerInventory, title)
{
    private lateinit var toggleButton: Button

    override fun init() {
        super.init()

        toggleButton = addRenderableWidget(
            Button.builder(Component.empty()) { toggle() }
                .bounds(leftPos + BUTTON_X, topPos + BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build()
        )

        updateButton()
    }

    private fun toggle() {
        minecraft?.gameMode?.handleInventoryButtonClick(menu.containerId, AssemblerMenu.TOGGLE_BUTTON)
    }

    override fun containerTick() {
        super.containerTick()
        updateButton()
    }

    private fun updateButton() {
        val hasPattern = menu.inventory.hasPattern

        toggleButton.message = Component.translatable(
            if (hasPattern) {
                "gui.$MODID.assembler.clear"
            }
            else {
                "gui.$MODID.assembler.set"
            }
        )

        toggleButton.active = hasPattern || !menu.inventory.preview.getStackInSlot(0).isEmpty
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)

        pGuiGraphics.blit(
            TEXTURE,
            leftPos + ARROW_X, topPos + ARROW_Y,
            ARROW_U, 0,
            (menu.data.progress * ARROW_WIDTH).toInt(), ARROW_HEIGHT
        )

        renderGhosts(pGuiGraphics)
    }

    private fun renderGhosts(graphics: GuiGraphics) {
        repeat(AssemblerInventory.GRID_SIZE) {
            if (menu.inventory.getStackInSlot(it).isEmpty) {
                renderGhost(
                    graphics,
                    menu.inventory.pattern.getStackInSlot(it),
                    AssemblerMenu.gridX(it),
                    AssemblerMenu.gridY(it)
                )
            }
        }

        val preview = menu.inventory.preview.getStackInSlot(0)

        if (!preview.isEmpty) {
            graphics.renderFakeItem(preview, leftPos + PREVIEW_X, topPos + PREVIEW_Y)
            graphics.renderItemDecorations(font, preview, leftPos + PREVIEW_X, topPos + PREVIEW_Y)
        }
    }

    private fun renderGhost(graphics: GuiGraphics, stack: ItemStack, x: Int, y: Int) {
        if (stack.isEmpty) {
            return
        }

        val left = leftPos + x
        val top = topPos + y

        graphics.renderFakeItem(stack, left, top)
        graphics.fill(RenderType.guiGhostRecipeOverlay(), left, top, left + ITEM_SIZE, top + ITEM_SIZE, GHOST_COLOR)
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        pGuiGraphics.drawString(font, menu.data.status.component, STATUS_X, STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val preview = menu.inventory.preview.getStackInSlot(0)

        val isOnPreview = isHovering(
            PREVIEW_X, PREVIEW_Y,
            ITEM_SIZE, ITEM_SIZE,
            pMouseX.toDouble(), pMouseY.toDouble()
        )

        if (isOnPreview && !preview.isEmpty) {
            pGuiGraphics.renderTooltip(font, preview, pMouseX, pMouseY)
        }
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/assembler.png")
        private const val BUTTON_X = 88
        private const val BUTTON_Y = 53
        private const val BUTTON_WIDTH = 46
        private const val BUTTON_HEIGHT = 16
        private const val PREVIEW_X = 103
        private const val PREVIEW_Y = 16
        private const val ITEM_SIZE = 16
        private const val ARROW_X = 88
        private const val ARROW_Y = 37
        private const val ARROW_U = 176
        private const val ARROW_WIDTH = 46
        private const val ARROW_HEIGHT = 12
        private const val STATUS_X = 8
        private const val STATUS_Y = 73
        private const val LABEL_COLOR = 0x404040
        private const val GHOST_COLOR = 0x60FFFFFF
    }
}

//#endregion

//#region Rendering

class AssemblerRenderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<AssemblerBlockEntity> {
    private val itemRenderer = context.itemRenderer

    override fun render(
        pBlockEntity: AssemblerBlockEntity,
        pPartialTick: Float,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        val product = pBlockEntity.state.product

        if (product.isEmpty) {
            return
        }

        val facing = pBlockEntity.representativeFacing
        val model = itemRenderer.getModel(product, pBlockEntity.level, null, 0)

        pPoseStack.pushPose()
        pPoseStack.translate(0.5 + facing.stepX, TABLE_HEIGHT, 0.5 + facing.stepZ)
        pPoseStack.mulPose(Axis.YP.rotationDegrees(180.0f - facing.toYRot()))

        if (model.isGui3d) {
            pPoseStack.translate(0.0, BLOCK_SIZE * 0.25, 0.0)
            pPoseStack.scale(BLOCK_SIZE, BLOCK_SIZE, BLOCK_SIZE)
        }
        else {
            pPoseStack.translate(0.0, FLAT_SIZE / 32.0, 0.0)
            pPoseStack.mulPose(Axis.XP.rotationDegrees(90.0f))
            pPoseStack.scale(FLAT_SIZE, FLAT_SIZE, FLAT_SIZE)
        }

        itemRenderer.render(
            product, ItemDisplayContext.FIXED, false,
            pPoseStack, pBuffer, pPackedLight, pPackedOverlay, model
        )

        pPoseStack.popPose()
    }

    companion object {
        private const val TABLE_HEIGHT = 11.0 / 16.0
        private const val BLOCK_SIZE = 0.7f
        private const val FLAT_SIZE = 0.45f
    }
}

class AssemblerBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: AssemblerBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<AssemblerBlockEntity>(ctx, blockEntity, partialTick) {
    private val carriage = createInstance(FlwModels.ASSEMBLER_CARRIAGE)
    private val tool = createInstance(FlwModels.ASSEMBLER_TOOL)
    private val activity = FramerateIndependentSmoother1d(ACTIVITY_SMOOTHING)

    init {
        createInstance(FlwModels.ASSEMBLER_CABINET).toMachineFrame().setChanged()
        createInstance(FlwModels.ASSEMBLER_TABLE).toMachineFrame().translate(0.0, 0.0, -1.0).setChanged()
        pose()
    }

    override fun pose() {
        activity.update(
            if (blockEntity.state.isWorking) {
                1.0
            }
            else {
                0.0
            }
        )

        val time = Util.getMillis() / 1000.0
        val sweep = activity.value * SWEEP_DISTANCE * sin(2.0 * PI * time / SWEEP_PERIOD)
        val stroke = activity.value * STROKE_DISTANCE * max(0.0, sin(2.0 * PI * time / STROKE_PERIOD))

        carriage.toMachineFrame()
            .translate(sweep, 0.0, -1.0)
            .setChanged()

        tool.toMachineFrame()
            .translate(sweep, -stroke, -1.0)
            .setChanged()
    }

    companion object {
        private const val ACTIVITY_SMOOTHING = 0.3
        private const val SWEEP_DISTANCE = 0.2
        private const val SWEEP_PERIOD = 2.3
        private const val STROKE_DISTANCE = 0.3
        private const val STROKE_PERIOD = 0.6
    }
}

//#endregion
