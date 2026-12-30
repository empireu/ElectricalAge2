package org.eln2.mc.common.grids

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeItem
import net.minecraft.world.item.ItemStack
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.eventbus.api.Event

/**
 * Colors the insulation of cables with dyes.
 * */
object GridCableDyeing {
    fun onRightClickBlock(event: PlayerInteractEvent.RightClickBlock) {
        if (findCable(event) != null) {
            event.useBlock = Event.Result.DENY
        }
    }

    fun onRightClickItem(event: PlayerInteractEvent.RightClickItem) {
        val cable = findCable(event) ?: return
        val level = event.level

        if (level is ServerLevel) {
            dye(level, event.entity, cable, event.itemStack)
        }

        event.isCanceled = true
        event.cancellationResult = InteractionResult.sidedSuccess(level.isClientSide)
    }

    private fun findCable(event: PlayerInteractEvent) = if (event.itemStack.item is DyeItem) {
        GridCollisions.pickVisible(event.level, event.entity)?.takeIf { it.material.insulationColor != null }
    }
    else {
        null
    }

    /**
     * Colors the [cable] if [stack] is a dye.
     * */
    fun dye(level: ServerLevel, player: Player, cable: GridConnection, stack: ItemStack) {
        val color = (stack.item as? DyeItem)?.dyeColor ?: return
        val owner = GridConnectionManagerServer.getOwner(level, cable.netID) ?: return

        if (owner.dye(color) && !player.isCreative) {
            stack.shrink(1)
        }
    }
}
