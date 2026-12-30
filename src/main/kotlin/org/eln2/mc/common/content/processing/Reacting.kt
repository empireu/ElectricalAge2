package org.eln2.mc.common.content.processing

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.CriterionTriggerInstance
import net.minecraft.data.recipes.FinishedRecipe
import net.minecraft.nbt.ListTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.GsonHelper
import net.minecraft.world.SimpleContainer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.item.crafting.ShapedRecipe
import net.minecraft.world.level.Level
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.map
import org.eln2.mc.LOG
import org.eln2.mc.common.content.DrainOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.fluids.foundation.fractional
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.recipes.foundation.*
import org.eln2.mc.extensions.asFluidStack
import org.eln2.mc.extensions.eln2Unlock
import java.util.function.Consumer
import kotlin.math.max

data class ReactionConditions(
    val minTemperature: Quantity<Temperature>,
    val maxTemperature: Quantity<Temperature>,
    val releasedHeat: Quantity<Energy>,
    val duration: Quantity<Time>
) {
    val middleTemperature get() = Quantity<Temperature>(0.5 * (!minTemperature + !maxTemperature))

    /**
     * The heat that the reaction takes up at its full speed.
     * */
    val absorbedPower get() = Quantity<Power>(max(-!releasedHeat, 0.0) / !duration)

    /**
     * Gets the speed of the reaction, from 0 to 1.
     * A reaction that takes up heat slows down towards the lower end of the window, so it never uses more heat than there is.
     * */
    fun speed(temperature: Quantity<Temperature>) = when {
        temperature < minTemperature || temperature > maxTemperature -> 0.0
        !releasedHeat < 0.0 -> map(!temperature, !minTemperature, !middleTemperature, 0.0, 1.0).coerceAtMost(1.0)
        else -> 1.0
    }

    companion object {
        private val HIGHEST_TEMPERATURE = Quantity(10000.0, KELVIN)

        /**
         * For machines that don't control their temperature.
         * */
        fun atAnyTemperature(duration: Quantity<Time>) = ReactionConditions(
            Quantity(0.0, KELVIN), HIGHEST_TEMPERATURE, Quantity(0.0, JOULE), duration
        )
    }
}

