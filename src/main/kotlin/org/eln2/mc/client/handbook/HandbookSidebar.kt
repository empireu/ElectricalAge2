package org.eln2.mc.client.handbook

import net.minecraft.client.gui.Font
import net.minecraft.world.item.ItemStack
import kotlin.math.max

class HandbookSidebar(private val document: HandbookDocument, private val navigator: HandbookNavigator) {
    private val expandedSections = HashSet<String>()
    private var rows = emptyList<Row>()
    private var activePage: HandbookPage? = null
    private var font: Font? = null
    private var left = 0
    private var top = 0
    private var width = 0
    private var height = 0
    private var scroll = 0.0

    var query = ""
        set(value) {
            if (field != value) {
                field = value
                scroll = 0.0
                rebuildRows()
            }
        }

    private val maxScroll get() = max(0, rows.sumOf { it.height } - height).toDouble()

    fun layout(font: Font, left: Int, top: Int, width: Int, height: Int) {
        this.font = font
        this.left = left
        this.top = top
        this.width = width
        this.height = height
        rebuildRows()
        revealActivePage()
    }

    fun showPage(page: HandbookPage) {
        activePage = page
        expandedSections.add(page.sectionId)
        rebuildRows()
        revealActivePage()
    }

    fun contains(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= left && mouseX < left + width && mouseY >= top && mouseY < top + height
    }

    fun scroll(amount: Double) {
        scroll = (scroll + amount).coerceIn(0.0, maxScroll)
    }

    fun render(context: HandbookRenderContext) {
        val graphics = context.graphics

        graphics.enableScissor(left, top, left + width, top + height)
        graphics.drawManaged {
            forEachVisibleRow { row, rowY ->
                row.render(context, rowY)
            }
        }
        graphics.disableScissor()
    }

    fun mouseClicked(mouseX: Double, mouseY: Double): Boolean {
        if (!contains(mouseX, mouseY)) {
            return false
        }

        var clickedRow: Row? = null

        forEachVisibleRow { row, rowY ->
            if (mouseY >= rowY && mouseY < rowY + row.height) {
                clickedRow = row
            }
        }

        clickedRow?.click()

        return true
    }

    private inline fun forEachVisibleRow(action: (Row, Int) -> Unit) {
        var rowY = top - scroll.toInt()

        for (row in rows) {
            if (rowY + row.height > top && rowY < top + height) {
                action(row, rowY)
            }

            rowY += row.height
        }
    }

    private fun revealActivePage() {
        var rowTop = 0

        for (row in rows) {
            if (row is PageRow && row.page === activePage) {
                scroll = scroll
                    .coerceAtLeast((rowTop + row.height - height).toDouble())
                    .coerceAtMost(rowTop.toDouble())
                    .coerceIn(0.0, maxScroll)

                return
            }

            rowTop += row.height
        }
    }

    private fun rebuildRows() {
        val font = this.font
            ?: return

        rows = if (query.isBlank()) {
            document.sections.flatMap { section ->
                val sectionRow = SectionRow(font, section)

                if (section.id in expandedSections) {
                    listOf(sectionRow) + section.pages.map { PageRow(font, it, isSearchResult = false) }
                }
                else {
                    listOf(sectionRow)
                }
            }
        }
        else {
            HandbookRepository.search(query)
                .map { PageRow(font, it, isSearchResult = true) }
                .ifEmpty { listOf(MessageRow(HandbookText.translate("no_matches"))) }
        }

        scroll = scroll.coerceIn(0.0, maxScroll)
    }

    private fun toggleSection(section: HandbookSection) {
        if (section.id in expandedSections && section.id == activePage?.sectionId) {
            expandedSections.remove(section.id)
            rebuildRows()
            return
        }

        expandedSections.add(section.id)
        rebuildRows()
        section.pages.firstOrNull()?.let { navigator.openPage(it.id) }
    }

    private abstract class Row(val height: Int) {
        abstract fun render(context: HandbookRenderContext, y: Int)

        open fun click() {}
    }

