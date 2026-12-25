package org.eln2.mc.integration

import com.mojang.blaze3d.platform.InputConstants
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.builder.ITooltipBuilder
import mezz.jei.api.gui.drawable.IDrawable
import mezz.jei.api.gui.ingredient.IRecipeSlotsView
import mezz.jei.api.gui.inputs.IJeiInputHandler
import mezz.jei.api.gui.inputs.IJeiUserInput
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder
import mezz.jei.api.gui.widgets.IRecipeWidget
import mezz.jei.api.helpers.IGuiHelper
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import mezz.jei.api.recipe.category.extensions.IRecipeCategoryDecorator
import mezz.jei.api.runtime.IJeiRuntime
import mezz.jei.api.runtime.IRecipesGui
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenPosition
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Recipe
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.common.MinecraftForge
import org.eln2.mc.MODID
import org.eln2.mc.client.handbook.HandbookGraphics
import org.eln2.mc.client.handbook.HandbookJeiBridge
import org.eln2.mc.client.handbook.HandbookPage
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.handbook.HandbookTheme
import org.eln2.mc.client.screens.HandbookScreen
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.resource
import org.joml.Vector4f

class HandbookJeiButtonWidget(
    private val x: Int,
    private val y: Int,
    private val width: Int,
    private val height: Int,
    private val page: HandbookPage,
    private val label: String? = null
) : IRecipeWidget, IJeiInputHandler {
    private val position = ScreenPosition(x, y)
    private val area = ScreenRectangle(x, y, width, height)

    override fun getPosition(): ScreenPosition {
        return position
    }

    override fun getArea(): ScreenRectangle {
        return area
    }

    override fun drawWidget(guiGraphics: GuiGraphics, mouseX: Double, mouseY: Double) {
        val hovered = isInside(mouseX, mouseY)

        if (label != null) {
            val fill = if (hovered) {
                HandbookTheme.ACCENT_HOVER
            }
            else {
                HandbookTheme.ACCENT
            }

            val border = if (hovered) {
                0xFF7CB4E8.toInt()
            }
            else {
                HandbookTheme.ACCENT_HOVER
            }

            HandbookGraphics.drawFramedBox(guiGraphics, 0, 0, width, height, fill, border)
            HandbookGraphics.drawBookGlyph(guiGraphics, 4, (height - 14) / 2, hovered)

            val font = Minecraft.getInstance().font
            val textX = 21 + (width - 24 - font.width(label)) / 2
            guiGraphics.drawString(font, label, textX, (height - 8) / 2, HandbookTheme.HEADER_TEXT, false)
        }
        else {
            val fill = if (hovered) {
                HandbookTheme.ACCENT_SOFT
            }
            else {
                HandbookTheme.PAPER_BG
            }

            val border = if (hovered) {
                HandbookTheme.ACCENT
            }
            else {
                HandbookTheme.PAPER_RULE_STRONG
            }

            HandbookGraphics.drawFramedBox(guiGraphics, 0, 0, width, height, fill, border)
            HandbookGraphics.drawBookGlyph(guiGraphics, 0, 0, hovered)
        }
    }

    override fun getTooltip(tooltip: ITooltipBuilder, mouseX: Double, mouseY: Double) {
        if (!isInside(mouseX, mouseY)) {
            return
        }

        tooltip.add(Component.translatable("jei.$MODID.handbook.open_button").withStyle(ChatFormatting.GOLD))
        tooltip.add(Component.literal("${page.code} ${page.title}").withStyle(ChatFormatting.WHITE))
        tooltip.add(Component.literal(page.sectionTitle).withStyle(ChatFormatting.GRAY))
    }

    override fun handleInput(mouseX: Double, mouseY: Double, input: IJeiUserInput): Boolean {
        val key = input.key

        if (key.type != InputConstants.Type.MOUSE || key.value != 0) {
            return false
        }

        if (input.isSimulate) {
            return true
        }

        openPageFromJei(page.id)
        return true
    }

    private fun isInside(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= 0.0 && mouseX < width && mouseY >= 0.0 && mouseY < height
    }

    companion object {
        const val ICON_SIZE = 14

        fun openPageFromJei(pageId: String) {
            val mc = Minecraft.getInstance()
            mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
            HandbookScreen.open(pageId, mc.screen)
        }
    }
}

data class HandbookJeiEntry(
    val page: HandbookPage,
    val stacks: List<ItemStack>
)

class HandbookJeiCategory(guiHelper: IGuiHelper) : IRecipeCategory<HandbookJeiEntry> {
    private val categoryIcon = guiHelper.createDrawableItemStack(ItemStack(Eln2Tools.HANDBOOK.get()))
    private val categoryTitle = Component.translatable("jei.$MODID.handbook.category")

    override fun getRecipeType(): RecipeType<HandbookJeiEntry> {
        return RECIPE_TYPE
    }

    override fun getTitle(): Component {
        return categoryTitle
    }

    override fun getIcon(): IDrawable {
        return categoryIcon
    }

