package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FurnaceBlockEntity
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.AlloyingSmelterBlockEntity
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import org.eln2.mc.common.recipes.foundation.OUTPUT_SLOT

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object SmeltingGameTests {
    private const val ALLOYING_FUEL_SLOT = 4
    private const val ALLOYING_OUTPUT_SLOT = 5
    private const val MARK = "eln2Test"
    private const val HOT = 1600.0
    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.placeFurnace(): FurnaceBlockEntity {
        val furnace = placeCellBlock(POSITION, Eln2Processing.FURNACE_BLOCK.block.get()) as FurnaceBlockEntity

        furnace.cell.graph.runSuspended {
            furnace.cell.resistorThermalMass.temperature = Quantity(HOT, KELVIN)
        }

        return furnace
    }

    private fun GameTestHelper.placeSmelter(): AlloyingSmelterBlockEntity {
        setBlock(POSITION, Eln2Processing.ALLOYING_SMELTER_BLOCK.block.get())

        val smelter = getBlockEntity(POSITION) as? AlloyingSmelterBlockEntity
            ?: gameTestFail("There is no smelter at $POSITION")

        smelter.inventoryHandler.setStackInSlot(0, ItemStack(Items.COPPER_INGOT, 12))
        smelter.inventoryHandler.setStackInSlot(1, ItemStack(Eln2Ingredients.TIN_INGOT.get(), 4))

        return smelter
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun furnaceKeepsItsProgressWhenItLoads(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        furnace.inventoryHandler.setStackInSlot(INPUT_SLOT, ItemStack(Items.RAW_IRON))

        helper.startSequence()
            .thenExecuteAfter(25) {
                checkThat(furnace.data.smeltProgress > 0.4) {
                    "The furnace only reached ${furnace.data.smeltProgress}"
                }

                furnace.load(furnace.saveWithoutMetadata())
                furnace.cell.isActive = false
            }
            .thenExecuteAfter(3) {
                checkThat(furnace.data.smeltProgress > 0.4) {
                    "The progress fell to ${furnace.data.smeltProgress}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun furnaceSmeltsTheItemItHoldsNow(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()
        val gold = ItemStack(Items.RAW_GOLD, 2).also { it.getOrCreateTag().putBoolean(MARK, true) }

        furnace.inventoryHandler.setStackInSlot(INPUT_SLOT, ItemStack(Items.RAW_IRON))

        helper.startSequence()
            .thenExecuteAfter(20) {
                furnace.inventoryHandler.setStackInSlot(INPUT_SLOT, gold)
            }
            .thenWaitUntil {
                checkThat(!furnace.inventoryHandler.getStackInSlot(OUTPUT_SLOT).isEmpty) {
                    "The furnace made nothing at ${furnace.cell.resistorThermalMass.temperature}"
                }
            }
            .thenExecute {
                val output = furnace.inventoryHandler.getStackInSlot(OUTPUT_SLOT)
                val input = furnace.inventoryHandler.getStackInSlot(INPUT_SLOT)

                checkThat(output.`is`(Items.GOLD_INGOT)) {
                    "The furnace made $output from raw gold"
                }

                checkThat(input.count == 1 && input.tag?.getBoolean(MARK) == true) {
                    "The remaining $input lost its data"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun furnaceSurvivesAnItemItCannotSmelt(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        furnace.inventoryHandler.setStackInSlot(INPUT_SLOT, ItemStack(Items.DIRT))

        try {
            furnace.serverTick()
        }
        finally {
            furnace.inventoryHandler.setStackInSlot(INPUT_SLOT, ItemStack.EMPTY)
        }

        checkThat(FurnaceBlockEntity.FurnaceData().resistorTemperatureProgress == 0.0) {
            "The indicator of a furnace without data is ${FurnaceBlockEntity.FurnaceData().resistorTemperatureProgress}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun smelterReturnsTheBucketOfItsFuel(helper: GameTestHelper) {
        val smelter = helper.placeSmelter()

        smelter.inventoryHandler.setStackInSlot(ALLOYING_FUEL_SLOT, ItemStack(Items.LAVA_BUCKET))

        helper.startSequence()
            .thenExecuteAfter(5) {
                val remainder = smelter.inventoryHandler.getStackInSlot(ALLOYING_FUEL_SLOT)

                checkThat(remainder.`is`(Items.BUCKET)) {
                    "The fuel slot holds $remainder"
                }

                val handler = smelter.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().get()

                checkThat(!handler.extractItem(ALLOYING_FUEL_SLOT, 1, true).isEmpty) {
                    "A hopper can't take the empty bucket"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun smelterContinuesAfterItsOutputIsTaken(helper: GameTestHelper) {
        val smelter = helper.placeSmelter()

        smelter.inventoryHandler.setStackInSlot(ALLOYING_OUTPUT_SLOT, ItemStack(Items.STICK))
        smelter.inventoryHandler.setStackInSlot(ALLOYING_FUEL_SLOT, ItemStack(Items.COAL))

        fun duration() = smelter.data.get(AlloyingSmelterBlockEntity.DATA_DURATION)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(duration() == 0) {
                    "The smelter works without space for its product"
                }

                smelter.inventoryHandler.extractItem(ALLOYING_OUTPUT_SLOT, 1, false)
            }
            .thenExecuteAfter(5) {
                checkThat(duration() > 0) {
                    "The smelter did not start after its output was taken"
                }
            }
            .thenSucceed()
    }
}
