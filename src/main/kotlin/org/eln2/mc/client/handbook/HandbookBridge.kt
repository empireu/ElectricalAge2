package org.eln2.mc.client.handbook

import net.minecraft.world.item.ItemStack

object HandbookJeiBridge {
    var showRecipesForItem: ((ItemStack) -> Unit)? = null
    var showUsesForItem: ((ItemStack) -> Unit)? = null
    var getIngredientUnderMouse: (() -> ItemStack?)? = null

    val isJeiLoaded: Boolean
        get() = showRecipesForItem != null
}
