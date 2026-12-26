package org.eln2.mc.common.containers

import net.minecraft.core.BlockPos
import net.minecraft.world.Containers
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraftforge.items.IItemHandler
import org.eln2.mc.ServerOnly

class AutomationItemHandler(
    private val inventory: IItemHandler,
    private val acceptsItems: Boolean = true,
    private val canExtract: (slot: Int) -> Boolean = { false }
) : IItemHandler by inventory {
    override fun isItemValid(slot: Int, stack: ItemStack) = acceptsItems && inventory.isItemValid(slot, stack)

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
        if (acceptsItems) {
            inventory.insertItem(slot, stack, simulate)
        }
        else {
            stack
        }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        if (canExtract(slot)) {
            inventory.extractItem(slot, amount, simulate)
        }
        else {
            ItemStack.EMPTY
        }
}

@ServerOnly
fun IItemHandler.dropContents(level: Level, position: BlockPos) {
    for (slot in 0 until slots) {
        Containers.dropItemStack(
            level,
            position.x.toDouble(), position.y.toDouble(), position.z.toDouble(),
            getStackInSlot(slot)
        )
    }
}
