package org.eln2.mc.client.screens

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.client.handbook.Handbook3DRenderer
import org.eln2.mc.client.handbook.Handbook3DScene
import org.eln2.mc.client.handbook.Handbook3DScenes
import org.eln2.mc.client.handbook.HandbookBlock
import org.eln2.mc.client.handbook.HandbookCalloutKind
import org.eln2.mc.client.handbook.HandbookDiagramRenderer
import org.eln2.mc.client.handbook.HandbookDiagrams
import org.eln2.mc.client.handbook.HandbookDocument
import org.eln2.mc.client.handbook.HandbookGraphics
import org.eln2.mc.client.handbook.HandbookItemEntry
import org.eln2.mc.client.handbook.HandbookPage
import org.eln2.mc.client.handbook.HandbookPlot
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.handbook.HandbookSchematic
import org.eln2.mc.client.handbook.HandbookSpecRow
import org.eln2.mc.client.handbook.HandbookSpecs
import org.eln2.mc.client.handbook.HandbookTheme
import org.eln2.mc.client.handbook.InlineSpan
import org.eln2.mc.client.handbook.InlineTextParser
import org.eln2.mc.client.handbook.ModelViewportState
import org.eln2.mc.client.handbook.ViewportControlHit
import org.eln2.mc.client.handbook.HandbookJeiBridge
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateCellBlockEntity
import kotlin.math.max
import kotlin.math.min

