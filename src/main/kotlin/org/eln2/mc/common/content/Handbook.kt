package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.fml.DistExecutor
import org.eln2.mc.MODID
import org.eln2.mc.client.screens.HandbookScreen

class HandbookItem : Item(Properties().stacksTo(1)) {
    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        if (pLevel.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT) {
                Runnable {
                    HandbookScreen.open()
                }
            }
        }

        return InteractionResultHolder.sidedSuccess(pPlayer.getItemInHand(pUsedHand), pLevel.isClientSide)
    }

    override fun useOn(pContext: UseOnContext): InteractionResult {
        val player = pContext.player
            ?: return InteractionResult.PASS

        if (!player.isShiftKeyDown) {
            return InteractionResult.PASS
        }

        val level = pContext.level

        if (level.isClientSide) {
            val hit = BlockHitResult(pContext.clickLocation, pContext.clickedFace, pContext.clickedPos, pContext.isInside)

            DistExecutor.unsafeRunWhenOn(Dist.CLIENT) {
                Runnable {
                    if (!HandbookScreen.openForBlockHit(level, hit, player)) {
                        HandbookScreen.open()
                    }
                }
            }
        }

        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.handbook.use").withStyle(ChatFormatting.GRAY)
        )
        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.handbook.inspect").withStyle(ChatFormatting.DARK_GRAY)
        )
    }
}
