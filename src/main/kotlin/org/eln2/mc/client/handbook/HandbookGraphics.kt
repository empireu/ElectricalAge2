package org.eln2.mc.client.handbook

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.GameRenderer
import org.joml.Matrix4f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

object HandbookTheme {
    const val DESK_OVERLAY = 0xA811161C.toInt()
    const val BINDER_OUTER = 0xFF232A32.toInt()
    const val BINDER_BEVEL = 0xFF475463.toInt()
    const val BINDER_INNER = 0xFF2D3640.toInt()
    const val HEADER_BAR = 0xFF252D36.toInt()
    const val HEADER_RULE = 0xFF3D4B59.toInt()
    const val HEADER_TEXT = 0xFFF1F4F7.toInt()
    const val HEADER_MUTED = 0xFFAAB6C2.toInt()

    const val SIDEBAR_BG = 0xFFE5E8EC.toInt()
    const val SIDEBAR_HOVER = 0xFFD9DFE6.toInt()
    const val SIDEBAR_ACTIVE = 0xFFD0DFEE.toInt()
    const val SIDEBAR_DIVIDER = 0xFFB8C1CC.toInt()
    const val SIDEBAR_SECTION_BG = 0xFFDCE1E7.toInt()

    const val PAPER_BG = 0xFFF7F5EF.toInt()
    const val PAPER_BAND = 0xFFEDEAE1.toInt()
    const val PAPER_CARD = 0xFFFFFFFF.toInt()
    const val PAPER_CARD_ALT = 0xFFF2EFE7.toInt()
    const val PAPER_RULE = 0xFFD6D2C7.toInt()
    const val PAPER_RULE_STRONG = 0xFFB7B2A5.toInt()

    const val INK_PRIMARY = 0xFF1D2228.toInt()
    const val INK_SECONDARY = 0xFF4F5A66.toInt()
    const val INK_MUTED = 0xFF6E7985.toInt()
    const val CODE_BG = 0xFFE6E3DA.toInt()
    const val CODE_INK = 0xFF1F3B5C.toInt()

    const val ACCENT = 0xFF1D5D9B.toInt()
    const val ACCENT_HOVER = 0xFF12416E.toInt()
    const val ACCENT_SOFT = 0xFFE4EFFA.toInt()
    const val ACCENT_BORDER = 0xFFA2C4E6.toInt()

    const val BUTTON_BG = 0xFFECEAE2.toInt()
    const val BUTTON_HOVER = 0xFFDDE7F2.toInt()
    const val BUTTON_BORDER = 0xFFB0B7C0.toInt()
    const val BUTTON_DARK_BG = 0xFF333F4C.toInt()
    const val BUTTON_DARK_HOVER = 0xFF435364.toInt()
    const val BUTTON_DARK_BORDER = 0xFF56687A.toInt()

    const val VIEWPORT_BG = 0xFF1B2632.toInt()
    const val VIEWPORT_GRID = 0xFF243445.toInt()
    const val VIEWPORT_GRID_MAJOR = 0xFF2D4156.toInt()
    const val VIEWPORT_BORDER = 0xFF435B73.toInt()
    const val VIEWPORT_HUD_BG = 0xCC131B24.toInt()
    const val VIEWPORT_HUD_HOVER = 0xE6263A4E.toInt()
    const val VIEWPORT_HUD_TEXT = 0xFFE8EFF6.toInt()

    const val SCHEMATIC_BG = 0xFFFAF9F5.toInt()
    const val SCHEMATIC_GRID = 0xFFEEECE4.toInt()

    const val SCROLL_TRACK = 0xFFE2DFD6.toInt()
    const val SCROLL_THUMB = 0xFFA6AEB8.toInt()
    const val SCROLL_THUMB_ACTIVE = 0xFF6E7D8C.toInt()
}

object HandbookGraphics {
    fun drawFramedBox(
        graphics: GuiGraphics,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        fillColor: Int,
        borderColor: Int
    ) {
        graphics.fill(x, y, x + width, y + height, fillColor)
        graphics.fill(x, y, x + width, y + 1, borderColor)
        graphics.fill(x, y + height - 1, x + width, y + height, borderColor)
        graphics.fill(x, y, x + 1, y + height, borderColor)
        graphics.fill(x + width - 1, y, x + width, y + height, borderColor)
    }

