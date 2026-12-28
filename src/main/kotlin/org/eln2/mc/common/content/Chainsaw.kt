package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.common.ToolAction
import net.minecraftforge.common.ToolActions
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Tools
import kotlin.math.abs
import kotlin.math.max

/**
 * @param minimumLeaves How many naturally grown leaves have to touch the logs, so that they are taken for a tree.
 * @param maximumSpread How far the logs of one tree may be from its trunk, horizontally.
 * */
data class ChainsawOptions(
    val storeCapacity: Quantity<Energy>,
    val chargingPower: Quantity<Power>,
    val energyPerBlock: Quantity<Energy>,
    val woodSpeed: Float,
    val leavesSpeed: Float,
    val maximumLogs: Int,
    val maximumSpread: Int,
    val minimumLeaves: Int
)

/**
 * Cuts wood, and fells the whole tree when one of its logs is cut.
 * */
class ChainsawItem(val options: ChainsawOptions) : Item(Properties().stacksTo(1)), ChargedItem {
    override val storeCapacity get() = options.storeCapacity

    override val chargingPower get() = options.chargingPower

    override val useEnergy get() = options.energyPerBlock

    override fun shouldCauseReequipAnimation(oldStack: ItemStack, newStack: ItemStack, slotChanged: Boolean) =
        slotChanged || oldStack.item !== newStack.item

    override fun shouldCauseBlockBreakReset(oldStack: ItemStack, newStack: ItemStack) =
        oldStack.item !== newStack.item

    override fun isBarVisible(pStack: ItemStack) = true

    override fun getBarWidth(pStack: ItemStack) = getChargeBarWidth(pStack)

    override fun getBarColor(pStack: ItemStack) = getChargeBarColor(pStack)

    override fun getDestroySpeed(pStack: ItemStack, pState: BlockState) = when {
        !isUsable(pStack) -> 1.0f
        pState.`is`(BlockTags.LEAVES) -> options.leavesSpeed
        pState.`is`(BlockTags.MINEABLE_WITH_AXE) -> options.woodSpeed
        else -> 1.0f
    }

    override fun canPerformAction(stack: ItemStack, toolAction: ToolAction) =
        toolAction == ToolActions.AXE_DIG && isUsable(stack)

    override fun mineBlock(
        pStack: ItemStack,
        pLevel: Level,
        pState: BlockState,
        pPos: BlockPos,
        pMiningEntity: LivingEntity
    ): Boolean {
        val player = pMiningEntity as? ServerPlayer
            ?: return true

        if (!isUsable(pStack) || getDestroySpeed(pStack, pState) <= 1.0f) {
            return true
        }

        useEnergy(player, pStack)

        if (isFelling || !pState.`is`(BlockTags.LOGS)) {
            return true
        }

        player.level().playSound(
            null, pPos, Eln2Tools.CHAINSAW_CUT_SOUND.get(), SoundSource.PLAYERS,
            0.8f, 0.95f + player.random.nextFloat() * 0.1f
        )

        if (!player.isShiftKeyDown) {
            fell(player, pStack, findTree(player.serverLevel(), pPos))
        }

        return true
    }

    private fun useEnergy(player: ServerPlayer, stack: ItemStack) {
        if (!player.abilities.instabuild) {
            setEnergy(stack, getEnergy(stack) - !options.energyPerBlock)
        }
    }

    private fun fell(player: ServerPlayer, stack: ItemStack, logs: List<BlockPos>) {
        isFelling = true

        try {
            for (position in logs) {
                if (!isUsable(stack)) {
                    break
                }

                player.gameMode.destroyBlock(position)
            }
        }
        finally {
            isFelling = false
        }
    }

    /**
     * Finds the logs that are connected to the one at [origin], from the lowest to the highest.
     * The result is empty if they don't look like a grown tree.
     * */
    fun findTree(level: ServerLevel, origin: BlockPos): List<BlockPos> {
        val visited = hashSetOf(origin)
        val leaves = HashSet<BlockPos>()
        val queue = ArrayDeque(listOf(origin))
        val logs = ArrayList<BlockPos>()

        while (queue.isNotEmpty() && logs.size < options.maximumLogs) {
            val current = queue.removeFirst()

            for (neighbor in BlockPos.betweenClosed(current.offset(-1, 0, -1), current.offset(1, 1, 1))) {
                val spread = max(abs(neighbor.x - origin.x), abs(neighbor.z - origin.z))

                if (spread > options.maximumSpread || !level.isLoaded(neighbor)) {
                    continue
                }

                val state = level.getBlockState(neighbor)

                if (state.block is LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
                    leaves.add(neighbor.immutable())
                }
                else if (state.`is`(BlockTags.LOGS) && neighbor !in visited) {
                    val position = neighbor.immutable()

                    visited.add(position)
                    queue.addLast(position)
                    logs.add(position)
                }
            }
        }

        if (leaves.size < options.minimumLeaves) {
            return emptyList()
        }

        return logs.sortedBy { it.y }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        val blocks = (getEnergy(pStack) / !options.energyPerBlock).toInt()

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.chainsaw.blocks", blocks).withStyle(ChatFormatting.AQUA)
        )

        listOf(
            Component.translatable("tooltip.$MODID.chainsaw.purpose"),
            Component.translatable("tooltip.$MODID.chainsaw.power", options.chargingPower.classify())
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    companion object {
        private var isFelling = false
    }
}
