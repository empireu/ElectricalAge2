package org.eln2.mc.common.content.processing

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.Containers
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.material.Fluid
import org.ageseries.libage.data.*
import org.eln2.mc.ServerOnly
import org.eln2.mc.integration.ComponentDisplayList

/**
 * The charge of a machine that runs the recipes of one [recipeType], and the progress of the current reaction.
 * */
class ReactionProcess(
    private val blockEntity: BlockEntity,
    private val recipeType: RecipeType<ReactingRecipe>,
    private val tankCapacity: Double
) {
    private var isChargeChanged = true
    private var recipeId: ResourceLocation? = null

    var recipe: ReactingRecipe? = null
        private set

    var progress = 0.0
        private set

    val tanks = ReactionTanks(tankCapacity, ::isIngredient, ::markChanged)
    val inventory = ReactionInventory({ recipes(blockEntity.level!!, recipeType) }, ::markChanged)

    val hasSpace: Boolean
        get() {
            val recipe = this.recipe
                ?: return true

            return tanks.hasSpaceFor(recipe.outputFluids) && inventory.hasSpaceFor(recipe.outputItem)
        }

    private fun markChanged() {
        isChargeChanged = true
        blockEntity.setChanged()
    }

    private fun isIngredient(fluid: Fluid) = recipes(blockEntity.level!!, recipeType).any { recipe ->
        recipe.inputFluids.any { it.fluid == fluid }
    }

    /**
     * Selects the recipe again if the charge has changed. Another recipe starts from the beginning.
     * */
    @ServerOnly
    fun updateRecipe() {
        if (!isChargeChanged) {
            return
        }

        isChargeChanged = false
        recipe = ReactingRecipe.select(recipes(blockEntity.level!!, recipeType), tanks, inventory)

        if (recipe?.recipeId != recipeId) {
            recipeId = recipe?.recipeId
            progress = 0.0
        }
    }

    /**
     * Continues the reaction for the time [dt] and converts the charge at the end.
     * @return True, if the reaction has finished.
     * */
    @ServerOnly
    fun react(dt: Double): Boolean {
        val recipe = checkNotNull(this.recipe) {
            "There is no recipe that could react"
        }

        progress += dt / !recipe.conditions.duration
        blockEntity.setChanged()

        if (progress < 1.0) {
            return false
        }

        progress = 0.0
        tanks.convert(recipe)
        inventory.convert(recipe)

        return true
    }

    @ServerOnly
    fun startOver() {
        progress = 0.0
        blockEntity.setChanged()
    }

    @ServerOnly
    fun updateMenu(data: ReactionMenuData) {
        data.setWindow(recipe?.conditions)
        data.progress = progress
        tanks.contents.forEachIndexed { index, fluid -> data.setFluid(index, fluid.quantized()) }
    }

    @ServerOnly
    fun dropItems() {
        val position = blockEntity.blockPos

        for (slot in 0 until inventory.slots) {
            Containers.dropItemStack(
                blockEntity.level!!,
                position.x.toDouble(), position.y.toDouble(), position.z.toDouble(),
                inventory.getStackInSlot(slot)
            )
        }
    }

    fun submitDisplay(builder: ComponentDisplayList) {
        tanks.contents.filter { !it.isEmpty }.forEach {
            builder.add(
                it.fluid.fluidType.description.copy()
                    .append(": %.0f / %.0f mB".format(it.amount, tankCapacity))
            )
        }

        if (progress > 0.0) {
            builder.progress(progress)
        }
    }

    fun save(tag: CompoundTag) {
        tag.put(INVENTORY, inventory.serializeNBT())
        tag.put(TANKS, tanks.save())
        tag.putDouble(PROGRESS, progress)

        recipeId?.also {
            tag.putString(RECIPE, it.toString())
        }
    }

    fun load(tag: CompoundTag) {
        inventory.deserializeNBT(tag.getCompound(INVENTORY))
        tanks.load(tag.getList(TANKS, Tag.TAG_COMPOUND.toInt()))
        progress = tag.getDouble(PROGRESS)
        isChargeChanged = true

        if (tag.contains(RECIPE)) {
            recipeId = ResourceLocation.parse(tag.getString(RECIPE))
        }
    }

    companion object {
        private const val INVENTORY = "inventory"
        private const val TANKS = "tanks"
        private const val PROGRESS = "progress"
        private const val RECIPE = "recipe"

        fun recipes(level: Level, type: RecipeType<ReactingRecipe>): List<ReactingRecipe> =
            level.recipeManager.getAllRecipesFor(type)
    }
}