    override fun getWidth(): Int {
        return WIDTH
    }

    override fun getHeight(): Int {
        return HEIGHT
    }

    override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: HandbookJeiEntry, focuses: IFocusGroup) {
        val focusedStacks = focuses.getFocuses(VanillaTypes.ITEM_STACK)
            .map { it.typedValue.ingredient }
            .filter { focused -> recipe.stacks.any { it.item == focused.item } }
            .toList()

        val ordered = if (focusedStacks.isNotEmpty()) {
            focusedStacks + recipe.stacks.filter { candidate -> focusedStacks.none { it.item == candidate.item } }
        }
        else {
            recipe.stacks
        }

        builder.addSlot(RecipeIngredientRole.INPUT, 6, 7)
            .addItemStacks(ordered)

        builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT)
            .addItemStacks(recipe.stacks)
    }

    override fun createRecipeExtras(builder: IRecipeExtrasBuilder, recipe: HandbookJeiEntry, focuses: IFocusGroup) {
        val widget = HandbookJeiButtonWidget(
            x = 6,
            y = HEIGHT - 23,
            width = WIDTH - 12,
            height = 17,
            page = recipe.page,
            label = Component.translatable("jei.$MODID.handbook.open_button").string
        )

        builder.addWidget(widget)
        builder.addInputHandler(widget)
    }

    override fun draw(
        recipe: HandbookJeiEntry,
        recipeSlotsView: IRecipeSlotsView,
        guiGraphics: GuiGraphics,
        mouseX: Double,
        mouseY: Double
    ) {
        val font = Minecraft.getInstance().font

        HandbookGraphics.drawFramedBox(guiGraphics, 0, 0, WIDTH, HEIGHT, HandbookTheme.PAPER_BG, HandbookTheme.PAPER_RULE_STRONG)
        guiGraphics.fill(1, 1, WIDTH - 1, 29, HandbookTheme.PAPER_BAND)
        guiGraphics.fill(1, 29, WIDTH - 1, 30, HandbookTheme.PAPER_RULE_STRONG)
        HandbookGraphics.drawFramedBox(guiGraphics, 5, 6, 18, 18, HandbookTheme.PAPER_CARD, HandbookTheme.PAPER_RULE_STRONG)

        val codeBadge = "SEC ${recipe.page.code}"
        val codeW = (font.width(codeBadge) * 0.72f).toInt() + 6
        guiGraphics.fill(27, 5, 27 + codeW, 14, HandbookTheme.ACCENT)
        HandbookGraphics.drawScaledText(
            guiGraphics,
            font,
            codeBadge,
            27.0f + codeW * 0.5f,
            7.0f,
            0.72f,
            HandbookTheme.HEADER_TEXT,
            centered = true
        )

        val title = trimBoldText(recipe.page.title, WIDTH - 34)
        guiGraphics.drawString(font, Component.literal(title).withStyle(ChatFormatting.BOLD), 27, 17, HandbookTheme.INK_PRIMARY, false)

        val summaryLines = font.split(Component.literal(recipe.page.summary), WIDTH - 14).take(4)
        var lineY = 34

        for (line in summaryLines) {
            guiGraphics.drawString(font, line, 7, lineY, HandbookTheme.INK_SECONDARY, false)
            lineY += 10
        }
    }

    private fun trimBoldText(text: String, maxWidth: Int): String {
        val font = Minecraft.getInstance().font

        if (font.width(Component.literal(text).withStyle(ChatFormatting.BOLD)) <= maxWidth) {
            return text
        }

        val ellipsis = "..."
        var end = text.length

        while (end > 1 && font.width(Component.literal(text.substring(0, end) + ellipsis).withStyle(ChatFormatting.BOLD)) > maxWidth) {
            end--
        }

        return text.substring(0, end) + ellipsis
    }

    companion object {
        const val WIDTH = 166
        const val HEIGHT = 104

        val RECIPE_TYPE: RecipeType<HandbookJeiEntry> = RecipeType(resource("handbook"), HandbookJeiEntry::class.java)

        fun createEntries(): List<HandbookJeiEntry> {
            val entries = ArrayList<HandbookJeiEntry>()

            for (page in HandbookRepository.document.allPages) {
                val stacks = page.itemIds
                    .map { HandbookRepository.resolveItemStack(it) }
                    .filter { !it.isEmpty }
                    .distinctBy { it.item }

                if (stacks.isNotEmpty()) {
                    entries.add(HandbookJeiEntry(page, stacks))
                }
            }

            return entries
        }
    }
}

