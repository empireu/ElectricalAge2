package org.eln2.mc.client.handbook

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.renderer.RenderType
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

object HandbookTheme {
    const val DESK_OVERLAY = 0x9C141413.toInt()
    const val BINDER_OUTER = 0xFF47443E.toInt()
    const val BINDER_BEVEL = 0xFF6E6A61.toInt()
    const val BINDER_INNER = 0xFF8C877C.toInt()
    const val HEADER_BAR = 0xFFE4E0D6.toInt()
    const val HEADER_RULE = 0xFFB8B2A4.toInt()
    const val HEADER_TEXT = 0xFF1F2226.toInt()
    const val HEADER_ON_ACCENT = 0xFFF7F5EF.toInt()

    const val SIDEBAR_BG = 0xFFEDEAE2.toInt()
    const val SIDEBAR_HOVER = 0xFFE2DED4.toInt()
    const val SIDEBAR_ACTIVE = 0xFFDCE6F0.toInt()
    const val SIDEBAR_DIVIDER = 0xFFC5C0B4.toInt()
    const val SIDEBAR_SECTION_BG = 0xFFE5E1D7.toInt()

    const val PAPER_BG = 0xFFF7F5EF.toInt()
    const val PAPER_BAND = 0xFFEEEBE3.toInt()
    const val PAPER_CARD = 0xFFFFFFFF.toInt()
    const val PAPER_CARD_ALT = 0xFFF3F1EA.toInt()
    const val PAPER_RULE = 0xFFD8D4C9.toInt()
    const val PAPER_RULE_STRONG = 0xFFB5B0A3.toInt()

    const val INK_PRIMARY = 0xFF1F2226.toInt()
    const val INK_SECONDARY = 0xFF525860.toInt()
    const val INK_MUTED = 0xFF72777E.toInt()
    const val CODE_BG = 0xFFE9E6DD.toInt()
    const val CODE_INK = 0xFF283A4C.toInt()

    const val ACCENT = 0xFF26547C.toInt()
    const val ACCENT_HOVER = 0xFF1B3F60.toInt()
    const val ACCENT_SOFT = 0xFFE4EDF5.toInt()

    const val BUTTON_BG = 0xFFF3F1EA.toInt()
    const val BUTTON_HOVER = 0xFFE4EDF5.toInt()
    const val BUTTON_BORDER = 0xFFB5B0A3.toInt()
    const val BUTTON_DISABLED_BG = 0xFFE6E2D8.toInt()
    const val BUTTON_DISABLED_BORDER = 0xFFCCC7BA.toInt()
    const val BUTTON_DISABLED_TEXT = 0xFF9A9589.toInt()

    const val VIEWPORT_BG = 0xFFECEAE2.toInt()
    const val VIEWPORT_GRID = 0xFFE2DFD5.toInt()
    const val VIEWPORT_GRID_MAJOR = 0xFFD8D4C8.toInt()
    const val VIEWPORT_BORDER = 0xFFB5B0A3.toInt()
    const val VIEWPORT_TAG_BG = 0xF2FAF9F5.toInt()
    const val VIEWPORT_TAG_HOVER = 0xFFFFFFFF.toInt()

    const val SCHEMATIC_BG = 0xFFFAF9F5.toInt()
    const val SCHEMATIC_GRID = 0xFFEEECE4.toInt()

    const val SCROLL_TRACK = 0xFFE4E0D6.toInt()
    const val SCROLL_THUMB = 0xFFAFA99D.toInt()
    const val SCROLL_THUMB_ACTIVE = 0xFF7C776C.toInt()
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

