@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.processing

import com.google.gson.JsonObject
import net.minecraft.ChatFormatting
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.CriterionTriggerInstance
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.data.recipes.FinishedRecipe
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvent
import net.minecraft.util.GsonHelper
import net.minecraft.world.Containers
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.IItemHandlerModifiable
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.registries.ForgeRegistries
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Power
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.eln2.mc.ClientOnly
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.containers.SlotItemHandlerWithPlacePredicate
import org.eln2.mc.common.containers.SlotItemHandlerWithPlacePredicateAndSkipPickupCheck
import org.eln2.mc.common.content.fluid.PlayerFluidHandlerProvider
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.fluids.foundation.DrainOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.recipes.foundation.Eln2CustomRecipe
import org.eln2.mc.common.recipes.foundation.Eln2FinishedRecipe
import org.eln2.mc.common.recipes.foundation.Eln2NonStandardRecipe
import org.eln2.mc.common.recipes.foundation.Eln2RecipeSerializer
import org.eln2.mc.extensions.eln2StillValid
import org.eln2.mc.extensions.eln2Unlock
import org.eln2.mc.integration.ComponentDisplayList
import java.util.function.Consumer
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

class OilPressingRecipe(
    override val recipeSerializer: Serializer,
    override val recipeId: ResourceLocation,
    val input: Ingredient,
    val inputCount: Int,
    val outputFluid: FluidStack,
    val outputItem: ItemStack,
    val duration: Double
) : Eln2CustomRecipe<OilPressingRecipe>, Eln2NonStandardRecipe {
    override fun matches(pContainer: SimpleContainer, pLevel: Level): Boolean {
        val stack = pContainer.getItem(0)

        return input.test(stack) && stack.count >= inputCount
    }

    fun matchesInputItem(stack: ItemStack) = input.test(stack)

    class Builder(val recipe: RecipeType<OilPressingRecipe>) {
        var input: Ingredient = Ingredient.EMPTY
        var inputCount = 1
        var outputFluid: FluidStack = FluidStack.EMPTY
        var outputItem: ItemStack = ItemStack.EMPTY
        var duration = 4.0
        val advancement: Advancement.Builder = Advancement.Builder.advancement()

        fun withInput(ingredient: Ingredient, count: Int = 1) = this.also {
            input = ingredient
            inputCount = count
        }

        fun withOutputFluid(fluid: FluidStack) = this.also {
            outputFluid = fluid
        }

        fun withOutputItem(stack: ItemStack) = this.also {
            outputItem = stack
        }

        fun withDuration(seconds: Double) = this.also {
            duration = seconds
        }

        fun unlockedBy(name: String, trigger: CriterionTriggerInstance) = this.also {
            advancement.addCriterion(name, trigger)
        }

        fun save(consumer: Consumer<FinishedRecipe?>, id: ResourceLocation) {
            check(!input.isEmpty) { "Oil pressing recipe $id has no input" }
            check(!outputFluid.isEmpty) { "Oil pressing recipe $id has no output fluid" }

            if (advancement.criteria.isEmpty()) {
                LOG.error("No criterion for oil pressing recipe $id")
            }
            else {
                advancement.eln2Unlock(id)
            }

            consumer.accept(Result(this, id))
        }

        class Result(val parent: Builder, val recipeId: ResourceLocation) : Eln2FinishedRecipe {
            override fun serializeRecipeData(json: JsonObject) {
                json.add(INPUT, parent.input.toJson())
                json.addProperty(INPUT_COUNT, parent.inputCount)
                json.add(OUTPUT_FLUID, JsonObject().also {
                    it.addProperty(FLUID, ForgeRegistries.FLUIDS.getKey(parent.outputFluid.fluid)!!.toString())
                    it.addProperty(AMOUNT, parent.outputFluid.amount)
                })

                if (!parent.outputItem.isEmpty) {
                    json.add(OUTPUT_ITEM, JsonObject().also {
                        it.addProperty(ITEM, ForgeRegistries.ITEMS.getKey(parent.outputItem.item)!!.toString())
                        it.addProperty(COUNT, parent.outputItem.count)
                    })
                }

                json.addProperty(DURATION, parent.duration)
            }

            override fun getId() = recipeId

            override fun getType(): RecipeSerializer<*> = RecipeRegistry.getRecipeSerializer(parent.recipe)!!.get()

            override fun serializeAdvancement(): JsonObject? = parent.advancement.serializeToJson()

            override fun getAdvancementId() =
                ResourceLocation(recipeId.namespace, "recipes/oil_pressing/${recipeId.path}")
        }
    }

    class Serializer(override val recipeType: RecipeType<OilPressingRecipe>) :
        RecipeSerializer<OilPressingRecipe>,
        Eln2RecipeSerializer<OilPressingRecipe>
    {
        override fun fromJson(pRecipeId: ResourceLocation, pSerializedRecipe: JsonObject): OilPressingRecipe {
            val input = Ingredient.fromJson(pSerializedRecipe.get(INPUT))
            val inputCount = GsonHelper.getAsInt(pSerializedRecipe, INPUT_COUNT, 1)
            val fluidObject = GsonHelper.getAsJsonObject(pSerializedRecipe, OUTPUT_FLUID)
            val fluidLocation = ResourceLocation(GsonHelper.getAsString(fluidObject, FLUID))
            val fluid = ForgeRegistries.FLUIDS.getValue(fluidLocation)
                ?: error("Unknown fluid $fluidLocation in oil pressing recipe $pRecipeId")
            val fluidAmount = GsonHelper.getAsInt(fluidObject, AMOUNT)

            val outputItem = if (pSerializedRecipe.has(OUTPUT_ITEM)) {
                val itemObject = GsonHelper.getAsJsonObject(pSerializedRecipe, OUTPUT_ITEM)
                val itemLocation = ResourceLocation(GsonHelper.getAsString(itemObject, ITEM))
                val item = ForgeRegistries.ITEMS.getValue(itemLocation)
                    ?: error("Unknown item $itemLocation in oil pressing recipe $pRecipeId")
                val count = GsonHelper.getAsInt(itemObject, COUNT, 1)
                ItemStack(item, count)
            }
            else {
                ItemStack.EMPTY
            }

            val duration = GsonHelper.getAsDouble(pSerializedRecipe, DURATION, 4.0)

            return OilPressingRecipe(
                this,
                pRecipeId,
                input,
                inputCount,
                FluidStack(fluid, fluidAmount),
                outputItem,
                duration
            )
        }

        override fun fromNetwork(pRecipeId: ResourceLocation, pBuffer: FriendlyByteBuf): OilPressingRecipe {
            val input = Ingredient.fromNetwork(pBuffer)
            val inputCount = pBuffer.readVarInt()
            val outputFluid = pBuffer.readFluidStack()
            val outputItem = pBuffer.readItem()
            val duration = pBuffer.readDouble()

            return OilPressingRecipe(this, pRecipeId, input, inputCount, outputFluid, outputItem, duration)
        }

        override fun toNetwork(pBuffer: FriendlyByteBuf, pRecipe: OilPressingRecipe) {
            pRecipe.input.toNetwork(pBuffer)
            pBuffer.writeVarInt(pRecipe.inputCount)
            pBuffer.writeFluidStack(pRecipe.outputFluid)
            pBuffer.writeItem(pRecipe.outputItem)
            pBuffer.writeDouble(pRecipe.duration)
        }
    }

    companion object {
        private const val INPUT = "input"
        private const val INPUT_COUNT = "inputCount"
        private const val OUTPUT_FLUID = "outputFluid"
        private const val OUTPUT_ITEM = "outputItem"
        private const val FLUID = "fluid"
        private const val AMOUNT = "amount"
        private const val ITEM = "item"
        private const val COUNT = "count"
        private const val DURATION = "duration"
    }
}

