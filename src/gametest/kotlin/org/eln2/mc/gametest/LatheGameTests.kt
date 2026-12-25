package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.LatheBlock
import org.eln2.mc.common.content.processing.LatheBlockEntity
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.common.recipes.foundation.CATALYST_SLOT
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object LatheGameTests {
    private const val CRANKING_TICKS = 100

    private fun GameTestHelper.placeLathe(x: Int, z: Int): LatheBlockEntity<*> {
        val position = arenaPosition(x, z)
        val block = Eln2Processing.LATHE_PRIMITIVE_KINETIC.blockAndItem.block.get()

        setBlock(position, block)

        val absolute = absolutePos(position)

        block.setPlacedBy(level, absolute, level.getBlockState(absolute), makeMockPlayer(), ItemStack.EMPTY)

        return getBlockEntity(position) as? LatheBlockEntity<*>
            ?: gameTestFail("There is no lathe")
    }

    private fun LatheBlockEntity<*>.takes(slot: Int, stack: ItemStack): Boolean {
        val inventory = getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null)
            ?: gameTestFail("The lathe has no inventory")

        return inventory.insertItem(slot, stack, false).isEmpty
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun latheTakesNoWorkpieceWithoutATool(helper: GameTestHelper) {
        val lathe = helper.placeLathe(8, 8)

        checkThat(!lathe.takes(INPUT_SLOT, ItemStack(Eln2Ingredients.STEEL_INGOT.get()))) {
            "The lathe takes a workpiece without a tool"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun crankedLatheCutsSteel(helper: GameTestHelper) {
        val lathe = helper.placeLathe(8, 7)
        val player = helper.makeMockPlayer()

        checkThat(lathe.takes(CATALYST_SLOT, ItemStack(Eln2Processing.STEEL_CUTTING_TOOL.get()))) {
            "The lathe does not take the tool"
        }

        checkThat(lathe.takes(INPUT_SLOT, ItemStack(Eln2Ingredients.STEEL_INGOT.get()))) {
            "The lathe does not take the workpiece"
        }

        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.EAST)

        helper.startSequence()
            .thenExecuteFor(CRANKING_TICKS) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                checkThat(lathe.data.progress > 0.02f) {
                    "The progress is only ${lathe.data.progress}"
                }

                checkThat(lathe.blockState.getValue(LatheBlock.HAS_TOOL)) {
                    "The tool does not show"
                }

                checkThat(lathe.blockState.getValue(LatheBlock.HAS_WORK)) {
                    "The workpiece does not show"
                }
            }
            .thenSucceed()
    }
    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun carbideToolCutsTwiceAsFast(helper: GameTestHelper) {
        val player = helper.makeMockPlayer()
        val tools = listOf(Eln2Processing.STEEL_CUTTING_TOOL.get(), Eln2Processing.CARBIDE_CUTTING_TOOL.get())

        val lathes = tools.mapIndexed { index, tool ->
            helper.placeLathe(8, 4 + 4 * index).also {
                checkThat(it.takes(CATALYST_SLOT, ItemStack(tool)) && it.takes(INPUT_SLOT, ItemStack(Items.IRON_INGOT))) {
                    "The lathe does not take the $tool and an iron ingot"
                }
            }
        }

        val cranks = lathes.indices.map {
            helper.placePart(7, 4 + 4 * it, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.EAST)
        }

        helper.startSequence()
            .thenExecuteFor(CRANKING_TICKS) {
                cranks.forEach { it.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND)) }
            }
            .thenExecute {
                val (steel, carbide) = lathes.map { it.data.progress.toDouble() }

                checkThat(steel > 0.02) { "The steel tool only got to $steel" }
                checkClose(2.0, carbide / steel, 0.1, "Speed of the carbide tool")
            }
            .thenSucceed()
    }
}
