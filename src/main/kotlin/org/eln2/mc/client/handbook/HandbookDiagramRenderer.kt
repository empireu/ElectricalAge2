package org.eln2.mc.client.handbook

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object HandbookDiagramRenderer {
    fun renderSchematic(
        graphics: GuiGraphics,
        font: Font,
        schematic: HandbookSchematic,
        itemLookup: HandbookItemLookup,
        x: Int,
        y: Int,
        width: Int,
        height: Int
    ) {
        HandbookGraphics.drawFramedBox(
            graphics,
            x,
            y,
            width,
            height,
            HandbookTheme.SCHEMATIC_BG,
            HandbookTheme.PAPER_RULE_STRONG
        )

        HandbookGraphics.drawBlueprintGrid(
            graphics,
            x + 1,
            y + 1,
            width - 2,
            height - 2,
            10,
            4,
            HandbookTheme.SCHEMATIC_GRID,
            HandbookTheme.PAPER_RULE
        )

        val headerHeight = 15
        graphics.fill(x + 1, y + 1, x + width - 1, y + headerHeight, HandbookTheme.PAPER_BAND)
        graphics.fill(x + 1, y + headerHeight, x + width - 1, y + headerHeight + 1, HandbookTheme.PAPER_RULE)

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            schematic.title.uppercase(),
            (x + 6).toFloat(),
            (y + 5).toFloat(),
            0.75f,
            HandbookTheme.INK_PRIMARY
        )

        val legendHeight = if (schematic.legendDomains.isNotEmpty()) {
            13
        }
        else {
            0
        }

        val canvasX = x + 6
        val canvasY = y + headerHeight + 5
        val canvasWidth = max(40, width - 12)
        val canvasHeight = max(30, height - headerHeight - legendHeight - 10)

        fun toScreenX(nx: Float): Float = canvasX + (nx / 100.0f) * canvasWidth
        fun toScreenY(ny: Float): Float = canvasY + (ny / 100.0f) * canvasHeight

        for (edge in schematic.edges) {
            if (edge.points.size < 2) {
                continue
            }

            for (index in 0 until edge.points.size - 1) {
                val startX = toScreenX(edge.points[index].first)
                val startY = toScreenY(edge.points[index].second)
                val endX = toScreenX(edge.points[index + 1].first)
                val endY = toScreenY(edge.points[index + 1].second)

                if (edge.dashed) {
                    HandbookGraphics.drawDashedLine(
                        graphics,
                        startX,
                        startY,
                        endX,
                        endY,
                        1.4f,
                        4.0f,
                        3.0f,
                        edge.domain.color
                    )
                }
                else {
                    HandbookGraphics.drawLine(graphics, startX, startY, endX, endY, 1.6f, edge.domain.color)
                }
            }

            if (edge.arrowEnd) {
                val prev = edge.points[edge.points.size - 2]
                val tip = edge.points.last()
                HandbookGraphics.drawArrowHead(
                    graphics,
                    toScreenX(tip.first),
                    toScreenY(tip.second),
                    toScreenX(prev.first),
                    toScreenY(prev.second),
                    5.0f,
                    edge.domain.color
                )
            }
        }

        for (node in schematic.nodes) {
            val nx = toScreenX(node.x).toInt()
            val ny = toScreenY(node.y).toInt()
            val nw = max(24, ((node.width / 100.0f) * canvasWidth).toInt())
            val nh = max(16, ((node.height / 100.0f) * canvasHeight).toInt())

            HandbookGraphics.drawFramedBox(graphics, nx, ny, nw, nh, node.domain.softFill, node.domain.color)
            graphics.fill(nx + 1, ny + 1, nx + nw - 1, ny + 3, node.domain.color)

            val stack = node.itemId?.let { itemLookup.resolveItemStack(it) }
            val hasIcon = stack != null && !stack.isEmpty && nw >= 44 && nh >= 22

            if (hasIcon && stack != null) {
                val pose = graphics.pose()
                pose.pushPose()
                pose.translate((nx + 3).toDouble(), (ny + (nh - 11) / 2.0 + 1.0), 0.0)
                pose.scale(0.68f, 0.68f, 1.0f)
                graphics.renderFakeItem(stack, 0, 0)
                pose.popPose()
            }

            val textAvailW = if (hasIcon) {
                max(16, nw - 18)
            }
            else {
                max(16, nw - 6)
            }

            val textCenterX = if (hasIcon) {
                nx + 15 + (nw - 17) * 0.5f
            }
            else {
                nx + nw * 0.5f
            }

            val titleY = if (node.subtitle.isEmpty()) {
                ny + nh * 0.5f - 2.5f
            }
            else {
                ny + 5.0f
            }

            val rawTitleW = max(1, font.width(node.title))
            val titleScale = min(0.74f, textAvailW.toFloat() / rawTitleW.toFloat()).coerceAtLeast(0.52f)

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                node.title,
                textCenterX,
                titleY,
                titleScale,
                HandbookTheme.INK_PRIMARY,
                centered = true
            )

            if (node.subtitle.isNotEmpty() && nh >= 20) {
                val rawSubW = max(1, font.width(node.subtitle))
                val subScale = min(0.66f, textAvailW.toFloat() / rawSubW.toFloat()).coerceAtLeast(0.48f)

                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    node.subtitle,
                    textCenterX,
                    (ny + nh - 8).toFloat(),
                    subScale,
                    HandbookTheme.INK_SECONDARY,
                    centered = true
                )
            }
        }

        for (edge in schematic.edges) {
            if (edge.points.size < 2 || edge.label.isEmpty()) {
                continue
            }

            val midIndex = edge.points.size / 2
            val defaultX = (edge.points[midIndex - 1].first + edge.points[midIndex].first) * 0.5f
            val defaultY = (edge.points[midIndex - 1].second + edge.points[midIndex].second) * 0.5f
            val lx = toScreenX(edge.labelX ?: defaultX)
            val ly = toScreenY(edge.labelY ?: defaultY)
            val labelW = (font.width(edge.label) * 0.68f).toInt() + 6
            val bx = (lx - labelW * 0.5f).toInt().coerceIn(x + 2, max(x + 2, x + width - labelW - 2))
            val by = (ly - 5.0f).toInt().coerceIn(y + headerHeight + 2, max(y + headerHeight + 2, y + height - legendHeight - 10))

            HandbookGraphics.drawFramedBox(graphics, bx, by, labelW, 9, 0xF2FAF9F5.toInt(), HandbookTheme.PAPER_RULE)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                edge.label,
                bx + labelW * 0.5f,
                (by + 2).toFloat(),
                0.68f,
                edge.domain.color,
                centered = true
            )
        }

        if (schematic.legendDomains.isNotEmpty()) {
            val legendY = y + height - legendHeight
            graphics.fill(x + 1, legendY, x + width - 1, y + height - 1, HandbookTheme.PAPER_BAND)
            graphics.fill(x + 1, legendY, x + width - 1, legendY + 1, HandbookTheme.PAPER_RULE)

            var cursorX = x + 6

            for (domain in schematic.legendDomains) {
                graphics.fill(cursorX, legendY + 5, cursorX + 8, legendY + 8, domain.color)
                cursorX += 11
                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    domain.label,
                    cursorX.toFloat(),
                    (legendY + 4).toFloat(),
                    0.72f,
                    HandbookTheme.INK_SECONDARY
                )
                cursorX += (font.width(domain.label) * 0.72f).toInt() + 10
            }
        }
    }

    fun renderPlot(
        graphics: GuiGraphics,
        font: Font,
        plot: HandbookPlot,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int
    ): List<String>? {
        return when (plot) {
            is HandbookPlot.LinePlot -> renderLinePlot(graphics, font, plot, x, y, width, height, mouseX, mouseY)
            is HandbookPlot.BarPlot -> renderBarPlot(graphics, font, plot, x, y, width, height, mouseX, mouseY)
        }
    }

    private fun renderLinePlot(
        graphics: GuiGraphics,
        font: Font,
        plot: HandbookPlot.LinePlot,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int
    ): List<String>? {
        HandbookGraphics.drawFramedBox(
            graphics,
            x,
            y,
            width,
            height,
            HandbookTheme.PAPER_CARD,
            HandbookTheme.PAPER_RULE_STRONG
        )

        val headerHeight = 14
        val legendHeight = 12
        graphics.fill(x + 1, y + 1, x + width - 1, y + headerHeight, HandbookTheme.PAPER_BAND)
        graphics.fill(x + 1, y + headerHeight, x + width - 1, y + headerHeight + 1, HandbookTheme.PAPER_RULE)

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            plot.title.uppercase(),
            (x + 6).toFloat(),
            (y + 4.5f),
            0.74f,
            HandbookTheme.INK_PRIMARY
        )

        val legendY = y + headerHeight + 1
        graphics.fill(x + 1, legendY, x + width - 1, legendY + legendHeight, HandbookTheme.SCHEMATIC_BG)
        graphics.fill(x + 1, legendY + legendHeight, x + width - 1, legendY + legendHeight + 1, HandbookTheme.PAPER_RULE)

        var legendX = x + 6

        for (series in plot.series) {
            graphics.fill(legendX, legendY + 4, legendX + 8, legendY + 7, series.color)
            legendX += 11
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                series.label,
                legendX.toFloat(),
                (legendY + 3).toFloat(),
                0.7f,
                HandbookTheme.INK_SECONDARY
            )
            legendX += (font.width(series.label) * 0.7f).toInt() + 10
        }

        val plotLeft = x + 36
        val plotRight = x + width - 10
        val plotTop = legendY + legendHeight + 10
        val plotBottom = y + height - 22
        val plotWidth = max(20, plotRight - plotLeft)
        val plotHeight = max(20, plotBottom - plotTop)

        graphics.fill(plotLeft, plotTop, plotRight, plotBottom, HandbookTheme.SCHEMATIC_BG)

        fun mapX(value: Double): Float {
            val fraction = ((value - plot.xMin) / (plot.xMax - plot.xMin)).coerceIn(0.0, 1.0)
            return plotLeft + (fraction * plotWidth).toFloat()
        }

        fun mapY(value: Double): Float {
            val fraction = ((value - plot.yMin) / (plot.yMax - plot.yMin)).coerceIn(0.0, 1.0)
            return plotBottom - (fraction * plotHeight).toFloat()
        }

        for (band in plot.bands) {
            val bx0 = mapX(band.startX).toInt()
            val bx1 = mapX(band.endX).toInt()
            graphics.fill(bx0, plotTop, bx1, plotBottom, band.color)

            if (band.label.isNotEmpty() && bx1 - bx0 >= 22) {
                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    band.label,
                    (bx0 + bx1) * 0.5f,
                    (plotTop + 3).toFloat(),
                    0.68f,
                    HandbookTheme.INK_SECONDARY,
                    centered = true
                )
            }
        }

        val yTicks = 4

        for (tick in 0..yTicks) {
            val value = plot.yMin + (plot.yMax - plot.yMin) * tick / yTicks.toDouble()
            val py = mapY(value).toInt()
            graphics.fill(plotLeft, py, plotRight, py + 1, HandbookTheme.SCHEMATIC_GRID)

            val formatted = plot.yFormatter(value)
            val tw = (font.width(formatted) * 0.7f).toInt()
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                formatted,
                (plotLeft - 3 - tw).toFloat(),
                (py - 3).toFloat(),
                0.7f,
                HandbookTheme.INK_MUTED
            )
        }

        val xTicks = 4

        for (tick in 0..xTicks) {
            val value = plot.xMin + (plot.xMax - plot.xMin) * tick / xTicks.toDouble()
            val px = mapX(value).toInt()
            graphics.fill(px, plotTop, px + 1, plotBottom, HandbookTheme.SCHEMATIC_GRID)

            val formatted = plot.xFormatter(value)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                formatted,
                px.toFloat(),
                (plotBottom + 3).toFloat(),
                0.7f,
                HandbookTheme.INK_MUTED,
                centered = true
            )
        }

        plot.markers.forEachIndexed { index, marker ->
            if (marker.isHorizontal) {
                val py = mapY(marker.value)
                HandbookGraphics.drawDashedLine(
                    graphics,
                    plotLeft.toFloat(),
                    py,
                    plotRight.toFloat(),
                    py,
                    1.0f,
                    3.0f,
                    2.5f,
                    marker.color
                )
                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    marker.label,
                    (plotLeft + 3).toFloat(),
                    py - 7.0f,
                    0.68f,
                    marker.color
                )
            }
            else {
                val px = mapX(marker.value)
                HandbookGraphics.drawDashedLine(
                    graphics,
                    px,
                    plotTop.toFloat(),
                    px,
                    plotBottom.toFloat(),
                    1.0f,
                    3.0f,
                    2.5f,
                    marker.color
                )

                val labelWidth = (font.width(marker.label) * 0.68f).toInt()
                val labelX = (px + 2.0f).coerceAtMost((plotRight - labelWidth - 2).toFloat())
                val labelY = plotTop + 11 + (index % 2) * 9
                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    marker.label,
                    labelX,
                    labelY.toFloat(),
                    0.68f,
                    marker.color
                )
            }
        }

        for (series in plot.series) {
            if (series.points.size < 2) {
                continue
            }

            for (index in 0 until series.points.size - 1) {
                val p0 = series.points[index]
                val p1 = series.points[index + 1]

                if (series.dashed) {
                    HandbookGraphics.drawDashedLine(
                        graphics,
                        mapX(p0.x),
                        mapY(p0.y),
                        mapX(p1.x),
                        mapY(p1.y),
                        1.6f,
                        4.0f,
                        2.5f,
                        series.color
                    )
                }
                else {
                    HandbookGraphics.drawLine(
                        graphics,
                        mapX(p0.x),
                        mapY(p0.y),
                        mapX(p1.x),
                        mapY(p1.y),
                        1.8f,
                        series.color
                    )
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
            (y + height - 10).toFloat(),
            0.72f,
            HandbookTheme.INK_SECONDARY,
            centered = true
        )

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            plot.yLabel,
            (x + 4).toFloat(),
            (plotTop - 7).toFloat(),
            0.68f,
            HandbookTheme.INK_SECONDARY
        )

        if (mouseX in plotLeft..plotRight && mouseY in plotTop..plotBottom) {
            val hoveredX = plot.xMin + (mouseX - plotLeft).toDouble() / plotWidth.toDouble() * (plot.xMax - plot.xMin)
            graphics.fill(mouseX, plotTop, mouseX + 1, plotBottom, 0x801D5D9B.toInt())

            val lines = ArrayList<String>()
            lines.add("${plot.xLabel}: ${plot.xFormatter(hoveredX)}")

            for (series in plot.series) {
                val nearest = series.points.minByOrNull { abs(it.x - hoveredX) }

                if (nearest != null) {
                    val py = mapY(nearest.y)
                    HandbookGraphics.drawFilledCircle(graphics, mapX(nearest.x), py, 2.5f, series.color)
                    lines.add("${series.label}: ${plot.yFormatter(nearest.y)}")
                }
            }

            return lines
        }

        return null
    }

    private fun renderBarPlot(
        graphics: GuiGraphics,
        font: Font,
        plot: HandbookPlot.BarPlot,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int
    ): List<String>? {
        HandbookGraphics.drawFramedBox(
            graphics,
            x,
            y,
            width,
            height,
            HandbookTheme.PAPER_CARD,
            HandbookTheme.PAPER_RULE_STRONG
        )

        val headerHeight = 15
        graphics.fill(x + 1, y + 1, x + width - 1, y + headerHeight, HandbookTheme.PAPER_BAND)
        graphics.fill(x + 1, y + headerHeight, x + width - 1, y + headerHeight + 1, HandbookTheme.PAPER_RULE)

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            plot.title.uppercase(),
            (x + 6).toFloat(),
            (y + 5).toFloat(),
            0.75f,
            HandbookTheme.INK_PRIMARY
        )

        val axisLabelWidth = (font.width(plot.axisLabel) * 0.7f).toInt()
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            plot.axisLabel,
            (x + width - 6 - axisLabelWidth).toFloat(),
            (y + 5).toFloat(),
            0.7f,
            HandbookTheme.INK_MUTED
        )

        if (plot.bars.isEmpty()) {
            return null
        }

        val labelAreaWidth = min(92, width / 3)
        val valueAreaWidth = 42
        val barStartX = x + labelAreaWidth + 6
        val barAreaWidth = max(24, width - labelAreaWidth - valueAreaWidth - 14)
        val contentTop = y + headerHeight + 6
        val contentHeight = max(20, height - headerHeight - 10)
        val rowHeight = max(11, contentHeight / plot.bars.size)
        val barHeight = max(6, rowHeight - 4)
        val range = max(1e-6, plot.maxValue - plot.minValue)
        var tooltip: List<String>? = null

        plot.bars.forEachIndexed { index, bar ->
            val rowY = contentTop + index * rowHeight
            val fraction = ((bar.value - plot.minValue) / range).coerceIn(0.02, 1.0)
            val fillWidth = (barAreaWidth * fraction).toInt()
            val hovered = mouseX in x..(x + width) && mouseY in rowY until (rowY + rowHeight)

            if (hovered) {
                graphics.fill(x + 2, rowY, x + width - 2, rowY + rowHeight - 1, HandbookTheme.ACCENT_SOFT)
                tooltip = listOf("${bar.label}: ${bar.formattedValue}")
            }

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                bar.label,
                (x + 6).toFloat(),
                (rowY + 2).toFloat(),
                0.74f,
                HandbookTheme.INK_PRIMARY
            )

            graphics.fill(barStartX, rowY + 1, barStartX + barAreaWidth, rowY + 1 + barHeight, HandbookTheme.PAPER_BAND)
            graphics.fill(barStartX, rowY + 1, barStartX + fillWidth, rowY + 1 + barHeight, bar.color)

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                bar.formattedValue,
                (barStartX + barAreaWidth + 4).toFloat(),
                (rowY + 2).toFloat(),
                0.72f,
                HandbookTheme.INK_SECONDARY
            )
        }

        return tooltip
    }
}
