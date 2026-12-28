package org.eln2.mc.client.handbook

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid
import org.eln2.mc.LOG
import org.eln2.mc.client.recipes.ProcessCatalog
import org.eln2.mc.client.recipes.ProcessMaterial
import kotlin.math.max
import kotlin.math.min

interface HandbookNavigator {
    fun openPage(pageId: String)
    fun showRecipes(stack: ItemStack)
    fun showRecipes(fluid: Fluid)
}

abstract class HandbookElement(val height: Int) {
    abstract fun render(context: HandbookRenderContext, x: Int, y: Int)

    open fun mouseClicked(x: Double, y: Double) = false

    open fun mouseDragged(deltaX: Double, deltaY: Double) {}

    open fun mouseReleased() {}

    open fun mouseScrolled(x: Double, y: Double, delta: Double) = false
}

class PlacedHandbookElement(val element: HandbookElement, val y: Int)

class HandbookPageLayout(val elements: List<PlacedHandbookElement>, val height: Int)

private class TextElement(private val text: RichText, private val navigator: HandbookNavigator) :
    HandbookElement(text.height)
{
    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        text.render(context, x, y)
    }

    override fun mouseClicked(x: Double, y: Double) = navigator.follow(text.linkAt(x, y))
}

private fun HandbookNavigator.follow(link: InlineSpan.Link?): Boolean {
    if (link == null) {
        return false
    }

    HandbookText.playClickSound()
    openPage(link.pageId)

    return true
}

private class TitleElement(
    font: Font,
    page: HandbookPage,
    private val icon: ItemStack,
    private val width: Int
) : HandbookElement(max(ICON_SIZE, TITLE_HEIGHT + layoutSummary(font, page, icon, width).height) + BOTTOM_HEIGHT) {
    private val summary = layoutSummary(font, page, icon, width)
    private val textX = textOffset(icon)
    private val title = Component.literal(HandbookGraphics.trimBoldToWidth(font, page.title, width - textX))
        .withStyle(ChatFormatting.BOLD)

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        val graphics = context.graphics

        if (!icon.isEmpty) {
            HandbookGraphics.drawFramedBox(
                graphics,
                x,
                y,
                ICON_SIZE,
                ICON_SIZE,
                HandbookTheme.PAPER_CARD,
                HandbookTheme.PAPER_RULE_STRONG
            )
            graphics.renderFakeItem(icon, x + 5, y + 5)
        }

        graphics.drawString(context.font, title, x + textX, y + 2, HandbookTheme.INK_PRIMARY, false)
        summary.render(context, x + textX, y + TITLE_HEIGHT)

        val ruleY = y + height - BOTTOM_HEIGHT + 3
        graphics.fill(x, ruleY, x + width, ruleY + 1, HandbookTheme.PAPER_RULE_STRONG)
    }

    companion object {
        private const val ICON_SIZE = 26
        private const val TITLE_HEIGHT = 14
        private const val BOTTOM_HEIGHT = 4

        private fun textOffset(icon: ItemStack) = if (icon.isEmpty) {
            0
        }
        else {
            ICON_SIZE + 7
        }

        private fun layoutSummary(font: Font, page: HandbookPage, icon: ItemStack, width: Int) =
            RichText.layout(font, page.summary, width - textOffset(icon), HandbookTextStyle.Summary)
    }
}

private class SubheadingElement(text: String, private val width: Int) : HandbookElement(15) {
    private val label = Component.literal(text).withStyle(ChatFormatting.BOLD)

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        context.graphics.drawString(context.font, label, x, y + 3, HandbookTheme.INK_PRIMARY, false)
        context.graphics.fill(x, y + 13, x + width, y + 14, HandbookTheme.PAPER_RULE)
    }
}

