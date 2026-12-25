package org.eln2.mc.client.handbook

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

object HandbookDiagramRenderer {
    private const val HEADER_HEIGHT = 14
    private const val LEGEND_HEIGHT = 12
    private const val LABEL_SCALE = 0.7f
    private const val LABEL_ROW_HEIGHT = 8
    private const val AXIS_TICKS = 4
    private const val TICK_TOLERANCE = 1e-9

    private const val NODE_ICON_SCALE = 0.7f
    private const val NODE_ICON_SIZE = 12
    private const val NODE_TITLE_HEIGHT = 8
    private const val NODE_LINE_HEIGHT = 7
    private const val NODE_TITLE_SCALE = 0.78f
    private const val NODE_TEXT_SCALE = 0.68f
    private const val NODE_MINIMUM_SCALE = 0.5f

    private const val BAR_TEXT_SCALE = 0.76f

    private fun renderFrame(
        graphics: GuiGraphics,
        font: Font,
        title: String,
        note: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        fillColor: Int
    ) {
        HandbookGraphics.drawFramedBox(graphics, x, y, width, height, fillColor, HandbookTheme.PAPER_RULE_STRONG)
        graphics.fill(x + 1, y + 1, x + width - 1, y + HEADER_HEIGHT, HandbookTheme.PAPER_BAND)
        graphics.fill(x + 1, y + HEADER_HEIGHT, x + width - 1, y + HEADER_HEIGHT + 1, HandbookTheme.PAPER_RULE)
        HandbookGraphics.drawScaledText(graphics, font, title, x + 6.0f, y + 4.0f, 0.8f, HandbookTheme.INK_PRIMARY)

        if (note.isNotEmpty()) {
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                note,
                x + width - 6 - font.width(note) * LABEL_SCALE,
                y + 4.5f,
                LABEL_SCALE,
                HandbookTheme.INK_MUTED
            )
        }
    }

    fun renderSchematic(context: HandbookRenderContext, schematic: HandbookSchematic, x: Int, y: Int, width: Int) {
        val graphics = context.graphics
        val font = context.font
        val height = schematic.height

        val legendHeight = if (schematic.legendDomains.isEmpty()) {
            0
        }
        else {
            LEGEND_HEIGHT
        }

        renderFrame(graphics, font, schematic.title, "", x, y, width, height, HandbookTheme.SCHEMATIC_BG)

        val canvasX = x + 6
        val canvasY = y + HEADER_HEIGHT + 5
        val canvasWidth = max(40, width - 12)
        val canvasHeight = max(30, height - HEADER_HEIGHT - legendHeight - 10)

        fun toScreenX(percent: Float) = canvasX + percent / 100.0f * canvasWidth

        fun toScreenY(percent: Float) = canvasY + percent / 100.0f * canvasHeight

        for (edge in schematic.edges) {
            renderEdge(graphics, edge, edge.points.map { toScreenX(it.first) to toScreenY(it.second) })
        }

        for (node in schematic.nodes) {
            val left = toScreenX(node.x).toInt()
            val top = toScreenY(node.y).toInt()

            renderNode(
                graphics,
                font,
                node,
                left,
                top,
                toScreenX(node.x + node.width).toInt() - left,
                toScreenY(node.y + node.height).toInt() - top
            )
        }

        for (edge in schematic.edges) {
            if (edge.label.isEmpty()) {
                continue
            }

            val middle = edge.points.size / 2
            val centerX = edge.labelX ?: ((edge.points[middle - 1].first + edge.points[middle].first) * 0.5f)
            val centerY = edge.labelY ?: ((edge.points[middle - 1].second + edge.points[middle].second) * 0.5f)
            val labelWidth = (font.width(edge.label) * LABEL_SCALE).toInt() + 6
            val preferredX = (toScreenX(centerX) - labelWidth * 0.5f).toInt()
            val labelX = max(x + 2, min(preferredX, x + width - labelWidth - 2))
            val labelY = (toScreenY(centerY) - 5.0f).toInt()

            HandbookGraphics.drawFramedBox(
                graphics,
                labelX,
                labelY,
                labelWidth,
                10,
                HandbookTheme.SCHEMATIC_BG,
                HandbookTheme.PAPER_RULE
            )
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                edge.label,
                labelX + labelWidth * 0.5f,
                labelY + 2.5f,
                LABEL_SCALE,
                edge.domain.color,
                centered = true
            )
        }

        if (schematic.legendDomains.isNotEmpty()) {
            val entries = schematic.legendDomains.map { it.label to it.color }
            renderLegend(graphics, font, entries, x, y + height - LEGEND_HEIGHT - 1, width)
        }
    }

    private fun renderEdge(graphics: GuiGraphics, edge: SchematicEdge, points: List<Pair<Float, Float>>) {
        val color = edge.domain.color

        points.zipWithNext { (startX, startY), (endX, endY) ->
            if (edge.dashed) {
                HandbookGraphics.drawDashedLine(graphics, startX, startY, endX, endY, 1.4f, 4.0f, 3.0f, color)
            }
            else {
                HandbookGraphics.drawLine(graphics, startX, startY, endX, endY, 1.6f, color)
            }
        }

        if (edge.arrowEnd) {
            val (fromX, fromY) = points[points.size - 2]
            val (tipX, tipY) = points.last()
            HandbookGraphics.drawArrowHead(graphics, tipX, tipY, fromX, fromY, 6.0f, color)
        }
    }

    private fun renderNode(
        graphics: GuiGraphics,
        font: Font,
        node: SchematicNode,
        x: Int,
        y: Int,
        width: Int,
        height: Int
    ) {
        HandbookGraphics.drawFramedBox(graphics, x, y, width, height, node.domain.softFill, node.domain.color)
        graphics.fill(x + 1, y + 1, x + width - 1, y + 3, node.domain.color)

        val textWidth = width - 6
        val lines = font.splitter
            .splitLines(node.subtitle, (textWidth / NODE_TEXT_SCALE).toInt(), Style.EMPTY)
            .map { it.string.trim() }

        val textHeight = NODE_TITLE_HEIGHT + lines.size * NODE_LINE_HEIGHT
        val icon = node.itemId?.let(HandbookRepository::resolveItemStack) ?: ItemStack.EMPTY
        val hasIcon = !icon.isEmpty && height - 5 >= NODE_ICON_SIZE + textHeight

        val contentHeight = if (hasIcon) {
            NODE_ICON_SIZE + textHeight
        }
        else {
            textHeight
        }

        val centerX = x + width * 0.5f
        var lineY = y + 3 + (height - 3 - contentHeight) * 0.5f

        if (hasIcon) {
            HandbookGraphics.drawScaledItem(
                graphics,
                icon,
                centerX - 8.0f * NODE_ICON_SCALE,
                lineY,
                NODE_ICON_SCALE
            )
            lineY += NODE_ICON_SIZE
        }

        val titleScale = min(NODE_TITLE_SCALE, textWidth.toFloat() / max(1, font.width(node.title)))

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            node.title,
            centerX,
            lineY + 1.0f,
            max(NODE_MINIMUM_SCALE, titleScale),
            HandbookTheme.INK_PRIMARY,
            centered = true
        )
        lineY += NODE_TITLE_HEIGHT

        for (line in lines) {
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                line,
                centerX,
                lineY + 1.0f,
                NODE_TEXT_SCALE,
                HandbookTheme.INK_SECONDARY,
                centered = true
            )
            lineY += NODE_LINE_HEIGHT
        }
    }

    private fun renderLegend(
        graphics: GuiGraphics,
        font: Font,
        entries: List<Pair<String, Int>>,
        x: Int,
        y: Int,
        width: Int
    ) {
        graphics.fill(x + 1, y, x + width - 1, y + LEGEND_HEIGHT, HandbookTheme.PAPER_BAND)
        graphics.fill(x + 1, y, x + width - 1, y + 1, HandbookTheme.PAPER_RULE)

        var cursorX = x + 6

        for ((label, color) in entries) {
            graphics.fill(cursorX, y + 5, cursorX + 8, y + 8, color)
            cursorX += 11
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                label,
                cursorX.toFloat(),
                y + 3.5f,
                LABEL_SCALE,
                HandbookTheme.INK_SECONDARY
            )
            cursorX += (font.width(label) * LABEL_SCALE).toInt() + 10
        }
    }

    fun renderPlot(context: HandbookRenderContext, plot: HandbookPlot, x: Int, y: Int, width: Int) {
        when (plot) {
            is HandbookPlot.LinePlot -> renderLinePlot(context, plot, x, y, width)
            is HandbookPlot.BarPlot -> renderBarPlot(context, plot, x, y, width)
        }
    }

    private class PlacedLabel(val text: String, val x: Float, val row: Int, val color: Int, val lineX: Float?)

    private fun placeLabels(
        font: Font,
        plot: HandbookPlot.LinePlot,
        right: Int,
        mapX: (Double) -> Float
    ): List<PlacedLabel> {
        val rows = ArrayList<ArrayList<ClosedFloatingPointRange<Float>>>()
        val labels = ArrayList<PlacedLabel>()

        fun place(text: String, preferredX: Float, color: Int, lineX: Float?) {
            val textWidth = font.width(text) * LABEL_SCALE
            val labelX = min(preferredX, right - textWidth)
            val range = labelX - 3.0f..labelX + textWidth + 3.0f

            var row = rows.indexOfFirst { taken ->
                taken.none { it.start < range.endInclusive && range.start < it.endInclusive }
            }

            if (row == -1) {
                row = rows.size
                rows.add(ArrayList())
            }

            rows[row].add(range)
            labels.add(PlacedLabel(text, labelX, row, color, lineX))
        }

        for (marker in plot.markers.sortedByDescending { it.value }) {
            val lineX = mapX(marker.value)
            val textWidth = font.width(marker.label) * LABEL_SCALE

            val labelX = if (lineX + 2.0f + textWidth > right) {
                lineX - 2.0f - textWidth
            }
            else {
                lineX + 2.0f
            }

            place(marker.label, labelX, marker.color, lineX)
        }

        for (band in plot.bands) {
            val center = (mapX(band.startX) + mapX(band.endX)) * 0.5f
            place(band.label, center - font.width(band.label) * LABEL_SCALE * 0.5f, HandbookTheme.INK_SECONDARY, null)
        }

        return labels
    }

    private fun ticks(start: Double, end: Double): List<Double> {
        val roughStep = (end - start) / AXIS_TICKS
        val magnitude = 10.0.pow(floor(log10(roughStep)))
        val ratio = roughStep / magnitude

        val step = magnitude * when {
            ratio < 1.5 -> 1.0
            ratio < 3.5 -> 2.0
            ratio < 7.5 -> 5.0
            else -> 10.0
        }

        val first = ceil(start / step - TICK_TOLERANCE).toInt()
        val last = floor(end / step + TICK_TOLERANCE).toInt()

        return (first..last).map { it * step }
    }

    private fun formatNumber(value: Double): String {
        if (abs(value - value.roundToInt()) < 0.005) {
            return "${value.roundToInt()}"
        }

        return String.format(Locale.ROOT, "%.2f", value).trimEnd('0')
    }

    private fun renderLinePlot(
        context: HandbookRenderContext,
        plot: HandbookPlot.LinePlot,
        x: Int,
        y: Int,
        width: Int
    ) {
        val graphics = context.graphics
        val font = context.font
        val height = plot.height
        val legend = plot.series.map { it.label to it.color }

        renderFrame(graphics, font, plot.title, plot.yLabel, x, y, width, height, HandbookTheme.PAPER_CARD)
        renderLegend(graphics, font, legend, x, y + height - LEGEND_HEIGHT - 1, width)

        val plotLeft = x + 24
        val plotRight = x + width - 12
        val plotWidth = max(20, plotRight - plotLeft)

        fun mapX(value: Double): Float {
            val fraction = ((value - plot.xMin) / (plot.xMax - plot.xMin)).coerceIn(0.0, 1.0)
            return plotLeft + (fraction * plotWidth).toFloat()
        }

        val labels = placeLabels(font, plot, x + width - 4, ::mapX)
        val labelTop = y + HEADER_HEIGHT + 4
        val plotTop = labelTop + (labels.maxOfOrNull { it.row + 1 } ?: 0) * LABEL_ROW_HEIGHT + 2
        val plotBottom = y + height - LEGEND_HEIGHT - 21
        val plotHeight = max(20, plotBottom - plotTop)

        fun mapY(value: Double): Float {
            val fraction = ((value - plot.yMin) / (plot.yMax - plot.yMin)).coerceIn(0.0, 1.0)
            return plotBottom - (fraction * plotHeight).toFloat()
        }

        graphics.fill(plotLeft, plotTop, plotRight, plotBottom, HandbookTheme.SCHEMATIC_BG)

        for (band in plot.bands) {
            graphics.fill(mapX(band.startX).toInt(), plotTop, mapX(band.endX).toInt(), plotBottom, band.color)
        }

        for (value in ticks(plot.yMin, plot.yMax)) {
            val tickY = mapY(value).toInt()
            val text = formatNumber(value)

            graphics.fill(plotLeft, tickY, plotRight, tickY + 1, HandbookTheme.SCHEMATIC_GRID)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                text,
                plotLeft - 3 - font.width(text) * LABEL_SCALE,
                tickY - 2.5f,
                LABEL_SCALE,
                HandbookTheme.INK_MUTED
            )
        }

        for (value in ticks(plot.xMin, plot.xMax)) {
            val tickX = mapX(value).toInt()

            graphics.fill(tickX, plotTop, tickX + 1, plotBottom, HandbookTheme.SCHEMATIC_GRID)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                formatNumber(value),
                tickX.toFloat(),
                plotBottom + 3.0f,
                LABEL_SCALE,
                HandbookTheme.INK_MUTED,
                centered = true
            )
        }

        for (label in labels) {
            val labelY = (labelTop + label.row * LABEL_ROW_HEIGHT).toFloat()

            if (label.lineX != null) {
                HandbookGraphics.drawDashedLine(
                    graphics,
                    label.lineX,
                    labelY,
                    label.lineX,
                    plotBottom.toFloat(),
                    1.0f,
                    3.0f,
                    2.5f,
                    label.color
                )
            }

            HandbookGraphics.drawScaledText(graphics, font, label.text, label.x, labelY, LABEL_SCALE, label.color)
        }

        for (series in plot.series) {
            series.points.zipWithNext { start, end ->
                val startX = mapX(start.x)
                val startY = mapY(start.y)
                val endX = mapX(end.x)
                val endY = mapY(end.y)

                if (series.dashed) {
                    HandbookGraphics.drawDashedLine(
                        graphics,
                        startX,
                        startY,
                        endX,
                        endY,
                        1.6f,
                        4.0f,
                        2.5f,
                        series.color
                    )
                }
                else {
                    HandbookGraphics.drawLine(graphics, startX, startY, endX, endY, 1.8f, series.color)
                }
            }
        }

        graphics.fill(plotLeft, plotTop, plotLeft + 1, plotBottom + 1, HandbookTheme.INK_SECONDARY)
        graphics.fill(plotLeft, plotBottom, plotRight + 1, plotBottom + 1, HandbookTheme.INK_SECONDARY)
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            plot.xLabel,
            (plotLeft + plotRight) * 0.5f,
            plotBottom + 11.0f,
            LABEL_SCALE,
            HandbookTheme.INK_SECONDARY,
            centered = true
        )

        if (!context.isMouseIn(plotLeft, plotTop, plotWidth, plotHeight)) {
            return
        }

        val hoveredX = plot.xMin + (context.mouseX - plotLeft) / plotWidth.toDouble() * (plot.xMax - plot.xMin)
        val lines = ArrayList<Component>()

        graphics.fill(context.mouseX, plotTop, context.mouseX + 1, plotBottom, HandbookTheme.PAPER_RULE_STRONG)
        lines.add(Component.literal("${hoveredX.roundToInt()} ${plot.xUnit}"))

        for (series in plot.series) {
            val nearest = series.points.minByOrNull { abs(it.x - hoveredX) }
                ?: continue

            HandbookGraphics.drawFilledCircle(graphics, mapX(nearest.x), mapY(nearest.y), 2.5f, series.color)
            lines.add(Component.literal("${series.label}: ${formatNumber(nearest.y)} ${plot.yUnit}".trim()))
        }

        context.tooltip = lines
    }

    private fun renderBarPlot(
        context: HandbookRenderContext,
        plot: HandbookPlot.BarPlot,
        x: Int,
        y: Int,
        width: Int
    ) {
        val graphics = context.graphics
        val font = context.font

        renderFrame(graphics, font, plot.title, plot.axisLabel, x, y, width, plot.height, HandbookTheme.PAPER_CARD)

        if (plot.bars.isEmpty()) {
            return
        }

        val labelWidth = (plot.bars.maxOf { font.width(it.label) } * BAR_TEXT_SCALE).toInt()
        val valueWidth = (plot.bars.maxOf { font.width(it.formattedValue) } * BAR_TEXT_SCALE).toInt()
        val barX = x + 6 + labelWidth + 6
        val barWidth = max(24, x + width - 6 - valueWidth - 5 - barX)
        val top = y + HEADER_HEIGHT + 5
        val rowHeight = max(11, (plot.height - HEADER_HEIGHT - 9) / plot.bars.size)
        val barHeight = max(6, rowHeight - 5)

        plot.bars.forEachIndexed { index, bar ->
            val rowY = top + index * rowHeight
            val fraction = ((bar.value - plot.minValue) / (plot.maxValue - plot.minValue)).coerceIn(0.02, 1.0)
            val textY = rowY + barHeight * 0.5f - 2.5f

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                bar.label,
                x + 6.0f,
                textY,
                BAR_TEXT_SCALE,
                HandbookTheme.INK_PRIMARY
            )
            graphics.fill(barX, rowY, barX + barWidth, rowY + barHeight, HandbookTheme.PAPER_BAND)
            graphics.fill(barX, rowY, barX + (barWidth * fraction).toInt(), rowY + barHeight, bar.color)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                bar.formattedValue,
                barX + barWidth + 5.0f,
                textY,
                BAR_TEXT_SCALE,
                HandbookTheme.INK_SECONDARY
            )
        }
    }
}