data class OilPressOptions(
    val power: Quantity<Power>,
    val speed: Double,
    val thermalCoefficient: Double
)

class OilPressBlock<C : ProcessingCell>(
    workBox: ProcessingCellRegistryItem<C>,
    val options: OilPressOptions
) : ProcessingMachineBlock<C, OilPressBlockEntity<C>>(workBox) {
    override fun getTitle(): Component = Component.translatable("menu.$MODID.oil_press")

    override fun createMenu(
        pBlockEntity: OilPressBlockEntity<C>,
        pContainerId: Int,
        pPlayerInventory: Inventory
    ) = OilPressMenu(pBlockEntity, pContainerId, pPlayerInventory)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = OilPressBlockEntity<C>(pPos, pState)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block)) {
            val blockEntity = pLevel.getBlockEntity(pPos) as? OilPressBlockEntity<*>

            if (blockEntity != null) {
                for (slot in 0 until blockEntity.inventory.slots) {
                    val stack = blockEntity.inventory.getStackInSlot(slot)

                    if (!stack.isEmpty) {
                        Containers.dropItemStack(
                            pLevel,
                            pPos.x.toDouble(),
                            pPos.y.toDouble(),
                            pPos.z.toDouble(),
                            stack
                        )
                    }
                }
            }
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
        pTooltip.add(Component.translatable("tooltip.$MODID.oil_press.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.oil_press.sides").withStyle(ChatFormatting.GRAY))
    }
}

