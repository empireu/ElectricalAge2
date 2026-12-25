package org.eln2.mc.common.content

import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import org.eln2.mc.client.screens.HandbookScreen

/**
 * The chapters of the handbook. The text of each page is in the lang file, counted from 1.
 * */
enum class HandbookChapter(val id: String, val pageCount: Int) {
    FirstSteps("first_steps", 2),
    Rotation("rotation", 3),
    Electricity("electricity", 3),
    Heat("heat", 2),
    Steam("steam", 3),
    Metals("metals", 5),
    Signals("signals", 3),
    Factory("factory", 4),
    Chemistry("chemistry", 4),
    Oil("oil", 7),
    Silicon("silicon", 5),
    Vehicles("vehicles", 4),
    Farming("farming", 2),
    Gear("gear", 5),
    Guns("guns", 4),
    Trouble("trouble", 2)
}

class HandbookItem : Item(Properties().stacksTo(1)) {
    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        if (pLevel.isClientSide) {
            HandbookScreen.open()
        }

        return InteractionResultHolder.sidedSuccess(pPlayer.getItemInHand(pUsedHand), pLevel.isClientSide)
    }
}
