package org.eln2.mc.common.content

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.Level
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.items.IItemHandlerModifiable
import net.minecraftforge.items.ItemHandlerHelper
import org.eln2.mc.ServerOnly

/**
 * Moves as much as possible from the [slots] into the container or onto the belt at the [position].
 * @param side The direction from the machine to the container.
 * */
@ServerOnly
fun IItemHandlerModifiable.deliverItems(level: Level, position: BlockPos, side: Direction, slots: Iterable<Int>) {
    val filledSlots = slots.filter { !getStackInSlot(it).isEmpty }

    if (filledSlots.isEmpty() || !level.isLoaded(position)) {
        return
    }

    val receiver = level.getBlockEntity(position)
        ?.getCapability(ForgeCapabilities.ITEM_HANDLER, side.opposite)
        ?.resolve()
        ?.orElse(null)
        ?: return

    filledSlots.forEach { slot ->
        val stack = getStackInSlot(slot)
        val remainder = ItemHandlerHelper.insertItemStacked(receiver, stack.copy(), false)

        if (remainder.count != stack.count) {
            setStackInSlot(slot, remainder)
        }
    }
}