class OilPressData : SimpleContainerData(3) {
    val progress: Double
        get() = get(PROGRESS).toDouble() / PROGRESS_SCALE.toDouble()

    val fluid: FluidStack
        get() {
            val amount = get(AMOUNT)

            if (amount <= 0) {
                return FluidStack.EMPTY
            }

            return FluidStack(BuiltInRegistries.FLUID.byId(get(FLUID)), amount)
        }

    fun update(progressFraction: Double, fluidStack: FluidStack) {
        set(PROGRESS, (progressFraction.coerceIn(0.0, 1.0) * PROGRESS_SCALE).roundToInt())
        set(FLUID, BuiltInRegistries.FLUID.getId(fluidStack.fluid))
        set(AMOUNT, fluidStack.amount.coerceIn(0, Short.MAX_VALUE.toInt()))
    }

    companion object {
        private const val PROGRESS = 0
        private const val FLUID = 1
        private const val AMOUNT = 2
        private const val PROGRESS_SCALE = 1000
    }
}

class OilPressBlockEntity<C : ProcessingCell>(pPos: BlockPos, pState: BlockState) :
    ProcessingMachineBlockEntity<C>(pPos, pState),
    PlayerFluidHandlerProvider
{
    override val sound: RegistryObject<SoundEvent>
        get() = Eln2Processing.EXTRUDER_SOUND

    private val options get() = (blockState.block as OilPressBlock<*>).options

    private val outletSide: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    val tank = SingleFractionalFluidTank(TANK_CAPACITY, { true }, ::setChanged)

    override val playerFluidHandler get() = tank

    val inventory = object : ItemStackHandler(2) {
        override fun onContentsChanged(slot: Int) {
            setChanged()
        }

        override fun isItemValid(slot: Int, stack: ItemStack): Boolean {
            if (slot != INPUT_SLOT) {
                return false
            }

            val currentLevel = level
                ?: return true

            return currentLevel.recipeManager.getAllRecipesFor(Eln2Processing.OIL_PRESSING_RECIPE)
                .any { it.matchesInputItem(stack) }
        }
    }

    val data = OilPressData()

    private var elapsedSeconds = 0.0
    private var currentDuration = 1.0

    private val fluidHandler = DrainOnlyFluidHandler(tank)
    private val fluidLazy = LazyOptional.of { fluidHandler }
    private val itemHandler = object : IItemHandlerModifiable by inventory {
        override fun isItemValid(slot: Int, stack: ItemStack) =
            slot == INPUT_SLOT && inventory.isItemValid(slot, stack)

        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack {
            if (slot != INPUT_SLOT) {
                return stack
            }

            return inventory.insertItem(slot, stack, simulate)
        }

        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack {
            if (slot != OUTPUT_SLOT) {
                return ItemStack.EMPTY
            }

            return inventory.extractItem(slot, amount, simulate)
        }
    }
    private val itemLazy = LazyOptional.of { itemHandler }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap == ForgeCapabilities.FLUID_HANDLER && (side == null || side == outletSide || side == Direction.DOWN)) {
            return fluidLazy.cast()
        }

        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return itemLazy.cast()
        }

        return super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        itemLazy.invalidate()
    }

    private fun findMatchingRecipe(): OilPressingRecipe? {
        val currentLevel = level
            ?: return null

        val inputStack = inventory.getStackInSlot(INPUT_SLOT)

        if (inputStack.isEmpty) {
            return null
        }

        val container = SimpleContainer(inputStack)

        return currentLevel.recipeManager.getAllRecipesFor(Eln2Processing.OIL_PRESSING_RECIPE)
            .firstOrNull { it.matches(container, currentLevel) }
    }

    private fun canAcceptOutput(recipe: OilPressingRecipe): Boolean {
        val fluidSpace = tank.spaceFor(recipe.outputFluid.fluid)

        if (fluidSpace + FractionalFluidStack.EPSILON < recipe.outputFluid.amount.toDouble()) {
            return false
        }

        if (!recipe.outputItem.isEmpty) {
            val existing = inventory.getStackInSlot(OUTPUT_SLOT)

            if (!existing.isEmpty) {
                if (!ItemStack.isSameItemSameTags(existing, recipe.outputItem)) {
                    return false
                }

                if (existing.count + recipe.outputItem.count > existing.maxStackSize) {
                    return false
                }
            }
        }

        return true
    }

    private fun storeOutputItem(output: ItemStack) {
        if (output.isEmpty) {
            return
        }

        val existing = inventory.getStackInSlot(OUTPUT_SLOT)

        if (existing.isEmpty) {
            inventory.setStackInSlot(OUTPUT_SLOT, output.copy())
        }
        else {
            val merged = existing.copy()
            merged.grow(output.count)
            inventory.setStackInSlot(OUTPUT_SLOT, merged)
        }
    }

    @ServerOnly
    override fun serverTick() {
        pushFluidOut()

        val recipe = findMatchingRecipe()
        val canRun = recipe != null && canAcceptOutput(recipe)

        cell.loadPower = options.power
        cell.thermalFactor = options.thermalCoefficient
        cell.isActive = canRun

        if (!canRun || recipe == null) {
            elapsedSeconds = 0.0
            currentDuration = 1.0
            updateData()
            return
        }

        currentDuration = recipe.duration.coerceAtLeast(MIN_DURATION)

        val speed = cell.processingSpeed * options.speed

        if (speed > 0.0) {
            elapsedSeconds += speed * TICK_DURATION

            if (elapsedSeconds >= currentDuration) {
                elapsedSeconds = 0.0
                inventory.extractItem(INPUT_SLOT, recipe.inputCount, false)
                tank.fillFractional(
                    FractionalFluidStack(recipe.outputFluid.fluid, recipe.outputFluid.amount.toDouble()),
                    IFluidHandler.FluidAction.EXECUTE
                )

                if (!recipe.outputItem.isEmpty) {
                    storeOutputItem(recipe.outputItem)
                }

                setChanged()
            }
        }

        updateData()
    }

    @ServerOnly
    private fun pushFluidOut() {
        if (tank.isEmpty) {
            return
        }

        val currentLevel = level
            ?: return

        val targetPos = blockPos.relative(outletSide)

        if (!currentLevel.isLoaded(targetPos)) {
            return
        }

        val neighbor = currentLevel.getBlockEntity(targetPos)
            ?: return

        val handler = neighbor.getCapability(ForgeCapabilities.FLUID_HANDLER, outletSide.opposite)
            .resolve()
            .orElse(null)
            ?: return

        val offered = min(tank.amount, PUSH_PER_TICK)

        if (offered <= 0.0) {
            return
        }

        val stack = FractionalFluidStack(tank.fluid, offered)

        val accepted = when (handler) {
            is IThermalFluidHandler -> handler.fillThermal(
                stack,
                OptionalDouble.wrap(tank.fluid.fluidType.temperature.toDouble()),
                IFluidHandler.FluidAction.EXECUTE
            )
            is IFractionalFluidHandler -> handler.fillFractional(stack, IFluidHandler.FluidAction.EXECUTE)
            else -> {
                val whole = floor(offered).toInt()

                if (whole <= 0) {
                    0.0
                }
                else {
                    handler.fill(FluidStack(tank.fluid, whole), IFluidHandler.FluidAction.EXECUTE).toDouble()
                }
            }
        }

        if (accepted > 0.0) {
            tank.drainFractional(accepted, IFluidHandler.FluidAction.EXECUTE)
        }
    }

    private fun updateData() {
        val progress = if (currentDuration > 0.0) {
            (elapsedSeconds / currentDuration).coerceIn(0.0, 1.0)
        }
        else {
            0.0
        }

        data.update(progress, tank.content.quantized())
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)

        if (tank.isEmpty) {
            builder.add(Component.translatable("waila.$MODID.storage_tank.empty"))
        }
        else {
            builder.add(tank.content.quantized().displayName)
            builder.add(Component.literal(tank.describeAmount()))
        }
    }

    @ServerOnly
    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY_KEY, inventory.serializeNBT())
        pTag.put(TANK_KEY, tank.toNbt())
        pTag.putDouble(ELAPSED_KEY, elapsedSeconds)
    }

    @ServerOnly
    override fun load(pTag: CompoundTag) {
        super.load(pTag)

        if (pTag.contains(INVENTORY_KEY)) {
            inventory.deserializeNBT(pTag.getCompound(INVENTORY_KEY))
        }

        if (pTag.contains(TANK_KEY)) {
            tank.loadNbt(pTag.getCompound(TANK_KEY))
        }

        elapsedSeconds = pTag.getDouble(ELAPSED_KEY)
    }

    companion object {
        const val INPUT_SLOT = 0
        const val OUTPUT_SLOT = 1
        const val TANK_CAPACITY = 4000.0

        private const val INVENTORY_KEY = "inventory"
        private const val TANK_KEY = "tank"
        private const val ELAPSED_KEY = "elapsedSeconds"
        private const val TICK_DURATION = 0.05
        private const val MIN_DURATION = 0.05
        private const val PUSH_PER_TICK = 50.0
    }
}

