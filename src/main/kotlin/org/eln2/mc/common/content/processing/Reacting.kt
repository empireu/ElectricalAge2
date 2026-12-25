package org.eln2.mc.common.content.processing

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.CriterionTriggerInstance
import net.minecraft.data.recipes.FinishedRecipe
import net.minecraft.nbt.CompoundTag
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
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.templates.FluidTank
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.*
import org.eln2.mc.LOG
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.recipes.foundation.*
import org.eln2.mc.extensions.asFluidStack
import org.eln2.mc.extensions.eln2Unlock
import java.util.function.Consumer

data class ReactionConditions(
    val minTemperature: Quantity<Temperature>,
    val maxTemperature: Quantity<Temperature>,
    val releasedHeat: Quantity<Energy>,
    val duration: Quantity<Time>
)

class ReactingRecipe(
    override val recipeSerializer: Serializer,
    override val recipeId: ResourceLocation,
    val inputFluids: List<FluidStack>,
    val inputItem: Ingredient,
    val inputCount: Int,
    val catalyst: Ingredient,
    val outputFluids: List<FluidStack>,
    val outputItem: ItemStack,
    val conditions: ReactionConditions
) : Eln2CustomRecipe<ReactingRecipe>, Eln2NonStandardRecipe {
    init {
        require(inputFluids.size <= MAX_FLUIDS && outputFluids.size <= MAX_FLUIDS) {
            "Reacting recipe \"$recipeId\" has more than $MAX_FLUIDS fluids on one side"
        }
    }

    override fun matches(pContainer: SimpleContainer, pLevel: Level) = false

    fun matches(fluids: List<FluidStack>, item: ItemStack, catalystItem: ItemStack): Boolean {
        val hasFluids = inputFluids.all { input ->
            fluids.any { it.isFluidEqual(input) && it.amount >= input.amount }
        }

        val hasItem = inputItem.isEmpty || (inputItem.test(item) && item.count >= inputCount)

        return hasFluids && hasItem && (catalyst.isEmpty || catalyst.test(catalystItem))
    }

    class Builder(val recipe: RecipeType<ReactingRecipe>) {
        var inputFluids = emptyList<FluidStack>()
        var inputItem: Ingredient = Ingredient.EMPTY
        var inputCount = 0
        var catalyst: Ingredient = Ingredient.EMPTY
        var outputFluids = emptyList<FluidStack>()
        var outputItem: ItemStack = ItemStack.EMPTY
        var conditions: ReactionConditions? = null
        val advancement: Advancement.Builder = Advancement.Builder.advancement()

        fun withInput(fluid: FluidStack) = this.also { inputFluids = inputFluids + fluid }

        fun withInput(ingredient: Ingredient, count: Int) = this.also {
            inputItem = ingredient
            inputCount = count
        }

        fun withCatalyst(ingredient: Ingredient) = this.also { catalyst = ingredient }

        fun withOutput(fluid: FluidStack) = this.also { outputFluids = outputFluids + fluid }

        fun withOutput(stack: ItemStack) = this.also { outputItem = stack }

        fun withConditions(conditions: ReactionConditions) = this.also { this.conditions = conditions }

        fun unlockedBy(name: String, trigger: CriterionTriggerInstance) = this.also {
            advancement.addCriterion(name, trigger)
        }

        fun save(consumer: Consumer<FinishedRecipe?>, id: ResourceLocation) {
            check(inputFluids.isNotEmpty()) { "Reacting recipe $id has no input fluid" }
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
            )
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
            )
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
        }
    }

    companion object {
        const val MAX_FLUIDS = 2

        private const val INPUT_FLUIDS = "inputFluids"
        private const val INPUT_ITEM = "inputItem"
        private const val INPUT_COUNT = "inputCount"
        private const val CATALYST = "catalyst"
        private const val OUTPUT_FLUIDS = "outputFluids"
        private const val OUTPUT_ITEM = "outputItem"
        private const val MIN_TEMPERATURE = "minTemperature"
        private const val MAX_TEMPERATURE = "maxTemperature"
        private const val RELEASED_HEAT = "releasedHeat"
        private const val DURATION = "duration"
    }
}

class ReactionTanks(capacity: Int, private val isIngredient: (FluidStack) -> Boolean, onChanged: () -> Unit) {
    private val all = List(ReactingRecipe.MAX_FLUIDS * 2) {
        object : FluidTank(capacity) {
            override fun onContentsChanged() = onChanged()
        }
    }

    val inputs: List<FluidTank> = all.take(ReactingRecipe.MAX_FLUIDS)
    val outputs: List<FluidTank> = all.drop(ReactingRecipe.MAX_FLUIDS)
    val contents get() = all.map { it.fluid }
    val fill get() = all.maxOf { it.fluidAmount.toDouble() / it.capacity }

    val pipeHandler: IFluidHandler = Handler(outputs)
    val playerHandler: IFluidHandler = Handler(outputs + inputs)
    val feedHandler: IFluidHandler = Handler(emptyList())
    val productHandlers: List<IFluidHandler> = outputs.map { ProductHandler(it) }

    fun hasSpaceFor(products: List<FluidStack>) = products.withIndex().all { (index, product) ->
        outputs[index].fill(product, IFluidHandler.FluidAction.SIMULATE) == product.amount
    }

    fun convert(recipe: ReactingRecipe) {
        recipe.inputFluids.forEach { input ->
            inputs.first { it.fluid.isFluidEqual(input) }.drain(input.amount, IFluidHandler.FluidAction.EXECUTE)
        }

        recipe.outputFluids.forEachIndexed { index, product ->
            outputs[index].fill(product, IFluidHandler.FluidAction.EXECUTE)
        }
    }

    fun save() = ListTag().also { list ->
        all.forEach { list.add(it.writeToNBT(CompoundTag())) }
    }

    fun load(list: ListTag) = all.forEachIndexed { index, tank ->
        tank.readFromNBT(list.getCompound(index))
    }

    private inner class Handler(private val drained: List<FluidTank>) : IFluidHandler {
        override fun getTanks() = all.size

        override fun getFluidInTank(tank: Int): FluidStack = all[tank].fluid

        override fun getTankCapacity(tank: Int) = all[tank].capacity

        override fun isFluidValid(tank: Int, stack: FluidStack) = tank < inputs.size && isIngredient(stack)

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            if (resource.isEmpty || !isIngredient(resource)) {
                return 0
            }

            val tank = inputs.firstOrNull { it.fluid.isFluidEqual(resource) }
                ?: inputs.firstOrNull { it.isEmpty }
                ?: return 0

            return tank.fill(resource, action)
        }

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack =
            drained.firstOrNull { it.fluid.isFluidEqual(resource) }?.drain(resource, action) ?: FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack =
            drained.firstOrNull { !it.isEmpty }?.drain(maxDrain, action) ?: FluidStack.EMPTY
    }
    private class ProductHandler(private val tank: FluidTank) : IFluidHandler by tank {
        override fun isFluidValid(tank: Int, stack: FluidStack) = false

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0
    }
}