class ReactingRecipe(
    override val recipeSerializer: Serializer,
    override val recipeId: ResourceLocation,
    val inputFluids: List<FluidStack>,
    val inputItem: Ingredient,
    val inputCount: Int,
    val catalyst: Ingredient,
    val outputFluids: List<FluidStack>,
    val outputItem: ItemStack,
    val conditions: ReactionConditions,
    val isCatalystUsedUp: Boolean,
    val catalystCount: Int
) : Eln2CustomRecipe<ReactingRecipe>, Eln2NonStandardRecipe {
    init {
        require(inputFluids.size <= MAX_FLUIDS && outputFluids.size <= MAX_FLUIDS) {
            "Reacting recipe \"$recipeId\" has more than $MAX_FLUIDS fluids on one side"
        }
    }

    val isContinuous get() = inputItem.isEmpty && outputItem.isEmpty && !isCatalystUsedUp

    override fun matches(pContainer: SimpleContainer, pLevel: Level) = false

    fun matches(fluids: List<FractionalFluidStack>, item: ItemStack, catalystItem: ItemStack): Boolean {
        val hasFluids = inputFluids.all { input ->
            val neededAmount = if (isContinuous) {
                input.amount * MIN_SHARE
            }
            else {
                input.amount - FractionalFluidStack.EPSILON
            }

            fluids.any { it.fluid == input.fluid && it.amount >= neededAmount }
        }

        val hasItem = inputItem.isEmpty || (inputItem.test(item) && item.count >= inputCount)

        return hasFluids && hasItem && hasCatalyst(catalystItem)
    }

    fun hasCatalyst(stack: ItemStack) =
        catalyst.isEmpty || (catalyst.test(stack) && stack.count >= catalystCount)

    class Builder(val recipe: RecipeType<ReactingRecipe>) {
        var inputFluids = emptyList<FluidStack>()
        var inputItem: Ingredient = Ingredient.EMPTY
        var inputCount = 0
        var catalyst: Ingredient = Ingredient.EMPTY
        var outputFluids = emptyList<FluidStack>()
        var outputItem: ItemStack = ItemStack.EMPTY
        var conditions: ReactionConditions? = null
        var isCatalystUsedUp = false
        var catalystCount = 1
        val advancement: Advancement.Builder = Advancement.Builder.advancement()

        fun withInput(fluid: FluidStack) = this.also { inputFluids = inputFluids + fluid }

        fun withInput(ingredient: Ingredient, count: Int) = this.also {
            inputItem = ingredient
            inputCount = count
        }

        fun withCatalyst(ingredient: Ingredient) = this.also { catalyst = ingredient }

        fun withAdditive(ingredient: Ingredient, count: Int = 1) = this.also {
            catalyst = ingredient
            catalystCount = count
            isCatalystUsedUp = true
        }

        fun withOutput(fluid: FluidStack) = this.also { outputFluids = outputFluids + fluid }

        fun withOutput(stack: ItemStack) = this.also { outputItem = stack }

        fun withConditions(conditions: ReactionConditions) = this.also { this.conditions = conditions }

        fun unlockedBy(name: String, trigger: CriterionTriggerInstance) = this.also {
            advancement.addCriterion(name, trigger)
        }

        fun save(consumer: Consumer<FinishedRecipe?>, id: ResourceLocation) {
            check(inputFluids.isNotEmpty() || !inputItem.isEmpty) { "Reacting recipe $id has no input" }
            check(outputFluids.isNotEmpty() || !outputItem.isEmpty) { "Reacting recipe $id has no output" }
            checkNotNull(conditions) { "Reacting recipe $id has no conditions" }

            if (advancement.criteria.isEmpty()) {
                LOG.error("No criterion for reacting recipe $id")
            }
            else {
                advancement.eln2Unlock(id)
            }

            consumer.accept(Result(this, id))
        }

        class Result(val parent: Builder, val recipeId: ResourceLocation) : Eln2FinishedRecipe {
            private fun fluidsToJson(fluids: List<FluidStack>) = JsonArray().also { array ->
                fluids.forEach { stack ->
                    array.add(JsonObject().also {
                        it.addProperty("fluid", ForgeRegistries.FLUIDS.getKey(stack.fluid)!!.toString())
                        it.addProperty("amount", stack.amount)
                    })
                }
            }

            override fun serializeRecipeData(json: JsonObject) {
                json.add(INPUT_FLUIDS, fluidsToJson(parent.inputFluids))

                if (!parent.inputItem.isEmpty) {
                    json.add(INPUT_ITEM, parent.inputItem.toJson())
                    json.addProperty(INPUT_COUNT, parent.inputCount)
                }

                if (!parent.catalyst.isEmpty) {
                    json.add(CATALYST, parent.catalyst.toJson())
                    json.addProperty(CATALYST_USED_UP, parent.isCatalystUsedUp)

                    if (parent.catalystCount > 1) {
                        json.addProperty(CATALYST_COUNT, parent.catalystCount)
                    }
                }

                json.add(OUTPUT_FLUIDS, fluidsToJson(parent.outputFluids))

                if (!parent.outputItem.isEmpty) {
                    json.add(OUTPUT_ITEM, JsonObject().also {
                        it.addProperty("item", ForgeRegistries.ITEMS.getKey(parent.outputItem.item)!!.toString())
                        it.addProperty("count", parent.outputItem.count)
                    })
                }

                val conditions = parent.conditions!!

                json.addProperty(MIN_TEMPERATURE, !conditions.minTemperature)
                json.addProperty(MAX_TEMPERATURE, !conditions.maxTemperature)
                json.addProperty(RELEASED_HEAT, !conditions.releasedHeat)
                json.addProperty(DURATION, !conditions.duration)
            }

            override fun getId(): ResourceLocation = recipeId

            override fun getType(): RecipeSerializer<*> = RecipeRegistry.getRecipeSerializer(parent.recipe)!!.get()

            override fun serializeAdvancement(): JsonObject = parent.advancement.serializeToJson()
        }
    }

    class Serializer(override val recipeType: RecipeType<ReactingRecipe>) : Eln2RecipeSerializer<ReactingRecipe> {
        private fun fluidsFromJson(json: JsonObject, name: String) =
            GsonHelper.getAsJsonArray(json, name).map { it.asJsonObject.asFluidStack() }

        private fun ingredientFromJson(json: JsonObject, name: String): Ingredient = if (json.has(name)) {
            Ingredient.fromJson(json.get(name))
        }
        else {
            Ingredient.EMPTY
        }

        override fun fromJson(pRecipeId: ResourceLocation, pSerializedRecipe: JsonObject) = ReactingRecipe(
            this,
            pRecipeId,
            fluidsFromJson(pSerializedRecipe, INPUT_FLUIDS),
            ingredientFromJson(pSerializedRecipe, INPUT_ITEM),
            GsonHelper.getAsInt(pSerializedRecipe, INPUT_COUNT, 0),
            ingredientFromJson(pSerializedRecipe, CATALYST),
            fluidsFromJson(pSerializedRecipe, OUTPUT_FLUIDS),
            if (pSerializedRecipe.has(OUTPUT_ITEM)) {
                ShapedRecipe.itemStackFromJson(GsonHelper.getAsJsonObject(pSerializedRecipe, OUTPUT_ITEM))
            }
            else {
                ItemStack.EMPTY
            },
            ReactionConditions(
                Quantity(GsonHelper.getAsDouble(pSerializedRecipe, MIN_TEMPERATURE), KELVIN),
                Quantity(GsonHelper.getAsDouble(pSerializedRecipe, MAX_TEMPERATURE), KELVIN),
                Quantity(GsonHelper.getAsDouble(pSerializedRecipe, RELEASED_HEAT), JOULE),
                Quantity(GsonHelper.getAsDouble(pSerializedRecipe, DURATION), SECOND)
            ),
            GsonHelper.getAsBoolean(pSerializedRecipe, CATALYST_USED_UP, false),
            GsonHelper.getAsInt(pSerializedRecipe, CATALYST_COUNT, 1)
        )

        override fun fromNetwork(pRecipeId: ResourceLocation, pBuffer: FriendlyByteBuf) = ReactingRecipe(
            this,
            pRecipeId,
            pBuffer.readList { it.readFluidStack() },
            Ingredient.fromNetwork(pBuffer),
            pBuffer.readInt(),
            Ingredient.fromNetwork(pBuffer),
            pBuffer.readList { it.readFluidStack() },
            pBuffer.readItem(),
            ReactionConditions(
                Quantity(pBuffer.readDouble(), KELVIN),
                Quantity(pBuffer.readDouble(), KELVIN),
                Quantity(pBuffer.readDouble(), JOULE),
                Quantity(pBuffer.readDouble(), SECOND)
            ),
            pBuffer.readBoolean(),
            pBuffer.readInt()
        )

        override fun toNetwork(pBuffer: FriendlyByteBuf, pRecipe: ReactingRecipe) {
            pBuffer.writeCollection(pRecipe.inputFluids) { buffer, fluid -> buffer.writeFluidStack(fluid) }
            pRecipe.inputItem.toNetwork(pBuffer)
            pBuffer.writeInt(pRecipe.inputCount)
            pRecipe.catalyst.toNetwork(pBuffer)
            pBuffer.writeCollection(pRecipe.outputFluids) { buffer, fluid -> buffer.writeFluidStack(fluid) }
            pBuffer.writeItem(pRecipe.outputItem)
            pBuffer.writeDouble(!pRecipe.conditions.minTemperature)
            pBuffer.writeDouble(!pRecipe.conditions.maxTemperature)
            pBuffer.writeDouble(!pRecipe.conditions.releasedHeat)
            pBuffer.writeDouble(!pRecipe.conditions.duration)
            pBuffer.writeBoolean(pRecipe.isCatalystUsedUp)
            pBuffer.writeInt(pRecipe.catalystCount)
        }
    }

    companion object {
        const val MAX_FLUIDS = 2

        const val MIN_SHARE = 1e-6

        private const val INPUT_FLUIDS = "inputFluids"
        private const val INPUT_ITEM = "inputItem"
        private const val INPUT_COUNT = "inputCount"
        private const val CATALYST = "catalyst"
        private const val CATALYST_USED_UP = "catalystUsedUp"
        private const val CATALYST_COUNT = "catalystCount"
        private const val OUTPUT_FLUIDS = "outputFluids"
        private const val OUTPUT_ITEM = "outputItem"
        private const val MIN_TEMPERATURE = "minTemperature"
        private const val MAX_TEMPERATURE = "maxTemperature"
        private const val RELEASED_HEAT = "releasedHeat"
        private const val DURATION = "duration"

        fun select(recipes: List<ReactingRecipe>, tanks: ReactionTanks, inventory: ReactionInventory) = select(
            recipes, tanks.inputs.map { it.content }, inventory.input, inventory.catalyst
        )

        /**
         * Selects the recipe that uses the most kinds of ingredients, if the charge is enough for more than one.
         * */
        fun select(
            recipes: List<ReactingRecipe>,
            fluids: List<FractionalFluidStack>,
            item: ItemStack,
            catalystItem: ItemStack
        ) = recipes
            .filter { it.matches(fluids, item, catalystItem) }
            .maxByOrNull { recipe ->
                recipe.inputFluids.size + listOf(recipe.inputItem, recipe.catalyst).count { !it.isEmpty }
            }
    }
}