private class ListItemElement(
    private val number: Int?,
    private val text: RichText,
    private val indentation: Int,
    private val navigator: HandbookNavigator
) : HandbookElement(text.height) {
    private val marker = number?.let { Component.literal("$it.").withStyle(ChatFormatting.BOLD) }

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        if (marker != null) {
            context.graphics.drawString(context.font, marker, x, y, HandbookTheme.INK_SECONDARY, false)
        }
        else {
            context.graphics.fill(x + 3, y + 3, x + 5, y + 5, HandbookTheme.INK_SECONDARY)
        }

        text.render(context, x + indentation, y)
    }

    override fun mouseClicked(x: Double, y: Double) = navigator.follow(text.linkAt(x - indentation, y))
}

private class CalloutElement(
    private val kind: HandbookCalloutKind,
    private val label: Component,
    private val labelWidth: Int,
    private val title: RichText,
    private val text: RichText,
    private val width: Int,
    private val navigator: HandbookNavigator
) : HandbookElement(TOP + title.height + GAP + text.height + BOTTOM) {
    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        val graphics = context.graphics

        HandbookGraphics.drawFramedBox(graphics, x, y, width, height, kind.backgroundColor, kind.borderColor)
        graphics.fill(x + 1, y + 1, x + 4, y + height - 1, kind.accentColor)
        graphics.drawString(context.font, label, x + LEFT, y + TOP, kind.accentColor, false)
        title.render(context, x + LEFT + labelWidth, y + TOP)
        text.render(context, x + LEFT, y + TOP + title.height + GAP)
    }

    override fun mouseClicked(x: Double, y: Double) =
        navigator.follow(text.linkAt(x - LEFT, y - TOP - title.height - GAP))

    companion object {
        const val LEFT = 9
        const val RIGHT = 8
        private const val TOP = 5
        private const val GAP = 2
        private const val BOTTOM = 4
    }
}

private abstract class GridElement(
    title: String,
    private val width: Int,
    private val rowHeights: List<Int>
) : HandbookElement(HEADER_HEIGHT + 1 + rowHeights.sum() + 1) {
    private val header = HandbookValues.resolve(title)

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        val graphics = context.graphics

        HandbookGraphics.drawFramedBox(
            graphics,
            x,
            y,
            width,
            height,
            HandbookTheme.PAPER_CARD,
            HandbookTheme.PAPER_RULE_STRONG
        )
        graphics.fill(x + 1, y + 1, x + width - 1, y + HEADER_HEIGHT, HandbookTheme.PAPER_BAND)
        graphics.fill(
            x + 1,
            y + HEADER_HEIGHT,
            x + width - 1,
            y + HEADER_HEIGHT + 1,
            HandbookTheme.PAPER_RULE_STRONG
        )
        HandbookGraphics.drawScaledText(
            graphics,
            context.font,
            header,
            x + 6.0f,
            y + 4.0f,
            0.8f,
            HandbookTheme.INK_PRIMARY
        )

        var rowY = y + HEADER_HEIGHT + 1

        rowHeights.forEachIndexed { index, rowHeight ->
            if (index % 2 == 1) {
                graphics.fill(x + 1, rowY, x + width - 1, rowY + rowHeight, HandbookTheme.PAPER_CARD_ALT)
            }

            if (index > 0) {
                graphics.fill(x + 1, rowY, x + width - 1, rowY + 1, HandbookTheme.PAPER_RULE)
            }

            renderRow(context, index, x, rowY, rowHeight)
            rowY += rowHeight
        }
    }

    override fun mouseClicked(x: Double, y: Double): Boolean {
        var rowY = HEADER_HEIGHT + 1

        rowHeights.forEachIndexed { index, rowHeight ->
            if (y >= rowY && y < rowY + rowHeight) {
                return rowClicked(index, x, y - rowY)
            }

            rowY += rowHeight
        }

        return false
    }

    protected abstract fun renderRow(context: HandbookRenderContext, index: Int, x: Int, y: Int, rowHeight: Int)

    protected open fun rowClicked(index: Int, x: Double, y: Double) = false

    companion object {
        private const val HEADER_HEIGHT = 14
        const val CELL_PADDING = 4
    }
}

private class TableRowLayout(val label: RichText, val value: RichText, val note: RichText?) {
    val height = max(label.height, value.height + (note?.height ?: 0)) + 2 * GridElement.CELL_PADDING - 1
}

