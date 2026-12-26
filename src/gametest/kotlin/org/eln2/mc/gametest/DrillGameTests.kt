package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.event.level.BlockEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.DrillItem
import org.eln2.mc.common.content.DrillMode
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools
import java.util.function.Consumer

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DrillGameTests {
    private val CENTER = arenaPosition(8, 6).above(1)
    private val PROTECTED = CENTER.east()

    @GameTest(template = ARENA)
    @JvmStatic
    fun areaDrillingRespectsProtectedBlocks(helper: GameTestHelper) {
        val wall = (-1..1).flatMap { x -> (-1..1).map { y -> CENTER.offset(x, y, 0) } }
        val center = helper.absolutePos(CENTER)
        val protected = helper.absolutePos(PROTECTED)
        val drill = Eln2Tools.DRILL.get() as DrillItem
        val stack = ItemStack(drill).also { drill.setMode(it, DrillMode.Area3x3) }
        val player = helper.placeServerPlayer(arenaPosition(8, 8))

        val protection = Consumer<BlockEvent.BreakEvent> {
            if (it.pos == protected) {
                it.isCanceled = true
            }
        }

        wall.forEach { helper.setBlock(it, Blocks.STONE) }
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)

        MinecraftForge.EVENT_BUS.addListener(
            EventPriority.HIGHEST, false, BlockEvent.BreakEvent::class.java, protection
        )

        try {
            MinecraftForge.EVENT_BUS.post(
                PlayerInteractEvent.LeftClickBlock(
                    player, center, Direction.SOUTH, PlayerInteractEvent.LeftClickBlock.Action.START
                )
            )
            player.gameMode.destroyBlock(center)
        }
        finally {
            MinecraftForge.EVENT_BUS.unregister(protection)
            helper.level.server.playerList.remove(player)
        }

        val remaining = wall.filter { !helper.getBlockState(it).isAir }

        checkThat(remaining == listOf(PROTECTED)) {
            "The drill left $remaining instead of only the protected block $PROTECTED"
        }

        helper.succeed()
    }

    private val WALL = (-1..1).flatMap { x -> (-1..1).map { y -> CENTER.offset(x, y, 0) } }

    private fun GameTestHelper.placeMiner(): ServerPlayer {
        val player = placeServerPlayer(arenaPosition(8, 8))

        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.DRILL.get()))

        for (slot in 1..6) {
            player.inventory.setItem(slot, Eln2InventoryPower.LEAD_ACID_POWER_CELL.get().createStack())
        }

        return player
    }

    private fun GameTestHelper.startMining(player: ServerPlayer, mode: DrillMode) {
        (Eln2Tools.DRILL.get() as DrillItem).setMode(player.mainHandItem, mode)

        MinecraftForge.EVENT_BUS.post(
            PlayerInteractEvent.LeftClickBlock(
                player, absolutePos(CENTER), Direction.SOUTH, PlayerInteractEvent.LeftClickBlock.Action.START
            )
        )

        PlayerPowerManager.tick(player)
    }

    private fun GameTestHelper.miningProgress(player: ServerPlayer, mode: DrillMode, position: BlockPos): Double {
        startMining(player, mode)

        return getBlockState(position).getDestroyProgress(player, level, absolutePos(position)).toDouble()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun areaMiningTakesAsLongAsTheHardestBlock(helper: GameTestHelper) {
        val hardest = CENTER.west()

        WALL.forEach { helper.setBlock(it, Blocks.STONE) }
        helper.setBlock(hardest, Blocks.OBSIDIAN)
        helper.setBlock(CENTER.above(), Blocks.BEDROCK)
        helper.setBlock(CENTER.below(), Blocks.AIR)
        helper.setBlock(CENTER.east(), Blocks.WATER)

        val player = helper.placeMiner()
        var hardestProgress = 0.0
        var centerProgress = 0.0

        helper.startSequence()
            .thenExecuteAfter(1) {
                hardestProgress = helper.miningProgress(player, DrillMode.Single, hardest)
            }
            .thenExecuteAfter(1) {
                centerProgress = helper.miningProgress(player, DrillMode.Single, CENTER)

                checkThat(hardestProgress > 0.0 && centerProgress > 2.0 * hardestProgress) {
                    "The drill mines obsidian with $hardestProgress and stone with $centerProgress per tick"
                }
            }
            .thenExecuteAfter(1) {
                val progress = helper.miningProgress(player, DrillMode.Area3x3, CENTER)

                helper.setBlock(hardest, Blocks.DIRT)
                checkClose(hardestProgress, progress, 0.02 * hardestProgress, "Progress per tick with obsidian in the area")
            }
            .thenExecuteAfter(1) {
                val progress = helper.miningProgress(player, DrillMode.Area3x3, CENTER)

                player.leave()
                helper.setBlock(CENTER.east(), Blocks.AIR)
                checkClose(centerProgress, progress, 0.02 * centerProgress, "Progress per tick with dirt in the area")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun softCenterDoesNotTakeHarderBlocksAlong(helper: GameTestHelper) {
        WALL.forEach { helper.setBlock(it, Blocks.STONE) }
        helper.setBlock(CENTER, Blocks.SLIME_BLOCK)
        helper.setBlock(CENTER.west(), Blocks.HONEY_BLOCK)

        val player = helper.placeMiner()

        helper.startMining(player, DrillMode.Area3x3)
        player.gameMode.destroyBlock(helper.absolutePos(CENTER))
        player.leave()

        val removed = WALL.filter { helper.getBlockState(it).isAir }.toSet()

        checkThat(removed == setOf(CENTER, CENTER.west())) {
            "A block that breaks instantly took $removed along"
        }

        helper.succeed()
    }
}
