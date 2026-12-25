package org.eln2.mc.common.content.processing

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import org.eln2.mc.MODID

/**
 * Stays in the crafting grid when something is crafted with it.
 * */
class ReusableItem : Item(Properties().stacksTo(1)) {
    override fun hasCraftingRemainingItem(stack: ItemStack) = true

    override fun getCraftingRemainingItem(itemStack: ItemStack): ItemStack = itemStack.copyWithCount(1)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)
        pTooltipComponents.add(Component.translatable("tooltip.$MODID.reusable").withStyle(ChatFormatting.GRAY))
    }
}
