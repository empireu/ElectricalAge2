package org.eln2.mc.client.recipes

import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.crafting.Recipe
import net.minecraft.world.item.crafting.RecipeManager
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.item.crafting.ShapelessRecipe
import net.minecraft.world.level.Level
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import org.eln2.mc.MODID
import org.eln2.mc.common.content.fluid.ChemicalBottleItem

sealed interface ProcessMaterial {
    data class OfItem(val item: Item) : ProcessMaterial {
        override val name get() = ItemStack(item).hoverName.string
    }

    data class OfFluid(val fluid: Fluid) : ProcessMaterial {
        override val name get() = FluidStack(fluid, 1).displayName.string
    }

    val name: String
}

class DescribedProcess(val machine: Item, val catalysts: List<PageContent.Slot>)

object ProcessCatalog {
    private const val PREFERRED_COST = 0.5
    private const val RAW_ITEM_COST = 0.1
    private const val RAW_FLUID_COST = 3.0

    private val WATER = ProcessMaterial.OfFluid(Fluids.WATER)

    private val EMPTY_CONTAINERS = setOf(
        ProcessMaterial.OfItem(Items.BUCKET),
        ProcessMaterial.OfItem(Items.GLASS_BOTTLE)
    )

    private fun PageIngredient.materials() = when (this) {
        is PageIngredient.Items -> alternatives.map { ProcessMaterial.OfItem(it.item) }
        is PageIngredient.Fluid -> listOf(ProcessMaterial.OfFluid(stack.fluid))
    }

    private fun <T : Any> Eln2RecipePages.Entry<T>.steps(recipeManager: RecipeManager) =
        recipes(recipeManager).map { recipe ->
            val content = page.describe(recipe)

            ProcessStep(
                DescribedProcess(page.machineOf(recipe).asItem(), content.catalysts),
                content.inputs.map { it.ingredient.materials() }.filter { it.isNotEmpty() },
                content.outputs.flatMap { it.ingredient.materials() }
            )
        }

    private fun materialOf(stack: ItemStack): ProcessMaterial {
        val fluid = when (val item = stack.item) {
            is ChemicalBottleItem -> item.eln2Fluid.get()
            is BucketItem -> item.fluid
            else -> Fluids.EMPTY
        }

        return if (fluid == Fluids.EMPTY) {
            ProcessMaterial.OfItem(stack.item)
        }
        else {
            ProcessMaterial.OfFluid(fluid)
        }
    }

    /**
     * Tells mixtures from things that are built.
     * */
    private fun isMixture(recipe: Recipe<*>) = recipe is ShapelessRecipe || recipe.ingredients.any { ingredient ->
        ingredient.items.any { materialOf(it) is ProcessMaterial.OfFluid }
    }

    /**
     * What players mix or smelt themselves.
     * */
    private fun manualSteps(level: Level): List<ProcessStep<ProcessMaterial, DescribedProcess>> {
        fun steps(type: RecipeType<out Recipe<*>>, machine: Item) = level.recipeManager.recipes
            .filter { it.type == type && it.id.namespace == MODID && (type != RecipeType.CRAFTING || isMixture(it)) }
            .map { recipe ->
                ProcessStep(
                    DescribedProcess(machine, emptyList()),
                    recipe.ingredients
                        .map { ingredient -> ingredient.items.map(::materialOf).filter { it !in EMPTY_CONTAINERS } }
                        .filter { it.isNotEmpty() },
                    listOf(materialOf(recipe.getResultItem(level.registryAccess())))
                )
            }

        return steps(RecipeType.CRAFTING, Items.CRAFTING_TABLE) +
            steps(RecipeType.SMELTING, Items.FURNACE) +
            steps(RecipeType.BLASTING, Items.BLAST_FURNACE)
    }

    /**
     * Finds the way from the [startMaterials] and everything that no process makes to the [product].
     * It prefers the [machines] where two ways are equally long.
     * */
    fun findChain(
        level: Level,
        product: ProcessMaterial,
        startMaterials: Set<ProcessMaterial>,
        machines: Set<Item>
    ) = ProcessChainFinder(
        Eln2RecipePages.entries.flatMap { it.steps(level.recipeManager) } + manualSteps(level),
        isRaw = { it == WATER || it in startMaterials },
        rawCostOf = {
            when (it) {
                WATER -> 0.0
                is ProcessMaterial.OfItem -> RAW_ITEM_COST
                is ProcessMaterial.OfFluid -> RAW_FLUID_COST
            }
        },
        costOf = {
            if (it.machine in machines) {
                PREFERRED_COST
            }
            else {
                1.0
            }
        }
    ).find(product)
}
