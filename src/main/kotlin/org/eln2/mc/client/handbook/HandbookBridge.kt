package org.eln2.mc.client.handbook

import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid

object HandbookJeiBridge {
    var showRecipes: ((stack: ItemStack, previousScreen: Screen?) -> Unit)? = null
    var showFluidRecipes: ((fluid: Fluid, previousScreen: Screen?) -> Unit)? = null
    var getIngredientUnderMouse: (() -> ItemStack?)? = null
    var isRecipeScreen: (Screen) -> Boolean = { false }

    val isJeiLoaded: Boolean
        get() = showRecipes != null
}
