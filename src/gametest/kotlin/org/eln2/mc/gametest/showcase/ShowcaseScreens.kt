package org.eln2.mc.gametest.showcase

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import mezz.jei.api.IModPlugin
import mezz.jei.api.JeiPlugin
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.gui.IRecipeLayoutDrawable
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.runtime.IJeiRuntime
import mezz.jei.api.runtime.IRecipesGui
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.RandomSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.client.model.data.ModelData
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateUprightHorizontalDirectionCellBlock
import org.eln2.mc.integration.RecipePageCategory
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

        fun showPage(name: String) {
            val runtime = checkNotNull(this.runtime) { "JEI has not started" }
            val recipeType = runtime.recipeManager.getRecipeType(resource(name))

            runtime.recipesGui.showTypes(listOf(recipeType.orElseThrow()))
        }

        fun checkPages() {
            val runtime = checkNotNull(this.runtime) { "JEI has not started" }

            val problems = runtime.recipeManager.createRecipeCategoryLookup().get()
                .toList()
                .filterIsInstance<RecipePageCategory<*>>()
                .mapNotNull { findProblem(runtime, it) }

            check(problems.isEmpty()) { problems.joinToString() }
        }

        fun checkIsOpen(minecraft: Minecraft) {
            check(minecraft.screen is IRecipesGui) { "JEI is not open, but ${minecraft.screen}" }
        }

        private fun read(owner: Any, field: String, type: Class<*> = owner.javaClass): Any {
            return checkNotNull(type.getDeclaredField(field).also { it.isAccessible = true }.get(owner))
        }

        fun firstRecipe(minecraft: Minecraft): IRecipeLayoutDrawable<*> {
            checkIsOpen(minecraft)

            val layouts = read(checkNotNull(minecraft.screen), "layouts")
            val recipes = read(layouts, "recipeLayoutsWithButtons") as List<*>

            return read(checkNotNull(recipes.firstOrNull()), "recipeLayout") as IRecipeLayoutDrawable<*>
        }

        fun processButtonPosition(minecraft: Minecraft): Pair<Int, Int> {
            val page = firstRecipe(minecraft).recipeCategory as RecipePageCategory<*>

            return page.width / 2 + 12 to read(page, "machineTop", RecipePageCategory::class.java) as Int + 1
        }

        private fun <T : Any> findProblem(runtime: IJeiRuntime, page: RecipePageCategory<T>): String? {
            val recipes = runtime.recipeManager.createRecipeLookup(page.recipeType).get().toList()
            val overflowing = recipes.count { !page.fits(it) }

            if (recipes.isNotEmpty() && overflowing == 0) {
                return null
            }

            return "$overflowing of ${recipes.size} recipes do not fit on the page ${page.recipeType.uid}"
        }

        private fun show(stack: ItemStack, vararg roles: RecipeIngredientRole) {
            val runtime = checkNotNull(this.runtime) { "JEI has not started" }

            runtime.recipesGui.show(
                roles.map { runtime.jeiHelpers.focusFactory.createFocus(it, VanillaTypes.ITEM_STACK, stack) }
            )
        }
    }
}

/**
 * Shows a page of [stacks] in a grid, with their ids. The sizes are in pixels of the window.
 * */
class ItemSheetScreen(private val stacks: List<ItemStack>) : Screen(Component.empty()) {
    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val pixel = 1.0f / checkNotNull(minecraft).window.guiScale.toFloat()
        val pose = pGuiGraphics.pose()

        pGuiGraphics.fill(0, 0, width, height, BACKGROUND)

        stacks.forEachIndexed { index, stack ->
            val left = index % COLUMNS * CELL_WIDTH
            val top = index / COLUMNS * CELL_HEIGHT

            pose.pushPose()
            pose.scale(pixel, pixel, pixel)
            pose.translate(left + (CELL_WIDTH - 16.0f * ITEM_SCALE) / 2.0f, top + 4.0f, 0.0f)
            pose.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE)
            pGuiGraphics.renderItem(stack, 0, 0)
            pose.popPose()

            pose.pushPose()
            pose.scale(pixel, pixel, pixel)

            val name = checkNotNull(ForgeRegistries.ITEMS.getKey(stack.item)).path

            font.split(Component.literal(name.replace('_', ' ')), CELL_WIDTH - 2).take(2).forEachIndexed { line, text ->
                pGuiGraphics.drawString(font, text, left + 1, top + 8 + (16 * ITEM_SCALE).toInt() + line * 9, 0xFFFFFF, false)
            }

            pose.popPose()
        }
    }

    companion object {
        const val COLUMNS = 16
        const val ROWS = 9
        private const val CELL_WIDTH = 80
        private const val CELL_HEIGHT = 80
        private const val ITEM_SCALE = 3.0f
        private const val BACKGROUND = 0xFF6B6B6B.toInt()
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

fun checkBlockModels(minecraft: Minecraft) {
    val shaper = minecraft.blockRenderer.blockModelShaper
    val missingTexture = MissingTextureAtlasSprite.getLocation()
    val random = RandomSource.create()

    val states = ForgeRegistries.BLOCKS.entries
        .filter { (key, block) -> key.location().namespace == MODID && block !is LiquidBlock }
        .flatMap { (_, block) -> block.stateDefinition.possibleStates }

    val withoutParticles = states.filter {
        shaper.getBlockModel(it).getParticleIcon(ModelData.EMPTY).contents().name() == missingTexture
    }

    val drawnByThemselves = states.filter {
        it.block !is MultiblockDelegateUprightHorizontalDirectionCellBlock<*>
    }

    val undrawn = drawnByThemselves.filter { state ->
        val model = shaper.getBlockModel(state)

        val hasQuads = (Direction.entries + null).any { side ->
            model.getQuads(state, side, random, ModelData.EMPTY, null).isNotEmpty()
        }

        val hasVisualizer = ForgeRegistries.BLOCK_ENTITY_TYPES.any { type ->
            type.isValid(state) && VisualizerRegistry.getVisualizer(type) != null
        }

        state.renderShape == RenderShape.MODEL && !hasQuads && !hasVisualizer
    }

    fun names(problems: List<BlockState>) = problems.map { it.block.descriptionId }.distinct().joinToString()

    check(withoutParticles.isEmpty() && undrawn.isEmpty()) {
        "No particle texture: ${names(withoutParticles)}. Nothing draws: ${names(undrawn)}"
    }
}
