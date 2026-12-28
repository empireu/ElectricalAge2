package org.eln2.mc.client.recipes

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.ItemLike
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import org.eln2.mc.common.recipes.foundation.Eln2WeightedItemRecipeRequirements

/**
 * The order matches the icons in the texture.
 * */
enum class FactIcon {
    Time,
    Energy,
    Power,
    Temperature,
    Cooling,
    Flame,
    Shaft,
    Torque,
    Pressure,
    Resistance,
    Density,
    Heat,
    Trays,
    Catalyst,
    Rate,
    Fuel
}

class ProcessFact(val icon: FactIcon, val text: String, val description: Component)

sealed interface PageIngredient {
    class Items(val alternatives: List<ItemStack>) : PageIngredient

    class Fluid(val stack: FluidStack) : PageIngredient
}

/**
 * What goes into a process and what comes out of it.
 * */
class PageContent {
    class Slot(val ingredient: PageIngredient, val note: Component?)

    val inputs = ArrayList<Slot>()
    val catalysts = ArrayList<Slot>()
    val outputs = ArrayList<Slot>()
    val facts = ArrayList<ProcessFact>()

    fun input(ingredient: Ingredient, note: Component? = null) {
        inputs.add(slot(ingredient.items.toList(), note))
    }

    fun input(stacks: List<ItemStack>, note: Component? = null) {
        inputs.add(slot(stacks, note))
    }

    fun input(fluid: FluidStack, note: Component? = null) {
        inputs.add(slot(fluid, note))
    }

    fun input(requirements: Eln2WeightedItemRecipeRequirements) {
        requirements.requirements.forEach { requirement ->
            input(
                requirement.options.flatMap { option ->
                    val count = requirement.countNeeded(option)

                    option.ingredient.items.map { it.copyWithCount(count) }
                }
            )
        }
    }

    fun catalyst(ingredient: Ingredient, note: Component? = null) {
        catalysts.add(slot(ingredient.items.toList(), note))
    }

    fun catalyst(stacks: List<ItemStack>, note: Component? = null) {
        catalysts.add(slot(stacks, note))
    }

    fun catalyst(stack: ItemStack, note: Component? = null) {
        catalysts.add(slot(listOf(stack), note))
    }

    fun catalyst(fluid: FluidStack, note: Component? = null) {
        catalysts.add(slot(fluid, note))
    }

    fun output(stack: ItemStack?, note: Component? = null) {
        if (stack != null && !stack.isEmpty) {
            outputs.add(slot(listOf(stack), note))
        }
    }

    fun output(fluid: FluidStack?, note: Component? = null) {
        if (fluid != null && !fluid.isEmpty) {
            outputs.add(slot(fluid, note))
        }
    }

    fun output(fluid: Fluid, amount: Double, note: Component? = null) {
        output(FluidStack(fluid, amount.toInt()), note)
    }

    fun fact(icon: FactIcon, text: String, description: String, vararg arguments: Any) {
        facts.add(ProcessFact(icon, text, Component.translatable("jei.eln2.fact.$description", *arguments)))
    }

    private fun slot(stacks: List<ItemStack>, note: Component?) = Slot(PageIngredient.Items(stacks), note)

    private fun slot(fluid: FluidStack, note: Component?) = Slot(PageIngredient.Fluid(fluid), note)
}

/**
 * Describes the recipes of one process for the player.
 * It does not depend on a recipe viewer, so that the handbook can use it without one.
 * */
abstract class RecipePage<T : Any>(
    val name: String,
    val recipeClass: Class<T>,
    val machines: List<ItemLike>,
    val rows: Int = 1,
    val hasCatalysts: Boolean = false,
    val factRows: Int = 1
) {
    protected abstract fun describe(recipe: T, page: PageContent)

    open fun machineOf(recipe: T) = machines.first()

    fun describe(recipe: T) = PageContent().also { describe(recipe, it) }
}