private class TableElement(
    title: String,
    width: Int,
    private val labelWidth: Int,
    private val rows: List<TableRowLayout>,
    private val navigator: HandbookNavigator
) : GridElement(title, width, rows.map { it.height }) {
    private val valueX = labelWidth + CELL_PADDING + 1

    override fun renderRow(context: HandbookRenderContext, index: Int, x: Int, y: Int, rowHeight: Int) {
        val row = rows[index]
        val textY = y + CELL_PADDING

        context.graphics.fill(x + labelWidth, y, x + labelWidth + 1, y + rowHeight, HandbookTheme.PAPER_RULE)
        row.label.render(context, x + CELL_PADDING + 1, textY)
        row.value.render(context, x + valueX, textY)
        row.note?.render(context, x + valueX, textY + row.value.height)
    }

    override fun rowClicked(index: Int, x: Double, y: Double): Boolean {
        val row = rows[index]
        val textY = y - CELL_PADDING

        val link = row.label.linkAt(x - CELL_PADDING - 1, textY)
            ?: row.value.linkAt(x - valueX, textY)
            ?: row.note?.linkAt(x - valueX, textY - row.value.height)

        return navigator.follow(link)
    }
}

private class PortRowLayout(val sides: RichText, val port: HandbookPort, val text: RichText) {
    val height = max(sides.height, text.height) + 2 * GridElement.CELL_PADDING
}

private class PortsElement(
    title: String,
    width: Int,
    private val sideWidth: Int,
    private val chipWidth: Int,
    private val rows: List<PortRowLayout>,
    private val navigator: HandbookNavigator
) : GridElement(title, width, rows.map { it.height }) {
    private val chipX = sideWidth + CELL_PADDING
    private val textX = chipX + chipWidth + CELL_PADDING + 2

    override fun renderRow(context: HandbookRenderContext, index: Int, x: Int, y: Int, rowHeight: Int) {
        val row = rows[index]
        val domain = row.port.domain
        val chipY = y + (rowHeight - CHIP_HEIGHT) / 2 + 1

        context.graphics.fill(x + sideWidth, y, x + sideWidth + 1, y + rowHeight, HandbookTheme.PAPER_RULE)
        row.sides.render(context, x + CELL_PADDING + 1, y + (rowHeight - row.sides.height) / 2 + 1)
        HandbookGraphics.drawFramedBox(
            context.graphics,
            x + chipX,
            chipY,
            chipWidth,
            CHIP_HEIGHT,
            domain.softFill,
            domain.color
        )
        HandbookGraphics.drawScaledText(
            context.graphics,
            context.font,
            domain.label,
            x + chipX + chipWidth * 0.5f,
            chipY + 2.5f,
            CHIP_SCALE,
            domain.color,
            centered = true
        )
        row.text.render(context, x + textX, y + (rowHeight - row.text.height) / 2 + 1)
    }

    override fun rowClicked(index: Int, x: Double, y: Double): Boolean {
        val row = rows[index]
        val textY = (row.height - row.text.height) / 2 + 1

        return navigator.follow(row.text.linkAt(x - textX, y - textY))
    }

    companion object {
        const val CHIP_SCALE = 0.76f
        private const val CHIP_HEIGHT = 10
    }
}

private class Chip(
    val label: String,
    val icon: ItemStack,
    val tooltip: List<Component>,
    val isLink: Boolean,
    val onClick: (() -> Unit)?
)

private class PlacedChip(val chip: Chip, val x: Int, val y: Int, val width: Int)