class ReactionTanks(capacity: Double, private val isIngredient: (Fluid) -> Boolean, onChanged: () -> Unit) {
    private val all = List(ReactingRecipe.MAX_FLUIDS * 2) {
        SingleFractionalFluidTank(capacity, { true }, onChanged)
    }

    val inputs: List<SingleFractionalFluidTank> = all.take(ReactingRecipe.MAX_FLUIDS)
    val outputs: List<SingleFractionalFluidTank> = all.drop(ReactingRecipe.MAX_FLUIDS)
    val contents get() = all.map { it.content }
    val fill get() = all.maxOf { it.amount / it.capacity }

    val pipeHandler: IFractionalFluidHandler = Handler(outputs)
    val gasPipeHandler: IFractionalFluidHandler = Handler(outputs, ::isGaseous)
    val liquidPipeHandler: IFractionalFluidHandler = Handler(outputs) { !isGaseous(it) }
    val playerHandler: IFractionalFluidHandler = Handler(outputs + inputs)
    val feedHandler: IFractionalFluidHandler = Handler(emptyList())
    val productHandlers: List<IFractionalFluidHandler> = outputs.map { DrainOnlyFluidHandler(it) }

    private fun isGaseous(fluid: Fluid) = PhysicalFluidManager.getProperties(fluid)?.isGaseous == true

