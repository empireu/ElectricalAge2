package org.eln2.mc.integration

import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.builder.ITooltipBuilder
import mezz.jei.api.gui.drawable.IDrawable
import mezz.jei.api.gui.ingredient.IRecipeSlotsView
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder
import mezz.jei.api.helpers.IGuiHelper
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeIngredientRole
import mezz.jei.api.recipe.RecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import mezz.jei.api.registration.IRecipeCatalystRegistration
import mezz.jei.api.registration.IRecipeRegistration
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeManager
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.recipes.Eln2RecipePages
import org.eln2.mc.client.recipes.FactIcon
import org.eln2.mc.client.recipes.PageContent
import org.eln2.mc.client.recipes.PageIngredient
import org.eln2.mc.client.recipes.ProcessFact
import org.eln2.mc.resource
import java.util.WeakHashMap
import kotlin.math.max

private val PAGE_TEXTURE = resource("textures/gui/container/recipe_pages.png")
private const val PAGE_TEXTURE_SIZE = 256

private fun GuiGraphics.blitPage(x: Int, y: Int, u: Int, v: Int, width: Int, height: Int) {
    blit(PAGE_TEXTURE, x, y, u.toFloat(), v.toFloat(), width, height, PAGE_TEXTURE_SIZE, PAGE_TEXTURE_SIZE)
}

private class PageSprite(
    private val u: Int,
    private val v: Int,
    private val spriteWidth: Int,
    private val spriteHeight: Int
) : IDrawable {
    override fun getWidth() = spriteWidth

    override fun getHeight() = spriteHeight

    override fun draw(guiGraphics: GuiGraphics, xOffset: Int, yOffset: Int) {
        guiGraphics.blitPage(xOffset, yOffset, u, v, spriteWidth, spriteHeight)
    }
}

private class PagePanel(private val u: Int, private val v: Int) {
    fun draw(graphics: GuiGraphics, x: Int, y: Int, width: Int, height: Int) {
        graphics.blitNineSliced(
            PAGE_TEXTURE,
            x, y,
            width, height,
            CORNER, SIZE, SIZE,
            u, v
        )
    }

    companion object {
        private const val CORNER = 4
        private const val SIZE = 16
    }
}

private fun FactIcon.draw(graphics: GuiGraphics, x: Int, y: Int) {
    graphics.blitPage(x, y, ordinal * FACT_ICON_SPACING, FACT_ICON_V, FACT_ICON_SIZE, FACT_ICON_SIZE)
}

private const val FACT_ICON_SIZE = 9
private const val FACT_ICON_SPACING = 10
private const val FACT_ICON_V = 60