@ClientOnly
class HandbookScreen(
    initialPageId: String? = null,
    private val returnScreen: Screen? = null
) : Screen(Component.translatable("handbook.$MODID.title")) {
    private val document: HandbookDocument = HandbookRepository.document
    private var currentPage: HandbookPage = resolveInitialPage(initialPageId)

    private val backHistory = ArrayList<String>()
    private val forwardHistory = ArrayList<String>()
    private val expandedSections = HashSet<String>()
    private val viewportStates = HashMap<String, ModelViewportState>()

    private var searchBox: EditBox? = null
    private var searchQuery: String = ""
    private var sidebarScroll: Double = 0.0
    private var sidebarMaxScroll: Double = 0.0
    private var contentScroll: Double = 0.0
    private var contentMaxScroll: Double = 0.0
    private var draggingScrollbar: Boolean = false
    private var scrollbarDragOffset: Double = 0.0
    private var activeDragViewportKey: String? = null
    private var lastFrameNanos: Long = System.nanoTime()

    private val clickableAreas = ArrayList<ClickArea>()
    private val viewportHits = ArrayList<ViewportRegion>()

    private var windowLeft: Int = 0
    private var windowTop: Int = 0
    private var windowWidth: Int = 0
    private var windowHeight: Int = 0
    private var sidebarWidth: Int = 0
    private var contentLeft: Int = 0
    private var contentWidth: Int = 0
    private var bodyTop: Int = 0
    private var bodyBottom: Int = 0
    private var scrollbarX: Int = 0

    init {
        expandedSections.add(currentPage.sectionId)
        HandbookRepository.lastOpenedPageId = currentPage.id
    }

    private fun resolveInitialPage(initialPageId: String?): HandbookPage {
        if (initialPageId != null) {
            val found = document.pagesById[initialPageId]

            if (found != null) {
                return found
            }
        }

        return HandbookRepository.defaultPage()
    }

    fun currentPageId(): String {
        return currentPage.id
    }

    fun scrollTo(offset: Double) {
        contentScroll = offset.coerceAtLeast(0.0)
    }

    fun selectPage(pageId: String, recordHistory: Boolean = true) {
        val target = document.pagesById[pageId]
            ?: return

        if (target.id == currentPage.id) {
            contentScroll = 0.0
            return
        }

        if (recordHistory) {
            backHistory.add(currentPage.id)
            forwardHistory.clear()
        }

        currentPage = target
        expandedSections.add(target.sectionId)
        HandbookRepository.lastOpenedPageId = target.id
        contentScroll = 0.0
        activeDragViewportKey = null
        draggingScrollbar = false
    }

    override fun init() {
        computeLayout()

        val boxX = windowLeft + 9
        val boxY = windowTop + HEADER_HEIGHT + 8
        val boxWidth = sidebarWidth - 18

        val existing = searchBox?.value ?: searchQuery
        val box = EditBox(font, boxX, boxY, boxWidth, 10, Component.literal("Search"))
        box.setMaxLength(64)
        box.setBordered(false)
        box.setTextColor(HandbookTheme.INK_PRIMARY)
        box.setTextColorUneditable(HandbookTheme.INK_SECONDARY)
        box.value = existing
        box.setHint(Component.empty())
        box.setResponder { value ->
            searchQuery = value
            sidebarScroll = 0.0
        }

        searchBox = addRenderableWidget(box)
    }

    private fun computeLayout() {
        windowWidth = min(width - 18, 560).coerceAtLeast(min(width - 6, 360))
        windowHeight = min(height - 16, 344).coerceAtLeast(min(height - 6, 210))
        windowLeft = (width - windowWidth) / 2
        windowTop = (height - windowHeight) / 2
        sidebarWidth = (windowWidth * 0.30f).toInt().coerceIn(112, 166)
        contentLeft = windowLeft + sidebarWidth + 1
        scrollbarX = windowLeft + windowWidth - SCROLLBAR_WIDTH - 4
        contentWidth = max(120, scrollbarX - contentLeft - CONTENT_PADDING_X * 2)
        bodyTop = windowTop + HEADER_HEIGHT + BREADCRUMB_HEIGHT
        bodyBottom = windowTop + windowHeight - 4
    }

    override fun isPauseScreen(): Boolean {
        return false
    }

    override fun onClose() {
        val mc = Minecraft.getInstance()

        if (returnScreen != null) {
            mc.setScreen(returnScreen)
            return
        }

        super.onClose()
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        val box = searchBox

        if (pKeyCode == KEY_ESCAPE) {
            if (box != null && box.isFocused) {
                box.isFocused = false
                setFocused(null)
                return true
            }

            onClose()
            return true
        }

        if (pKeyCode == KEY_F && hasControlDown()) {
            if (box != null) {
                box.isFocused = true
                setFocused(box)
                return true
            }
        }

        if (box != null && box.isFocused) {
            if (box.keyPressed(pKeyCode, pScanCode, pModifiers)) {
                return true
            }

            if (pKeyCode == KEY_ENTER) {
                val results = HandbookRepository.search(searchQuery)

                if (results.isNotEmpty()) {
                    selectPage(results.first().id)
                    box.isFocused = false
                    setFocused(null)
                }

                return true
            }

            return true
        }

        when (pKeyCode) {
            KEY_PAGE_DOWN -> {
                scrollContent(120.0)
                return true
            }
            KEY_PAGE_UP -> {
                scrollContent(-120.0)
                return true
            }
            KEY_DOWN -> {
                scrollContent(24.0)
                return true
            }
            KEY_UP -> {
                scrollContent(-24.0)
                return true
            }
            KEY_HOME -> {
                contentScroll = 0.0
                return true
            }
            KEY_END -> {
                contentScroll = contentMaxScroll
                return true
            }
            KEY_LEFT -> {
                if (hasAltDown()) {
                    navigateBack()
                    return true
                }
            }
            KEY_RIGHT -> {
                if (hasAltDown()) {
                    navigateForward()
                    return true
                }
            }
            KEY_SLASH -> {
                if (box != null) {
                    box.isFocused = true
                    setFocused(box)
                    return true
                }
            }
        }

        return super.keyPressed(pKeyCode, pScanCode, pModifiers)
    }

    override fun charTyped(pCodePoint: Char, pModifiers: Int): Boolean {
        val box = searchBox

        if (box != null && box.isFocused) {
            return box.charTyped(pCodePoint, pModifiers)
        }

        return super.charTyped(pCodePoint, pModifiers)
    }

    override fun mouseScrolled(pMouseX: Double, pMouseY: Double, pDelta: Double): Boolean {
        if (hasShiftDown()) {
            for (region in viewportHits) {
                if (region.contains(pMouseX, pMouseY)) {
                    val factor = if (pDelta > 0.0) {
                        1.15f
                    }
                    else {
                        1.0f / 1.15f
                    }

                    region.state.adjustZoom(factor)
                    return true
                }
            }
        }

        val amount = -pDelta * SCROLL_STEP

        if (pMouseX >= windowLeft && pMouseX <= windowLeft + sidebarWidth && pMouseY >= windowTop + HEADER_HEIGHT) {
            sidebarScroll = (sidebarScroll + amount).coerceIn(0.0, sidebarMaxScroll)
            return true
        }

        if (pMouseX >= contentLeft && pMouseX <= windowLeft + windowWidth && pMouseY >= bodyTop && pMouseY <= bodyBottom) {
            scrollContent(amount)
            return true
        }

        return super.mouseScrolled(pMouseX, pMouseY, pDelta)
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (pButton == 3) {
            navigateBack()
            return true
        }

        if (pButton == 4) {
            navigateForward()
            return true
        }

        val box = searchBox

        if (box != null && box.isMouseOver(pMouseX, pMouseY)) {
            box.isFocused = true
            setFocused(box)
            return box.mouseClicked(pMouseX, pMouseY, pButton)
        }
        else if (box != null && box.isFocused) {
            box.isFocused = false
            setFocused(null)
        }

        if (pButton == 0) {
            if (handleScrollbarClick(pMouseX, pMouseY)) {
                return true
            }

            for (region in viewportHits) {
                for (control in region.controls) {
                    if (control.contains(pMouseX, pMouseY)) {
                        playClickSound()
                        Handbook3DRenderer.handleControlClick(control.id, region.scene, region.state)
                        return true
                    }
                }

                if (region.contains(pMouseX, pMouseY)) {
                    activeDragViewportKey = region.key
                    region.state.dragging = true
                    return true
                }
            }

            for (area in clickableAreas) {
                if (area.contains(pMouseX, pMouseY)) {
                    playClickSound()
                    area.onClick()
                    return true
                }
            }
        }

        return super.mouseClicked(pMouseX, pMouseY, pButton)
    }

    override fun mouseDragged(pMouseX: Double, pMouseY: Double, pButton: Int, pDragX: Double, pDragY: Double): Boolean {
        if (pButton == 0) {
            if (draggingScrollbar) {
                updateScrollbarFromMouse(pMouseY)
                return true
            }

            val viewportKey = activeDragViewportKey

            if (viewportKey != null) {
                val state = viewportStates[viewportKey]

                if (state != null) {
                    state.drag(pDragX, pDragY)
                    return true
                }
            }
        }

        return super.mouseDragged(pMouseX, pMouseY, pButton, pDragX, pDragY)
    }

    override fun mouseReleased(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (pButton == 0) {
            draggingScrollbar = false

            val viewportKey = activeDragViewportKey

            if (viewportKey != null) {
                viewportStates[viewportKey]?.dragging = false
                activeDragViewportKey = null
            }
        }

        return super.mouseReleased(pMouseX, pMouseY, pButton)
    }

    private fun handleScrollbarClick(mouseX: Double, mouseY: Double): Boolean {
        if (contentMaxScroll <= 0.0) {
            return false
        }

        val trackTop = bodyTop + 4
        val trackBottom = bodyBottom - 4

        if (mouseX < scrollbarX - 2 || mouseX > scrollbarX + SCROLLBAR_WIDTH + 2 || mouseY < trackTop || mouseY > trackBottom) {
            return false
        }

        val thumbRect = computeScrollbarThumb(trackTop, trackBottom)

        if (mouseY >= thumbRect.first && mouseY <= thumbRect.first + thumbRect.second) {
            scrollbarDragOffset = mouseY - thumbRect.first
        }
        else {
            scrollbarDragOffset = thumbRect.second * 0.5
            updateScrollbarFromMouse(mouseY)
        }

        draggingScrollbar = true
        return true
    }

    private fun updateScrollbarFromMouse(mouseY: Double) {
        val trackTop = bodyTop + 4
        val trackBottom = bodyBottom - 4
        val trackHeight = max(1, trackBottom - trackTop)
        val thumbHeight = computeScrollbarThumb(trackTop, trackBottom).second
        val travel = max(1, trackHeight - thumbHeight)
        val fraction = ((mouseY - trackTop - scrollbarDragOffset) / travel.toDouble()).coerceIn(0.0, 1.0)
        contentScroll = fraction * contentMaxScroll
    }

    private fun computeScrollbarThumb(trackTop: Int, trackBottom: Int): Pair<Int, Int> {
        val trackHeight = max(1, trackBottom - trackTop)
        val visibleHeight = max(1, bodyBottom - bodyTop)
        val totalHeight = visibleHeight + contentMaxScroll
        val thumbHeight = max(18, (trackHeight * (visibleHeight / totalHeight)).toInt()).coerceAtMost(trackHeight)
        val fraction = if (contentMaxScroll > 0.0) {
            (contentScroll / contentMaxScroll).coerceIn(0.0, 1.0)
        }
        else {
            0.0
        }

        val thumbY = trackTop + ((trackHeight - thumbHeight) * fraction).toInt()
        return thumbY to thumbHeight
    }

    private fun scrollContent(delta: Double) {
        contentScroll = (contentScroll + delta).coerceIn(0.0, contentMaxScroll)
    }

    private fun navigateBack() {
        if (backHistory.isEmpty()) {
            return
        }

        val previousId = backHistory.removeAt(backHistory.lastIndex)
        forwardHistory.add(currentPage.id)
        selectPage(previousId, recordHistory = false)
    }

    private fun navigateForward() {
        if (forwardHistory.isEmpty()) {
            return
        }

        val nextId = forwardHistory.removeAt(forwardHistory.lastIndex)
        backHistory.add(currentPage.id)
        selectPage(nextId, recordHistory = false)
    }

    private fun playClickSound() {
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val now = System.nanoTime()
        val deltaSeconds = ((now - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0.0f, 0.05f)
        lastFrameNanos = now

        for (state in viewportStates.values) {
            state.step(deltaSeconds)
        }

        clickableAreas.clear()
        viewportHits.clear()
        var pendingTooltip: List<Component>? = null

        pGuiGraphics.fill(0, 0, width, height, HandbookTheme.DESK_OVERLAY)

        HandbookGraphics.drawFramedBox(
            pGuiGraphics,
            windowLeft - 3,
            windowTop - 3,
            windowWidth + 6,
            windowHeight + 6,
            HandbookTheme.BINDER_OUTER,
            HandbookTheme.BINDER_BEVEL
        )

        HandbookGraphics.drawFramedBox(
            pGuiGraphics,
            windowLeft,
            windowTop,
            windowWidth,
            windowHeight,
            HandbookTheme.PAPER_BG,
            HandbookTheme.BINDER_INNER
        )

        val headerTooltip = renderHeaderBar(pGuiGraphics, pMouseX, pMouseY)

        if (headerTooltip != null) {
            pendingTooltip = headerTooltip
        }

        renderSidebar(pGuiGraphics, pMouseX, pMouseY)
        renderBreadcrumbBar(pGuiGraphics, pMouseX, pMouseY)

        val contentTooltip = renderPageContent(pGuiGraphics, pMouseX, pMouseY)

        if (contentTooltip != null) {
            pendingTooltip = contentTooltip
        }

        renderScrollbar(pGuiGraphics, pMouseX, pMouseY)

        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        if (pendingTooltip != null) {
            pGuiGraphics.renderComponentTooltip(font, pendingTooltip, pMouseX, pMouseY)
        }
    }

    private fun renderHeaderBar(graphics: GuiGraphics, mouseX: Int, mouseY: Int): List<Component>? {
        val x = windowLeft
        val y = windowTop
        var tooltip: List<Component>? = null

        graphics.fill(x, y, x + windowWidth, y + HEADER_HEIGHT, HandbookTheme.HEADER_BAR)
        graphics.fill(x, y + HEADER_HEIGHT - 1, x + windowWidth, y + HEADER_HEIGHT, HandbookTheme.ACCENT)

        HandbookGraphics.drawBookGlyph(graphics, x + 7, y + 3, false)
        graphics.drawString(font, document.title.uppercase(), x + 24, y + 6, HandbookTheme.HEADER_TEXT, false)

        val titleEnd = x + 24 + font.width(document.title.uppercase()) + 8
        val editionWidth = (font.width(document.edition) * 0.72f).toInt() + 8

        if (titleEnd + editionWidth < x + windowWidth - 150) {
            HandbookGraphics.drawFramedBox(
                graphics,
                titleEnd,
                y + 4,
                editionWidth,
                12,
                HandbookTheme.BUTTON_DARK_BG,
                HandbookTheme.BUTTON_DARK_BORDER
            )
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                document.edition,
                titleEnd + editionWidth * 0.5f,
                (y + 7).toFloat(),
                0.72f,
                HandbookTheme.HEADER_MUTED,
                centered = true
            )
        }

        var cursorRight = x + windowWidth - 6
        val buttonY = y + 3
        val buttonH = 14

        fun addHeaderButton(
            label: String,
            tip: String,
            enabled: Boolean,
            accent: Boolean,
            action: () -> Unit
        ) {
            val buttonW = max(16, font.width(label) + 10)
            cursorRight -= buttonW

            val hovered = enabled && mouseX >= cursorRight && mouseX < cursorRight + buttonW &&
                mouseY >= buttonY && mouseY < buttonY + buttonH

            val fill = when {
                !enabled -> 0xFF28303A.toInt()
                accent && hovered -> HandbookTheme.ACCENT_HOVER
                accent -> HandbookTheme.ACCENT
                hovered -> HandbookTheme.BUTTON_DARK_HOVER
                else -> HandbookTheme.BUTTON_DARK_BG
            }

            val border = when {
                !enabled -> 0xFF394450.toInt()
                accent -> 0xFF6DA6D9.toInt()
                hovered -> 0xFF7B93AB.toInt()
                else -> HandbookTheme.BUTTON_DARK_BORDER
            }

            val ink = if (enabled) {
                HandbookTheme.HEADER_TEXT
            }
            else {
                0xFF63707E.toInt()
            }

            HandbookGraphics.drawFramedBox(graphics, cursorRight, buttonY, buttonW, buttonH, fill, border)
            graphics.drawString(font, label, cursorRight + (buttonW - font.width(label)) / 2, buttonY + 4, ink, false)

            if (enabled) {
                clickableAreas.add(ClickArea(cursorRight, buttonY, buttonW, buttonH, action))
            }

            if (mouseX >= cursorRight && mouseX < cursorRight + buttonW && mouseY >= buttonY && mouseY < buttonY + buttonH) {
                tooltip = listOf(Component.literal(tip))
            }

            cursorRight -= 4
        }

        addHeaderButton("X", "Close handbook (Esc)", enabled = true, accent = false) {
            onClose()
        }

        if (returnScreen != null) {
            addHeaderButton("Back to JEI", "Return to JEI recipe screen (Esc)", enabled = true, accent = true) {
                onClose()
            }
        }

        val primaryStack = primaryPageItemStack(currentPage)

        if (HandbookJeiBridge.isJeiLoaded && !primaryStack.isEmpty) {
            addHeaderButton("Recipes", "Open JEI recipes for ${primaryStack.hoverName.string}", enabled = true, accent = false) {
                HandbookJeiBridge.showRecipesForItem?.invoke(primaryStack)
            }
        }

        addHeaderButton(">", "Forward in history (Alt+Right)", enabled = forwardHistory.isNotEmpty(), accent = false) {
            navigateForward()
        }

        addHeaderButton("<", "Back in history (Alt+Left)", enabled = backHistory.isNotEmpty(), accent = false) {
            navigateBack()
        }

        return tooltip
    }

    private fun renderSidebar(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val x = windowLeft
        val y = windowTop + HEADER_HEIGHT
        val h = windowHeight - HEADER_HEIGHT

        graphics.fill(x, y, x + sidebarWidth, y + h, HandbookTheme.SIDEBAR_BG)
        graphics.fill(x + sidebarWidth, y, x + sidebarWidth + 1, y + h, HandbookTheme.SIDEBAR_DIVIDER)

        val searchFocused = searchBox?.isFocused == true
        HandbookGraphics.drawFramedBox(
            graphics,
            x + 6,
            y + 5,
            sidebarWidth - 12,
            SEARCH_HEIGHT,
            HandbookTheme.PAPER_CARD,
            if (searchFocused) HandbookTheme.ACCENT else HandbookTheme.SIDEBAR_DIVIDER
        )

        if (searchQuery.isEmpty() && !searchFocused) {
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                "Search manual...",
                (x + 10).toFloat(),
                (y + 9).toFloat(),
                0.84f,
                HandbookTheme.INK_MUTED
            )
        }

        val listTop = y + SEARCH_HEIGHT + 10
        val listBottom = windowTop + windowHeight - 4
        val listHeight = max(20, listBottom - listTop)

        graphics.fill(x + 6, listTop - 3, x + sidebarWidth - 6, listTop - 2, HandbookTheme.SIDEBAR_DIVIDER)

        graphics.enableScissor(x, listTop, x + sidebarWidth, listBottom)

        var drawY = listTop - sidebarScroll.toInt()
        val startY = drawY

        if (searchQuery.trim().isNotEmpty()) {
            val matches = HandbookRepository.search(searchQuery)

            if (matches.isEmpty()) {
                graphics.drawString(font, "No matches", x + 10, drawY + 6, HandbookTheme.INK_MUTED, false)
                drawY += 20
            }
            else {
                for (page in matches) {
                    drawY = renderSidebarPageRow(graphics, page, x, drawY, listTop, listBottom, mouseX, mouseY, indented = false, showSection = true)
                }
            }
        }
        else {
            for (section in document.sections) {
                val expanded = section.id in expandedSections
                val rowH = 18
                val hovered = mouseX in x until (x + sidebarWidth) &&
                    mouseY in max(drawY, listTop) until min(drawY + rowH, listBottom)

                val bg = when {
                    hovered -> HandbookTheme.SIDEBAR_HOVER
                    section.id == currentPage.sectionId -> HandbookTheme.SIDEBAR_SECTION_BG
                    else -> HandbookTheme.SIDEBAR_BG
                }

                graphics.fill(x, drawY, x + sidebarWidth, drawY + rowH, bg)
                graphics.fill(x, drawY + rowH - 1, x + sidebarWidth, drawY + rowH, 0xFFCFD6DF.toInt())

                val chevron = if (expanded) {
                    "v"
                }
                else {
                    ">"
                }

                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    chevron,
                    (x + 5).toFloat(),
                    (drawY + 6).toFloat(),
                    0.75f,
                    HandbookTheme.INK_SECONDARY
                )

                val sectionStack = section.iconItemId?.let { HandbookRepository.resolveItemStack(it) } ?: ItemStack.EMPTY
                var textX = x + 13

                if (!sectionStack.isEmpty) {
                    drawMiniItem(graphics, sectionStack, x + 12, drawY + 3, 0.68f)
                    textX = x + 25
                }

                val label = trimToWidth("${section.code} ${section.title}", sidebarWidth - (textX - x) - 5)
                graphics.drawString(font, label, textX, drawY + 5, HandbookTheme.INK_PRIMARY, false)

                if (drawY + rowH > listTop && drawY < listBottom) {
                    val clipY0 = max(drawY, listTop)
                    val clipY1 = min(drawY + rowH, listBottom)

                    clickableAreas.add(ClickArea(x, clipY0, sidebarWidth, clipY1 - clipY0) {
                        if (section.id in expandedSections) {
                            if (section.id == currentPage.sectionId) {
                                expandedSections.remove(section.id)
                            }
                            else {
                                section.pages.firstOrNull()?.let { selectPage(it.id) }
                            }
                        }
                        else {
                            expandedSections.add(section.id)
                            section.pages.firstOrNull()?.let { selectPage(it.id) }
                        }
                    })
                }

                drawY += rowH

                if (expanded) {
                    for (page in section.pages) {
                        drawY = renderSidebarPageRow(graphics, page, x, drawY, listTop, listBottom, mouseX, mouseY, indented = true, showSection = false)
                    }
                }
            }
        }

        graphics.disableScissor()

        val totalHeight = drawY - startY
        sidebarMaxScroll = max(0.0, (totalHeight - listHeight).toDouble())
        sidebarScroll = sidebarScroll.coerceIn(0.0, sidebarMaxScroll)
    }

    private fun renderSidebarPageRow(
        graphics: GuiGraphics,
        page: HandbookPage,
        x: Int,
        y: Int,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int,
        indented: Boolean,
        showSection: Boolean
    ): Int {
        val rowH = if (showSection) {
            24
        }
        else {
            16
        }

        val active = page.id == currentPage.id
        val hovered = mouseX in x until (x + sidebarWidth) &&
            mouseY in max(y, clipTop) until min(y + rowH, clipBottom)

        val bg = when {
            active -> HandbookTheme.SIDEBAR_ACTIVE
            hovered -> HandbookTheme.SIDEBAR_HOVER
            else -> HandbookTheme.SIDEBAR_BG
        }

        graphics.fill(x, y, x + sidebarWidth, y + rowH, bg)

        if (active) {
            graphics.fill(x, y, x + 3, y + rowH, HandbookTheme.ACCENT)
        }

        val leftPad = if (indented) {
            10
        }
        else {
            6
        }

        val stack = page.iconItemId?.let { HandbookRepository.resolveItemStack(it) } ?: ItemStack.EMPTY
        var textX = x + leftPad

        if (!stack.isEmpty) {
            drawMiniItem(graphics, stack, x + leftPad, y + 2, 0.65f)
            textX = x + leftPad + 13
        }

        val maxW = sidebarWidth - (textX - x) - 5
        val label = trimToWidth(page.title, maxW)
        val ink = if (active) {
            HandbookTheme.ACCENT_HOVER
        }
        else {
            HandbookTheme.INK_PRIMARY
        }

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            label,
            textX.toFloat(),
            (y + 4).toFloat(),
            0.86f,
            ink
        )

        if (showSection) {
            val sub = trimToWidth("${page.code} ${page.sectionTitle}", maxW)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                sub,
                textX.toFloat(),
                (y + 14).toFloat(),
                0.72f,
                HandbookTheme.INK_MUTED
            )
        }

        if (y + rowH > clipTop && y < clipBottom) {
            val clipY0 = max(y, clipTop)
            val clipY1 = min(y + rowH, clipBottom)
            clickableAreas.add(ClickArea(x, clipY0, sidebarWidth, clipY1 - clipY0) {
                selectPage(page.id)
            })
        }

        return y + rowH
    }

    private fun renderBreadcrumbBar(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val x = contentLeft
        val y = windowTop + HEADER_HEIGHT
        val w = windowLeft + windowWidth - contentLeft

        graphics.fill(x, y, x + w, y + BREADCRUMB_HEIGHT, HandbookTheme.PAPER_BAND)
        graphics.fill(x, y + BREADCRUMB_HEIGHT - 1, x + w, y + BREADCRUMB_HEIGHT, HandbookTheme.PAPER_RULE)

        val crumb = "${currentPage.sectionTitle}  /  ${currentPage.code} ${currentPage.title}"
        val trimmedCrumb = trimToWidth(crumb, w - 76)
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            trimmedCrumb,
            (x + CONTENT_PADDING_X).toFloat(),
            (y + 5).toFloat(),
            0.82f,
            HandbookTheme.INK_SECONDARY
        )

        val allPages = document.allPages
        val currentIndex = allPages.indexOfFirst { it.id == currentPage.id }
        val prevPage = if (currentIndex > 0) allPages[currentIndex - 1] else null
        val nextPage = if (currentIndex in 0 until allPages.lastIndex) allPages[currentIndex + 1] else null

        var rightX = x + w - 6
        val btnY = y + 2
        val btnH = 11

        fun addStepButton(label: String, target: HandbookPage?) {
            val btnW = font.width(label) + 8
            rightX -= btnW
            val enabled = target != null
            val hovered = enabled && mouseX in rightX until (rightX + btnW) && mouseY in btnY until (btnY + btnH)

            val fill = when {
                !enabled -> HandbookTheme.PAPER_BAND
                hovered -> HandbookTheme.BUTTON_HOVER
                else -> HandbookTheme.BUTTON_BG
            }

            val border = if (enabled) {
                HandbookTheme.BUTTON_BORDER
            }
            else {
                HandbookTheme.PAPER_RULE
            }

            val ink = if (enabled) {
                HandbookTheme.INK_PRIMARY
            }
            else {
                HandbookTheme.INK_MUTED
            }

            HandbookGraphics.drawFramedBox(graphics, rightX, btnY, btnW, btnH, fill, border)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                label,
                rightX + btnW * 0.5f,
                (btnY + 3).toFloat(),
                0.78f,
                ink,
                centered = true
            )

            if (target != null) {
                clickableAreas.add(ClickArea(rightX, btnY, btnW, btnH) {
                    selectPage(target.id)
                })
            }

            rightX -= 3
        }

        addStepButton("Next >", nextPage)
        addStepButton("< Prev", prevPage)
    }

    private fun renderPageContent(graphics: GuiGraphics, mouseX: Int, mouseY: Int): List<Component>? {
        val x = contentLeft + CONTENT_PADDING_X
        val clipLeft = contentLeft
        val clipRight = scrollbarX - 2
        val visibleHeight = max(20, bodyBottom - bodyTop)
        var tooltip: List<Component>? = null

        graphics.enableScissor(clipLeft, bodyTop, clipRight, bodyBottom)

        var y = bodyTop + 10 - contentScroll.toInt()
        val startY = y

        y = renderPageTitleHeader(graphics, currentPage, x, y, contentWidth)

        var modelCounter = 0

        for (block in currentPage.blocks) {
            when (block) {
                is HandbookBlock.Subheading -> {
                    y += 4
                    graphics.fill(x, y + 1, x + 3, y + 10, HandbookTheme.ACCENT)
                    graphics.drawString(font, Component.literal(block.text).withStyle(ChatFormatting.BOLD), x + 7, y + 1, HandbookTheme.INK_PRIMARY, false)
                    graphics.fill(x, y + 12, x + contentWidth, y + 13, HandbookTheme.PAPER_RULE)
                    y += 17
                }

                is HandbookBlock.Paragraph -> {
                    val result = renderRichText(graphics, block.text, x, y, contentWidth, mouseX, mouseY)
                    y = result.nextY + 6

                    if (result.tooltip != null) {
                        tooltip = result.tooltip
                    }
                }

                is HandbookBlock.Steps -> {
                    if (block.title != null) {
                        graphics.drawString(
                            font,
                            Component.literal(block.title).withStyle(ChatFormatting.BOLD),
                            x,
                            y,
                            HandbookTheme.INK_PRIMARY,
                            false
                        )
                        y += 12
                    }

                    block.items.forEachIndexed { index, stepText ->
                        val badgeSize = 11
                        HandbookGraphics.drawFramedBox(
                            graphics,
                            x,
                            y - 1,
                            badgeSize,
                            badgeSize,
                            HandbookTheme.ACCENT,
                            HandbookTheme.ACCENT_HOVER
                        )
                        HandbookGraphics.drawScaledText(
                            graphics,
                            font,
                            (index + 1).toString(),
                            x + badgeSize * 0.5f,
                            (y + 1.5f),
                            0.78f,
                            HandbookTheme.HEADER_TEXT,
                            centered = true
                        )

                        val result = renderRichText(graphics, stepText, x + 16, y, contentWidth - 16, mouseX, mouseY)
                        y = max(y + 13, result.nextY + 4)

                        if (result.tooltip != null) {
                            tooltip = result.tooltip
                        }
                    }

                    y += 4
                }

                is HandbookBlock.Bullets -> {
                    for (itemText in block.items) {
                        graphics.fill(x + 3, y + 3, x + 6, y + 6, HandbookTheme.ACCENT)
                        val result = renderRichText(graphics, itemText, x + 11, y, contentWidth - 11, mouseX, mouseY)
                        y = result.nextY + 3

                        if (result.tooltip != null) {
                            tooltip = result.tooltip
                        }
                    }

                    y += 4
                }

                is HandbookBlock.Callout -> {
                    val badgeWidth = (font.width(block.kind.badge) * 0.72f).toInt() + 8
                    val titleAvailWidth = max(40, contentWidth - 18 - badgeWidth)
                    val titleLines = wrapPlainText(block.title, (titleAvailWidth * 0.88f).toInt())
                    val headerH = max(14, titleLines.size * 10 + 4)
                    val textWidth = contentWidth - 20
                    val lines = wrapRichText(block.text, textWidth)
                    val boxHeight = headerH + 4 + lines.size * LINE_HEIGHT + 6

                    HandbookGraphics.drawFramedBox(
                        graphics,
                        x,
                        y,
                        contentWidth,
                        boxHeight,
                        block.kind.backgroundColor,
                        block.kind.borderColor
                    )

                    if (block.kind == HandbookCalloutKind.Warning || block.kind == HandbookCalloutKind.Caution) {
                        HandbookGraphics.drawHazardBar(
                            graphics,
                            x + 1,
                            y + 1,
                            4,
                            boxHeight - 2,
                            block.kind.accentColor,
                            0xFF232A32.toInt()
                        )
                    }
                    else {
                        graphics.fill(x + 1, y + 1, x + 5, y + boxHeight - 1, block.kind.accentColor)
                    }

                    graphics.fill(x + 10, y + 4, x + 10 + badgeWidth, y + 14, block.kind.accentColor)
                    HandbookGraphics.drawScaledText(
                        graphics,
                        font,
                        block.kind.badge,
                        x + 10 + badgeWidth * 0.5f,
                        (y + 6.5f),
                        0.72f,
                        HandbookTheme.HEADER_TEXT,
                        centered = true
                    )

                    var ty = y + 5

                    for (titleLine in titleLines) {
                        graphics.drawString(
                            font,
                            Component.literal(titleLine).withStyle(ChatFormatting.BOLD),
                            x + 14 + badgeWidth,
                            ty,
                            HandbookTheme.INK_PRIMARY,
                            false
                        )
                        ty += 10
                    }

                    val calloutResult = renderWrappedLines(graphics, lines, x + 10, y + headerH + 4, mouseX, mouseY)

                    if (calloutResult != null) {
                        tooltip = calloutResult
                    }

                    y += boxHeight + 7
                }

                is HandbookBlock.SpecTableRef -> {
                    val rows = HandbookSpecs.evaluate(block.id)
                    y = renderSpecTable(graphics, block.title ?: "Technical Specifications", rows, x, y, contentWidth)
                    y += 7
                }

                is HandbookBlock.ModelFigureRef -> {
                    val key = "${currentPage.id}:model:${block.id}:$modelCounter"
                    modelCounter++
                    val scene = Handbook3DScenes.resolve(block.id, HandbookRepository)
                    val state = viewportStates.getOrPut(key) { ModelViewportState(scene) }
                    val figureHeight = scene.height

                    val result = Handbook3DRenderer.render(
                        graphics,
                        font,
                        scene,
                        state,
                        x,
                        y,
                        contentWidth,
                        figureHeight,
                        bodyTop,
                        bodyBottom,
                        mouseX,
                        mouseY
                    )

                    if (y + figureHeight > bodyTop && y < bodyBottom) {
                        viewportHits.add(
                            ViewportRegion(
                                key = key,
                                x = x,
                                y = max(y, bodyTop),
                                width = contentWidth,
                                height = min(y + figureHeight, bodyBottom) - max(y, bodyTop),
                                scene = scene,
                                state = state,
                                controls = result.controls.filter { it.y + it.height > bodyTop && it.y < bodyBottom }
                            )
                        )
                    }

                    if (result.hoveredTooltip != null && mouseY in bodyTop..bodyBottom) {
                        tooltip = result.hoveredTooltip.map { Component.literal(it) }
                    }

                    y += figureHeight + 3

                    if (block.caption.isNotEmpty()) {
                        y = renderCaption(graphics, block.caption, x, y, contentWidth)
                    }

                    y += 5
                }

                is HandbookBlock.SchematicFigureRef -> {
                    val schematic = HandbookDiagrams.resolveSchematic(block.id)
                    HandbookDiagramRenderer.renderSchematic(
                        graphics,
                        font,
                        schematic,
                        HandbookRepository,
                        x,
                        y,
                        contentWidth,
                        schematic.height
                    )
                    y += schematic.height + 3

                    if (block.caption.isNotEmpty()) {
                        y = renderCaption(graphics, block.caption, x, y, contentWidth)
                    }

                    y += 5
                }

                is HandbookBlock.PlotFigureRef -> {
                    val plot = HandbookDiagrams.resolvePlot(block.id)
                    val plotTip = HandbookDiagramRenderer.renderPlot(
                        graphics,
                        font,
                        plot,
                        x,
                        y,
                        contentWidth,
                        plot.height,
                        mouseX,
                        mouseY
                    )

                    if (plotTip != null && mouseY in bodyTop..bodyBottom) {
                        tooltip = plotTip.map { Component.literal(it) }
                    }

                    y += plot.height + 3

                    if (block.caption.isNotEmpty()) {
                        y = renderCaption(graphics, block.caption, x, y, contentWidth)
                    }

                    y += 5
                }

                is HandbookBlock.ItemRow -> {
                    val rowResult = renderItemRow(graphics, block.title, block.items, x, y, contentWidth, mouseX, mouseY)
                    y = rowResult.first + 6

                    if (rowResult.second != null) {
                        tooltip = rowResult.second
                    }
                }

                is HandbookBlock.RelatedLinks -> {
                    y = renderRelatedLinks(graphics, block.pageIds, x, y, contentWidth, mouseX, mouseY) + 6
                }
            }
        }

        y = renderPageFooter(graphics, x, y + 6, contentWidth, mouseX, mouseY)

        graphics.disableScissor()

        val totalHeight = y - startY + 12
        contentMaxScroll = max(0.0, (totalHeight - visibleHeight).toDouble())
        contentScroll = contentScroll.coerceIn(0.0, contentMaxScroll)

        return tooltip
    }

    private fun renderPageTitleHeader(
        graphics: GuiGraphics,
        page: HandbookPage,
        x: Int,
        y: Int,
        width: Int
    ): Int {
        val stack = primaryPageItemStack(page)
        var textX = x

        if (!stack.isEmpty) {
            HandbookGraphics.drawFramedBox(graphics, x, y, 26, 26, HandbookTheme.PAPER_CARD, HandbookTheme.PAPER_RULE_STRONG)
            graphics.renderFakeItem(stack, x + 5, y + 5)
            textX = x + 33
        }

        val badgeText = "SEC ${page.code}"
        val badgeW = (font.width(badgeText) * 0.72f).toInt() + 8
        graphics.fill(textX, y, textX + badgeW, y + 10, HandbookTheme.ACCENT)
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            badgeText,
            textX + badgeW * 0.5f,
            (y + 2.5f),
            0.72f,
            HandbookTheme.HEADER_TEXT,
            centered = true
        )

        val titleMaxW = width - (textX - x)
        val titleText = trimBoldToWidth(page.title, titleMaxW)
        graphics.drawString(
            font,
            Component.literal(titleText).withStyle(ChatFormatting.BOLD),
            textX,
            y + 13,
            HandbookTheme.INK_PRIMARY,
            false
        )

        var nextY = y + 27

        if (page.subtitle.isNotEmpty()) {
            val subtitleLines = wrapPlainText(page.subtitle, (width / 0.84f).toInt())

            for (line in subtitleLines) {
                HandbookGraphics.drawScaledText(
                    graphics,
                    font,
                    line,
                    x.toFloat(),
                    nextY.toFloat(),
                    0.84f,
                    HandbookTheme.INK_SECONDARY
                )
                nextY += 9
            }
        }

        nextY += 2
        graphics.fill(x, nextY, x + width, nextY + 2, HandbookTheme.INK_PRIMARY)
        graphics.fill(x, nextY + 3, x + width, nextY + 4, HandbookTheme.PAPER_RULE_STRONG)

        return nextY + 8
    }

    private fun renderSpecTable(
        graphics: GuiGraphics,
        title: String,
        rows: List<HandbookSpecRow>,
        x: Int,
        y: Int,
        width: Int
    ): Int {
        val headerH = 15
        val labelWidth = (width * 0.36f).toInt().coerceIn(72, 130)
        val valueWidth = width - labelWidth - 12

        val measuredHeights = rows.map { row ->
            val valueLines = wrapPlainText(row.value, valueWidth)
            val noteLines = if (row.note.isNotEmpty()) wrapPlainText(row.note, valueWidth) else emptyList()
            val labelLines = wrapPlainText(row.label, labelWidth - 8)
            val rightH = valueLines.size * 9 + noteLines.size * 8
            val leftH = labelLines.size * 9
            max(14, max(leftH, rightH) + 5)
        }

        val totalHeight = headerH + measuredHeights.sum() + 1

        HandbookGraphics.drawFramedBox(graphics, x, y, width, totalHeight, HandbookTheme.PAPER_CARD, HandbookTheme.PAPER_RULE_STRONG)
        graphics.fill(x + 1, y + 1, x + width - 1, y + headerH, HandbookTheme.PAPER_BAND)
        graphics.fill(x + 1, y + headerH, x + width - 1, y + headerH + 1, HandbookTheme.PAPER_RULE_STRONG)

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            title.uppercase(),
            (x + 6).toFloat(),
            (y + 5).toFloat(),
            0.75f,
            HandbookTheme.INK_PRIMARY
        )

        var rowY = y + headerH + 1

        rows.forEachIndexed { index, row ->
            val rowH = measuredHeights[index]
            val fill = if (index % 2 == 0) {
                HandbookTheme.PAPER_CARD
            }
            else {
                HandbookTheme.PAPER_CARD_ALT
            }

            graphics.fill(x + 1, rowY, x + width - 1, rowY + rowH, fill)
            graphics.fill(x + labelWidth, rowY, x + labelWidth + 1, rowY + rowH, HandbookTheme.PAPER_RULE)

            if (index > 0) {
                graphics.fill(x + 1, rowY, x + width - 1, rowY + 1, HandbookTheme.PAPER_RULE)
            }

            var ly = rowY + 3

            for (line in wrapPlainText(row.label, labelWidth - 8)) {
                HandbookGraphics.drawScaledText(graphics, font, line, (x + 5).toFloat(), ly.toFloat(), 0.84f, HandbookTheme.INK_SECONDARY)
                ly += 9
            }

            var ry = rowY + 3

            for (line in wrapPlainText(row.value, valueWidth)) {
                HandbookGraphics.drawScaledText(graphics, font, line, (x + labelWidth + 6).toFloat(), ry.toFloat(), 0.86f, HandbookTheme.CODE_INK)
                ry += 9
            }

            if (row.note.isNotEmpty()) {
                for (line in wrapPlainText(row.note, valueWidth)) {
                    HandbookGraphics.drawScaledText(graphics, font, line, (x + labelWidth + 6).toFloat(), ry.toFloat(), 0.74f, HandbookTheme.INK_MUTED)
                    ry += 8
                }
            }

            rowY += rowH
        }

        return y + totalHeight
    }

    private fun renderItemRow(
        graphics: GuiGraphics,
        title: String?,
        entries: List<HandbookItemEntry>,
        x: Int,
        y: Int,
        width: Int,
        mouseX: Int,
        mouseY: Int
    ): Pair<Int, List<Component>?> {
        var drawY = y
        var tooltip: List<Component>? = null

        if (title != null) {
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                title.uppercase(),
                x.toFloat(),
                drawY.toFloat(),
                0.76f,
                HandbookTheme.INK_SECONDARY
            )
            drawY += 10
        }

        val cardH = 22
        val gap = 4
        var cursorX = x

        for (entry in entries) {
            val stack = HandbookRepository.resolveItemStack(entry.itemId)

            if (stack.isEmpty) {
                continue
            }

            val label = entry.label ?: stack.hoverName.string
            val textW = (font.width(label) * 0.82f).toInt()
            val cardW = min(width, max(62, 24 + textW + 6))

            if (cursorX > x && cursorX + cardW > x + width) {
                cursorX = x
                drawY += cardH + gap
            }

            val visibleY0 = max(drawY, bodyTop)
            val visibleY1 = min(drawY + cardH, bodyBottom)
            val hovered = mouseX in cursorX until (cursorX + cardW) && mouseY in visibleY0 until visibleY1

            val targetPage = HandbookRepository.pageForItemId(entry.itemId)
            val jumpsToOtherPage = targetPage != null && targetPage.id != currentPage.id
            val canOpenJei = HandbookJeiBridge.isJeiLoaded

            val fill = if (hovered && (jumpsToOtherPage || canOpenJei)) {
                HandbookTheme.ACCENT_SOFT
            }
            else {
                HandbookTheme.PAPER_CARD
            }

            val border = if (hovered && (jumpsToOtherPage || canOpenJei)) {
                HandbookTheme.ACCENT
            }
            else {
                HandbookTheme.PAPER_RULE_STRONG
            }

            HandbookGraphics.drawFramedBox(graphics, cursorX, drawY, cardW, cardH, fill, border)
            graphics.renderFakeItem(stack, cursorX + 3, drawY + 3)

            val trimmed = trimToWidth(label, ((cardW - 26) / 0.82f).toInt())
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                trimmed,
                (cursorX + 22).toFloat(),
                (drawY + 8).toFloat(),
                0.82f,
                if (jumpsToOtherPage) HandbookTheme.ACCENT_HOVER else HandbookTheme.INK_PRIMARY
            )

            if (visibleY1 > visibleY0 && (jumpsToOtherPage || canOpenJei)) {
                clickableAreas.add(ClickArea(cursorX, visibleY0, cardW, visibleY1 - visibleY0) {
                    if (jumpsToOtherPage && targetPage != null) {
                        selectPage(targetPage.id)
                    }
                    else if (canOpenJei) {
                        HandbookJeiBridge.showRecipesForItem?.invoke(stack)
                    }
                })
            }

            if (hovered) {
                val hint = when {
                    jumpsToOtherPage && targetPage != null -> "Click to open manual page: ${targetPage.title}"
                    canOpenJei -> "Click to view JEI recipes"
                    else -> null
                }

                tooltip = if (hint != null) {
                    listOf(stack.hoverName, Component.literal(hint).withStyle(ChatFormatting.GRAY))
                }
                else {
                    listOf(stack.hoverName)
                }
            }

            cursorX += cardW + gap
        }

        return (drawY + cardH) to tooltip
    }

    private fun renderRelatedLinks(
        graphics: GuiGraphics,
        pageIds: List<String>,
        x: Int,
        y: Int,
        width: Int,
        mouseX: Int,
        mouseY: Int
    ): Int {
        var drawY = y
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            "SEE ALSO",
            x.toFloat(),
            drawY.toFloat(),
            0.74f,
            HandbookTheme.INK_MUTED
        )
        drawY += 10

        var cursorX = x
        val chipH = 15
        val gap = 4

        for (pageId in pageIds) {
            val page = document.pagesById[pageId]
                ?: continue

            val text = "${page.code} ${page.title} ->"
            val chipW = min(width, (font.width(text) * 0.8f).toInt() + 12)

            if (cursorX > x && cursorX + chipW > x + width) {
                cursorX = x
                drawY += chipH + gap
            }

            val visibleY0 = max(drawY, bodyTop)
            val visibleY1 = min(drawY + chipH, bodyBottom)
            val hovered = mouseX in cursorX until (cursorX + chipW) && mouseY in visibleY0 until visibleY1

            HandbookGraphics.drawFramedBox(
                graphics,
                cursorX,
                drawY,
                chipW,
                chipH,
                if (hovered) HandbookTheme.ACCENT else HandbookTheme.ACCENT_SOFT,
                if (hovered) HandbookTheme.ACCENT_HOVER else HandbookTheme.ACCENT_BORDER
            )

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                text,
                (cursorX + 6).toFloat(),
                (drawY + 4.5f),
                0.8f,
                if (hovered) HandbookTheme.HEADER_TEXT else HandbookTheme.ACCENT_HOVER
            )

            if (visibleY1 > visibleY0) {
                clickableAreas.add(ClickArea(cursorX, visibleY0, chipW, visibleY1 - visibleY0) {
                    selectPage(page.id)
                })
            }

            cursorX += chipW + gap
        }

        return drawY + chipH
    }

    private fun renderPageFooter(graphics: GuiGraphics, x: Int, y: Int, width: Int, mouseX: Int, mouseY: Int): Int {
        graphics.fill(x, y, x + width, y + 1, HandbookTheme.PAPER_RULE_STRONG)

        val allPages = document.allPages
        val currentIndex = allPages.indexOfFirst { it.id == currentPage.id }
        val prevPage = if (currentIndex > 0) allPages[currentIndex - 1] else null
        val nextPage = if (currentIndex in 0 until allPages.lastIndex) allPages[currentIndex + 1] else null
        val buttonY = y + 6
        val buttonH = 18
        val halfW = (width - 8) / 2

        if (prevPage != null) {
            val clipY0 = max(buttonY, bodyTop)
            val clipY1 = min(buttonY + buttonH, bodyBottom)
            val hovered = mouseX in x until (x + halfW) && mouseY in clipY0 until clipY1

            HandbookGraphics.drawFramedBox(
                graphics,
                x,
                buttonY,
                halfW,
                buttonH,
                if (hovered) HandbookTheme.BUTTON_HOVER else HandbookTheme.BUTTON_BG,
                HandbookTheme.BUTTON_BORDER
            )

            val label = trimToWidth("<- ${prevPage.title}", ((halfW - 10) / 0.82f).toInt())
            HandbookGraphics.drawScaledText(graphics, font, label, (x + 5).toFloat(), (buttonY + 6).toFloat(), 0.82f, HandbookTheme.INK_PRIMARY)

            if (clipY1 > clipY0) {
                clickableAreas.add(ClickArea(x, clipY0, halfW, clipY1 - clipY0) {
                    selectPage(prevPage.id)
                })
            }
        }

        if (nextPage != null) {
            val rx = x + width - halfW
            val clipY0 = max(buttonY, bodyTop)
            val clipY1 = min(buttonY + buttonH, bodyBottom)
            val hovered = mouseX in rx until (rx + halfW) && mouseY in clipY0 until clipY1

            HandbookGraphics.drawFramedBox(
                graphics,
                rx,
                buttonY,
                halfW,
                buttonH,
                if (hovered) HandbookTheme.BUTTON_HOVER else HandbookTheme.BUTTON_BG,
                HandbookTheme.BUTTON_BORDER
            )

            val label = trimToWidth("${nextPage.title} ->", ((halfW - 10) / 0.82f).toInt())
            val lw = (font.width(label) * 0.82f).toInt()
            HandbookGraphics.drawScaledText(graphics, font, label, (rx + halfW - 5 - lw).toFloat(), (buttonY + 6).toFloat(), 0.82f, HandbookTheme.INK_PRIMARY)

            if (clipY1 > clipY0) {
                clickableAreas.add(ClickArea(rx, clipY0, halfW, clipY1 - clipY0) {
                    selectPage(nextPage.id)
                })
            }
        }

        return buttonY + buttonH + 4
    }

    private fun renderCaption(graphics: GuiGraphics, caption: String, x: Int, y: Int, width: Int): Int {
        var drawY = y

        for (line in wrapPlainText(caption, (width / 0.78f).toInt())) {
            HandbookGraphics.drawScaledText(graphics, font, line, x.toFloat(), drawY.toFloat(), 0.78f, HandbookTheme.INK_MUTED)
            drawY += 8
        }

        return drawY
    }

    private fun renderScrollbar(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val trackTop = bodyTop + 4
        val trackBottom = bodyBottom - 4
        graphics.fill(scrollbarX, trackTop, scrollbarX + SCROLLBAR_WIDTH, trackBottom, HandbookTheme.SCROLL_TRACK)

        if (contentMaxScroll <= 0.0) {
            return
        }

        val thumb = computeScrollbarThumb(trackTop, trackBottom)
        val hovered = draggingScrollbar || (mouseX in (scrollbarX - 1)..(scrollbarX + SCROLLBAR_WIDTH + 1) && mouseY in thumb.first..(thumb.first + thumb.second))
        val color = if (hovered) {
            HandbookTheme.SCROLL_THUMB_ACTIVE
        }
        else {
            HandbookTheme.SCROLL_THUMB
        }

        graphics.fill(scrollbarX, thumb.first, scrollbarX + SCROLLBAR_WIDTH, thumb.first + thumb.second, color)
    }

    private data class RichSegment(
        val span: InlineSpan,
        val text: String,
        val width: Int
    )

    private data class RichTextResult(
        val nextY: Int,
        val tooltip: List<Component>?
    )

    private fun renderRichText(
        graphics: GuiGraphics,
        text: String,
        x: Int,
        y: Int,
        maxWidth: Int,
        mouseX: Int,
        mouseY: Int
    ): RichTextResult {
        val lines = wrapRichText(text, maxWidth)
        val tip = renderWrappedLines(graphics, lines, x, y, mouseX, mouseY)

        return RichTextResult(y + lines.size * LINE_HEIGHT, tip)
    }

    private fun renderWrappedLines(
        graphics: GuiGraphics,
        lines: List<List<RichSegment>>,
        x: Int,
        startY: Int,
        mouseX: Int,
        mouseY: Int
    ): List<Component>? {
        var y = startY
        var tooltip: List<Component>? = null

        for (line in lines) {
            var cursorX = x

            for (segment in line) {
                when (val span = segment.span) {
                    is InlineSpan.Plain -> {
                        graphics.drawString(font, segment.text, cursorX, y, HandbookTheme.INK_PRIMARY, false)
                    }
                    is InlineSpan.Bold -> {
                        graphics.drawString(
                            font,
                            Component.literal(segment.text).withStyle(ChatFormatting.BOLD),
                            cursorX,
                            y,
                            HandbookTheme.INK_PRIMARY,
                            false
                        )
                    }
                    is InlineSpan.Code -> {
                        graphics.fill(cursorX, y - 1, cursorX + segment.width, y + 9, HandbookTheme.CODE_BG)
                        graphics.drawString(font, segment.text, cursorX + 2, y, HandbookTheme.CODE_INK, false)
                    }
                    is InlineSpan.Link -> {
                        val visibleY0 = max(y - 1, bodyTop)
                        val visibleY1 = min(y + 9, bodyBottom)
                        val hovered = mouseX in cursorX until (cursorX + segment.width) && mouseY in visibleY0 until visibleY1
                        val color = if (hovered) {
                            HandbookTheme.ACCENT_HOVER
                        }
                        else {
                            HandbookTheme.ACCENT
                        }

                        graphics.drawString(font, segment.text, cursorX, y, color, false)
                        graphics.fill(cursorX, y + 8, cursorX + segment.width, y + 9, color)

                        if (visibleY1 > visibleY0) {
                            clickableAreas.add(ClickArea(cursorX, visibleY0, segment.width, visibleY1 - visibleY0) {
                                selectPage(span.pageId)
                            })
                        }

                        if (hovered) {
                            val target = document.pagesById[span.pageId]

                            if (target != null) {
                                tooltip = listOf(Component.literal("Jump to ${target.code} ${target.title}"))
                            }
                        }
                    }
                }

                cursorX += segment.width
            }

            y += LINE_HEIGHT
        }

        return tooltip
    }

    private fun wrapRichText(text: String, maxWidth: Int): List<List<RichSegment>> {
        val spans = InlineTextParser.parse(text)
        val lines = ArrayList<MutableList<RichSegment>>()
        var currentLine = ArrayList<RichSegment>()
        var currentWidth = 0

        fun finishLine() {
            lines.add(currentLine)
            currentLine = ArrayList()
            currentWidth = 0
        }

        for (span in spans) {
            if (span is InlineSpan.Code) {
                val w = font.width(span.text) + 4

                if (currentWidth > 0 && currentWidth + w > maxWidth) {
                    finishLine()
                }

                currentLine.add(RichSegment(span, span.text, w))
                currentWidth += w
                continue
            }

            val spanText = when (span) {
                is InlineSpan.Plain -> span.text
                is InlineSpan.Bold -> span.text
                is InlineSpan.Link -> span.label
                is InlineSpan.Code -> span.text
            }

            val words = splitPreservingSpaces(spanText)

            for (word in words) {
                if (word == "\n") {
                    finishLine()
                    continue
                }

                val isBlank = word.isBlank()

                if (isBlank && currentWidth == 0) {
                    continue
                }

                val wordWidth = measureSpanText(span, word)

                if (currentWidth > 0 && !isBlank && currentWidth + wordWidth > maxWidth) {
                    finishLine()
                }

                currentLine.add(RichSegment(span, word, wordWidth))
                currentWidth += wordWidth
            }
        }

        if (currentLine.isNotEmpty() || lines.isEmpty()) {
            lines.add(currentLine)
        }

        return lines
    }

    private fun measureSpanText(span: InlineSpan, text: String): Int {
        return when (span) {
            is InlineSpan.Bold -> font.width(Component.literal(text).withStyle(ChatFormatting.BOLD))
            is InlineSpan.Code -> font.width(text) + 4
            else -> font.width(text)
        }
    }

    private fun splitPreservingSpaces(text: String): List<String> {
        val tokens = ArrayList<String>()
        val buffer = StringBuilder()
        var inSpace = false

        for (ch in text) {
            if (ch == '\n') {
                if (buffer.isNotEmpty()) {
                    tokens.add(buffer.toString())
                    buffer.clear()
                }

                tokens.add("\n")
                inSpace = false
                continue
            }

            val charIsSpace = ch == ' '

            if (buffer.isNotEmpty() && charIsSpace != inSpace) {
                tokens.add(buffer.toString())
                buffer.clear()
            }

            buffer.append(ch)
            inSpace = charIsSpace
        }

        if (buffer.isNotEmpty()) {
            tokens.add(buffer.toString())
        }

        return tokens
    }

    private fun wrapPlainText(text: String, maxWidth: Int): List<String> {
        val result = ArrayList<String>()

        for (paragraph in text.split('\n')) {
            if (paragraph.isEmpty()) {
                result.add("")
                continue
            }

            val words = paragraph.split(' ')
            val line = StringBuilder()

            for (word in words) {
                val candidate = if (line.isEmpty()) {
                    word
                }
                else {
                    "$line $word"
                }

                if (line.isNotEmpty() && font.width(candidate) > maxWidth) {
                    result.add(line.toString())
                    line.clear()
                    line.append(word)
                }
                else {
                    line.clear()
                    line.append(candidate)
                }
            }

            if (line.isNotEmpty()) {
                result.add(line.toString())
            }
        }

        return result
    }

    private fun trimToWidth(text: String, maxWidth: Int): String {
        if (maxWidth <= 8 || font.width(text) <= maxWidth) {
            return text
        }

        val ellipsis = "..."
        val target = maxWidth - font.width(ellipsis)

        if (target <= 0) {
            return ellipsis
        }

        return font.plainSubstrByWidth(text, target) + ellipsis
    }

    private fun trimBoldToWidth(text: String, maxWidth: Int): String {
        if (maxWidth <= 8 || font.width(Component.literal(text).withStyle(ChatFormatting.BOLD)) <= maxWidth) {
            return text
        }

        val ellipsis = "..."
        var end = text.length

        while (end > 1 && font.width(Component.literal(text.substring(0, end) + ellipsis).withStyle(ChatFormatting.BOLD)) > maxWidth) {
            end--
        }

        return text.substring(0, end) + ellipsis
    }

    private fun drawMiniItem(graphics: GuiGraphics, stack: ItemStack, x: Int, y: Int, scale: Float) {
        val pose = graphics.pose()
        pose.pushPose()
        pose.translate(x.toDouble(), y.toDouble(), 0.0)
        pose.scale(scale, scale, 1.0f)
        graphics.renderFakeItem(stack, 0, 0)
        pose.popPose()
    }

    private fun primaryPageItemStack(page: HandbookPage): ItemStack {
        val iconId = page.iconItemId

        if (iconId != null) {
            val stack = HandbookRepository.resolveItemStack(iconId)

            if (!stack.isEmpty) {
                return stack
            }
        }

        for (itemId in page.itemIds) {
            val stack = HandbookRepository.resolveItemStack(itemId)

            if (!stack.isEmpty) {
                return stack
            }
        }

        return ItemStack.EMPTY
    }

    private data class ClickArea(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val onClick: () -> Unit
    ) {
        fun contains(mouseX: Double, mouseY: Double): Boolean {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
        }
    }

    private data class ViewportRegion(
        val key: String,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val scene: Handbook3DScene,
        val state: ModelViewportState,
        val controls: List<ViewportControlHit>
    ) {
        fun contains(mouseX: Double, mouseY: Double): Boolean {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
        }
    }

    companion object {
        private const val HEADER_HEIGHT = 21
        private const val BREADCRUMB_HEIGHT = 16
        private const val SEARCH_HEIGHT = 14
        private const val CONTENT_PADDING_X = 11
        private const val SCROLLBAR_WIDTH = 5
        private const val LINE_HEIGHT = 10
        private const val SCROLL_STEP = 28.0

        private const val KEY_ESCAPE = 256
        private const val KEY_ENTER = 257
        private const val KEY_RIGHT = 262
        private const val KEY_LEFT = 263
        private const val KEY_DOWN = 264
        private const val KEY_UP = 265
        private const val KEY_PAGE_UP = 266
        private const val KEY_PAGE_DOWN = 267
        private const val KEY_HOME = 268
        private const val KEY_END = 269
        private const val KEY_F = 70
        private const val KEY_SLASH = 47

        fun createScreen(pageId: String? = null, returnScreen: Screen? = null): HandbookScreen {
            return HandbookScreen(pageId, returnScreen)
        }

        fun open(pageId: String? = null, returnScreen: Screen? = null) {
            Minecraft.getInstance().setScreen(HandbookScreen(pageId, returnScreen))
        }

        fun openForItem(stack: ItemStack, returnScreen: Screen? = null): Boolean {
            val page = HandbookRepository.pageForItemStack(stack)
                ?: return false

            open(page.id, returnScreen)
            return true
        }

        fun openForBlockHit(level: Level, hitResult: BlockHitResult, player: Player): Boolean {
            val pos = hitResult.blockPos
            val state = level.getBlockState(pos)

            val cloned = try {
                state.getCloneItemStack(hitResult, level, pos, player)
            }
            catch (_: Throwable) {
                ItemStack.EMPTY
            }

            if (!cloned.isEmpty && openForItem(cloned)) {
                return true
            }

            val blockEntity = level.getBlockEntity(pos)
            val representativePos = when (blockEntity) {
                is MultiblockDelegateBlockEntity -> blockEntity.representativePos
                is MultiblockDelegateCellBlockEntity<*> -> blockEntity.representativePos
                else -> null
            }

            if (representativePos != null) {
                val repState = level.getBlockState(representativePos)
                val repPage = HandbookRepository.pageForBlock(repState.block)

                if (repPage != null) {
                    open(repPage.id)
                    return true
                }
            }

            val directPage = HandbookRepository.pageForBlock(state.block)

            if (directPage != null) {
                open(directPage.id)
                return true
            }

            return false
        }

        fun openForHoveredOrTargeted(): Boolean {
            val mc = Minecraft.getInstance()
            val hoveredJei = HandbookJeiBridge.getIngredientUnderMouse?.invoke()

            if (hoveredJei != null && !hoveredJei.isEmpty) {
                if (openForItem(hoveredJei, mc.screen)) {
                    return true
                }
            }

            val screen = mc.screen

            if (screen is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) {
                val hoveredSlot = screen.slotUnderMouse

                if (hoveredSlot != null && hoveredSlot.hasItem()) {
                    if (openForItem(hoveredSlot.item, screen)) {
                        return true
                    }
                }
            }

            val level = mc.level
            val player = mc.player
            val hit = mc.hitResult

            if (screen == null && level != null && player != null && hit is BlockHitResult) {
                if (openForBlockHit(level, hit, player)) {
                    return true
                }
            }

            return false
        }
    }
}