class HandbookRecipeDecorator<T : Recipe<*>>(
    private val buttonX: Int,
    private val buttonY: Int
) : IRecipeCategoryDecorator<T> {
    override fun draw(
        recipe: T,
        recipeCategory: IRecipeCategory<T>,
        recipeSlotsView: IRecipeSlotsView,
        guiGraphics: GuiGraphics,
        mouseX: Double,
        mouseY: Double
    ) {
        val page = findTargetPage(recipeSlotsView)
            ?: return

        val hovered = isInside(mouseX, mouseY)
        val fill = if (hovered) {
            HandbookTheme.ACCENT_SOFT
        }
        else {
            HandbookTheme.PAPER_BG
        }

        val border = if (hovered) {
            HandbookTheme.ACCENT
        }
        else {
            HandbookTheme.PAPER_RULE_STRONG
        }

        HandbookGraphics.drawFramedBox(guiGraphics, buttonX, buttonY, SIZE, SIZE, fill, border)
        HandbookGraphics.drawBookGlyph(guiGraphics, buttonX, buttonY, hovered)

        val matrix = guiGraphics.pose().last().pose()
        val topLeft = Vector4f(buttonX.toFloat(), buttonY.toFloat(), 0.0f, 1.0f).mul(matrix)
        HandbookJeiClickTracker.recordHit(
            x = topLeft.x.toInt(),
            y = topLeft.y.toInt(),
            width = SIZE,
            height = SIZE,
            pageId = page.id
        )
    }

    override fun decorateTooltips(
        tooltip: ITooltipBuilder,
        recipe: T,
        recipeCategory: IRecipeCategory<T>,
        recipeSlotsView: IRecipeSlotsView,
        mouseX: Double,
        mouseY: Double
    ) {
        if (!isInside(mouseX, mouseY)) {
            return
        }

        val page = findTargetPage(recipeSlotsView)
            ?: return

        tooltip.add(Component.translatable("jei.$MODID.handbook.open_button").withStyle(ChatFormatting.GOLD))
        tooltip.add(Component.literal("${page.code} ${page.title}").withStyle(ChatFormatting.WHITE))
        tooltip.add(Component.literal(page.sectionTitle).withStyle(ChatFormatting.GRAY))
    }

    private fun findTargetPage(recipeSlotsView: IRecipeSlotsView): HandbookPage? {
        for (slot in recipeSlotsView.getSlotViews(RecipeIngredientRole.OUTPUT)) {
            val stack = slot.getDisplayedIngredient(VanillaTypes.ITEM_STACK).orElse(null)

            if (stack != null && !stack.isEmpty) {
                val page = HandbookRepository.pageForItemStack(stack)

                if (page != null) {
                    return page
                }
            }
        }

        return null
    }

    private fun isInside(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= buttonX && mouseX < buttonX + SIZE && mouseY >= buttonY && mouseY < buttonY + SIZE
    }

    companion object {
        private const val SIZE = HandbookJeiButtonWidget.ICON_SIZE
    }
}

object HandbookJeiClickTracker {
    private data class RecordedButton(val x: Int, val y: Int, val width: Int, val height: Int, val pageId: String)

    private val buttons = ArrayList<RecordedButton>()
    private var registered = false

    fun ensureRegistered() {
        if (registered) {
            return
        }

        registered = true
        MinecraftForge.EVENT_BUS.addListener(::onScreenRenderPre)
        MinecraftForge.EVENT_BUS.addListener(::onMouseButtonPressed)
    }

    fun recordHit(x: Int, y: Int, width: Int, height: Int, pageId: String) {
        buttons.add(RecordedButton(x, y, width, height, pageId))
    }

    private fun onScreenRenderPre(event: ScreenEvent.Render.Pre) {
        if (event.screen is IRecipesGui) {
            buttons.clear()
        }
    }

    private fun onMouseButtonPressed(event: ScreenEvent.MouseButtonPressed.Pre) {
        if (event.button != 0 || event.screen !is IRecipesGui) {
            return
        }

        val mx = event.mouseX
        val my = event.mouseY

        for (button in buttons) {
            if (mx >= button.x && mx < button.x + button.width && my >= button.y && my < button.y + button.height) {
                event.isCanceled = true
                HandbookJeiButtonWidget.openPageFromJei(button.pageId)
                return
            }
        }
    }
}

object HandbookJeiRuntimeHook {
    fun attach(runtime: IJeiRuntime) {
        HandbookJeiBridge.showRecipesForItem = { stack ->
            val focus = runtime.jeiHelpers.focusFactory.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack)
            runtime.recipesGui.show(focus)
        }

        HandbookJeiBridge.showUsesForItem = { stack ->
            val focus = runtime.jeiHelpers.focusFactory.createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, stack)
            runtime.recipesGui.show(focus)
        }

        HandbookJeiBridge.getIngredientUnderMouse = {
            runtime.recipesGui.getIngredientUnderMouse(VanillaTypes.ITEM_STACK).orElse(null)
                ?: runtime.ingredientListOverlay.getIngredientUnderMouse(VanillaTypes.ITEM_STACK)
                ?: runtime.bookmarkOverlay.getIngredientUnderMouse(VanillaTypes.ITEM_STACK)
        }
    }

    fun detach() {
        HandbookJeiBridge.showRecipesForItem = null
        HandbookJeiBridge.showUsesForItem = null
        HandbookJeiBridge.getIngredientUnderMouse = null
    }
}
