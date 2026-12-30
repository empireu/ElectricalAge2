package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.processing.HeatedReactionStatus
import org.eln2.mc.common.content.processing.ReactionInventory

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CeramicsGameTests {
    private const val TICKS = 100
    private const val STRONG_GRID = 400.0
    private const val WEAK_GRID = 240.0

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun achesonFurnaceWorksFasterWithMorePower(helper: GameTestHelper) {
        val furnaces = listOf(4 to STRONG_GRID, 11 to WEAK_GRID).map { (x, potential) ->
            helper.placeHeatedMachine(Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get(), x, potential)
        }

        furnaces.forEach {
            it.putIn(ReactionInventory.INPUT, ItemStack(Items.SAND, 32))
            it.putIn(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.COKE.get(), 24))
            it.heatTo(2300.0)
        }

        val start = DoubleArray(furnaces.size)

        helper.startSequence()
            .thenIdle(200)
            .thenExecute { furnaces.forEachIndexed { index, furnace -> start[index] = furnace.progress } }
            .thenIdle(TICKS)
            .thenExecute {
                val (strong, weak) = furnaces.mapIndexed { index, furnace -> furnace.progress - start[index] }
                val duration = !furnaces[0].recipe!!.conditions.duration

                furnaces.forEach { it.checkStatus(HeatedReactionStatus.Reacting) }
                checkClose(TICKS / 20.0 / duration, strong, 0.1 * strong, "Progress at 400 V")
                checkClose(79000.0, !furnaces[0].cell.inputPower, 3000.0, "Power at 400 V")
                checkClose(30000.0, !furnaces[1].cell.inputPower, 1500.0, "Power at 240 V")

                checkThat(weak in 0.02 * strong..0.25 * strong) {
                    "The furnace reaches ${weak / strong} of its speed at 240 V"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun achesonFurnaceFinishesABatch(helper: GameTestHelper) {
        val furnace = helper.placeHeatedMachine(Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get(), 8, STRONG_GRID)

        furnace.putIn(ReactionInventory.INPUT, ItemStack(Items.QUARTZ, 20))
        furnace.putIn(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.COKE.get(), 13))

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                furnace.checkStatus(HeatedReactionStatus.Heating)
                furnace.heatTo(2350.0)
                furnace.skipTo(0.99)
            }
            .thenIdle(80)
            .thenExecute {
                furnace.checkOutput(Eln2Ingredients.SILICON_CARBIDE.get(), 16)
                furnace.checkStatus(HeatedReactionStatus.NoCharge)

                checkThat(furnace.inventory.input.count == 4 && furnace.inventory.catalyst.count == 1) {
                    "${furnace.inventory.input} and ${furnace.inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun graphiteNeedsMoreThanAWeakGrid(helper: GameTestHelper) {
        val furnaces = listOf(4 to STRONG_GRID, 11 to WEAK_GRID).map { (x, potential) ->
            helper.placeHeatedMachine(Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get(), x, potential)
        }

        furnaces.forEach {
            it.putIn(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.CARBON_PUTTY.get(), 16))
            it.heatTo(2780.0)
        }

        helper.startSequence()
            .thenIdle(400)
            .thenExecute {
                val (strong, weak) = furnaces

                strong.checkStatus(HeatedReactionStatus.Reacting)
                weak.checkStatus(HeatedReactionStatus.Heating)

                checkThat(!weak.cell.temperature in 2700.0..2880.0) {
                    "The furnace reaches ${weak.cell.temperature.classify()} at 240 V"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun hotPressKeepsItsMold(helper: GameTestHelper) {
        val press = helper.placeHeatedMachine(Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get(), 8, WEAK_GRID)

        press.putIn(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.BORON_CARBIDE.get(), 3))

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                press.checkStatus(HeatedReactionStatus.NoCharge)
                press.putIn(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.GRAPHITE_MOLD.get()))
            }
            .thenIdle(5)
            .thenExecute {
                press.checkStatus(HeatedReactionStatus.Heating)
                press.heatTo(2350.0)
                press.skipTo(0.97)
            }
            .thenIdle(20)
            .thenExecute {
                checkClose(45500.0, !press.cell.inputPower, 2500.0, "Power of the press")
            }
            .thenIdle(60)
            .thenExecute {
                press.checkOutput(Eln2Ingredients.BORON_CARBIDE_PLATE.get(), 1)

                checkThat(press.inventory.input.count == 1 && press.inventory.catalyst.count == 1) {
                    "${press.inventory.input} and ${press.inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun hotPressUsesUpTheCatalystOfACellMembrane(helper: GameTestHelper) {
        val press = helper.placeHeatedMachine(Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get(), 8, WEAK_GRID)
        val molds = ItemStack(Eln2Ingredients.GRAPHITE_MOLD.get(), 2)

        checkThat(press.inventory.insertItem(ReactionInventory.CATALYST, molds, true).count == 1) {
            "The press takes more than one mold"
        }

        press.putIn(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.ION_EXCHANGE_MEMBRANE.get(), 3))
        press.putIn(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.PLATINUM_CATALYST.get(), 3))

        helper.startSequence()
            .thenIdle(100)
            .thenExecute {
                press.checkStatus(HeatedReactionStatus.Reacting)
                press.skipTo(0.97)
            }
            .thenIdle(80)
            .thenExecute {
                press.checkOutput(Eln2Ingredients.HYDROGEN_CELL_MEMBRANE.get(), 1)

                checkThat(press.inventory.input.count == 2 && press.inventory.catalyst.count == 2) {
                    "${press.inventory.input} and ${press.inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }
}
