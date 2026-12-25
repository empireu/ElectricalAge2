package org.eln2.mc.client.screens

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import org.eln2.mc.ClientOnly
import org.eln2.mc.LOG
import org.eln2.mc.client.handbook.HandbookDocument
import org.eln2.mc.client.handbook.HandbookElement
import org.eln2.mc.client.handbook.HandbookGraphics
import org.eln2.mc.client.handbook.HandbookJeiBridge
import org.eln2.mc.client.handbook.HandbookNavigator
import org.eln2.mc.client.handbook.HandbookPage
import org.eln2.mc.client.handbook.HandbookPageLayout
import org.eln2.mc.client.handbook.HandbookPageLayouter
import org.eln2.mc.client.handbook.HandbookRenderContext
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.handbook.HandbookSidebar
import org.eln2.mc.client.handbook.HandbookText
import org.eln2.mc.client.handbook.HandbookTheme
import org.eln2.mc.client.handbook.ModelViewportState
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateCellBlockEntity
import org.lwjgl.glfw.GLFW
import kotlin.math.max
import kotlin.math.min

@ClientOnly
class HandbookScreen(
    initialPageId: String? = null,
    private val returnScreen: Screen? = null
) : Screen(HandbookText.component("title")), HandbookNavigator {
    private val document: HandbookDocument = HandbookRepository.document
    private val sidebar = HandbookSidebar(document, this)
    private val backHistory = ArrayList<HandbookPage>()
    private val forwardHistory = ArrayList<HandbookPage>()
    private val viewportStates = HashMap<String, ModelViewportState>()

    private var currentPage = initialPageId?.let { document.pagesById[it] } ?: HandbookRepository.defaultPage()
    private var pageLayout: HandbookPageLayout? = null
    private var draggedElement: HandbookElement? = null
    private var contentScroll = 0.0
    private var isDraggingScrollbar = false
    private var scrollbarDragOffset = 0.0
    private var lastFrameNanos = System.nanoTime()

    private lateinit var searchBox: EditBox
    private lateinit var backButton: HeaderButton
    private lateinit var forwardButton: HeaderButton
    private lateinit var recipesButton: HeaderButton
    private var headerButtons = emptyList<HeaderButton>()
    private var headerTitle: Component = Component.empty()

    private var windowLeft = 0
    private var windowTop = 0
    private var windowWidth = 0
    private var windowHeight = 0
    private var sidebarWidth = 0
    private var contentLeft = 0
    private var contentWidth = 0
    private var bodyTop = 0
    private var bodyBottom = 0
    private var scrollbarX = 0

    init {
        sidebar.showPage(currentPage)
        HandbookRepository.lastOpenedPageId = currentPage.id
    }

    private val contentX get() = contentLeft + CONTENT_PADDING_X
    private val contentY get() = bodyTop + CONTENT_PADDING_Y - contentScroll.toInt()
    private val maxContentScroll get() = max(0, layout().height + CONTENT_PADDING_Y - (bodyBottom - bodyTop)).toDouble()

    private val trackTop get() = bodyTop + 4
    private val trackHeight get() = max(1, bodyBottom - 4 - trackTop)

    private val thumbHeight: Int
        get() {
            val visibleHeight = bodyBottom - bodyTop
            val proportional = (trackHeight * visibleHeight / (visibleHeight + maxContentScroll)).toInt()

            return min(trackHeight, max(MIN_THUMB_HEIGHT, proportional))
        }

    private val thumbTop get() = trackTop + ((trackHeight - thumbHeight) * contentScroll / maxContentScroll).toInt()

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

    private class SearchBox(font: Font, x: Int, y: Int, width: Int) :
        EditBox(font, x, y, width, 10, HandbookText.component("search")) {
        override fun renderWidget(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
            super.renderWidget(ShadowlessGraphics(pGuiGraphics), pMouseX, pMouseY, pPartialTick)
        }
    }

    private fun layout(): HandbookPageLayout {
        return pageLayout
            ?: HandbookPageLayouter(font, document, this, viewportStates)
                .layout(currentPage, contentWidth)
                .also { pageLayout = it }
    }

    override fun init() {
        computeWindow()
        pageLayout = null

        val listTop = windowTop + HEADER_HEIGHT + SEARCH_HEIGHT + 10
        sidebar.layout(font, windowLeft, listTop, sidebarWidth, max(20, windowTop + windowHeight - 4 - listTop))

        searchBox = SearchBox(font, windowLeft + 9, windowTop + HEADER_HEIGHT + 8, sidebarWidth - 18)
        searchBox.setMaxLength(64)
        searchBox.setBordered(false)
        searchBox.setTextColor(HandbookTheme.INK_PRIMARY)
        searchBox.value = sidebar.query
        searchBox.setResponder { sidebar.query = it }
        addRenderableWidget(searchBox)

        createHeaderButtons()
        updateHeader()
    }

    private fun computeWindow() {
        windowWidth = min(width - 18, 560).coerceAtLeast(min(width - 6, 300))
        windowHeight = min(height - 16, 344).coerceAtLeast(min(height - 6, 200))
        windowLeft = (width - windowWidth) / 2
        windowTop = (height - windowHeight) / 2
        sidebarWidth = max(88, min((windowWidth * 0.30f).toInt(), 166))
        contentLeft = windowLeft + sidebarWidth + 1
        scrollbarX = windowLeft + windowWidth - SCROLLBAR_WIDTH - 4
        contentWidth = max(60, scrollbarX - contentLeft - CONTENT_PADDING_X * 2)
        bodyTop = windowTop + HEADER_HEIGHT + BREADCRUMB_HEIGHT
        bodyBottom = windowTop + windowHeight - 4
    }

    private fun createHeaderButtons() {
        fun button(label: String, tooltip: String, isAccent: Boolean = false, action: () -> Unit) =
            HeaderButton(font.width(HandbookText.component(label)) + 10, label, tooltip, isAccent, action)

        val closeButton = HeaderButton(16, "close", "close.tooltip", false, ::onClose)
        backButton = button("back", "back.tooltip", action = ::navigateBack)
        forwardButton = button("forward", "forward.tooltip", action = ::navigateForward)
        recipesButton = button("recipes", "show_recipes") { showRecipes(HandbookRepository.iconOf(currentPage)) }

        val returnButton = when {
            returnScreen == null -> null
            HandbookJeiBridge.isRecipeScreen(returnScreen) -> {
                button("return_to_jei", "return_to_jei.tooltip", isAccent = true, action = ::onClose)
            }
            else -> button("return", "return.tooltip", isAccent = true, action = ::onClose)
        }

        headerButtons = listOfNotNull(closeButton, returnButton, recipesButton, forwardButton, backButton)
        headerButtons.forEach { addRenderableWidget(it) }
    }

    private fun updateHeader() {
        backButton.active = backHistory.isNotEmpty()
        forwardButton.active = forwardHistory.isNotEmpty()
        recipesButton.visible = HandbookJeiBridge.isJeiLoaded && !HandbookRepository.iconOf(currentPage).isEmpty

        var right = windowLeft + windowWidth - 6

        for (button in headerButtons) {
            if (button.visible) {
                right -= button.width
                button.x = right
                button.y = windowTop + 3
                right -= 4
            }
        }

        val titleWidth = max(24, right - windowLeft - HEADER_TITLE_X - 4)
        headerTitle = Component.literal(HandbookGraphics.trimBoldToWidth(font, document.title, titleWidth))
            .withStyle(ChatFormatting.BOLD)
    }

    fun scrollTo(offset: Double) {
        contentScroll = max(0.0, offset)
    }

    override fun openPage(pageId: String) {
        val target = document.pagesById[pageId]
            ?: return

        if (target === currentPage) {
            contentScroll = 0.0
            return
        }

        backHistory.add(currentPage)
        forwardHistory.clear()
        showPage(target)
    }

    override fun showRecipes(stack: ItemStack) {
        HandbookJeiBridge.showRecipes?.invoke(stack, returnScreen)
    }

    private fun showPage(page: HandbookPage) {
        draggedElement?.mouseReleased()
        draggedElement = null
        isDraggingScrollbar = false
        currentPage = page
        contentScroll = 0.0
        pageLayout = null
        HandbookRepository.lastOpenedPageId = page.id
        sidebar.showPage(page)
        updateHeader()
    }

    private fun navigateBack() {
        val previous = backHistory.removeLastOrNull()
            ?: return

        forwardHistory.add(currentPage)
        showPage(previous)
    }

    private fun navigateForward() {
        val next = forwardHistory.removeLastOrNull()
            ?: return

        backHistory.add(currentPage)
        showPage(next)
    }

    override fun isPauseScreen(): Boolean {
        return false
    }

    override fun onClose() {
        Minecraft.getInstance().setScreen(returnScreen)
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        if (pKeyCode == GLFW.GLFW_KEY_ESCAPE && searchBox.isFocused) {
            setFocused(null)
            return true
        }

        if (pKeyCode == GLFW.GLFW_KEY_F && hasControlDown()) {
            setFocused(searchBox)
            return true
        }

        if (searchBox.isFocused && pKeyCode != GLFW.GLFW_KEY_TAB) {
            if (pKeyCode == GLFW.GLFW_KEY_ENTER || pKeyCode == GLFW.GLFW_KEY_KP_ENTER) {
                openFirstSearchResult()
            }
            else {
                searchBox.keyPressed(pKeyCode, pScanCode, pModifiers)
            }

            return true
        }

        when (pKeyCode) {
            GLFW.GLFW_KEY_PAGE_DOWN -> scrollContent(PAGE_SCROLL_STEP)
            GLFW.GLFW_KEY_PAGE_UP -> scrollContent(-PAGE_SCROLL_STEP)
            GLFW.GLFW_KEY_DOWN -> scrollContent(SCROLL_STEP)
            GLFW.GLFW_KEY_UP -> scrollContent(-SCROLL_STEP)
            GLFW.GLFW_KEY_HOME -> scrollContent(-maxContentScroll)
            GLFW.GLFW_KEY_END -> scrollContent(maxContentScroll)
            else -> {
                if (!hasAltDown()) {
                    return super.keyPressed(pKeyCode, pScanCode, pModifiers)
                }

                when (pKeyCode) {
                    GLFW.GLFW_KEY_LEFT -> navigateBack()
                    GLFW.GLFW_KEY_RIGHT -> navigateForward()
                    else -> return super.keyPressed(pKeyCode, pScanCode, pModifiers)
                }
            }
        }

        return true
    }

    private fun openFirstSearchResult() {
        if (searchBox.value.isBlank()) {
            return
        }

        val result = HandbookRepository.search(searchBox.value).firstOrNull()
            ?: return

        openPage(result.id)
        setFocused(null)
    }

    override fun charTyped(pCodePoint: Char, pModifiers: Int): Boolean {
        if (pCodePoint == '/' && !searchBox.isFocused) {
            setFocused(searchBox)
            return true
        }

        return super.charTyped(pCodePoint, pModifiers)
    }

    private fun scrollContent(amount: Double) {
        contentScroll = (contentScroll + amount).coerceIn(0.0, maxContentScroll)
    }

    private fun isInContent(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= contentLeft && mouseX < scrollbarX - 2 && mouseY >= bodyTop && mouseY < bodyBottom
    }

    private inline fun dispatchToContent(
        mouseX: Double,
        mouseY: Double,
        action: (HandbookElement, Double, Double) -> Boolean
    ): Boolean {
        if (!isInContent(mouseX, mouseY)) {
            return false
        }

        val localY = mouseY - contentY
        val placed = layout().elements.firstOrNull { localY >= it.y && localY < it.y + it.element.height }
            ?: return false

        return action(placed.element, mouseX - contentX, localY - placed.y)
    }

    override fun mouseScrolled(pMouseX: Double, pMouseY: Double, pDelta: Double): Boolean {
        if (sidebar.contains(pMouseX, pMouseY)) {
            sidebar.scroll(-pDelta * SCROLL_STEP)
            return true
        }

        if (hasShiftDown()) {
            val isHandled = dispatchToContent(pMouseX, pMouseY) { element, x, y ->
                element.mouseScrolled(x, y, pDelta)
            }

            if (isHandled) {
                return true
            }
        }

        scrollContent(-pDelta * SCROLL_STEP)

        return true
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (pButton == GLFW.GLFW_MOUSE_BUTTON_4) {
            navigateBack()
            return true
        }

        if (pButton == GLFW.GLFW_MOUSE_BUTTON_5) {
            navigateForward()
            return true
        }

        val isHandled = super.mouseClicked(pMouseX, pMouseY, pButton)

        if (!searchBox.isMouseOver(pMouseX, pMouseY)) {
            setFocused(null)
        }

        if (isHandled || pButton != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return isHandled
        }

        if (clickScrollbar(pMouseX, pMouseY) || sidebar.mouseClicked(pMouseX, pMouseY)) {
            return true
        }

        return dispatchToContent(pMouseX, pMouseY) { element, x, y ->
            draggedElement = element

            if (element.mouseClicked(x, y)) {
                true
            }
            else {
                draggedElement = null
                false
            }
        }
    }

    override fun mouseDragged(
        pMouseX: Double,
        pMouseY: Double,
        pButton: Int,
        pDragX: Double,
        pDragY: Double
    ): Boolean {
        if (isDraggingScrollbar) {
            dragScrollbar(pMouseY)
            return true
        }

        val element = draggedElement
            ?: return super.mouseDragged(pMouseX, pMouseY, pButton, pDragX, pDragY)

        element.mouseDragged(pDragX, pDragY)

        return true
    }

    override fun mouseReleased(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        isDraggingScrollbar = false
        draggedElement?.mouseReleased()
        draggedElement = null

        return super.mouseReleased(pMouseX, pMouseY, pButton)
    }

    private fun isOnScrollbar(mouseX: Double, mouseY: Double): Boolean {
        return maxContentScroll > 0.0 &&
            mouseX >= scrollbarX - 2 && mouseX < scrollbarX + SCROLLBAR_WIDTH + 2 &&
            mouseY >= trackTop && mouseY < trackTop + trackHeight
    }

    private fun clickScrollbar(mouseX: Double, mouseY: Double): Boolean {
        if (!isOnScrollbar(mouseX, mouseY)) {
            return false
        }

        isDraggingScrollbar = true

        if (mouseY >= thumbTop && mouseY < thumbTop + thumbHeight) {
            scrollbarDragOffset = mouseY - thumbTop
        }
        else {
            scrollbarDragOffset = thumbHeight * 0.5
            dragScrollbar(mouseY)
        }

        return true
    }

    private fun dragScrollbar(mouseY: Double) {
        val travel = max(1, trackHeight - thumbHeight)
        contentScroll = ((mouseY - trackTop - scrollbarDragOffset) / travel).coerceIn(0.0, 1.0) * maxContentScroll
    }

    private fun createContext(
        graphics: GuiGraphics,
        mouseX: Int,
        mouseY: Int,
        isMouseInside: Boolean,
        clipTop: Int,
        clipBottom: Int
    ): HandbookRenderContext {
        return if (isMouseInside) {
            HandbookRenderContext(graphics, font, mouseX, mouseY, clipTop, clipBottom)
        }
        else {
            HandbookRenderContext(graphics, font, MOUSE_OUTSIDE, MOUSE_OUTSIDE, clipTop, clipBottom)
        }
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val now = System.nanoTime()
        val elapsedSeconds = ((now - lastFrameNanos) / 1e9).toFloat().coerceIn(0.0f, MAX_FRAME_SECONDS)
        lastFrameNanos = now
        viewportStates.values.forEach { it.step(elapsedSeconds) }
        contentScroll = contentScroll.coerceIn(0.0, maxContentScroll)

        renderWindow(pGuiGraphics)
        renderSidebar(pGuiGraphics, pMouseX, pMouseY)
        renderBreadcrumb(pGuiGraphics)
        val tooltip = renderContent(pGuiGraphics, pMouseX, pMouseY)
        renderScrollbar(pGuiGraphics, pMouseX, pMouseY)

        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        if (tooltip != null) {
            pGuiGraphics.renderComponentTooltip(font, tooltip, pMouseX, pMouseY)
        }
    }

    private fun renderWindow(graphics: GuiGraphics) {
        graphics.fill(0, 0, width, height, HandbookTheme.DESK_OVERLAY)
        HandbookGraphics.drawFramedBox(
            graphics,
            windowLeft - 3,
            windowTop - 3,
            windowWidth + 6,
            windowHeight + 6,
            HandbookTheme.BINDER_OUTER,
            HandbookTheme.BINDER_BEVEL
        )
        HandbookGraphics.drawFramedBox(
            graphics,
            windowLeft,
            windowTop,
            windowWidth,
            windowHeight,
            HandbookTheme.PAPER_BG,
            HandbookTheme.BINDER_INNER
        )

        val headerRight = windowLeft + windowWidth
        val headerBottom = windowTop + HEADER_HEIGHT
        graphics.fill(windowLeft, windowTop, headerRight, headerBottom, HandbookTheme.HEADER_BAR)
        graphics.fill(windowLeft, headerBottom - 1, headerRight, headerBottom, HandbookTheme.HEADER_RULE)
        HandbookGraphics.drawBookGlyph(graphics, windowLeft + 7, windowTop + 3, false)
        graphics.drawString(
            font,
            headerTitle,
            windowLeft + HEADER_TITLE_X,
            windowTop + 6,
            HandbookTheme.HEADER_TEXT,
            false
        )
    }

    private fun renderSidebar(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val top = windowTop + HEADER_HEIGHT
        val bottom = windowTop + windowHeight
        val right = windowLeft + sidebarWidth
        val listTop = top + SEARCH_HEIGHT + 10

        val searchBorder = if (searchBox.isFocused) {
            HandbookTheme.ACCENT
        }
        else {
            HandbookTheme.SIDEBAR_DIVIDER
        }

        graphics.fill(windowLeft, top, right, bottom, HandbookTheme.SIDEBAR_BG)
        graphics.fill(right, top, right + 1, bottom, HandbookTheme.SIDEBAR_DIVIDER)
        graphics.fill(windowLeft + 6, listTop - 3, right - 6, listTop - 2, HandbookTheme.SIDEBAR_DIVIDER)
        HandbookGraphics.drawFramedBox(
            graphics,
            windowLeft + 6,
            top + 5,
            sidebarWidth - 12,
            SEARCH_HEIGHT,
            HandbookTheme.PAPER_CARD,
            searchBorder
        )

        if (searchBox.value.isEmpty() && !searchBox.isFocused) {
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                HandbookText.translate("search_hint"),
                windowLeft + 10.0f,
                top + 9.0f,
                0.84f,
                HandbookTheme.INK_MUTED
            )
        }

        val isMouseInside = sidebar.contains(mouseX.toDouble(), mouseY.toDouble())
        sidebar.render(createContext(graphics, mouseX, mouseY, isMouseInside, listTop, bottom - 4))
    }

    private fun renderBreadcrumb(graphics: GuiGraphics) {
        val top = windowTop + HEADER_HEIGHT
        val right = windowLeft + windowWidth
        val textWidth = ((right - contentLeft - CONTENT_PADDING_X * 2) / BREADCRUMB_SCALE).toInt()

        graphics.fill(contentLeft, top, right, bodyTop, HandbookTheme.PAPER_BAND)
        graphics.fill(contentLeft, bodyTop - 1, right, bodyTop, HandbookTheme.PAPER_RULE)
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            HandbookText.trimToWidth(font, "${currentPage.sectionTitle}  >  ${currentPage.title}", textWidth),
            contentX.toFloat(),
            top + 5.0f,
            BREADCRUMB_SCALE,
            HandbookTheme.INK_SECONDARY
        )
    }

    private fun renderContent(graphics: GuiGraphics, mouseX: Int, mouseY: Int): List<Component>? {
        val isMouseInside = isInContent(mouseX.toDouble(), mouseY.toDouble())
        val context = createContext(graphics, mouseX, mouseY, isMouseInside, bodyTop, bodyBottom)
        val elements = layout().elements

        graphics.enableScissor(contentLeft, bodyTop, scrollbarX - 2, bodyBottom)
        graphics.drawManaged {
            for (placed in elements) {
                val y = contentY + placed.y

                if (y + placed.element.height > bodyTop && y < bodyBottom) {
                    placed.element.render(context, contentX, y)
                }
            }
        }
        graphics.disableScissor()

        return context.tooltip
    }

    private fun renderScrollbar(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val right = scrollbarX + SCROLLBAR_WIDTH
        graphics.fill(scrollbarX, trackTop, right, trackTop + trackHeight, HandbookTheme.SCROLL_TRACK)

        if (maxContentScroll <= 0.0) {
            return
        }

        val color = if (isDraggingScrollbar || isOnScrollbar(mouseX.toDouble(), mouseY.toDouble())) {
            HandbookTheme.SCROLL_THUMB_ACTIVE
        }
        else {
            HandbookTheme.SCROLL_THUMB
        }

        graphics.fill(scrollbarX, thumbTop, right, thumbTop + thumbHeight, color)
    }

    private class HeaderButton(
        width: Int,
        label: String,
        tooltip: String,
        private val isAccent: Boolean,
        private val action: () -> Unit
    ) : AbstractButton(0, 0, width, 14, HandbookText.component(label)) {
        init {
            setTooltip(Tooltip.create(HandbookText.component(tooltip)))
        }

        override fun onPress() {
            action()
        }

        override fun updateWidgetNarration(pNarrationElementOutput: NarrationElementOutput) {
            defaultButtonNarrationText(pNarrationElementOutput)
        }

        override fun renderWidget(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
            val isHighlighted = active && isHoveredOrFocused

            val fill = when {
                !active -> HandbookTheme.BUTTON_DISABLED_BG
                isAccent && isHighlighted -> HandbookTheme.ACCENT
                isAccent -> HandbookTheme.ACCENT_SOFT
                isHighlighted -> HandbookTheme.BUTTON_HOVER
                else -> HandbookTheme.BUTTON_BG
            }

            val border = when {
                !active -> HandbookTheme.BUTTON_DISABLED_BORDER
                isAccent || isHighlighted -> HandbookTheme.ACCENT
                else -> HandbookTheme.BUTTON_BORDER
            }

            val ink = when {
                !active -> HandbookTheme.BUTTON_DISABLED_TEXT
                isAccent && isHighlighted -> HandbookTheme.HEADER_ON_ACCENT
                isAccent -> HandbookTheme.ACCENT_HOVER
                else -> HandbookTheme.INK_PRIMARY
            }

            val font = Minecraft.getInstance().font
            HandbookGraphics.drawFramedBox(pGuiGraphics, x, y, width, height, fill, border)
            pGuiGraphics.drawString(font, message, x + (width - font.width(message)) / 2, y + 4, ink, false)
        }
    }

    companion object {
        private const val HEADER_HEIGHT = 21
        private const val HEADER_TITLE_X = 24
        private const val BREADCRUMB_HEIGHT = 16
        private const val BREADCRUMB_SCALE = 0.82f
        private const val SEARCH_HEIGHT = 14
        private const val CONTENT_PADDING_X = 11
        private const val CONTENT_PADDING_Y = 8
        private const val SCROLLBAR_WIDTH = 5
        private const val MIN_THUMB_HEIGHT = 18
        private const val SCROLL_STEP = 28.0
        private const val PAGE_SCROLL_STEP = 120.0
        private const val MAX_FRAME_SECONDS = 0.05f
        private const val MOUSE_OUTSIDE = -10000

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

            val pickedStack = try {
                state.getCloneItemStack(hitResult, level, pos, player)
            }
            catch (exception: Exception) {
                LOG.warn("Failed to get the item of {} for the handbook", state, exception)
                ItemStack.EMPTY
            }

            if (openForItem(pickedStack)) {
                return true
            }

            val representativePos = when (val blockEntity = level.getBlockEntity(pos)) {
                is MultiblockDelegateBlockEntity -> blockEntity.representativePos
                is MultiblockDelegateCellBlockEntity<*> -> blockEntity.representativePos
                else -> null
            }

            val page = representativePos?.let { HandbookRepository.pageForBlock(level.getBlockState(it).block) }
                ?: HandbookRepository.pageForBlock(state.block)
                ?: return false

            open(page.id)

            return true
        }

        fun openForHoveredOrTargeted(): Boolean {
            val minecraft = Minecraft.getInstance()
            val screen = minecraft.screen
            val hoveredStack = HandbookJeiBridge.getIngredientUnderMouse?.invoke()

            if (hoveredStack != null && openForItem(hoveredStack, screen)) {
                return true
            }

            if (screen is AbstractContainerScreen<*>) {
                val slot = screen.slotUnderMouse

                if (slot != null && openForItem(slot.item, screen)) {
                    return true
                }
            }

            val level = minecraft.level
            val player = minecraft.player
            val hit = minecraft.hitResult

            if (screen != null || level == null || player == null || hit !is BlockHitResult) {
                return false
            }

            return openForBlockHit(level, hit, player)
        }
    }
}
