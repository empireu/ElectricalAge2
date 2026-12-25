package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.CrucibleFurnaceBlockEntity
import org.eln2.mc.common.content.processing.CrucibleFurnaceStatus
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CrucibleFurnaceGameTests {
    private const val IDLE_TICKS = 60
    private const val CRANKING_TICKS = 300

    private val POSITION = arenaPosition(8, 8)
    private val OPTIONS get() = Eln2Processing.CRUCIBLE_FURNACE_OPTIONS

    private fun GameTestHelper.placeFurnace() = placeCellBlock(
        POSITION, Eln2Processing.CRUCIBLE_FURNACE_BLOCK.block.get()
    ) as CrucibleFurnaceBlockEntity

    private fun CrucibleFurnaceBlockEntity.insert(item: Item, count: Int): Int {
        val handler = getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null)
            ?: gameTestFail("The furnace has no inventory")

        val rest = inventory.inputSlots.fold(ItemStack(item, count)) { stack, slot ->
            handler.insertItem(slot, stack, false)
        }

        return count - rest.count
    }

    private fun CrucibleFurnaceBlockEntity.charge() {
        checkThat(insert(Items.IRON_INGOT, 4) == 4) {
            "The furnace does not take iron"
        }

        checkThat(insert(Eln2Ingredients.COKE.get(), 2) == 2) {
            "The furnace does not take coke"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun crucibleFurnaceStaysColdWithoutAir(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()
        val initialTemperature = furnace.temperature

        checkThat(furnace.insert(Items.DIRT, 1) == 0) {
            "The furnace takes dirt"
        }

        furnace.charge()

        helper.startSequence()
            .thenIdle(IDLE_TICKS)
            .thenExecute {
                checkThat(furnace.status == CrucibleFurnaceStatus.NoAir) {
                    "The status is ${furnace.status}"
                }

                checkClose(initialTemperature, furnace.temperature, 0.1, "Temperature without air")
                checkClose(0.0, furnace.progress, 1e-9, "Progress without air")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun handCrankKeepsTheCrucibleHotEnoughForSteel(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()
        val player = helper.makeMockPlayer()
        val crank = helper.placePart(8, 7, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.SOUTH)

        checkThat(furnace.cell.connections.contains(crank.cell())) {
            "The crank is not connected to the furnace"
        }

        furnace.charge()
        furnace.temperature = !OPTIONS.workingTemperature - 20.0

        helper.startSequence()
            .thenExecuteFor(CRANKING_TICKS) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                val speed = furnace.cell.graph.runSuspended { furnace.cell.kinetic.node.angularVelocity }

                checkThat(furnace.status == CrucibleFurnaceStatus.Melting) {
                    "The status is ${furnace.status} at ${furnace.temperature} K and $speed rad/s"
                }

                checkThat(furnace.progress > 0.02 && furnace.progress < 0.25) {
                    "The progress is ${furnace.progress} at $speed rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun crucibleFurnaceLosesHalfOfTheIron(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()
        val player = helper.makeMockPlayer()
        val crank = helper.placePart(8, 7, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.SOUTH)

        furnace.charge()

        helper.startSequence()
            .thenIdle(2)
            .thenExecute {
                furnace.temperature = !OPTIONS.blastTemperature
                furnace.progress = 0.995
            }
            .thenExecuteFor(IDLE_TICKS) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                val product = furnace.inventory.getStackInSlot(furnace.inventory.outputSlot)

                checkThat(product.`is`(Eln2Ingredients.STEEL_INGOT.get()) && product.count == 2) {
                    "The furnace made $product, its progress is ${furnace.progress}"
                }

                checkThat(furnace.inventory.inputs.all { it.isEmpty }) {
                    "The furnace kept ${furnace.inventory.inputs}"
                }

                checkThat(furnace.status == CrucibleFurnaceStatus.NoCharge) {
                    "The status is ${furnace.status}"
                }
            }
            .thenSucceed()
    }
}
