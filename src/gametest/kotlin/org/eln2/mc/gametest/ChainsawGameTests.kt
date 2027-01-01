package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.phys.AABB
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ChargedItem
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ChainsawGameTests {
    private const val TRUNK_HEIGHT = 5
    private const val BRANCH_LENGTH = 2
    private val TRUNK = arenaPosition(8, 8)
    private val SAW get() = Eln2Tools.CHAINSAW.get()
    private val OPTIONS get() = Eln2Tools.CHAINSAW_OPTIONS

    private val logs = List(TRUNK_HEIGHT) { TRUNK.above(it) } +
        List(BRANCH_LENGTH) { TRUNK.offset(it + 1, TRUNK_HEIGHT - 1 + it, 0) }

    private fun GameTestHelper.placeTree(hasGrown: Boolean) {
        val leaves = Blocks.OAK_LEAVES.defaultBlockState()
            .setValue(LeavesBlock.PERSISTENT, !hasGrown)
            .setValue(LeavesBlock.DISTANCE, 1)

        for (x in -1..3) {
            for (z in -1..1) {
                setBlock(TRUNK.offset(x, TRUNK_HEIGHT, z), leaves)
            }
        }

        logs.forEach { setBlock(it, Blocks.OAK_LOG) }
    }

    private fun GameTestHelper.placeLumberjack(energy: Double): ServerPlayer {
        val player = placeServerPlayer(TRUNK.south(2))
        val saw = ItemStack(SAW)

        SAW.setEnergy(saw, energy)
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, saw)

        return player
    }

    private fun GameTestHelper.countLogs() = logs.count { getBlockState(it).`is`(Blocks.OAK_LOG) }

    private fun GameTestHelper.cut(player: ServerPlayer, position: BlockPos) =
        player.gameMode.destroyBlock(absolutePos(position))

    @GameTest(template = ARENA)
    @JvmStatic
    fun chainsawFellsTheWholeTree(helper: GameTestHelper) {
        helper.placeTree(hasGrown = true)

        val player = helper.placeLumberjack(30000.0)

        helper.cut(player, TRUNK.above())

        checkThat(helper.countLogs() == 1 && helper.getBlockState(TRUNK).`is`(Blocks.OAK_LOG)) {
            "${helper.countLogs()} logs are left instead of only the stump"
        }

        checkClose(
            30000.0 - (logs.size - 1) * !OPTIONS.energyPerBlock,
            SAW.getEnergy(player.mainHandItem),
            1e-6,
            "Energy after felling"
        )

        val dropped = helper.level
            .getEntitiesOfClass(ItemEntity::class.java, AABB(helper.absolutePos(TRUNK)).inflate(7.0))
            .filter { it.item.`is`(Items.OAK_LOG) }
            .sumOf { it.item.count }

        checkThat(dropped == logs.size - 1) {
            "$dropped logs were dropped instead of ${logs.size - 1}"
        }

        player.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun chainsawSparesBuildingsAndStopsWhenSneaking(helper: GameTestHelper) {
        helper.placeTree(hasGrown = false)

        val player = helper.placeLumberjack(30000.0)

        helper.cut(player, TRUNK)

        checkThat(helper.countLogs() == logs.size - 1) {
            "${helper.countLogs()} logs are left of a building"
        }

        helper.placeTree(hasGrown = true)
        player.isShiftKeyDown = true
        helper.cut(player, TRUNK)

        checkThat(helper.countLogs() == logs.size - 1) {
            "${helper.countLogs()} logs are left after cutting one while sneaking"
        }

        player.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun chainsawFellsATreeAfterTwoSecondsOnOneLeadAcidCell(helper: GameTestHelper) {
        helper.placeTree(hasGrown = true)

        val player = helper.placeLumberjack(0.0)

        player.inventory.setItem(10, Eln2InventoryPower.LEAD_ACID_POWER_CELL.get().createStack())

        helper.startSequence()
            .thenExecuteFor(40) {
                PlayerPowerManager.tick(player)
                ChargedItem.onPlayerTickEnd(player)
            }
            .thenExecute {
                ChargedItem.storeReceivedEnergy(player)
                helper.cut(player, TRUNK)

                checkThat(helper.countLogs() == 0) {
                    "${helper.countLogs()} logs are left, the chainsaw has ${SAW.getEnergy(player.mainHandItem)} J"
                }

                player.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun chainsawStopsWhenItRunsOutOfEnergy(helper: GameTestHelper) {
        helper.placeTree(hasGrown = true)

        val player = helper.placeLumberjack(!OPTIONS.energyPerBlock * 3.5)
        val log = Blocks.OAK_LOG.defaultBlockState()

        checkClose(OPTIONS.woodSpeed.toDouble(), player.mainHandItem.getDestroySpeed(log).toDouble(), 1e-6, "Speed")

        helper.cut(player, TRUNK)

        checkThat(helper.countLogs() == logs.size - 3) {
            "${helper.countLogs()} logs are left after cutting three"
        }

        checkClose(1.0, player.mainHandItem.getDestroySpeed(log).toDouble(), 1e-6, "Speed without energy")

        player.leave()
        helper.succeed()
    }
}