    fun hasSpaceFor(products: List<FluidStack>) = products.withIndex().all { (index, product) ->
        val accepted = outputs[index].fillFractional(product.fractional(), IFluidHandler.FluidAction.SIMULATE)

        accepted + FractionalFluidStack.EPSILON >= product.amount
    }

    fun findFeed(recipe: ReactingRecipe) = recipe.inputFluids.minOfOrNull { input ->
        inputs.filter { it.fluid == input.fluid }.sumOf { it.amount } / input.amount
    } ?: 0.0

    fun findSpace(recipe: ReactingRecipe) = recipe.outputFluids.withIndex().minOfOrNull { (index, product) ->
        outputs[index].spaceFor(product.fluid) / product.amount
    } ?: 0.0

    fun convert(recipe: ReactingRecipe, share: Double) {
        recipe.inputFluids.forEach { input ->
            inputs.first { it.fluid == input.fluid }.drainFractional(
                FractionalFluidStack(input.fluid, input.amount * share),
                IFluidHandler.FluidAction.EXECUTE
            )
        }

        recipe.outputFluids.forEachIndexed { index, product ->
            outputs[index].fillFractional(
                FractionalFluidStack(product.fluid, product.amount * share),
                IFluidHandler.FluidAction.EXECUTE
            )
        }
    }

    fun save() = ListTag().also { list ->
        all.forEach { list.add(it.toNbt()) }
    }

    fun load(list: ListTag) = all.forEachIndexed { index, tank ->
        tank.loadNbt(list.getCompound(index))
    }