class OilPressMenu private constructor(
    id: Int,
    playerInventory: Inventory,
    inventory: IItemHandlerModifiable,
    val data: OilPressData,
    private val access: ContainerLevelAccess,
    private val level: Level
) : AbstractContainerMenu(Eln2Processing.OIL_PRESS_MENU.get(), id) {
    @ServerOnly
    constructor(entity: OilPressBlockEntity<*>, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.data,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        entity.level!!
    )

    @ClientOnly
    constructor(id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        ItemStackHandler(2),
        OilPressData(),
        ContainerLevelAccess.NULL,
        playerInventory.player.level()
    )

    init {
        addSlot(
            SlotItemHandlerWithPlacePredicate(inventory, OilPressBlockEntity.INPUT_SLOT, INPUT_X, SLOT_Y) { stack ->
                level.recipeManager.getAllRecipesFor(Eln2Processing.OIL_PRESSING_RECIPE)
                    .any { it.matchesInputItem(stack) }
            }
        )

        addSlot(
            SlotItemHandlerWithPlacePredicateAndSkipPickupCheck(
                inventory,
                OilPressBlockEntity.OUTPUT_SLOT,
                OUTPUT_X,
                SLOT_Y
            ) { false }
        )

        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun stillValid(pPlayer: Player) = eln2StillValid<OilPressBlock<*>>(access, pPlayer)

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)

    companion object {
        const val INPUT_X = 36
        const val OUTPUT_X = 104
        const val SLOT_Y = 35
    }
}

