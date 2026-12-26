package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.content.modules.Eln2Lights

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object BigBlockGameTests {
    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.menuAfterUsing(player: ServerPlayer, position: BlockPos): String {
        val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false)

        player.closeContainer()
        level.getBlockState(position).use(level, player, InteractionHand.MAIN_HAND, hit)

        return player.containerMenu.javaClass.simpleName
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyPartOfABigMachineOpensItsMenu(helper: GameTestHelper) {
        val level = helper.level
        val origin = helper.absolutePos(POSITION)
        val player = helper.placeServerPlayer(arenaPosition(4, 4))
        val failures = ArrayList<String>()
        var menuCount = 0

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)

        try {
            val items = ForgeRegistries.ITEMS.values
                .filterIsInstance<BigBlockItem>()
                .filter { it.definition.delegates.keys.none { position -> position.y < 0 } }

            items.forEach { item ->
                helper.placeBigBlockFacingNorth(POSITION, item)

                val state = level.getBlockState(origin)

                if (state.isAir) {
                    failures.add("$item could not be placed")
                    return@forEach
                }

                val expected = helper.menuAfterUsing(player, origin)
                val initial = player.inventoryMenu.javaClass.simpleName
                val facing = state.getValue(HorizontalDirectionalBlock.FACING)

                if (expected != initial) {
                    menuCount++
                }

                item.definition.forEachDelegateInWorld(facing, origin) { position ->
                    val actual = helper.menuAfterUsing(player, position)

                    if (actual != expected) {
                        failures.add("$item opens $actual instead of $expected at ${position.subtract(origin)}")
                    }
                }

                player.closeContainer()
                level.destroyBlock(origin, false)
            }
        }
        finally {
            player.leave()
        }

        checkThat(menuCount > 5) {
            "Only $menuCount machines have a menu"
        }

        checkThat(failures.isEmpty()) {
            "${failures.size} problems: $failures"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bigMachinesAreNotCutOffAtTheTopOfTheWorld(helper: GameTestHelper) {
        val level = helper.level
        val column = helper.absolutePos(POSITION)
        val floor = BlockPos(column.x, level.maxBuildHeight - 3, column.z)
        val floorInArena = POSITION.offset(0, floor.y - column.y, 0)

        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState())
        helper.placeBigBlockFacingNorth(floorInArena.above(), Eln2Lights.LAMP_POLE_BLOCK_ITEM.get())

        val placed = level.getBlockState(floor.above())

        level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState())
        level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState())

        checkThat(placed.isAir) {
            "$placed was placed without space for its upper blocks"
        }

        helper.succeed()
    }
}
