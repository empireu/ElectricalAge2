package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object LightMetalsGameTests {
    private const val ROW = 8
    private const val FIRST_POT = 5
    private const val GRID = 240.0

    private val OPTIONS get() = Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS

    private class PotLine(val source: Part, val pots: List<MoltenSaltPotBlockEntity>)

    private fun GameTestHelper.placePots(count: Int, potential: Double): PotLine {
        val source = placePart(FIRST_POT - 2, ROW, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(FIRST_POT - 1, ROW, ELECTRICAL_WIRE_ITEM)

        val pots = (0 until count).map { index ->
            val position = arenaPosition(FIRST_POT + index, ROW)

            placeBigBlockFacingNorth(position, Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ITEM.get())

            getBlockEntity(position) as? MoltenSaltPotBlockEntity
                ?: gameTestFail("Could not place the pot")
        }

        placePart(FIRST_POT + count, ROW, ELECTRICAL_WIRE_ITEM)
        placePart(FIRST_POT + count + 1, ROW, GROUND_ITEM)
        source.setSourcePotential(potential)

        return PotLine(source, pots)
    }

    private fun MoltenSaltPotBlockEntity.putIn(slot: Int, item: Item, count: Int) {
        val rest = process.inventory.insertItem(slot, ItemStack(item, count), false)

        checkThat(rest.isEmpty) { "$rest does not fit" }
    }

    private fun MoltenSaltPotBlockEntity.fillForAluminium() {
        putIn(MoltenSaltPotInventory.SALT, Eln2Ingredients.CRYOLITE.get(), 4)
        putIn(MoltenSaltPotInventory.FEED, Eln2Ingredients.ALUMINA.get(), 10)
        putIn(MoltenSaltPotInventory.ANODE, Eln2Ingredients.CARBON_ANODE.get(), 2)
    }

    private fun PotLine.melt() = pots.first().cell.graph.runSuspended {
        pots.forEach {
            it.cell.bath.meltingTemperature = it.cell.meltingTemperature
            it.cell.bath.meltCompletely()
        }
    }

    /**
     * A whole batch takes minutes, so the test starts close to its end.
     * */
    private fun MoltenSaltPotBlockEntity.skipTo(progress: Double) {
        val tag = saveWithoutMetadata()

        tag.putDouble("progress", progress)
        load(tag)
    }

    private fun MoltenSaltPotBlockEntity.checkStatus(expected: MoltenSaltPotStatus) = checkThat(status == expected) {
        "The status is $status instead of $expected at ${cell.bath.temperature.classify()}, " +
            "${cell.potential.classify()} and ${cell.current.classify()}"
    }

    private fun checkStack(stack: ItemStack, item: Item, count: Int) {
        checkThat(stack.`is`(item) && stack.count == count) { "There is $stack instead of $count $item" }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun potsInSeriesShareTheGridAndMakeAluminium(helper: GameTestHelper) {
        val line = helper.placePots(3, GRID)

        line.pots.forEach { it.fillForAluminium() }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute { line.melt() }
            .thenIdle(20)
            .thenExecute {
                line.pots.forEach {
                    it.checkStatus(MoltenSaltPotStatus.Working)
                    checkClose(!OPTIONS.ratedPotential, !it.cell.potential, 2.0, "Potential of a pot")
                    checkClose(!OPTIONS.ratedCurrent, !it.cell.current, 8.0, "Current of a pot")
                    it.skipTo(0.99)
                }
            }
            .thenIdle(40)
            .thenExecute {
                line.pots.forEach {
                    val inventory = it.process.inventory

                    checkStack(
                        inventory.getStackInSlot(MoltenSaltPotInventory.OUTPUT),
                        Eln2Ingredients.ALUMINIUM_INGOT.get(),
                        1
                    )

                    checkStack(inventory.feed, Eln2Ingredients.ALUMINA.get(), 8)
                    checkStack(inventory.salt, Eln2Ingredients.CRYOLITE.get(), 4)
                    checkStack(inventory.anode, Eln2Ingredients.CARBON_ANODE.get(), 2)
                    checkClose(0.125, it.process.anodeWear, 1e-6, "Wear of the anode")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun currentIsTheSpeedOfThePot(helper: GameTestHelper) {
        val pot = helper.placePots(1, !OPTIONS.ratedPotential).pots.single()
        var start = 0.0

        pot.fillForAluminium()

        helper.startSequence()
            .thenIdle(5)
            .thenExecute { PotLine(helper.partAt(FIRST_POT - 2, ROW), listOf(pot)).melt() }
            .thenIdle(20)
            .thenExecute { start = pot.process.progress }
            .thenIdle(100)
            .thenExecute {
                val expected = 5.0 / !OPTIONS.duration(pot.process.recipe!!.charge)

                checkClose(expected, pot.process.progress - start, 0.06 * expected, "Progress in five seconds")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun usedUpAnodeIsReplaced(helper: GameTestHelper) {
        val line = helper.placePots(1, !OPTIONS.ratedPotential)
        val pot = line.pots.single()

        pot.fillForAluminium()

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                line.melt()

                val tag = pot.saveWithoutMetadata()

                tag.putDouble("progress", 0.99)
                tag.putDouble("anodeWear", 0.875)
                pot.load(tag)
            }
            .thenIdle(40)
            .thenExecute {
                checkStack(pot.process.inventory.anode, Eln2Ingredients.CARBON_ANODE.get(), 1)
                checkClose(0.0, pot.process.anodeWear, 1e-6, "Wear of the new anode")
                pot.checkStatus(MoltenSaltPotStatus.Working)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun coldPotMeltsBeforeItWorks(helper: GameTestHelper) {
        val pot = helper.placePots(1, !OPTIONS.ratedPotential).pots.single()

        pot.fillForAluminium()

        helper.startSequence()
            .thenIdle(60)
            .thenExecute {
                pot.checkStatus(MoltenSaltPotStatus.Melting)
                checkClose(200.0, !pot.cell.current, 8.0, "Current of a cold pot")
                checkClose(0.0, pot.process.progress, 1e-9, "Progress of a cold pot")
                checkThat(!pot.cell.bath.temperature > !STANDARD_TEMPERATURE + 10.0) {
                    "The pot stays at ${pot.cell.bath.temperature.classify()}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun moltenPotIsNoBattery(helper: GameTestHelper) {
        val line = helper.placePots(3, 0.0)

        line.pots.forEach { it.fillForAluminium() }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute { line.melt() }
            .thenIdle(60)
            .thenExecute {
                line.pots.forEach {
                    checkClose(0.0, !it.cell.current, 0.1, "Current without a grid")
                    it.checkStatus(MoltenSaltPotStatus.NoPower)

                    checkThat(it.cell.bath.moltenFraction in 0.9..0.999) {
                        "${it.cell.bath.moltenFraction} of the bath is molten after three seconds"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun reversedPotMakesNothing(helper: GameTestHelper) {
        val line = helper.placePots(1, -!OPTIONS.ratedPotential)
        val pot = line.pots.single()

        pot.fillForAluminium()

        helper.startSequence()
            .thenIdle(5)
            .thenExecute { line.melt() }
            .thenIdle(20)
            .thenExecute {
                pot.checkStatus(MoltenSaltPotStatus.ReversedPolarity)
                checkClose(0.0, pot.process.progress, 1e-9, "Progress")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun emptyPotInterruptsTheLine(helper: GameTestHelper) {
        val line = helper.placePots(3, GRID)
        val (first, second, third) = line.pots

        first.fillForAluminium()
        third.fillForAluminium()

        helper.startSequence()
            .thenIdle(20)
            .thenExecute {
                second.checkStatus(MoltenSaltPotStatus.NoSalt)
                line.pots.forEach { checkClose(0.0, !it.cell.current, 0.1, "Current") }
                second.fillForAluminium()
            }
            .thenIdle(20)
            .thenExecute { line.pots.forEach { it.checkStatus(MoltenSaltPotStatus.Melting) } }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun rockSaltGivesSodiumAndChlorine(helper: GameTestHelper) {
        val line = helper.placePots(1, !OPTIONS.ratedPotential)
        val pot = line.pots.single()

        pot.putIn(MoltenSaltPotInventory.SALT, Eln2Ingredients.ROCK_SALT_DUST.get(), 4)
        pot.putIn(MoltenSaltPotInventory.FEED, Eln2Ingredients.ROCK_SALT_DUST.get(), 5)
        pot.putIn(MoltenSaltPotInventory.ANODE, Eln2Processing.GRAPHITE_ELECTRODE.get(), 1)

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                line.melt()
                pot.skipTo(0.98)
            }
            .thenIdle(40)
            .thenExecute {
                val inventory = pot.process.inventory
                val recipe = pot.process.recipe!!

                checkStack(
                    inventory.getStackInSlot(MoltenSaltPotInventory.OUTPUT), Eln2Ingredients.SODIUM_INGOT.get(), 1
                )

                checkStack(inventory.salt, Eln2Ingredients.ROCK_SALT_DUST.get(), 4)
                checkStack(inventory.feed, Eln2Ingredients.ROCK_SALT_DUST.get(), 4)
                checkStack(inventory.anode, Eln2Processing.GRAPHITE_ELECTRODE.get(), 1)
                checkClose(recipe.outputFluid.amount.toDouble(), pot.process.tank.content.amount, 0.01, "Chlorine")

                val halfway = (!pot.cell.bath.temperature + !STANDARD_TEMPERATURE) / 2.0

                checkClose(halfway, !pot.process.tank.temperature, 40.0, "Temperature of the chlorine")

                checkThat(inventory.extractItem(MoltenSaltPotInventory.SALT, 4, true).isEmpty) {
                    "The molten salt can be taken out by hand"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everySaltHasOneMoltenElectrolysisRecipe(helper: GameTestHelper) {
        val recipes = MoltenElectrolysisProcess.recipes(helper.level, Eln2Metallurgy.MOLTEN_ELECTROLYSIS_RECIPE)

        checkThat(recipes.isNotEmpty()) { "There are no recipes" }

        recipes.flatMap { recipe -> recipe.salt.items.map { it.item } }.groupBy { it }.forEach { (salt, uses) ->
            checkThat(uses.size == 1) { "$salt is the bath of ${uses.size} recipes" }
        }

        recipes.forEach { recipe ->
            val burstPotential = OPTIONS.burstPotential(recipe.meltingTemperature)

            checkThat(!burstPotential > 1.2 * !OPTIONS.ratedPotential) {
                "The pot of ${recipe.recipeId} bursts at ${burstPotential.classify()}"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun vacuumArcFurnaceMeltsTitanium(helper: GameTestHelper) {
        val furnace = helper.placeHeatedMachine(Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get(), 8, 400.0)

        furnace.putIn(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.TITANIUM_SPONGE.get(), 5))

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                furnace.heatTo(2100.0)
                furnace.skipTo(0.98)
            }
            .thenIdle(20)
            .thenExecute { checkClose(86500.0, !furnace.cell.inputPower, 5000.0, "Power that melts titanium") }
            .thenIdle(40)
            .thenExecute {
                furnace.checkOutput(Eln2Ingredients.TITANIUM_INGOT.get(), 4)
                checkStack(furnace.inventory.input, Eln2Ingredients.TITANIUM_SPONGE.get(), 1)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun arcGoesOutWithoutPowerWhileTheFurnaceIsHot(helper: GameTestHelper) {
        val furnace = helper.placeHeatedMachine(Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get(), 8, 400.0)

        furnace.putIn(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.TITANIUM_SPONGE.get(), 4))

        helper.startSequence()
            .thenIdle(5)
            .thenExecute { furnace.heatTo(2100.0) }
            .thenIdle(20)
            .thenExecute {
                checkThat(furnace.sentState.isPowered) { "The hot furnace takes ${furnace.cell.inputPower.classify()}" }
                helper.breakPartAt(7, 8)
            }
            .thenIdle(40)
            .thenExecute {
                val state = furnace.sentState

                checkThat(!state.isPowered && state.hasCharge && state.temperature > 1500.0) {
                    "Without power the clients see $state"
                }
            }
            .thenSucceed()
    }
}
