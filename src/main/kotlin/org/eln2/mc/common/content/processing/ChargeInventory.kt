package org.eln2.mc.common.content.processing

import net.minecraft.world.SimpleContainer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.Level
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import org.eln2.mc.common.recipes.foundation.Eln2WeightedItemRecipeRequirement
import org.eln2.mc.common.recipes.foundation.applyRecipeWeighted

class ChargeInventory(inputCount: Int, private val onChanged: () -> Unit) : ItemStackHandler(inputCount + 1) {
    val inputSlots = 0 until inputCount
    val outputSlot = inputCount
    val inputs get() = inputSlots.map { getStackInSlot(it) }

    override fun isItemValid(slot: Int, stack: ItemStack) = slot in inputSlots

    override fun onContentsChanged(slot: Int) = onChanged()

    fun createContainer(): SimpleContainer {
        val container = SimpleContainer(inputSlots.count())

        inputs.forEachIndexed { index, stack ->
            container.setItem(index, stack.copy())
        }

        return container
    }

    fun hasSpaceFor(product: ItemStack): Boolean {
        val current = getStackInSlot(outputSlot)

        return current.isEmpty || (ItemHandlerHelper.canItemStacksStack(current, product) &&
            current.count + product.count <= current.maxStackSize)
    }

    fun hasMaterials(recipe: AlloyingRecipe) = inputs
        .map { it.copy() }
        .applyRecipeWeighted(recipe.inputItems, false)

    fun hasMaterials(requirement: Eln2WeightedItemRecipeRequirement): Boolean {
        val value = inputs.filter { !it.isEmpty }.sumOf { stack ->
            stack.count * (requirement.options.firstOrNull { it.ingredient.test(stack) }?.value ?: 0)
        }

        return value >= requirement.requiredValue
    }

    /**
     * Turns the inputs into the product.
     * @return The empty containers that do not fit into the input slots.
     * */
    fun convert(recipe: AlloyingRecipe): List<ItemStack> {
        val before = inputs.map { it.copy() }

        check(inputs.applyRecipeWeighted(recipe.inputItems, false))

        val containers = before.zip(inputs)
            .filter { (old, new) -> old.hasCraftingRemainingItem() && old.count > new.count }
            .map { (old, new) -> old.craftingRemainingItem.copyWithCount(old.count - new.count) }

        val current = getStackInSlot(outputSlot)
        val product = recipe.output.copy()

        product.grow(current.count)
        setStackInSlot(outputSlot, product)

        return containers.filter { !storeContainer(it) }
    }

    private fun storeContainer(stack: ItemStack): Boolean {
        val slot = inputSlots.firstOrNull { getStackInSlot(it).isEmpty }
            ?: return false

        setStackInSlot(slot, stack)

        return true
    }
}

class ChargeItemHandler(
    private val inventory: ChargeInventory,
    private val isIngredient: (ItemStack) -> Boolean
) : IItemHandler {
    override fun getSlots() = inventory.slots

    override fun getStackInSlot(slot: Int): ItemStack = inventory.getStackInSlot(slot)

    override fun getSlotLimit(slot: Int) = inventory.getSlotLimit(slot)

    override fun isItemValid(slot: Int, stack: ItemStack): Boolean {
        if (!inventory.isItemValid(slot, stack)) {
            return false
        }

        val isElsewhere = inventory.inputSlots.any {
            it != slot && ItemStack.isSameItem(inventory.getStackInSlot(it), stack)
        }

        return !isElsewhere && isIngredient(stack)
    }

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack = if (isItemValid(slot, stack)) {
        inventory.insertItem(slot, stack, simulate)
    }
    else {
        stack
    }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        if (slot == inventory.outputSlot || !isIngredient(inventory.getStackInSlot(slot))) {
            inventory.extractItem(slot, amount, simulate)
        }
        else {
            ItemStack.EMPTY
        }

    companion object {
        fun isIngredient(level: Level, recipeType: RecipeType<AlloyingRecipe>, stack: ItemStack) =
            level.recipeManager.getAllRecipesFor(recipeType).any { isIngredient(it, stack) }

        fun isIngredient(recipe: AlloyingRecipe, stack: ItemStack) = recipe.inputItems.requirements.any { requirement ->
            requirement.options.any { it.ingredient.test(stack) }
        }
    }
}