private class ChipRowElement(
    private val title: String?,
    private val chips: List<PlacedChip>,
    private val chipHeight: Int
) : HandbookElement((chips.maxOfOrNull { it.y + chipHeight } ?: 0)) {
    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        val graphics = context.graphics

        if (title != null) {
            HandbookGraphics.drawScaledText(
                graphics,
                context.font,
                title,
                x.toFloat(),
                y.toFloat(),
                SCALE,
                HandbookTheme.INK_SECONDARY
            )
        }

        for (placed in chips) {
            val chip = placed.chip
            val chipX = x + placed.x
            val chipY = y + placed.y
            val isHovered = context.isMouseIn(chipX, chipY, placed.width, chipHeight)
            val isActive = isHovered && chip.onClick != null

            HandbookGraphics.drawFramedBox(
                graphics,
                chipX,
                chipY,
                placed.width,
                chipHeight,
                if (isActive) HandbookTheme.ACCENT_SOFT else HandbookTheme.PAPER_CARD,
                if (isActive) HandbookTheme.ACCENT else HandbookTheme.PAPER_RULE_STRONG
            )

            if (!chip.icon.isEmpty) {
                graphics.renderFakeItem(chip.icon, chipX + 3, chipY + 3)
            }

            HandbookGraphics.drawScaledText(
                graphics,
                context.font,
                chip.label,
                (chipX + textOffset(chip.icon)).toFloat(),
                chipY + chipHeight * 0.5f - 3.0f,
                SCALE,
                if (chip.isLink) HandbookTheme.ACCENT_HOVER else HandbookTheme.INK_PRIMARY
            )

            if (isHovered) {
                context.tooltip = chip.tooltip
            }
        }
    }

    override fun mouseClicked(x: Double, y: Double): Boolean {
        val hit = chips.firstOrNull { x >= it.x && x < it.x + it.width && y >= it.y && y < it.y + chipHeight }
        val onClick = hit?.chip?.onClick
            ?: return false

        HandbookText.playClickSound()
        onClick()

        return true
    }

    companion object {
        private const val SCALE = 0.82f
        private const val TITLE_HEIGHT = 10
        private const val GAP = 4

        private fun textOffset(icon: ItemStack) = if (icon.isEmpty) {
            6
        }
        else {
            22
        }

        fun place(font: Font, title: String?, chips: List<Chip>, chipHeight: Int, width: Int): ChipRowElement {
            val placed = ArrayList<PlacedChip>()
            var chipX = 0
            var chipY = if (title != null) {
                TITLE_HEIGHT
            }
            else {
                0
            }

            for (chip in chips) {
                val textSpace = textOffset(chip.icon) + 6
                val label = HandbookText.trimToWidth(font, chip.label, ((width - textSpace) / SCALE).toInt())
                val chipWidth = textSpace + (font.width(label) * SCALE).toInt()

                if (chipX > 0 && chipX + chipWidth > width) {
                    chipX = 0
                    chipY += chipHeight + GAP
                }

                val trimmed = Chip(label, chip.icon, chip.tooltip, chip.isLink, chip.onClick)
                placed.add(PlacedChip(trimmed, chipX, chipY, chipWidth))
                chipX += chipWidth + GAP
            }

            return ChipRowElement(title, placed, chipHeight)
        }
    }
}

private class ModelElement(
    private val scene: Handbook3DScene,
    private val state: ModelViewportState,
    private val width: Int
) : HandbookElement(scene.height) {
    private var controls = emptyList<ViewportControlHit>()

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        state.isHovered = context.isMouseIn(x, y, width, height)
        controls = Handbook3DRenderer.render(context, scene, state, x, y, width, height)
    }

    override fun mouseClicked(x: Double, y: Double): Boolean {
        val control = controls.firstOrNull { it.contains(x, y) }

        if (control == null) {
            state.isDragged = true
        }
        else {
            HandbookText.playClickSound()
            Handbook3DRenderer.handleControlClick(control.id, scene, state)
        }

        return true
    }

    override fun mouseDragged(deltaX: Double, deltaY: Double) {
        if (state.isDragged) {
            state.drag(deltaX, deltaY)
        }
    }

    override fun mouseReleased() {
        state.isDragged = false
    }

    override fun mouseScrolled(x: Double, y: Double, delta: Double): Boolean {
        state.adjustZoom(
            if (delta > 0.0) {
                ZOOM_STEP
            }
            else {
                1.0f / ZOOM_STEP
            }
        )

        return true
    }

    companion object {
        private const val ZOOM_STEP = 1.15f
    }
}

