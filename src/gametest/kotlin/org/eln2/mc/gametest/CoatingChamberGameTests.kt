package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import org.eln2.mc.common.content.processing.HeatedReactionStatus
import org.eln2.mc.common.content.processing.ReactionInventory

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CoatingChamberGameTests {
    private const val GRID = 240.0

    private fun GameTestHelper.placeChamber() =
        placeHeatedMachine(Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get(), 8, GRID)

    @GameTest(template = ARENA, timeoutTicks = 900)
    @JvmStatic
    fun aluminiumEvaporatesOntoWafers(helper: GameTestHelper) {
        val chamber = helper.placeChamber()

        chamber.putIn(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.DOPED_WAFER.get(), 5))
        chamber.putIn(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.ALUMINIUM_INGOT.get(), 2))

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                chamber.checkStatus(HeatedReactionStatus.Heating)
                chamber.heatTo(1400.0)
            }
            .thenIdle(700)
            .thenExecute {
                chamber.checkOutput(Eln2Ingredients.MOSFET_WAFER.get(), 4)

                checkThat(chamber.inventory.input.count == 1 && chamber.inventory.catalyst.count == 1) {
                    "${chamber.inventory.input} and ${chamber.inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun plasmaCoatsAToolWithTitaniumNitride(helper: GameTestHelper) {
        val chamber = helper.placeChamber()

        chamber.putIn(ReactionInventory.INPUT, ItemStack(Eln2Processing.CEMENTED_CARBIDE_CUTTING_TOOL.get()))
        chamber.putIn(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.TITANIUM_INGOT.get()))

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                chamber.checkStatus(HeatedReactionStatus.NoCharge)
                chamber.fillWith(Eln2ForgeFluids.ARGON.get(), 200)
                chamber.fillWith(Eln2ForgeFluids.NITROGEN.get(), 1000)
            }
            .thenIdle(5)
            .thenExecute {
                chamber.heatTo(750.0)
                chamber.skipTo(0.96)
            }
            .thenIdle(20)
            .thenExecute {
                chamber.checkStatus(HeatedReactionStatus.Reacting)
                checkClose(19000.0, !chamber.cell.inputPower, 2500.0, "Power of the plasma")
            }
            .thenIdle(60)
            .thenExecute {
                chamber.checkOutput(Eln2Processing.COATED_CUTTING_TOOL.get(), 1)

                checkThat(chamber.inventory.input.isEmpty && chamber.inventory.catalyst.isEmpty) {
                    "${chamber.inventory.input} and ${chamber.inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }
}
