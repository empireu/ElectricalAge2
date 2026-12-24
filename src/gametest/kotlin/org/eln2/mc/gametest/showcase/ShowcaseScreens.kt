package org.eln2.mc.gametest.showcase

import mezz.jei.api.IModPlugin
import mezz.jei.api.JeiPlugin
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.runtime.IJeiRuntime
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.resource

@JeiPlugin
class ShowcaseJeiPlugin : IModPlugin {
    override fun getPluginUid(): ResourceLocation = resource("showcase")

    override fun onRuntimeAvailable(jeiRuntime: IJeiRuntime) {
        runtime = jeiRuntime
    }

    override fun onRuntimeUnavailable() {
        runtime = null
    }

    companion object {
        private var runtime: IJeiRuntime? = null

        fun showRecipesFor(stack: ItemStack) = show(stack, RecipeIngredientRole.OUTPUT)

        fun showUsesOf(stack: ItemStack) = show(stack, RecipeIngredientRole.INPUT, RecipeIngredientRole.CATALYST)

        private fun show(stack: ItemStack, vararg roles: RecipeIngredientRole) {
            val runtime = checkNotNull(this.runtime) { "JEI has not started" }

            runtime.recipesGui.show(
                roles.map { runtime.jeiHelpers.focusFactory.createFocus(it, VanillaTypes.ITEM_STACK, stack) }
            )
        }
    }
}

/**
 * Shows the tooltips of [stacks] below each other.
 * */
class TooltipScreen(private val stacks: List<ItemStack>) : Screen(Component.empty()) {
    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)

        var top = MARGIN

        stacks.forEach { stack ->
            val lines = stack.getTooltipLines(checkNotNull(minecraft).player, TooltipFlag.NORMAL)

            pGuiGraphics.renderItem(stack, MARGIN, top - 4)
            pGuiGraphics.renderComponentTooltip(font, lines, MARGIN + ITEM_WIDTH, top + 12)
            top += lines.size * LINE_HEIGHT + SPACING
        }
    }

    companion object {
        private const val MARGIN = 8
        private const val ITEM_WIDTH = 12
        private const val LINE_HEIGHT = 10
        private const val SPACING = 10
        private val INTERNAL_ITEMS = setOf("spec_container")
        private val MISSING_TEXT = Regex("[a-z_]+\\.$MODID\\.[a-z0-9_.]+")

        /**
         * Finds the items of the mod whose tooltips have lines without a translation.
         * */
        fun findMissingTexts(): List<String> = ForgeRegistries.ITEMS.entries
            .filter { it.key.location().namespace == MODID && it.key.location().path !in INTERNAL_ITEMS }
            .flatMap { ItemStack(it.value).getTooltipLines(null, TooltipFlag.NORMAL) }
            .map { it.string }
            .filter { MISSING_TEXT.containsMatchIn(it) }
    }
}