    fun drawBlueprintGrid(
        graphics: GuiGraphics,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        minorSpacing: Int,
        majorEvery: Int,
        minorColor: Int,
        majorColor: Int
    ) {
        var gx = x + minorSpacing
        var stepX = 1

        while (gx < x + width) {
            val color = if (stepX % majorEvery == 0) {
                majorColor
            }
            else {
                minorColor
            }

            graphics.fill(gx, y, gx + 1, y + height, color)
            gx += minorSpacing
            stepX++
        }

        var gy = y + minorSpacing
        var stepY = 1

        while (gy < y + height) {
            val color = if (stepY % majorEvery == 0) {
                majorColor
            }
            else {
                minorColor
            }

            graphics.fill(x, gy, x + width, gy + 1, color)
            gy += minorSpacing
            stepY++
        }
    }

    fun drawCornerBrackets(
        graphics: GuiGraphics,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        arm: Int,
        color: Int
    ) {
        graphics.fill(x, y, x + arm, y + 1, color)
        graphics.fill(x, y, x + 1, y + arm, color)
        graphics.fill(x + width - arm, y, x + width, y + 1, color)
        graphics.fill(x + width - 1, y, x + width, y + arm, color)
        graphics.fill(x, y + height - 1, x + arm, y + height, color)
        graphics.fill(x, y + height - arm, x + 1, y + height, color)
        graphics.fill(x + width - arm, y + height - 1, x + width, y + height, color)
        graphics.fill(x + width - 1, y + height - arm, x + width, y + height, color)
    }

    fun drawHazardBar(
        graphics: GuiGraphics,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        primaryColor: Int,
        stripeColor: Int
    ) {
        graphics.fill(x, y, x + width, y + height, primaryColor)

        var row = 0

        while (row < height) {
            if ((row / 4) % 2 == 1) {
                val endY = minOf(y + row + 2, y + height)
                graphics.fill(x, y + row, x + width, endY, stripeColor)
            }

            row += 2
        }
    }

    fun drawScaledText(
        graphics: GuiGraphics,
        font: Font,
        text: String,
        x: Float,
        y: Float,
        scale: Float,
        color: Int,
        centered: Boolean = false
    ) {
        val pose = graphics.pose()
        pose.pushPose()
        pose.translate(x, y, 0.0f)
        pose.scale(scale, scale, 1.0f)

        val drawX = if (centered) {
            -font.width(text) / 2
        }
        else {
            0
        }

        graphics.drawString(font, text, drawX, 0, color, false)
        pose.popPose()
    }

    fun drawLine(
        graphics: GuiGraphics,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        thickness: Float,
        color: Int
    ) {
        val dx = x2 - x1
        val dy = y2 - y1
        val length = hypot(dx.toDouble(), dy.toDouble()).toFloat()

        if (length < 0.01f) {
            return
        }

        val nx = -dy / length * (thickness * 0.5f)
        val ny = dx / length * (thickness * 0.5f)
        val matrix = graphics.pose().last().pose()

        drawQuad(
            matrix,
            x1 + nx, y1 + ny,
            x2 + nx, y2 + ny,
            x2 - nx, y2 - ny,
            x1 - nx, y1 - ny,
            color
        )
    }

    fun drawDashedLine(
        graphics: GuiGraphics,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        thickness: Float,
        dashLength: Float,
        gapLength: Float,
        color: Int
    ) {
        val dx = x2 - x1
        val dy = y2 - y1
        val total = hypot(dx.toDouble(), dy.toDouble()).toFloat()

        if (total < 0.01f) {
            return
        }

        val ux = dx / total
        val uy = dy / total
        var offset = 0.0f

        while (offset < total) {
            val end = minOf(offset + dashLength, total)
            drawLine(
                graphics,
                x1 + ux * offset,
                y1 + uy * offset,
                x1 + ux * end,
                y1 + uy * end,
                thickness,
                color
            )
            offset += dashLength + gapLength
        }
    }

