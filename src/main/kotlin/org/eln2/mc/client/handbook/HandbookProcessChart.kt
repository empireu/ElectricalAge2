package org.eln2.mc.client.handbook

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import org.eln2.mc.client.recipes.DescribedProcess
import org.eln2.mc.client.recipes.PageContent
import org.eln2.mc.client.recipes.PageIngredient
import org.eln2.mc.client.recipes.ProcessChain
import org.eln2.mc.client.recipes.ProcessMaterial
import kotlin.math.max
import kotlin.math.min

private typealias ChartNode = ProcessChain.Node<ProcessMaterial, DescribedProcess>
private typealias ChartLink = ProcessChain.Link<ProcessMaterial, DescribedProcess>
private typealias ChartPlace = ProcessChain.Place<ProcessMaterial, DescribedProcess>

/**
 * Draws the processes that lead to a product as cards, with the raw materials at the top and the product at the bottom.
 * */
class ProcessChartElement private constructor(
    private val cards: List<Card>,
    private val arrows: List<Arrow>,
    private val product: ProcessMaterial,
    private val width: Int,
    private val navigator: HandbookNavigator,
    height: Int
) : HandbookElement(height) {
    private class Line(val material: ProcessMaterial, val text: String, val color: Int, val note: Component?)

    private class Card(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val machine: ItemStack,
        val title: List<String>,
        val titleScale: Float,
        val inputs: List<Line>,
        val outputs: List<Line>,
        val target: HandbookPage?
    ) {
        val inputsY get() = y + CARD_PADDING + headerHeight(width, title.size) + 2
        val outputsY get() = y + height - CARD_PADDING - outputs.size * LINE_HEIGHT + 1

        fun lineAt(mouseX: Double, mouseY: Double): Line? {
            if (mouseX < x || mouseX >= x + width) {
                return null
            }

            return inputs.getOrNull(Math.floorDiv((mouseY - inputsY).toInt(), LINE_HEIGHT))
                ?: outputs.getOrNull(Math.floorDiv((mouseY - outputsY).toInt(), LINE_HEIGHT))
        }

        fun isMachineAt(mouseX: Double, mouseY: Double) =
            mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < inputsY - 1
    }

    private class Arrow(val material: ProcessMaterial, val points: List<Pair<Float, Float>>) {
        val portX get() = points.last().first.toInt() - PORT_SIZE / 2
        val portY get() = points.last().second.toInt()

        fun isPortAt(mouseX: Double, mouseY: Double) =
            mouseX >= portX && mouseX < portX + PORT_SIZE && mouseY >= portY && mouseY < portY + PORT_SIZE
    }

    override fun render(context: HandbookRenderContext, x: Int, y: Int) {
        val graphics = context.graphics

        HandbookDiagramRenderer.renderFrame(
            graphics,
            context.font,
            HandbookText.component("chain.title", product.name).string,
            "",
            x,
            y,
            width,
            height,
            HandbookTheme.SCHEMATIC_BG
        )

        arrows.forEach { arrow ->
            val color = domainOf(arrow.material).color
            val points = arrow.points.map { (pointX, pointY) -> x + pointX to y + pointY }

            points.zipWithNext { (startX, startY), (endX, endY) ->
                HandbookGraphics.drawLine(graphics, startX, startY, endX, endY, LINE_THICKNESS, color)
            }
        }

        cards.forEach { renderCard(context, it, x, y) }
        arrows.forEach { renderPort(context, it, x, y) }
    }

    private fun renderCard(context: HandbookRenderContext, card: Card, x: Int, y: Int) {
        val graphics = context.graphics
        val font = context.font
        val cardX = x + card.x
        val mouseX = (context.mouseX - x).toDouble()
        val mouseY = (context.mouseY - y).toDouble()
        val isMachineHovered = card.isMachineAt(mouseX, mouseY)

        HandbookGraphics.drawFramedBox(
            graphics,
            cardX,
            y + card.y,
            card.width,
            card.height,
            if (isMachineHovered) {
                HandbookTheme.ACCENT_SOFT
            }
            else {
                HandbookTheme.PAPER_CARD
            },
            HandbookTheme.PAPER_RULE_STRONG
        )

        graphics.fill(
            cardX + 1,
            y + card.outputsY - 2,
            cardX + card.width - 1,
            y + card.y + card.height - 1,
            HandbookTheme.PAPER_BAND
        )

        graphics.renderFakeItem(card.machine, cardX + CARD_PADDING, y + card.y + CARD_PADDING)

        val titleHeight = card.title.size * TITLE_LINE_HEIGHT
        val titleX = cardX + CARD_PADDING + titleOffset(card.width)
        val titleY = y + card.y + CARD_PADDING + 1 + if (isNarrow(card.width)) {
            ICON_SIZE
        }
        else {
            max(0, ICON_SIZE - titleHeight) / 2
        }

        card.title.forEachIndexed { index, line ->
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                line,
                titleX.toFloat(),
                (titleY + index * TITLE_LINE_HEIGHT).toFloat(),
                card.titleScale,
                if (card.target != null) {
                    HandbookTheme.ACCENT_HOVER
                }
                else {
                    HandbookTheme.INK_PRIMARY
                }
            )
        }

        renderLines(context, card.inputs, cardX + CARD_PADDING, y + card.inputsY)
        renderLines(context, card.outputs, cardX + CARD_PADDING, y + card.outputsY)

        if (isMachineHovered) {
            context.tooltip = listOfNotNull(
                card.machine.hoverName,
                when {
                    card.target != null -> hint(HandbookText.component("open_page", card.target.title))
                    HandbookJeiBridge.isJeiLoaded -> hint(HandbookText.component("show_recipes"))
                    else -> null
                }
            )
        }
        else {
            card.lineAt(mouseX, mouseY)?.let { context.tooltip = tooltipOf(it.material, it.note) }
        }
    }

    private fun renderLines(context: HandbookRenderContext, lines: List<Line>, x: Int, y: Int) {
        lines.forEachIndexed { index, line ->
            val lineY = y + index * LINE_HEIGHT

            drawMaterial(context.graphics, line.material, x, lineY)

            HandbookGraphics.drawScaledText(
                context.graphics,
                context.font,
                line.text,
                (x + MATERIAL_SIZE + 3).toFloat(),
                lineY + 1.5f,
                TEXT_SCALE,
                line.color
            )
        }
    }

    private fun renderPort(context: HandbookRenderContext, arrow: Arrow, x: Int, y: Int) {
        val portX = x + arrow.portX
        val portY = y + arrow.portY
        val domain = domainOf(arrow.material)

        HandbookGraphics.drawArrowHead(
            context.graphics,
            portX + PORT_SIZE * 0.5f,
            portY + 0.5f,
            portX + PORT_SIZE * 0.5f,
            portY - 6.0f,
            5.0f,
            domain.color
        )

        HandbookGraphics.drawFramedBox(
            context.graphics, portX, portY, PORT_SIZE, PORT_SIZE, domain.softFill, domain.color
        )

        drawMaterial(context.graphics, arrow.material, portX + 2, portY + 2)

        if (arrow.isPortAt((context.mouseX - x).toDouble(), (context.mouseY - y).toDouble())) {
            context.tooltip = tooltipOf(arrow.material, null)
        }
    }

    private fun tooltipOf(material: ProcessMaterial, note: Component?) = listOfNotNull(
        Component.literal(material.name),
        note?.let(::hint),
        if (HandbookJeiBridge.isJeiLoaded) {
            hint(HandbookText.component("show_recipes"))
        }
        else {
            null
        }
    )

    private fun hint(component: Component): Component = component.copy().withStyle(ChatFormatting.GRAY)

    override fun mouseClicked(x: Double, y: Double): Boolean {
        val material = arrows.firstOrNull { it.isPortAt(x, y) }?.material
            ?: cards.firstNotNullOfOrNull { it.lineAt(x, y) }?.material

        if (material != null) {
            showRecipes(material)
            return true
        }

        val card = cards.firstOrNull { it.isMachineAt(x, y) }
            ?: return false

        if (card.target != null) {
            HandbookText.playClickSound()
            navigator.openPage(card.target.id)
        }
        else {
            showRecipes(ProcessMaterial.OfItem(card.machine.item))
        }

        return true
    }

    private fun showRecipes(material: ProcessMaterial) {
        if (!HandbookJeiBridge.isJeiLoaded) {
            return
        }

        HandbookText.playClickSound()

        when (material) {
            is ProcessMaterial.OfItem -> navigator.showRecipes(ItemStack(material.item))
            is ProcessMaterial.OfFluid -> navigator.showRecipes(material.fluid)
        }
    }

    private class Layout(
        private val font: Font,
        private val chain: ProcessChain<ProcessMaterial, DescribedProcess>,
        private val page: HandbookPage,
        private val width: Int
    ) {
        private class Span(val x: Int, val width: Int) {
            fun at(index: Int, count: Int) = x + width * (index + 1.0f) / (count + 1.0f)

            val center get() = x + width * 0.5f
        }

        private val spans = HashMap<ChartPlace, Span>()
        private val arrowPoints = chain.links.associateWith { ArrayList<Pair<Float, Float>>() }
        private val cards = ArrayList<Card>()

        private fun placeRow(row: List<ChartPlace>) {
            val nodeCount = row.count { it is ChartNode }
            val passageCount = row.size - nodeCount
            val freeWidth = width - 2 * MARGIN - (row.size - 1) * CARD_GAP - passageCount * PASSAGE_WIDTH
            val cardWidth = min(CARD_WIDTH, freeWidth / max(1, nodeCount))
            val rowWidth = nodeCount * cardWidth + passageCount * PASSAGE_WIDTH + (row.size - 1) * CARD_GAP

            var x = (width - rowWidth) / 2

            for (place in row) {
                val placeWidth = when (place) {
                    is ProcessChain.Node -> cardWidth
                    is ProcessChain.Passage -> PASSAGE_WIDTH
                }

                spans[place] = Span(x, placeWidth)
                x += placeWidth + CARD_GAP
            }
        }

        private fun line(material: ProcessMaterial, cardWidth: Int, color: Int, note: Component?): Line {
            val textWidth = (cardWidth - 2 * CARD_PADDING - MATERIAL_SIZE - 3) / TEXT_SCALE

            return Line(material, HandbookText.trimToWidth(font, material.name, textWidth.toInt()), color, note)
        }

        private fun catalystLine(slot: PageContent.Slot, machine: Item, cardWidth: Int): Line? {
            val material = when (val ingredient = slot.ingredient) {
                is PageIngredient.Items -> ProcessMaterial.OfItem(ingredient.alternatives.first().item)
                is PageIngredient.Fluid -> ProcessMaterial.OfFluid(ingredient.stack.fluid)
            }

            if (material == ProcessMaterial.OfItem(machine)) {
                return null
            }

            return line(material, cardWidth, HandbookTheme.INK_MUTED, slot.note)
        }

        private fun createCard(node: ChartNode, y: Int): Card {
            val span = spans.getValue(node)
            val machine = ItemStack(node.process.machine)
            val titleWidth = span.width - 2 * CARD_PADDING - titleOffset(span.width)
            val longestWord = machine.hoverName.string.split(' ').maxOf(font::width)
            val titleScale = min(TITLE_SCALE, titleWidth.toFloat() / (longestWord + 1))

            val title = font.splitter
                .splitLines(machine.hoverName.string, (titleWidth / titleScale).toInt(), Style.EMPTY)
                .map { it.string.trim() }

            val inputs = node.rawInputs.map { line(it, span.width, HandbookTheme.INK_PRIMARY, null) } +
                node.process.catalysts
                    .mapNotNull { catalystLine(it, node.process.machine, span.width) }
                    .distinctBy { it.material }

            val outputs = node.outputs.map { material ->
                if (material in node.usedOutputs) {
                    line(material, span.width, HandbookTheme.INK_PRIMARY, null)
                }
                else {
                    line(material, span.width, HandbookTheme.INK_MUTED, HandbookText.component("chain.by_product"))
                }
            }

            val height = 2 * CARD_PADDING +
                headerHeight(span.width, title.size) + 2 +
                (inputs.size + outputs.size) * LINE_HEIGHT + 3

            return Card(
                span.x,
                y,
                span.width,
                height,
                machine,
                title,
                titleScale,
                inputs,
                outputs,
                HandbookRepository.pageForItem(node.process.machine)?.takeIf { it.id != page.id }
            )
        }

        private class Crossing(val link: ChartLink, val startX: Float, val endX: Float)

        private fun crossingsBelow(row: List<ChartPlace>): List<Crossing> {
            val steps = chain.links.flatMap { link ->
                link.places.zipWithNext().filter { it.first in row }.map { link to it }
            }

            val crossings = steps.map { (link, step) ->
                val (source, target) = step

                val startX = if (source is ProcessChain.Node) {
                    val materials = steps.filter { it.second.first === source }
                        .sortedBy { spans.getValue(it.second.second).center }
                        .map { it.first.material }
                        .distinct()

                    spans.getValue(source).at(materials.indexOf(link.material), materials.size)
                }
                else {
                    spans.getValue(source).center
                }

                Triple(link, startX, target)
            }

            return crossings.map { (link, startX, target) ->
                val endX = if (target is ProcessChain.Node) {
                    val entering = chain.links.filter { it.target === target }
                        .sortedBy { spans.getValue(it.places[it.places.size - 2]).center }

                    spans.getValue(target).at(entering.indexOf(link), entering.size)
                }
                else {
                    spans.getValue(target).center
                }

                Crossing(link, startX, endX)
            }
        }

        /**
         * Gives each horizontal piece a height of its own, unless it belongs to the same material from the same machine.
         * */
        private fun assignTracks(crossings: List<Crossing>): Map<Crossing, Int> {
            val tracks = ArrayList<ArrayList<Crossing>>()

            fun overlaps(first: Crossing, second: Crossing) =
                (first.link.source !== second.link.source || first.link.material != second.link.material) &&
                    min(first.startX, first.endX) - TRACK_SPACING < max(second.startX, second.endX) &&
                    min(second.startX, second.endX) - TRACK_SPACING < max(first.startX, first.endX)

            return crossings.filter { it.startX != it.endX }.associateWith { crossing ->
                val free = tracks.indexOfFirst { track -> track.none { overlaps(it, crossing) } }

                if (free == -1) {
                    tracks.add(arrayListOf(crossing))
                    tracks.lastIndex
                }
                else {
                    tracks[free].add(crossing)
                    free
                }
            }
        }

        fun create(navigator: HandbookNavigator): ProcessChartElement {
            chain.rows.forEach(::placeRow)

            var y = HandbookDiagramRenderer.HEADER_HEIGHT + MARGIN

            chain.rows.forEachIndexed { index, row ->
                val rowCards = row.filterIsInstance<ChartNode>().map { createCard(it, y) }
                val rowBottom = y + rowCards.maxOf { it.height }

                cards.addAll(rowCards)

                row.filterIsInstance<ChartNode>().zip(rowCards).forEach { (node, card) ->
                    chain.links.filter { it.source === node }.forEach { link ->
                        arrowPoints.getValue(link).add(0.0f to (card.y + card.height).toFloat())
                    }
                }

                if (index == chain.rows.lastIndex) {
                    y = rowBottom + MARGIN
                    return@forEachIndexed
                }

                val crossings = crossingsBelow(row)
                val tracks = assignTracks(crossings)
                val trackCount = (tracks.values.maxOrNull() ?: -1) + 1
                val portY = rowBottom + ROW_GAP + trackCount * TRACK_SPACING

                for (crossing in crossings) {
                    val points = arrowPoints.getValue(crossing.link)
                    val track = tracks[crossing]

                    if (points.size == 1) {
                        points[0] = crossing.startX to points[0].second
                    }

                    if (track != null) {
                        val trackY = (rowBottom + TRACK_SPACING + track * TRACK_SPACING).toFloat()
                        points.add(crossing.startX to trackY)
                        points.add(crossing.endX to trackY)
                    }

                    points.add(crossing.endX to portY.toFloat())
                }

                y = portY + PORT_SIZE - 1
            }

            val arrows = chain.links.map { Arrow(it.material, arrowPoints.getValue(it)) }

            return ProcessChartElement(cards, arrows, chain.product, width, navigator, y)
        }
    }

    companion object {
        private const val MARGIN = 7
        private const val CARD_WIDTH = 134
        private const val NARROW_CARD_WIDTH = 96
        private const val CARD_GAP = 8
        private const val CARD_PADDING = 4
        private const val PASSAGE_WIDTH = 4
        private const val ICON_SIZE = 16
        private const val MATERIAL_SIZE = 8
        private const val PORT_SIZE = 12
        private const val LINE_HEIGHT = 10
        private const val TITLE_LINE_HEIGHT = 8
        private const val TITLE_SCALE = 0.8f
        private const val TEXT_SCALE = 0.72f
        private const val ROW_GAP = 12
        private const val TRACK_SPACING = 5
        private const val LINE_THICKNESS = 1.4f
        private const val OPAQUE = 0xFF shl 24

        operator fun invoke(
            font: Font,
            chain: ProcessChain<ProcessMaterial, DescribedProcess>,
            page: HandbookPage,
            width: Int,
            navigator: HandbookNavigator
        ) = Layout(font, chain, page, width).create(navigator)

        /**
         * Narrow cards have their title below the icon.
         * */
        private fun isNarrow(cardWidth: Int) = cardWidth < NARROW_CARD_WIDTH

        private fun titleOffset(cardWidth: Int) = if (isNarrow(cardWidth)) {
            0
        }
        else {
            ICON_SIZE + 3
        }

        private fun headerHeight(cardWidth: Int, titleLines: Int) = if (isNarrow(cardWidth)) {
            ICON_SIZE + titleLines * TITLE_LINE_HEIGHT
        }
        else {
            max(ICON_SIZE, titleLines * TITLE_LINE_HEIGHT)
        }

        private fun domainOf(material: ProcessMaterial) = when (material) {
            is ProcessMaterial.OfItem -> HandbookDomain.Item
            is ProcessMaterial.OfFluid -> HandbookDomain.Fluid
        }

        private fun drawMaterial(graphics: GuiGraphics, material: ProcessMaterial, x: Int, y: Int) {
            when (material) {
                is ProcessMaterial.OfItem -> HandbookGraphics.drawScaledItem(
                    graphics, ItemStack(material.item), x.toFloat(), y.toFloat(), MATERIAL_SIZE / 16.0f
                )

                is ProcessMaterial.OfFluid -> HandbookGraphics.drawFramedBox(
                    graphics,
                    x,
                    y,
                    MATERIAL_SIZE,
                    MATERIAL_SIZE,
                    IClientFluidTypeExtensions.of(material.fluid).tintColor or OPAQUE,
                    HandbookDomain.Fluid.color
                )
            }
        }
    }
}