@ClientOnly
class OilPressScreen(menu: OilPressMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<OilPressMenu>(menu, playerInventory, title)
{
    init {
        imageWidth = 176
        imageHeight = 166
        titleLabelX = 8
        titleLabelY = 7
        inventoryLabelX = 8
        inventoryLabelY = 72
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        pGuiGraphics.drawString(font, title, titleLabelX, titleLabelY, 0xFF2B2F36.toInt(), false)
        pGuiGraphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF3B4049.toInt(), false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
        renderTooltip(pGuiGraphics, pMouseX, pMouseY)
        renderFluidTooltip(pGuiGraphics, pMouseX, pMouseY)
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        val x = leftPos
        val y = topPos

        pGuiGraphics.fill(x + 1, y, x + imageWidth - 1, y + imageHeight, 0xFF25282D.toInt())
        pGuiGraphics.fill(x, y + 1, x + imageWidth, y + imageHeight - 1, 0xFF25282D.toInt())
        pGuiGraphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFFD6D9DE.toInt())
        pGuiGraphics.fill(x + 1, y + 1, x + imageWidth - 2, y + 2, 0xFFF2F5F8.toInt())
        pGuiGraphics.fill(x + 1, y + 1, x + 2, y + imageHeight - 2, 0xFFF2F5F8.toInt())
        pGuiGraphics.fill(x + 2, y + imageHeight - 2, x + imageWidth - 1, y + imageHeight - 1, 0xFF6B7078.toInt())
        pGuiGraphics.fill(x + imageWidth - 2, y + 2, x + imageWidth - 1, y + imageHeight - 1, 0xFF6B7078.toInt())
        pGuiGraphics.fill(x + 7, y + 18, x + imageWidth - 7, y + 19, 0xFF8B9099.toInt())
        pGuiGraphics.fill(x + 7, y + 19, x + imageWidth - 7, y + 20, 0xFFEEF1F5.toInt())

        drawSlot(pGuiGraphics, x + OilPressMenu.INPUT_X - 1, y + OilPressMenu.SLOT_Y - 1)
        drawSlot(pGuiGraphics, x + OilPressMenu.OUTPUT_X - 1, y + OilPressMenu.SLOT_Y - 1)

        for (row in 0 until 3) {
            for (column in 0 until 9) {
                drawSlot(pGuiGraphics, x + 7 + column * 18, y + 83 + row * 18)
            }
        }

        for (column in 0 until 9) {
            drawSlot(pGuiGraphics, x + 7 + column * 18, y + 141)
        }

        drawProgressArrow(pGuiGraphics, x + PROGRESS_X, y + PROGRESS_Y, menu.data.progress)

        val tankX = x + TANK_X
        val tankY = y + TANK_Y
        pGuiGraphics.fill(tankX, tankY, tankX + TANK_WIDTH, tankY + TANK_HEIGHT, 0xFF3A3F47.toInt())
        pGuiGraphics.fill(tankX + 1, tankY + 1, tankX + TANK_WIDTH - 1, tankY + TANK_HEIGHT - 1, 0xFF22262C.toInt())

        val fluid = menu.data.fluid

        if (!fluid.isEmpty) {
            val fillHeight = (fluid.amount / OilPressBlockEntity.TANK_CAPACITY * (TANK_HEIGHT - 2))
                .roundToInt()
                .coerceIn(1, TANK_HEIGHT - 2)
            val tint = IClientFluidTypeExtensions.of(fluid.fluid).tintColor
            val color = (0xFF000000.toInt()) or (tint and 0x00FFFFFF)
            pGuiGraphics.fill(
                tankX + 1,
                tankY + TANK_HEIGHT - 1 - fillHeight,
                tankX + TANK_WIDTH - 1,
                tankY + TANK_HEIGHT - 1,
                color
            )
        }

        for (step in 1..3) {
            val tickY = tankY + 1 + ((TANK_HEIGHT - 2) * step) / 4
            val tickWidth = if (step == 2) {
                6
            }
            else {
                4
            }
            pGuiGraphics.fill(tankX + 1, tickY, tankX + 1 + tickWidth, tickY + 1, 0x9912151A.toInt())
            pGuiGraphics.fill(tankX + TANK_WIDTH - 1 - tickWidth, tickY, tankX + TANK_WIDTH - 1, tickY + 1, 0x9912151A.toInt())
        }
    }

    private fun drawProgressArrow(graphics: GuiGraphics, x: Int, y: Int, progress: Double) {
        val shaftWidth = PROGRESS_WIDTH - ARROW_HEAD_LENGTH
        val shaftTop = y + (ARROW_TOTAL_HEIGHT - PROGRESS_HEIGHT) / 2
        val shaftBottom = shaftTop + PROGRESS_HEIGHT
        val filledColumns = (progress.coerceIn(0.0, 1.0) * PROGRESS_WIDTH).roundToInt()

        for (column in 0 until PROGRESS_WIDTH) {
            val top: Int
            val bottom: Int

            if (column < shaftWidth) {
                top = shaftTop
                bottom = shaftBottom
            }
            else {
                val headStep = column - shaftWidth
                val halfHeight = (ARROW_HEAD_LENGTH - headStep).coerceAtLeast(1)
                val centerY = y + ARROW_TOTAL_HEIGHT / 2
                top = centerY - halfHeight
                bottom = centerY + halfHeight
            }

            val color = if (column < filledColumns) {
                0xFFD4A036.toInt()
            }
            else {
                0xFF565C67.toInt()
            }

            graphics.fill(x + column, top, x + column + 1, bottom, color)
        }
    }

    private fun renderFluidTooltip(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tankX = leftPos + TANK_X
        val tankY = topPos + TANK_Y

        if (mouseX !in tankX until (tankX + TANK_WIDTH) || mouseY !in tankY until (tankY + TANK_HEIGHT)) {
            return
        }

        val fluid = menu.data.fluid
        val tooltip = if (fluid.isEmpty) {
            listOf(Component.translatable("waila.$MODID.storage_tank.empty"))
        }
        else {
            listOf(
                fluid.displayName,
                Component.literal("${fluid.amount} / ${OilPressBlockEntity.TANK_CAPACITY.toInt()} mB")
                    .withStyle(ChatFormatting.GRAY)
            )
        }

        graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY)
    }

    private fun drawSlot(graphics: GuiGraphics, x: Int, y: Int) {
        graphics.fill(x, y, x + 18, y + 18, 0xFFAAB0BA.toInt())
        graphics.fill(x, y, x + 17, y + 1, 0xFF5A606A.toInt())
        graphics.fill(x, y, x + 1, y + 17, 0xFF5A606A.toInt())
        graphics.fill(x + 1, y + 17, x + 18, y + 18, 0xFFF4F6F9.toInt())
        graphics.fill(x + 17, y + 1, x + 18, y + 18, 0xFFF4F6F9.toInt())
    }

    companion object {
        private const val PROGRESS_X = 60
        private const val PROGRESS_Y = 36
        private const val PROGRESS_WIDTH = 36
        private const val PROGRESS_HEIGHT = 6
        private const val ARROW_HEAD_LENGTH = 7
        private const val ARROW_TOTAL_HEIGHT = 14
        private const val TANK_X = 136
        private const val TANK_Y = 23
        private const val TANK_WIDTH = 18
        private const val TANK_HEIGHT = 44
    }
}
