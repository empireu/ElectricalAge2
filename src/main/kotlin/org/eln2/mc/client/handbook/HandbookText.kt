package org.eln2.mc.client.handbook

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.util.FormattedCharSequence
import org.eln2.mc.MODID

enum class HandbookTextStyle(val scale: Float, val color: Int, val lineHeight: Int) {
    Body(1.0f, HandbookTheme.INK_PRIMARY, 10),
    Summary(0.88f, HandbookTheme.INK_SECONDARY, 9),
    Caption(0.78f, HandbookTheme.INK_MUTED, 8),
    TableLabel(0.84f, HandbookTheme.INK_SECONDARY, 9),
    TableValue(0.86f, HandbookTheme.CODE_INK, 9),
    TableNote(0.76f, HandbookTheme.INK_MUTED, 8)
}

class HandbookRenderContext(
    val graphics: GuiGraphics,
    val font: Font,
    val mouseX: Int,
    val mouseY: Int,
    val clipTop: Int,
    val clipBottom: Int
) {
    var tooltip: List<Component>? = null

    fun isMouseIn(x: Int, y: Int, width: Int, height: Int): Boolean {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
    }
}

object HandbookText {
    private const val ELLIPSIS = "..."

    fun component(key: String, vararg arguments: Any): Component {
        return Component.translatable("handbook.$MODID.$key", *arguments)
    }

    fun translate(key: String): String = component(key).string

    fun playClickSound() {
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
    }

    fun trimToWidth(font: Font, text: String, maxWidth: Int): String {
        if (font.width(text) <= maxWidth) {
            return text
        }

        return font.plainSubstrByWidth(text, maxWidth - font.width(ELLIPSIS)) + ELLIPSIS
    }
}

class RichText private constructor(
    private val style: HandbookTextStyle,
    private val runs: List<Run>,
    private val lineCount: Int
) {
    private class Run(
        val span: InlineSpan,
        val text: FormattedCharSequence,
        val line: Int,
        val x: Int,
        val width: Int
    )

    val height get() = lineCount * style.lineHeight

    fun linkAt(x: Double, y: Double): InlineSpan.Link? {
        val line = (y / style.lineHeight).toInt()
        val scaledX = x / style.scale

        if (x < 0.0 || y < 0.0) {
            return null
        }

        val run = runs.firstOrNull { it.line == line && scaledX >= it.x && scaledX < it.x + it.width }

        return run?.span as? InlineSpan.Link
    }

    fun render(context: HandbookRenderContext, x: Int, y: Int) {
        val graphics = context.graphics
        val hoveredLink = linkAt((context.mouseX - x).toDouble(), (context.mouseY - y).toDouble())
        val pose = graphics.pose()

        for (line in 0 until lineCount) {
            val lineY = y + line * style.lineHeight

            if (lineY + style.lineHeight < context.clipTop || lineY > context.clipBottom) {
                continue
            }

            pose.pushPose()
            pose.translate(x.toFloat(), lineY.toFloat(), 0.0f)
            pose.scale(style.scale, style.scale, 1.0f)
            runs.forEach { run ->
                if (run.line == line) {
                    renderRun(context, run, run.span === hoveredLink)
                }
            }
            pose.popPose()
        }

        if (hoveredLink != null) {
            val title = HandbookRepository.document.pagesById[hoveredLink.pageId]?.title ?: hoveredLink.text
            context.tooltip = listOf(HandbookText.component("open_page", title))
        }
    }

    private fun renderRun(context: HandbookRenderContext, run: Run, isHovered: Boolean) {
        val graphics = context.graphics

        val color = when {
            run.span is InlineSpan.Code -> HandbookTheme.CODE_INK
            run.span !is InlineSpan.Link -> style.color
            isHovered -> HandbookTheme.ACCENT_HOVER
            else -> HandbookTheme.ACCENT
        }

        if (run.span is InlineSpan.Code) {
            graphics.fill(run.x - 1, -1, run.x + run.width, 9, HandbookTheme.CODE_BG)
        }

        graphics.drawString(context.font, run.text, run.x, 0, color, false)

        if (run.span is InlineSpan.Link) {
            graphics.fill(run.x, 8, run.x + run.width, 9, color)
        }
    }

    companion object {
        private const val UNITS = "[kMG]?(?:W|Wh|V|A|J|Nm|Pa)|\u00B0?[CFKR]|mB(?:/s)?|RPM|kg|mm"
        private val TOKEN = Regex(" +|[0-9][0-9.,]* (?:$UNITS)(?![A-Za-z/])[^ ]*|[^ ]+")

        private class Piece(val span: InlineSpan, val text: String, val width: Int)

        private fun format(span: InlineSpan, text: String): Component {
            val component = Component.literal(text)

            return if (span is InlineSpan.Bold) {
                component.withStyle(ChatFormatting.BOLD)
            }
            else {
                component
            }
        }

        fun layout(font: Font, text: String, maxWidth: Int, style: HandbookTextStyle): RichText {
            val lines = wrap(font, HandbookValues.resolve(text), (maxWidth / style.scale).toInt())
            val runs = ArrayList<Run>()

            lines.forEachIndexed { lineIndex, pieces ->
                var x = 0
                var index = 0

                while (index < pieces.size) {
                    val span = pieces[index].span
                    val builder = StringBuilder()

                    while (index < pieces.size && pieces[index].span === span) {
                        builder.append(pieces[index].text)
                        index++
                    }

                    val component = format(span, builder.toString())
                    val width = font.width(component)
                    runs.add(Run(span, component.visualOrderText, lineIndex, x, width))
                    x += width
                }
            }

            return RichText(style, runs, lines.size)
        }

        private fun wrap(font: Font, text: String, maxWidth: Int): List<List<Piece>> {
            val lines = ArrayList<List<Piece>>()
            var line = ArrayList<Piece>()
            var lineWidth = 0
            val word = ArrayList<Piece>()
            var wordWidth = 0
            var space: Piece? = null

            fun finishWord() {
                if (word.isEmpty()) {
                    return
                }

                val pendingSpace = space

                if (line.isNotEmpty() && lineWidth + (pendingSpace?.width ?: 0) + wordWidth > maxWidth) {
                    lines.add(line)
                    line = ArrayList()
                    lineWidth = 0
                }
                else if (line.isNotEmpty() && pendingSpace != null) {
                    line.add(pendingSpace)
                    lineWidth += pendingSpace.width
                }

                line.addAll(word)
                lineWidth += wordWidth
                word.clear()
                wordWidth = 0
                space = null
            }

            for (span in InlineTextParser.parse(text)) {
                for (token in TOKEN.findAll(span.text)) {
                    val piece = Piece(span, token.value, font.width(format(span, token.value)))

                    if (token.value.isBlank()) {
                        finishWord()
                        space = piece
                    }
                    else {
                        word.add(piece)
                        wordWidth += piece.width
                    }
                }
            }

            finishWord()
            lines.add(line)

            return lines
        }
    }
}
