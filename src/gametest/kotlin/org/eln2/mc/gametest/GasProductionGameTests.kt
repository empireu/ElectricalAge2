package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.COAL_ITEM_MASS
import org.eln2.mc.common.content.CoalGradeRegistry
import org.eln2.mc.common.content.modules.Eln2ConventionTags
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.BurnerBlockEntity
import org.eln2.mc.common.content.processing.BurningRecipe
import org.eln2.mc.common.content.processing.LeadChamberBlockEntity
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GasProductionGameTests {
    private const val BUCKET = 1000.0
    private const val WARM_UP_TICKS = 40
    private const val MEASURED_TICKS = 100
    private const val SULFUR_DUST_PER_BUCKET_OF_ACID = 4.0

    private fun GameTestHelper.findBurningRecipe(output: Fluid): BurningRecipe =
        level.recipeManager.getAllRecipesFor(Eln2Processing.BURNING_RECIPE).single { it.outputFluid?.fluid == output }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun burnerReactorDeliversAllOfItsGas(helper: GameTestHelper) {
        val position = arenaPosition(8, 8)

        helper.setBlock(position, Eln2Processing.BURNER_BLOCK.block.get())

        val burner = helper.getBlockEntity(position) as? BurnerBlockEntity
            ?: gameTestFail("There is no burner reactor")

        burner.inventoryHandler.insertItem(0, ItemStack(Eln2Ingredients.SULFUR_DUST.get()), false)

        fun drain() = burner.fluidHandler.drainFractional(BUCKET, IFluidHandler.FluidAction.EXECUTE).amount

        var drained = 0.0

        helper.startSequence()
            .thenExecuteFor(WARM_UP_TICKS) { drain() }
            .thenExecuteFor(MEASURED_TICKS) { drained += drain() }
            .thenExecute {
                val recipe = helper.findBurningRecipe(Eln2ForgeFluids.SULFUR_DIOXIDE.get())
                val perTick = recipe.outputFluid!!.amount.toDouble() / recipe.duration

                checkClose(perTick * MEASURED_TICKS, drained, perTick * 2.0, "Gas of the burner reactor")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aBucketOfAcidTakesFourSulfurDust(helper: GameTestHelper) {
        val recipe = helper.findBurningRecipe(Eln2ForgeFluids.SULFUR_DIOXIDE.get())
        val sulfurDioxide = BUCKET * LeadChamberBlockEntity.LeadChamberSimulation.SULFUR_DIOXIDE_PER_ACID

        checkClose(
            SULFUR_DUST_PER_BUCKET_OF_ACID,
            sulfurDioxide / recipe.outputFluid!!.amount,
            1e-6,
            "Sulfur dust for a bucket of acid"
        )

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cokingDoesNotCreateEnergy(helper: GameTestHelper) {
        val energyOfPiece = !CoalGradeRegistry.DEFAULT.energyDensity * !COAL_ITEM_MASS
        val recipes = helper.level.recipeManager.getAllRecipesFor(Eln2Processing.COKING_RECIPE)

        checkThat(recipes.isNotEmpty()) { "There are no coking recipes" }

        recipes.forEach { recipe ->
            val piecesTaken = recipe.inputItems.requirements.sumOf { requirement ->
                requirement.options.minOf { requirement.countNeeded(it) }
            }

            val piecesReturned = (recipe.outputItems ?: emptyList())
                .filter { it.`is`(Eln2ConventionTags.COAL_EQUIVALENT) }
                .sumOf { it.count }

            checkThat(piecesReturned <= piecesTaken) {
                "${recipe.recipeId} turns $piecesTaken pieces into $piecesReturned pieces of coal"
            }

            val isMadeOfCoal = recipe.inputItems.requirements.all { requirement ->
                requirement.options.all { option ->
                    option.ingredient.items.all { it.`is`(Eln2ConventionTags.COAL_EQUIVALENT) }
                }
            }

            if (!isMadeOfCoal) {
                return@forEach
            }

            val gas = recipe.outputFluid
            val energyOfGas = gas?.let {
                val expansion = PhysicalFluidManager.requireProperties(it.fluid).gasExpansionFactor

                refinedHeatingValue(it.fluid) / expansion * it.amount
            } ?: 0.0

            val energyTaken = piecesTaken * energyOfPiece
            val energyReturned = piecesReturned * energyOfPiece + energyOfGas

            checkThat(energyReturned <= energyTaken) {
                "${recipe.recipeId} turns $energyTaken J into $energyReturned J"
            }
        }

        helper.succeed()
    }
}