    fun drawArrowHead(
        graphics: GuiGraphics,
        tipX: Float,
        tipY: Float,
        fromX: Float,
        fromY: Float,
        size: Float,
        color: Int
    ) {
        val angle = atan2((tipY - fromY).toDouble(), (tipX - fromX).toDouble())
        val spread = 0.52
        val leftX = tipX - (cos(angle - spread) * size).toFloat()
        val leftY = tipY - (sin(angle - spread) * size).toFloat()
        val rightX = tipX - (cos(angle + spread) * size).toFloat()
        val rightY = tipY - (sin(angle + spread) * size).toFloat()
        val matrix = graphics.pose().last().pose()

        drawTriangle(matrix, tipX, tipY, leftX, leftY, rightX, rightY, color)
    }

    fun drawFilledCircle(
        graphics: GuiGraphics,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        segments: Int = 12
    ) {
        val matrix = graphics.pose().last().pose()
        val a = ((color ushr 24) and 0xFF) / 255.0f
        val r = ((color ushr 16) and 0xFF) / 255.0f
        val g = ((color ushr 8) and 0xFF) / 255.0f
        val b = (color and 0xFF) / 255.0f

        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)

        val tesselator = Tesselator.getInstance()
        val buffer = tesselator.builder
        buffer.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR)
        buffer.vertex(matrix, cx, cy, 0.0f).color(r, g, b, a).endVertex()

        for (step in 0..segments) {
            val theta = (step.toDouble() / segments.toDouble()) * Math.PI * 2.0
            val px = cx + (cos(theta) * radius).toFloat()
            val py = cy + (sin(theta) * radius).toFloat()
            buffer.vertex(matrix, px, py, 0.0f).color(r, g, b, a).endVertex()
        }

        tesselator.end()
        RenderSystem.disableBlend()
    }

    fun drawBookGlyph(graphics: GuiGraphics, x: Int, y: Int, hovered: Boolean) {
        val cover = if (hovered) {
            HandbookTheme.ACCENT
        }
        else {
            0xFF335577.toInt()
        }

        val spine = 0xFF1D334A.toInt()
        val page = 0xFFF7F5EF.toInt()
        val mark = 0xFFE09F24.toInt()

        graphics.fill(x + 1, y + 1, x + 13, y + 13, spine)
        graphics.fill(x + 3, y + 1, x + 13, y + 11, cover)
        graphics.fill(x + 3, y + 11, x + 12, y + 12, page)
        graphics.fill(x + 5, y + 3, x + 11, y + 4, page)
        graphics.fill(x + 5, y + 5, x + 10, y + 6, mark)
        graphics.fill(x + 5, y + 7, x + 11, y + 8, page)
    }

    private fun drawQuad(
        matrix: Matrix4f,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        x3: Float,
        y3: Float,
        color: Int
    ) {
        val a = ((color ushr 24) and 0xFF) / 255.0f
        val r = ((color ushr 16) and 0xFF) / 255.0f
        val g = ((color ushr 8) and 0xFF) / 255.0f
        val b = (color and 0xFF) / 255.0f

        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)

        val tesselator = Tesselator.getInstance()
        val buffer = tesselator.builder
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        buffer.vertex(matrix, x0, y0, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(matrix, x1, y1, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(matrix, x2, y2, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(matrix, x3, y3, 0.0f).color(r, g, b, a).endVertex()
        tesselator.end()
        RenderSystem.disableBlend()
    }

    private fun drawTriangle(
        matrix: Matrix4f,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        color: Int
    ) {
        val a = ((color ushr 24) and 0xFF) / 255.0f
        val r = ((color ushr 16) and 0xFF) / 255.0f
        val g = ((color ushr 8) and 0xFF) / 255.0f
        val b = (color and 0xFF) / 255.0f

        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)

        val tesselator = Tesselator.getInstance()
        val buffer = tesselator.builder
        buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR)
        buffer.vertex(matrix, x0, y0, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(matrix, x1, y1, 0.0f).color(r, g, b, a).endVertex()
        buffer.vertex(matrix, x2, y2, 0.0f).color(r, g, b, a).endVertex()
        tesselator.end()
        RenderSystem.disableBlend()
    }

    fun clampColorAlpha(color: Int, alphaFraction: Float): Int {
        val alpha = (max(0.0f, minOf(1.0f, alphaFraction)) * 255.0f).toInt()
        return (alpha shl 24) or (color and 0x00FFFFFF)
    }
}