class RecipePageCategory<T : Any>(
    private val entry: Eln2RecipePages.Entry<T>,
    guiHelper: IGuiHelper
) : IRecipeCategory<T> {
    private val page = entry.page
    private val machines = page.machines
    private val rows = page.rows
    private val hasCatalysts = page.hasCatalysts
    private val pageType = RecipeType(resource(page.name), page.recipeClass)
    private val pageTitle = Component.translatable("recipe.eln2.${page.name}")
    private val machine = ItemStack(machines.first())
    private val pageIcon = guiHelper.createDrawableItemStack(machine)
    private val arrowTimer = guiHelper.createTickTimer(ARROW_TICKS, ARROW_WIDTH, false)
    private val contents = WeakHashMap<T, PageContent>()

    private val processHeight = max(rows * CELL_HEIGHT + PADDING, if (hasCatalysts) 64 else 44)
    private val factsTop = processHeight + 2
    private val factsHeight = page.factRows * FACT_HEIGHT + 5

    fun registerRecipes(registration: IRecipeRegistration, recipeManager: RecipeManager) {
        registration.addRecipes(pageType, entry.recipes(recipeManager))
    }

    fun registerCatalysts(registration: IRecipeCatalystRegistration) {
        machines.forEach {
            registration.addRecipeCatalyst(ItemStack(it), pageType)
        }
    }

    private fun contentOf(recipe: T) = contents.getOrPut(recipe) {
        page.describe(recipe)
    }

    override fun getRecipeType() = pageType

    override fun getTitle(): Component = pageTitle

    override fun getIcon(): IDrawable = pageIcon

    override fun getWidth() = WIDTH

    override fun getHeight() = factsTop + factsHeight

    private class PlacedSlot(val slot: PageContent.Slot, val x: Int, val y: Int, val isLarge: Boolean)

    private fun placeGrid(slots: List<PageContent.Slot>, centerX: Int): List<PlacedSlot> {
        val columns = if (slots.size <= 2) {
            slots.size
        }
        else {
            (slots.size + rows - 1) / rows
        }

        return slots.mapIndexed { index, slot ->
            val row = index / columns
            val usedRows = (slots.size + columns - 1) / columns

            PlacedSlot(
                slot,
                centerX - columns * CELL_WIDTH / 2 + index % columns * CELL_WIDTH + (CELL_WIDTH - SLOT_SIZE) / 2,
                (processHeight - usedRows * CELL_HEIGHT) / 2 + row * CELL_HEIGHT + 1,
                false
            )
        }
    }

    private fun placeInputs(content: PageContent) = placeGrid(content.inputs, INPUT_CENTER)

    private fun placeOutputs(content: PageContent): List<PlacedSlot> {
        val single = content.outputs.singleOrNull()
            ?: return placeGrid(content.outputs, OUTPUT_CENTER)

        return listOf(PlacedSlot(single, OUTPUT_CENTER - 9, processHeight / 2 - 9, true))
    }

    private fun placeCatalysts(content: PageContent) = content.catalysts.mapIndexed { index, slot ->
        PlacedSlot(
            slot,
            WIDTH / 2 - content.catalysts.size * CATALYST_WIDTH / 2 + index * CATALYST_WIDTH + 1,
            machineTop + 33,
            false
        )
    }

    private val machineTop = if (hasCatalysts) (processHeight - 58) / 2 else (processHeight - 31) / 2

    override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: T, focuses: IFocusGroup) {
        contents.remove(recipe)

        val content = contentOf(recipe)

        fun add(role: RecipeIngredientRole, placed: PlacedSlot) {
            val slot = builder.addSlot(role, placed.x + 1, placed.y + 1)

            if (placed.isLarge) {
                slot.setBackground(LARGE_SLOT, -5, -5)
            }
            else {
                slot.setBackground(SLOT, -1, -1)
            }

            when (val ingredient = placed.slot.ingredient) {
                is PageIngredient.Items -> slot.addItemStacks(ingredient.alternatives)
                is PageIngredient.Fluid -> {
                    val amount = ingredient.stack.amount.toLong()

                    slot.addFluidStack(ingredient.stack.fluid, amount)
                    slot.setFluidRenderer(amount, false, SLOT_CONTENT_SIZE, SLOT_CONTENT_SIZE)
                }
            }

            placed.slot.note?.let { note ->
                slot.addRichTooltipCallback { _, tooltip -> tooltip.add(note) }
            }
        }

        placeInputs(content).forEach { add(RecipeIngredientRole.INPUT, it) }
        placeCatalysts(content).forEach { add(RecipeIngredientRole.CATALYST, it) }
        placeOutputs(content).forEach { add(RecipeIngredientRole.OUTPUT, it) }
    }

    override fun createRecipeExtras(builder: IRecipeExtrasBuilder, recipe: T, focuses: IFocusGroup) {
        val focusedMachines = focuses.getFocuses(VanillaTypes.ITEM_STACK)
            .map { it.typedValue.ingredient.item }
            .filter { focused -> machines.any { it.asItem() == focused } }
            .toList()

        val candidates = focusedMachines + machines.map { it.asItem() }
        val handbookPage = HandbookRepository.pageForRecipeCategory(pageType.uid, candidates)
            ?: return

        val button = HandbookJeiButtonWidget(
            x = WIDTH / 2 + 12,
            y = machineTop + 1,
            width = HandbookJeiButtonWidget.ICON_SIZE,
            height = HandbookJeiButtonWidget.ICON_SIZE,
            page = handbookPage
        )

        builder.addWidget(button)
        builder.addInputHandler(button)
    }

    override fun draw(
        recipe: T,
        recipeSlotsView: IRecipeSlotsView,
        guiGraphics: GuiGraphics,
        mouseX: Double,
        mouseY: Double
    ) {
        val content = contentOf(recipe)

        PROCESS_PANEL.draw(guiGraphics, 0, 0, WIDTH, processHeight)
        FACT_PANEL.draw(guiGraphics, 0, factsTop, WIDTH, factsHeight)

        guiGraphics.renderFakeItem(machine, WIDTH / 2 - 8, machineTop)

        val arrowLeft = (WIDTH - ARROW_WIDTH) / 2
        val arrowTop = machineTop + 18

        guiGraphics.blitPage(arrowLeft, arrowTop, 0, ARROW_V, ARROW_WIDTH, ARROW_HEIGHT)
        guiGraphics.blitPage(arrowLeft, arrowTop, 0, FILLED_ARROW_V, arrowTimer.value, ARROW_HEIGHT)

        (placeInputs(content) + placeCatalysts(content) + placeOutputs(content)).forEach { drawLabel(guiGraphics, it) }

        placeFacts(content).forEach { placed ->
            placed.fact.icon.draw(guiGraphics, placed.x, placed.y)
            guiGraphics.drawString(font, placed.fact.text, placed.x + FACT_TEXT_X, placed.y + 1, FACT_COLOR, false)
        }
    }

    private fun drawLabel(graphics: GuiGraphics, placed: PlacedSlot) {
        val fluid = placed.slot.ingredient as? PageIngredient.Fluid
            ?: return

        val label = formatFluidAmount(fluid.stack.amount)
        val bottom = placed.y + SLOT_SIZE + if (placed.isLarge) 5 else 1
        val pose = graphics.pose()

        pose.pushPose()
        pose.translate(placed.x + SLOT_SIZE / 2.0f, bottom.toFloat(), 0.0f)
        pose.scale(0.5f, 0.5f, 1.0f)
        graphics.drawString(font, label, -font.width(label) / 2, 0, LABEL_COLOR, false)
        pose.popPose()
    }

    private class PlacedFact(val fact: ProcessFact, val x: Int, val y: Int, val width: Int)

    private fun placeFacts(content: PageContent): List<PlacedFact> {
        var column = 0
        var row = 0

        return content.facts.map { fact ->
            val width = FACT_TEXT_X + font.width(fact.text)
            val isWide = width > FACT_COLUMN_WIDTH - 2

            if (isWide && column != 0) {
                column = 0
                row++
            }

            val placed = PlacedFact(
                fact,
                5 + column * FACT_COLUMN_WIDTH,
                factsTop + 3 + row * FACT_HEIGHT,
                width
            )

            if (isWide || column == 1) {
                column = 0
                row++
            }
            else {
                column++
            }

            placed
        }
    }

    override fun getTooltip(
        tooltip: ITooltipBuilder,
        recipe: T,
        recipeSlotsView: IRecipeSlotsView,
        mouseX: Double,
        mouseY: Double
    ) {
        if (mouseY < factsTop) {
            return
        }

        placeFacts(contentOf(recipe))
            .firstOrNull {
                mouseX >= it.x && mouseX < it.x + it.width && mouseY >= it.y - 1 && mouseY < it.y + FACT_HEIGHT - 1
            }
            ?.let { tooltip.add(it.fact.description) }
    }

    fun fits(recipe: T): Boolean {
        val content = contentOf(recipe)
        val arrowLeft = (WIDTH - ARROW_WIDTH) / 2
        val arrowRight = arrowLeft + ARROW_WIDTH

        fun List<PlacedSlot>.areInside(left: Int, right: Int) = all {
            it.x >= left && it.x + SLOT_SIZE <= right && it.y >= 0 && it.y + CELL_HEIGHT - 1 <= processHeight
        }

        return placeInputs(content).areInside(0, arrowLeft) &&
            placeOutputs(content).areInside(arrowRight, WIDTH) &&
            placeCatalysts(content).areInside(INPUT_CENTER + CELL_WIDTH, OUTPUT_CENTER - CELL_WIDTH) &&
            (hasCatalysts || content.catalysts.isEmpty()) &&
            placeFacts(content).all { it.x + it.width <= WIDTH && it.y + FACT_HEIGHT <= height }
    }

    companion object {
        private const val WIDTH = 166
        private const val PADDING = 6
        private const val SLOT_SIZE = 18
        private const val SLOT_CONTENT_SIZE = 16
        private const val BUCKET = 1000
        private const val CELL_WIDTH = 22
        private const val CELL_HEIGHT = 25
        private const val CATALYST_WIDTH = 19
        private const val INPUT_CENTER = 28
        private const val OUTPUT_CENTER = 138
        private const val ARROW_WIDTH = 54
        private const val ARROW_HEIGHT = 12
        private const val ARROW_V = 30
        private const val FILLED_ARROW_V = 44
        private const val ARROW_TICKS = 60
        private const val FACT_HEIGHT = 11
        private const val FACT_COLUMN_WIDTH = 79
        private const val FACT_TEXT_X = 12
        private const val FACT_COLOR = 0xE4E6EA
        private const val LABEL_COLOR = 0x404040

        private val SLOT = PageSprite(0, 0, 18, 18)
        private val LARGE_SLOT = PageSprite(20, 0, 26, 26)
        private val PROCESS_PANEL = PagePanel(48, 0)
        private val FACT_PANEL = PagePanel(66, 0)

        private val font get() = Minecraft.getInstance().font

        private fun formatFluidAmount(amount: Int) = if (amount >= BUCKET && amount % (BUCKET / 10) == 0) {
            "${(amount / BUCKET.toDouble()).toString().removeSuffix(".0")} B"
        }
        else {
            "$amount mB"
        }
    }
}