private class SchematicElement(private val schematic: HandbookSchematic, private val width: Int) :
    HandbookElement(schematic.height)
{
    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        HandbookDiagramRenderer.renderSchematic(context, schematic, x, y, width)
    }
}

private class PlotElement(private val plot: HandbookPlot, private val width: Int) : HandbookElement(plot.height) {
    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        HandbookDiagramRenderer.renderPlot(context, plot, x, y, width)
    }
}

private class FooterElement(
    font: Font,
    private val previous: HandbookPage?,
    private val next: HandbookPage?,
    private val width: Int,
    private val navigator: HandbookNavigator
) : HandbookElement(28) {
    private val buttonWidth = (width - 8) / 2
    private val labelWidth = ((buttonWidth - 10) / SCALE).toInt()
    private val previousLabel = previous?.let { HandbookText.trimToWidth(font, "< ${it.title}", labelWidth) }
    private val nextLabel = next?.let { HandbookText.trimToWidth(font, "${it.title} >", labelWidth) }

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        context.graphics.fill(x, y, x + width, y + 1, HandbookTheme.PAPER_RULE_STRONG)

        if (previousLabel != null) {
            renderButton(context, previousLabel, x, y, x + 5.0f)
        }

        if (nextLabel != null) {
            val buttonX = x + width - buttonWidth
            val textX = buttonX + buttonWidth - 5.0f - context.font.width(nextLabel) * SCALE
            renderButton(context, nextLabel, buttonX, y, textX)
        }
    }

    private fun renderButton(context: HandbookRenderContext, label: String, x: Int, y: Int, textX: Float) {
        val isHovered = context.isMouseIn(x, y + BUTTON_TOP, buttonWidth, BUTTON_HEIGHT)

        HandbookGraphics.drawFramedBox(
            context.graphics,
            x,
            y + BUTTON_TOP,
            buttonWidth,
            BUTTON_HEIGHT,
            if (isHovered) HandbookTheme.BUTTON_HOVER else HandbookTheme.BUTTON_BG,
            HandbookTheme.BUTTON_BORDER
        )
        HandbookGraphics.drawScaledText(
            context.graphics,
            context.font,
            label,
            textX,
            y + BUTTON_TOP + 6.0f,
            SCALE,
            HandbookTheme.INK_PRIMARY
        )
    }

    override fun mouseClicked(x: Double, y: Double): Boolean {
        if (y < BUTTON_TOP || y >= BUTTON_TOP + BUTTON_HEIGHT) {
            return false
        }

        val target = when {
            x < buttonWidth -> previous
            x >= width - buttonWidth -> next
            else -> null
        } ?: return false

        HandbookText.playClickSound()
        navigator.openPage(target.id)

        return true
    }

    companion object {
        private const val SCALE = 0.82f
        private const val BUTTON_TOP = 6
        private const val BUTTON_HEIGHT = 18
    }
}

