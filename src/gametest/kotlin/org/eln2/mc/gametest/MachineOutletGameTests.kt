package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.SimpleProcessingMachineBlockEntity
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import org.eln2.mc.common.recipes.foundation.OUTPUT_SLOT

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MachineOutletGameTests {
    private const val PRODUCT_COUNT = 5
    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.countItems(position: BlockPos): Int {
        val inventory = getBlockEntity(position)?.getCapability(ForgeCapabilities.ITEM_HANDLER)?.resolve()?.orElse(null)
            ?: return 0

        return (0 until inventory.slots).sumOf { inventory.getStackInSlot(it).count }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun machinesPushTheirProductThroughTheOutlet(helper: GameTestHelper) {
        val machines = listOf(
            Eln2Processing.CRUSHER_PRIMITIVE_KINETIC,
            Eln2Processing.EXTRUDER_PRIMITIVE_KINETIC,
            Eln2Processing.ROLLING_MACHINE_PRIMITIVE_KINETIC
        ).mapIndexed { index, machine ->
            val position = POSITION.east(4 * (index - 1))

            position to helper.placeCellBlock(
                position, machine.blockAndItem.block.get()
            ) as SimpleProcessingMachineBlockEntity<*, *>
        }

        fun outletOf(position: BlockPos) =
            position.relative(helper.getBlockState(position).getValue(HorizontalDirectionalBlock.FACING))

        machines.forEach { (position, machine) ->
            Direction.Plane.HORIZONTAL.map { position.relative(it) }
                .filter { it != outletOf(position) }
                .forEach { helper.setBlock(it, Blocks.BARREL) }

            machine.inventoryHandler.setStackInSlot(INPUT_SLOT, ItemStack(Items.IRON_INGOT))
            machine.inventoryHandler.setStackInSlot(OUTPUT_SLOT, ItemStack(Items.IRON_NUGGET, PRODUCT_COUNT))
        }

        helper.startSequence()
            .thenExecuteAfter(20) {
                machines.forEach { (position, machine) ->
                    checkThat(machine.inventoryHandler.getStackInSlot(OUTPUT_SLOT).count == PRODUCT_COUNT) {
                        "${machine.blockState.block} gives its product to a container beside it"
                    }

                    helper.setBlock(outletOf(position), Blocks.BARREL)
                }
            }
            .thenExecuteAfter(20) {
                machines.forEach { (position, machine) ->
                    val delivered = helper.countItems(outletOf(position))

                    checkThat(delivered == PRODUCT_COUNT) {
                        "${machine.blockState.block} delivered $delivered items"
                    }

                    checkThat(machine.inventoryHandler.getStackInSlot(INPUT_SLOT).count == 1) {
                        "${machine.blockState.block} also gave its input away"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cokeOvenHasItsPipePortsAtTheBack(helper: GameTestHelper) {
        val area = BlockPos.betweenClosed(POSITION.offset(-2, 0, -2), POSITION.offset(2, 2, 2))
            .map { it.immutable() }

        Direction.Plane.HORIZONTAL.forEach { facing ->
            helper.placeBigBlock(POSITION, Eln2Processing.COKE_OVEN_BLOCK_ITEM.get(), facing)

            val ports = area.flatMap { position ->
                Direction.entries
                    .filter {
                        helper.getBlockEntity(position)?.getCapability(ForgeCapabilities.FLUID_HANDLER, it)?.isPresent
                            ?: false
                    }
                    .map { position to it }
            }

            val back = POSITION.relative(facing)

            checkThat(ports.toSet() == setOf(back to facing, back.above() to facing)) {
                "The oven that faces $facing has its pipe ports at $ports"
            }

            helper.destroyBlock(POSITION)

            checkThat(area.all { helper.getBlockState(it).isAir }) { "The oven left blocks behind" }
        }

        helper.succeed()
    }
}