    private inner class Handler(
        private val drained: List<SingleFractionalFluidTank>,
        private val isDrainable: (Fluid) -> Boolean = { true }
    ) : IFractionalFluidHandler {
        private fun findInput(fluid: Fluid): SingleFractionalFluidTank? {
            if (!isIngredient(fluid)) {
                return null
            }

            return inputs.firstOrNull { !it.isEmpty && it.fluid == fluid }
                ?: inputs.firstOrNull { it.isEmpty }
        }

        private fun findDrained(fluid: Fluid) = drained.firstOrNull {
            !it.isEmpty && it.fluid == fluid && isDrainable(fluid)
        }

        override fun getTanks() = all.size

        override fun getFractionalFluidInTank(tank: Int) = all[tank].content

        override fun getFractionalTankCapacity(tank: Int) = all[tank].capacity

        override fun getFluidInTank(tank: Int): FluidStack = all[tank].content.quantized()

        override fun getTankCapacity(tank: Int) = all[tank].getTankCapacity(0)

        override fun isFluidValid(tank: Int, stack: FluidStack) = tank < inputs.size && isIngredient(stack.fluid)

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) =
            findInput(resource.fluid)?.fill(resource, action) ?: 0

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            findInput(resource.fluid)?.fillFractional(resource, action) ?: 0.0

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack =
            findDrained(resource.fluid)?.drain(resource, action) ?: FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack =
            drained.firstOrNull { it.content.roundedAmount > 0 && isDrainable(it.fluid) }
                ?.drain(maxDrain, action)
                ?: FluidStack.EMPTY

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            findDrained(resource.fluid)?.drainFractional(resource, action) ?: FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) =
            drained.firstOrNull { !it.isEmpty && isDrainable(it.fluid) }
                ?.drainFractional(maxDrain, action)
                ?: FractionalFluidStack.EMPTY
    }
}

class ReactionInventory(
    private val recipes: () -> List<ReactingRecipe>,
    private val onChanged: () -> Unit
) : ItemStackHandler(3) {
    val input: ItemStack get() = getStackInSlot(INPUT)
    val catalyst: ItemStack get() = getStackInSlot(CATALYST)

    override fun onContentsChanged(slot: Int) = onChanged()

    override fun isItemValid(slot: Int, stack: ItemStack) = when (slot) {
        INPUT -> recipes().any { !it.inputItem.isEmpty && it.inputItem.test(stack) }
        CATALYST -> recipes().any { !it.catalyst.isEmpty && it.catalyst.test(stack) }
        else -> false
    }

    override fun getSlotLimit(slot: Int) = if (slot == CATALYST && recipes().none { it.isCatalystUsedUp }) {
        1
    }
    else {
        super.getSlotLimit(slot)
    }

    override fun getStackLimit(slot: Int, stack: ItemStack): Int {
        val isTool = slot == CATALYST && recipes().none { it.isCatalystUsedUp && it.catalyst.test(stack) }

        return if (isTool) {
            1
        }
        else {
            super.getStackLimit(slot, stack)
        }
    }

    fun hasSpaceFor(product: ItemStack): Boolean {
        val current = getStackInSlot(OUTPUT)

        return product.isEmpty || current.isEmpty || (ItemHandlerHelper.canItemStacksStack(current, product) &&
            current.count + product.count <= current.maxStackSize)
    }

    fun convert(recipe: ReactingRecipe) {
        if (!recipe.inputItem.isEmpty) {
            extractItem(INPUT, recipe.inputCount, false)
        }

        if (recipe.isCatalystUsedUp) {
            extractItem(CATALYST, recipe.catalystCount, false)
        }

        if (!recipe.outputItem.isEmpty) {
            val product = recipe.outputItem.copy()

            product.grow(getStackInSlot(OUTPUT).count)
            setStackInSlot(OUTPUT, product)
        }
    }

    companion object {
        const val INPUT = 0
        const val CATALYST = 1
        const val OUTPUT = 2
    }
}

class ReactionItemHandler(private val inventory: ReactionInventory) : IItemHandler {
    override fun getSlots() = inventory.slots

    override fun getStackInSlot(slot: Int): ItemStack = inventory.getStackInSlot(slot)

    override fun getSlotLimit(slot: Int) = inventory.getSlotLimit(slot)

    override fun isItemValid(slot: Int, stack: ItemStack) = inventory.isItemValid(slot, stack)

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
        inventory.insertItem(slot, stack, simulate)

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        if (slot == ReactionInventory.OUTPUT) {
            inventory.extractItem(slot, amount, simulate)
        }
        else {
            ItemStack.EMPTY
        }
}