class HandbookPageLayouter(
    private val font: Font,
    private val document: HandbookDocument,
    private val navigator: HandbookNavigator,
    private val viewportStates: MutableMap<String, ModelViewportState>
) {
    private val elements = ArrayList<PlacedHandbookElement>()
    private var nextY = 0
    private var width = 0

    fun layout(page: HandbookPage, width: Int): HandbookPageLayout {
        elements.clear()
        nextY = 0
        this.width = width

        add(TitleElement(font, page, HandbookRepository.iconOf(page), width), 7)

        page.blocks.forEachIndexed { index, block ->
            try {
                addBlock(page, index, block)
            }
            catch (exception: Exception) {
                LOG.error("Failed to lay out block {} of the handbook page {}", index, page.id, exception)
            }
        }

        val pageIndex = document.allPages.indexOf(page)
        nextY += 4
        add(
            FooterElement(
                font,
                document.allPages.getOrNull(pageIndex - 1),
                document.allPages.getOrNull(pageIndex + 1),
                width,
                navigator
            ),
            8
        )

        return HandbookPageLayout(elements.toList(), nextY)
    }

    private fun add(element: HandbookElement, gap: Int) {
        elements.add(PlacedHandbookElement(element, nextY))
        nextY += element.height + gap
    }

    private fun text(text: String, width: Int, style: HandbookTextStyle = HandbookTextStyle.Body) =
        RichText.layout(font, text, width, style)

    private fun addBlock(page: HandbookPage, index: Int, block: HandbookBlock) {
        when (block) {
            is HandbookBlock.Subheading -> {
                nextY += 3
                add(SubheadingElement(block.text, width), 3)
            }

            is HandbookBlock.Paragraph -> add(TextElement(text(block.text, width), navigator), 6)

            is HandbookBlock.Steps -> addSteps(block)

            is HandbookBlock.Bullets -> addListItems(block.items, BULLET_INDENTATION, isNumbered = false)

            is HandbookBlock.Callout -> addCallout(block)

            is HandbookBlock.Table -> addTable(block)

            is HandbookBlock.Ports -> addPorts(block)

            is HandbookBlock.ModelFigureRef -> {
                val scene = Handbook3DScenes.resolve(block.id)
                val state = viewportStates.getOrPut("${page.id}:$index") { ModelViewportState(scene) }
                addFigure(ModelElement(scene, state, width), block.caption)
            }

            is HandbookBlock.SchematicFigureRef -> {
                addFigure(SchematicElement(HandbookDiagrams.resolveSchematic(block.id), width), block.caption)
            }

            is HandbookBlock.PlotFigureRef -> {
                addFigure(PlotElement(HandbookDiagrams.resolvePlot(block.id), width), block.caption)
            }

            is HandbookBlock.ProcessChart -> addProcessChart(page, block)

            is HandbookBlock.ItemRow -> addItems(page, block)

            is HandbookBlock.RelatedLinks -> addRelated(block)
        }
    }

    private fun addSteps(block: HandbookBlock.Steps) {
        if (block.title != null) {
            add(TextElement(text("**${block.title}**", width), navigator), 2)
        }

        addListItems(block.items, STEP_INDENTATION, isNumbered = true)
    }

    private fun addListItems(items: List<String>, indentation: Int, isNumbered: Boolean) {
        items.forEachIndexed { index, item ->
            val number = if (isNumbered) {
                index + 1
            }
            else {
                null
            }

            add(ListItemElement(number, text(item, width - indentation), indentation, navigator), 3)
        }

        nextY += 4
    }

    private fun addCallout(block: HandbookBlock.Callout) {
        val textWidth = width - CalloutElement.LEFT - CalloutElement.RIGHT
        val label = Component.literal(block.kind.label).withStyle(ChatFormatting.BOLD)
        val labelWidth = font.width(label) + 4

        add(
            CalloutElement(
                block.kind,
                label,
                labelWidth,
                text("**${block.title}**", textWidth - labelWidth),
                text(block.text, textWidth),
                width,
                navigator
            ),
            7
        )
    }

    private fun widestLabel(labels: List<String>, scale: Float) =
        (labels.maxOf { font.width(HandbookValues.resolve(it)) } * scale).toInt()

    private fun addTable(block: HandbookBlock.Table) {
        val padding = 2 * GridElement.CELL_PADDING + 2
        val labels = block.rows.map { InlineTextParser.stripMarkup(it.label) }
        val widest = widestLabel(labels, HandbookTextStyle.TableLabel.scale)
        val labelWidth = (widest + padding).coerceIn(width / 4, width / 2)

        val rows = block.rows.map { row ->
            val note = if (row.note.isEmpty()) {
                null
            }
            else {
                text(row.note, width - labelWidth - padding, HandbookTextStyle.TableNote)
            }

            TableRowLayout(
                text(row.label, labelWidth - padding + 2, HandbookTextStyle.TableLabel),
                text(row.value, width - labelWidth - padding, HandbookTextStyle.TableValue),
                note
            )
        }

        add(TableElement(block.title, width, labelWidth, rows, navigator), 7)
    }

    private fun addPorts(block: HandbookBlock.Ports) {
        val padding = 2 * GridElement.CELL_PADDING + 2
        val widest = widestLabel(block.ports.map { it.sideLabel }, HandbookTextStyle.TableLabel.scale)
        val sideWidth = (widest + padding).coerceIn(width / 6, width / 3)
        val chipWidth = widestLabel(HandbookDomain.values().map { it.label }, PortsElement.CHIP_SCALE) + 8
        val textWidth = width - sideWidth - chipWidth - 3 * GridElement.CELL_PADDING - 2

        val rows = block.ports.map { port ->
            PortRowLayout(
                text(port.sideLabel, sideWidth - padding + 2, HandbookTextStyle.TableLabel),
                port,
                text(port.text, textWidth, HandbookTextStyle.TableValue)
            )
        }

        val title = block.title ?: HandbookText.translate("connections")
        add(PortsElement(title, width, sideWidth, chipWidth, rows, navigator), 7)
    }

    private fun addFigure(element: HandbookElement, caption: String) {
        if (caption.isEmpty()) {
            add(element, 7)
            return
        }

        add(element, 3)
        add(TextElement(text(caption, width, HandbookTextStyle.Caption), navigator), 6)
    }

    private fun addProcessChart(page: HandbookPage, block: HandbookBlock.ProcessChart) {
        val level = Minecraft.getInstance().level
            ?: return

        val product = block.fluidId?.let(HandbookRepository::resolveFluid)?.let(ProcessMaterial::OfFluid)
            ?: block.itemId?.let(HandbookRepository::resolveItem)?.let(ProcessMaterial::OfItem)
            ?: return

        val machines = page.itemIds.mapNotNull(HandbookRepository::resolveItem).toSet()

        val startItems = block.startItemIds
            .mapNotNull(HandbookRepository::resolveItem)
            .map(ProcessMaterial::OfItem)

        val startFluids = block.startFluidIds
            .mapNotNull(HandbookRepository::resolveFluid)
            .map(ProcessMaterial::OfFluid)

        val startMaterials = (startItems + startFluids).toSet()

        val chain = ProcessCatalog.findChain(level, product, startMaterials, machines)
            ?: return

        addFigure(ProcessChartElement(font, chain, page, width, navigator), block.caption)
    }

    private fun addItems(page: HandbookPage, block: HandbookBlock.ItemRow) {
        val chips = block.itemIds.mapNotNull { itemId ->
            val stack = HandbookRepository.resolveItemStack(itemId)

            if (stack.isEmpty) {
                return@mapNotNull null
            }

            val target = HandbookRepository.pageForItemId(itemId)

            when {
                target != null && target != page -> Chip(
                    stack.hoverName.string,
                    stack,
                    listOf(stack.hoverName, hint(HandbookText.component("open_page", target.title))),
                    true
                ) { navigator.openPage(target.id) }

                HandbookJeiBridge.isJeiLoaded -> Chip(
                    stack.hoverName.string,
                    stack,
                    listOf(stack.hoverName, hint(HandbookText.component("show_recipes"))),
                    false
                ) { navigator.showRecipes(stack) }

                else -> Chip(stack.hoverName.string, stack, listOf(stack.hoverName), false, null)
            }
        }

        if (chips.isNotEmpty()) {
            add(ChipRowElement.place(font, block.title, chips, ITEM_CHIP_HEIGHT, width), 7)
        }
    }

    private fun hint(component: Component) = component.copy().withStyle(ChatFormatting.GRAY)

    private fun addRelated(block: HandbookBlock.RelatedLinks) {
        val chips = block.pageIds.mapNotNull { document.pagesById[it] }.map { page ->
            Chip(
                page.title,
                ItemStack.EMPTY,
                listOf(HandbookText.component("open_page", page.title)),
                true
            ) { navigator.openPage(page.id) }
        }

        if (chips.isNotEmpty()) {
            nextY += 2
            val title = HandbookText.translate("see_also")
            add(ChipRowElement.place(font, title, chips, PAGE_CHIP_HEIGHT, width), 6)
        }
    }

    companion object {
        private const val STEP_INDENTATION = 15
        private const val BULLET_INDENTATION = 10
        private const val ITEM_CHIP_HEIGHT = 22
        private const val PAGE_CHIP_HEIGHT = 15
    }
}
