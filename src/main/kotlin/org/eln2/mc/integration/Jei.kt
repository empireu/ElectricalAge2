package org.eln2.mc.integration

import mezz.jei.api.IModPlugin
import mezz.jei.api.JeiPlugin
import mezz.jei.api.constants.RecipeTypes
import mezz.jei.api.registration.IAdvancedRegistration
import mezz.jei.api.registration.IRecipeCatalystRegistration
import mezz.jei.api.registration.IRecipeCategoryRegistration
import mezz.jei.api.registration.IRecipeRegistration
import mezz.jei.api.registration.IRecipeTransferRegistration
import mezz.jei.api.runtime.IJeiRuntime
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import org.eln2.mc.client.recipes.Eln2RecipePages
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.AssemblerInventory
import org.eln2.mc.common.content.processing.AssemblerMenu
import org.eln2.mc.resource

@JeiPlugin
class Eln2Jei : IModPlugin {
    private var categories = emptyList<RecipePageCategory<*>>()

    override fun getPluginUid() = resource("jei_plugin")

    override fun registerCategories(registration: IRecipeCategoryRegistration) {
        val guiHelper = registration.jeiHelpers.guiHelper
        categories = Eln2RecipePages.entries.map { RecipePageCategory(it, guiHelper) }
        val handbook = HandbookJeiCategory(guiHelper)
        registration.addRecipeCategories(*categories.toTypedArray(), handbook)
    }

    override fun registerRecipes(registration: IRecipeRegistration) {
        val level = Minecraft.getInstance().level
            ?: return

        categories.forEach { it.registerRecipes(registration, level.recipeManager) }
        registration.addRecipes(HandbookJeiCategory.RECIPE_TYPE, HandbookJeiCategory.createEntries())
    }

    override fun registerAdvanced(registration: IAdvancedRegistration) {
        HandbookJeiClickTracker.ensureRegistered()
        registration.addRecipeCategoryDecorator(RecipeTypes.CRAFTING, HandbookRecipeDecorator(64, 39))
        registration.addRecipeCategoryDecorator(RecipeTypes.SMELTING, HandbookRecipeDecorator(29, 39))
        registration.addRecipeCategoryDecorator(RecipeTypes.BLASTING, HandbookRecipeDecorator(29, 39))
    }

    override fun onRuntimeAvailable(jeiRuntime: IJeiRuntime) {
        HandbookJeiRuntimeHook.attach(jeiRuntime)
    }

    override fun onRuntimeUnavailable() {
        HandbookJeiRuntimeHook.detach()
    }

    override fun registerRecipeCatalysts(registration: IRecipeCatalystRegistration) {
        categories.forEach { it.registerCatalysts(registration) }
        registration.addRecipeCatalyst(ItemStack(Eln2Processing.ASSEMBLER_BLOCK_ITEM.get()), RecipeTypes.CRAFTING)
    }

    override fun registerRecipeTransferHandlers(registration: IRecipeTransferRegistration) {
        registration.addRecipeTransferHandler(
            AssemblerMenu::class.java,
            Eln2Processing.ASSEMBLER_MENU.get(),
            RecipeTypes.CRAFTING,
            0,
            AssemblerInventory.GRID_SIZE,
            AssemblerMenu.FIRST_PLAYER_SLOT,
            AssemblerMenu.PLAYER_SLOT_COUNT
        )
    }
}
