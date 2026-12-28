package org.eln2.mc.gametest

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import net.minecraft.core.RegistryAccess
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.crafting.CraftingRecipe
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.item.crafting.Recipe
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraftforge.common.Tags
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.AlloyingRecipe
import org.eln2.mc.common.content.processing.BurningRecipe
import org.eln2.mc.common.content.processing.CokingRecipe
import org.eln2.mc.common.content.processing.HydrogenReductionRecipe
import org.eln2.mc.common.content.processing.ReactingRecipe
import org.eln2.mc.common.content.processing.VulcanizingRecipe
import org.eln2.mc.common.fluids.foundation.fractional
import org.eln2.mc.common.recipes.foundation.CatalyzedSimpleProcessingRecipe
import org.eln2.mc.common.recipes.foundation.DirectSimpleProcessingRecipe
import org.eln2.mc.common.recipes.foundation.Eln2WeightedItemRecipeRequirements

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object RecipeLoopGameTests {
    private const val STEPS = 200
    private const val TOLERANCE = 1e-9

    private class Input(val options: List<Option>)

    private class Option(val item: Item, val remainder: Item?, val count: Double)

    private class Conversion(val name: String, val inputs: List<Input>, val outputs: List<ItemStack>)

    private fun input(ingredient: Ingredient, returnsContainer: Boolean = false) = Input(
        ingredient.items.map { stack ->
            Option(
                stack.item,
                stack.craftingRemainingItem.takeIf { returnsContainer && !it.isEmpty }?.item,
                1.0
            )
        }
    )

    private fun inputs(requirements: Eln2WeightedItemRecipeRequirements) = requirements.requirements.map {
        Input(
            it.options.flatMap { option ->
                option.ingredient.items.map { stack ->
                    Option(stack.item, null, it.countNeeded(option).toDouble())
                }
            }
        )
    }

    private fun convert(recipe: Recipe<*>, registryAccess: RegistryAccess): Conversion {
        val name = recipe.id.toString()

        return when (recipe) {
            is AlloyingRecipe -> Conversion(name, inputs(recipe.inputItems), listOf(recipe.output))
            is CokingRecipe -> Conversion(name, inputs(recipe.inputItems), recipe.outputItems ?: emptyList())
            is BurningRecipe -> Conversion(name, inputs(recipe.inputItems), listOfNotNull(recipe.outputItem))
            is HydrogenReductionRecipe -> Conversion(name, inputs(recipe.inputItems), listOf(recipe.output))
            is VulcanizingRecipe -> Conversion(name, listOf(input(recipe.input)), listOf(recipe.output))
            is DirectSimpleProcessingRecipe -> Conversion(name, listOf(input(recipe.input)), listOf(recipe.output))
            is CatalyzedSimpleProcessingRecipe -> Conversion(name, listOf(input(recipe.input)), listOf(recipe.output))
            else -> Conversion(
                name,
                recipe.ingredients.filter { !it.isEmpty }.map { input(it, recipe is CraftingRecipe) },
                listOf(recipe.getResultItem(registryAccess))
            )
        }
    }

    private fun findItemsWithFallingCost(conversions: List<Conversion>): Map<Item, String> {
        val costs = HashMap<Item, Double>()

        fun costOf(option: Option): Double {
            val cost = costs.getOrDefault(option.item, 1.0)
            val refund = option.remainder?.let { costs.getOrDefault(it, 1.0) } ?: 0.0

            return option.count * (cost - refund).coerceAtLeast(0.0)
        }

        var fallen = HashMap<Item, String>()

        for (step in 0 until STEPS) {
            fallen = HashMap()

            conversions.forEach { conversion ->
                val total = conversion.inputs.sumOf { input -> input.options.minOf { costOf(it) } }

                conversion.outputs.forEach { output ->
                    val cost = total / output.count

                    if (cost < costs.getOrDefault(output.item, 1.0) * (1.0 - TOLERANCE)) {
                        costs[output.item] = cost
                        fallen[output.item] = conversion.name
                    }
                }
            }

            if (fallen.isEmpty()) {
                break
            }
        }

        return fallen
    }

    private fun List<Conversion>.onlyUsable() = mapNotNull { conversion ->
        val outputs = conversion.outputs.filter { !it.isEmpty }
        val isUsable = conversion.inputs.isNotEmpty() && conversion.inputs.all { it.options.isNotEmpty() }

        if (isUsable && outputs.isNotEmpty()) {
            Conversion(conversion.name, conversion.inputs, outputs)
        }
        else {
            null
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun noChainOfRecipesCreatesItems(helper: GameTestHelper) {
        val registryAccess = helper.level.registryAccess()
        val conversions = helper.level.recipeManager.recipes.map { convert(it, registryAccess) }

        val pressing = Conversion(
            "diamond_press",
            listOf(
                Input(
                    listOf(
                        Option(
                            Eln2Ingredients.COKE.get(),
                            null,
                            Eln2Processing.DIAMOND_PRESS_OPTIONS.cokePerDiamond.toDouble()
                        )
                    )
                )
            ),
            listOf(ItemStack(Items.DIAMOND))
        )

        val usable = (conversions + pressing).onlyUsable()
        val falling = findItemsWithFallingCost(usable)

        helper.assertTrue(usable.size > 1000, "Only ${usable.size} recipes were checked")
        helper.assertTrue(falling.isEmpty(), "These recipes create items from nothing: ${falling.values.distinct()}")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun loopSearchFindsAChainThatCreatesItems(helper: GameTestHelper) {
        fun conversion(name: String, from: Item, to: Item, count: Int) = Conversion(
            name,
            listOf(Input(listOf(Option(from, null, 1.0)))),
            listOf(ItemStack(to, count))
        )

        val rolling = conversion("rolling", Items.IRON_INGOT, Items.PAPER, 3)
        val crushing = conversion("crushing", Items.PAPER, Items.GUNPOWDER, 1)
        val melting = conversion("melting", Items.GUNPOWDER, Items.IRON_INGOT, 1)

        helper.assertTrue(
            findItemsWithFallingCost(listOf(rolling, crushing, melting)).size == 3,
            "The loop was not found"
        )
        helper.assertTrue(
            findItemsWithFallingCost(listOf(rolling, crushing)).isEmpty(),
            "A chain without a loop was reported"
        )
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun noMachineHasTwoRecipesForTheSameItemAndTool(helper: GameTestHelper) {
        fun overlap(first: Ingredient, second: Ingredient) = first.items.any { second.test(it) }

        fun <T : Recipe<*>> clashes(recipes: List<T>, clash: (T, T) -> Boolean) =
            recipes.flatMapIndexed { index, first ->
                recipes.drop(index + 1)
                    .filter { second -> first.type == second.type && clash(first, second) }
                    .map { second -> "${first.id} and ${second.id}" }
            }

        val recipes = helper.level.recipeManager.recipes
        val direct = recipes.filterIsInstance<DirectSimpleProcessingRecipe>()
        val catalyzed = recipes.filterIsInstance<CatalyzedSimpleProcessingRecipe>()

        val clashes = clashes(direct) { first, second ->
            overlap(first.input, second.input)
        } + clashes(catalyzed) { first, second ->
            overlap(first.input, second.input) && overlap(first.catalyst, second.catalyst)
        }

        helper.assertTrue(catalyzed.size >= 10, "Only ${catalyzed.size} recipes with a tool were checked")
        helper.assertTrue(clashes.isEmpty(), "A machine can't tell these recipes apart: $clashes")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyReactionStartsWithItsOwnIngredients(helper: GameTestHelper) {
        fun stacks(ingredient: Ingredient, count: Int) = if (ingredient.isEmpty) {
            listOf(ItemStack.EMPTY)
        } else {
            ingredient.items.map { it.copyWithCount(count) }
        }

        val reactions = helper.level.recipeManager.recipes.filterIsInstance<ReactingRecipe>()

        val hidden = reactions.groupBy { it.type }.values.flatMap { recipes ->
            recipes.flatMap { recipe ->
                val fluids = recipe.inputFluids.map { it.fractional() }

                stacks(recipe.inputItem, recipe.inputCount).flatMap { item ->
                    stacks(recipe.catalyst, recipe.catalystCount).mapNotNull { catalyst ->
                        val selected = ReactingRecipe.select(recipes, fluids, item, catalyst)

                        if (selected === recipe) {
                            null
                        } else {
                            "${recipe.id} starts ${selected?.id}"
                        }
                    }
                }
            }
        }

        helper.assertTrue(reactions.size >= 60, "Only ${reactions.size} reactions were checked")
        helper.assertTrue(hidden.isEmpty(), "The machines can't tell these reactions apart: $hidden")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cokeAndItsDustOnlyComeFromTheCokeOven(helper: GameTestHelper) {
        val coke = setOf(Eln2Ingredients.COKE.get(), Eln2Ingredients.COKE_DUST.get())
        val registryAccess = helper.level.registryAccess()

        val shortcuts = helper.level.recipeManager.recipes
            .filter { it !is CokingRecipe }
            .map { convert(it, registryAccess) }
            .filter { conversion ->
                conversion.outputs.any { it.item in coke } &&
                    conversion.inputs.any { input -> input.options.any { it.item !in coke } }
            }

        helper.assertTrue(shortcuts.isEmpty(), "These recipes skip the coke oven: ${shortcuts.map { it.name }}")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun alloysNeverReturnMoreIngotsThanTheyTake(helper: GameTestHelper) {
        fun isIngot(stack: ItemStack) = stack.`is`(Tags.Items.INGOTS)

        val recipes = helper.level.recipeManager.recipes.filterIsInstance<AlloyingRecipe>()
            .filter { isIngot(it.output) }
            .associateWith { recipe ->
                recipe.inputItems.requirements.sumOf { requirement ->
                    requirement.options
                        .filter { option -> option.ingredient.items.any { isIngot(it) } }
                        .minOfOrNull { requirement.countNeeded(it) } ?: 0
                }
            }
            .filterValues { it > 0 }

        val creating = recipes.filter { (recipe, ingots) -> recipe.output.count > ingots }

        helper.assertTrue(recipes.size >= 3, "Only ${recipes.size} alloys were checked")
        helper.assertTrue(creating.isEmpty(), "These alloys create ingots: ${creating.keys.map { it.recipeId }}")
        helper.succeed()
    }

    @Suppress("UNCHECKED_CAST")
    private fun changesOnTheNetwork(recipe: Recipe<*>): Boolean {
        val serializer = recipe.serializer as RecipeSerializer<Recipe<*>>
        val sent = FriendlyByteBuf(Unpooled.buffer())
        val sentAgain = FriendlyByteBuf(Unpooled.buffer())

        serializer.toNetwork(sent, recipe)

        val bytes = ByteBufUtil.getBytes(sent)
        val received = serializer.fromNetwork(recipe.id, sent)
            ?: return true

        serializer.toNetwork(sentAgain, received)

        return !bytes.contentEquals(ByteBufUtil.getBytes(sentAgain))
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun recipesArriveUnchangedOnTheClient(helper: GameTestHelper) {
        val recipes = helper.level.recipeManager.recipes.filter { it.id.namespace == MODID }
        val changed = recipes.filter { changesOnTheNetwork(it) }

        helper.assertTrue(recipes.size > 100, "Only ${recipes.size} recipes were checked")
        helper.assertTrue(changed.isEmpty(), "These recipes change on the way to the client: ${changed.map { it.id }}")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun craftingNeverReturnsMoreBucketsThanItTakes(helper: GameTestHelper) {
        val registryAccess = helper.level.registryAccess()

        fun bucketsIn(stack: ItemStack) = when {
            stack.item == Items.BUCKET -> stack.count
            stack.craftingRemainingItem.item == Items.BUCKET -> stack.count
            else -> 0
        }

        val creating = helper.level.recipeManager.recipes.filterIsInstance<CraftingRecipe>().filter { recipe ->
            val stacks = recipe.ingredients.filter { !it.isEmpty && it.items.isNotEmpty() }.map { it.items.first() }
            val taken = stacks.sumOf { bucketsIn(it) }
            val returned = stacks.count { it.craftingRemainingItem.item == Items.BUCKET }

            taken > 0 && returned + bucketsIn(recipe.getResultItem(registryAccess)) > taken
        }

        helper.assertTrue(creating.isEmpty(), "These recipes create buckets: ${creating.map { it.id }}")
        helper.succeed()
    }
}