    private inner class MessageRow(private val message: String) : Row(20) {
        override fun render(context: HandbookRenderContext, y: Int) {
            context.graphics.drawString(context.font, message, left + 10, y + 6, HandbookTheme.INK_MUTED, false)
        }
    }

    private inner class SectionRow(font: Font, private val section: HandbookSection) : Row(18) {
        private val icon = section.iconItemId?.let(HandbookRepository::resolveItemStack) ?: ItemStack.EMPTY

        private val textOffset = if (icon.isEmpty) {
            13
        }
        else {
            25
        }

        private val label = HandbookText.trimToWidth(font, section.title, width - textOffset - 5)

        private val marker = if (section.id in expandedSections) {
            "v"
        }
        else {
            ">"
        }

        override fun render(context: HandbookRenderContext, y: Int) {
            val graphics = context.graphics

            val background = when {
                context.isMouseIn(left, y, width, height) -> HandbookTheme.SIDEBAR_HOVER
                section.id == activePage?.sectionId -> HandbookTheme.SIDEBAR_SECTION_BG
                else -> HandbookTheme.SIDEBAR_BG
            }

            graphics.fill(left, y, left + width, y + height, background)
            graphics.fill(left, y + height - 1, left + width, y + height, HandbookTheme.PAPER_RULE)
            HandbookGraphics.drawScaledText(
                graphics,
                context.font,
                marker,
                left + 5.0f,
                y + 6.0f,
                0.75f,
                HandbookTheme.INK_SECONDARY
            )
            HandbookGraphics.drawScaledItem(graphics, icon, left + 12.0f, y + 3.0f, 0.68f)
            graphics.drawString(context.font, label, left + textOffset, y + 5, HandbookTheme.INK_PRIMARY, false)
        }

        override fun click() {
            HandbookText.playClickSound()
            toggleSection(section)
        }
    }

    private inner class PageRow(font: Font, val page: HandbookPage, isSearchResult: Boolean) :
        Row(if (isSearchResult) 24 else 16)
    {
        private val icon = page.iconItemId?.let(HandbookRepository::resolveItemStack) ?: ItemStack.EMPTY

        private val iconOffset = if (isSearchResult) {
            6
        }
        else {
            10
        }

        private val textOffset = if (icon.isEmpty) {
            iconOffset
        }
        else {
            iconOffset + 13
        }

        private val label = trim(font, page.title, TITLE_SCALE)

        private val detail = if (isSearchResult) {
            trim(font, page.sectionTitle, DETAIL_SCALE)
        }
        else {
            null
        }

        private fun trim(font: Font, text: String, scale: Float) =
            HandbookText.trimToWidth(font, text, ((width - textOffset - 5) / scale).toInt())

        override fun render(context: HandbookRenderContext, y: Int) {
            val graphics = context.graphics
            val isActive = page === activePage

            val background = when {
                isActive -> HandbookTheme.SIDEBAR_ACTIVE
                context.isMouseIn(left, y, width, height) -> HandbookTheme.SIDEBAR_HOVER
                else -> HandbookTheme.SIDEBAR_BG
            }

            val ink = if (isActive) {
                HandbookTheme.ACCENT_HOVER
            }
            else {
                HandbookTheme.INK_PRIMARY
            }

            graphics.fill(left, y, left + width, y + height, background)

            if (isActive) {
                graphics.fill(left, y, left + 2, y + height, HandbookTheme.ACCENT)
            }

            val textX = (left + textOffset).toFloat()

            HandbookGraphics.drawScaledItem(graphics, icon, (left + iconOffset).toFloat(), y + 2.0f, 0.65f)
            HandbookGraphics.drawScaledText(graphics, context.font, label, textX, y + 4.0f, TITLE_SCALE, ink)

            if (detail != null) {
                HandbookGraphics.drawScaledText(
                    graphics,
                    context.font,
                    detail,
                    textX,
                    y + 14.0f,
                    DETAIL_SCALE,
                    HandbookTheme.INK_MUTED
                )
            }
        }

        override fun click() {
            HandbookText.playClickSound()
            navigator.openPage(page.id)
        }
    }

    companion object {
        private const val TITLE_SCALE = 0.86f
        private const val DETAIL_SCALE = 0.72f
    }
}