    fun drawScaledItem(graphics: GuiGraphics, stack: ItemStack, x: Float, y: Float, scale: Float) {
        if (stack.isEmpty) {
            return
        }

        val pose = graphics.pose()
        pose.pushPose()
        pose.translate(x, y, 0.0f)
        pose.scale(scale, scale, 1.0f)
        graphics.renderFakeItem(stack, 0, 0)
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

        drawQuad(
            graphics,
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

        drawTriangle(
            graphics,
            tipX,
            tipY,
            tipX - (cos(angle + spread) * size).toFloat(),
            tipY - (sin(angle + spread) * size).toFloat(),
            tipX - (cos(angle - spread) * size).toFloat(),
            tipY - (sin(angle - spread) * size).toFloat(),
            color
        )
    }

    fun drawFilledCircle(
        graphics: GuiGraphics,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        segments: Int = 12
    ) {
        for (step in 0 until segments) {
            val start = -step * 2.0 * PI / segments
            val end = -(step + 1) * 2.0 * PI / segments

            drawTriangle(
                graphics,
                cx,
                cy,
                cx + (cos(start) * radius).toFloat(),
                cy + (sin(start) * radius).toFloat(),
                cx + (cos(end) * radius).toFloat(),
                cy + (sin(end) * radius).toFloat(),
                color
            )
        }
    }

    fun drawBookGlyph(graphics: GuiGraphics, x: Int, y: Int, hovered: Boolean) {
        val cover = if (hovered) {
            HandbookTheme.ACCENT
        }
        else {
            0xFF3E5C78.toInt()
        }

        val spine = 0xFF273B4F.toInt()
        val page = 0xFFF7F5EF.toInt()
        val mark = 0xFFC28B2A.toInt()

        graphics.fill(x + 1, y + 1, x + 13, y + 13, spine)
        graphics.fill(x + 3, y + 1, x + 13, y + 11, cover)
        graphics.fill(x + 3, y + 11, x + 12, y + 12, page)
        graphics.fill(x + 5, y + 3, x + 11, y + 4, page)
        graphics.fill(x + 5, y + 5, x + 10, y + 6, mark)
        graphics.fill(x + 5, y + 7, x + 11, y + 8, page)
    }

    private fun drawTriangle(
        graphics: GuiGraphics,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        color: Int
    ) {
        drawQuad(graphics, x0, y0, x1, y1, x2, y2, x2, y2, color)
    }

    private fun drawQuad(
        graphics: GuiGraphics,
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
        val matrix = graphics.pose().last().pose()
        val buffer = graphics.bufferSource().getBuffer(RenderType.gui())

        buffer.vertex(matrix, x0, y0, 0.0f).color(color).endVertex()
        buffer.vertex(matrix, x1, y1, 0.0f).color(color).endVertex()
        buffer.vertex(matrix, x2, y2, 0.0f).color(color).endVertex()
        buffer.vertex(matrix, x3, y3, 0.0f).color(color).endVertex()
    }

    fun trimBoldToWidth(font: Font, text: String, maxWidth: Int): String {
        if (maxWidth <= 8 || font.width(Component.literal(text).withStyle(ChatFormatting.BOLD)) <= maxWidth) {
            return text
        }

        val ellipsis = "..."
        var end = text.length

        fun shortenedWidth() =
            font.width(Component.literal(text.substring(0, end) + ellipsis).withStyle(ChatFormatting.BOLD))

        while (end > 1 && shortenedWidth() > maxWidth) {
            end--
        }

        return text.substring(0, end) + ellipsis
    }

    fun clampColorAlpha(color: Int, alphaFraction: Float): Int {
        val alpha = (max(0.0f, minOf(1.0f, alphaFraction)) * 255.0f).toInt()
        return (alpha shl 24) or (color and 0x00FFFFFF)
    }
}

private class ShadowlessGraphics(source: GuiGraphics) :
    GuiGraphics(Minecraft.getInstance(), source.bufferSource()) {
    init {
        pose().last().pose().set(source.pose().last().pose())
        pose().last().normal().set(source.pose().last().normal())
    }

    override fun drawString(pFont: Font, pText: String?, pX: Int, pY: Int, pColor: Int) =
        drawString(pFont, pText, pX, pY, pColor, false)

    override fun drawString(pFont: Font, pText: FormattedCharSequence, pX: Int, pY: Int, pColor: Int) =
        drawString(pFont, pText, pX, pY, pColor, false)
}

class PaperEditBox(font: Font, x: Int, y: Int, width: Int, height: Int, message: Component) :
    EditBox(font, x, y, width, height, message) {
    init {
        setBordered(false)
        setTextColor(HandbookTheme.INK_PRIMARY)
    }

    override fun renderWidget(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.renderWidget(ShadowlessGraphics(pGuiGraphics), pMouseX, pMouseY, pPartialTick)
    }
}
