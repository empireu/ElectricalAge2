package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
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
}
