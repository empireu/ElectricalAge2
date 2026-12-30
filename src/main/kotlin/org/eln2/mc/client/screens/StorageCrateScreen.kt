package org.eln2.mc.client.screens

import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderType
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.content.StorageCrateMenu
import org.eln2.mc.common.content.StorageCrateOptions
import org.lwjgl.glfw.GLFW
import java.util.Locale

@ClientOnly
class StorageCrateScreen(
    menu: StorageCrateMenu,
    playerInventory: Inventory,
    title: Component
) : AbstractContainerScreen<StorageCrateMenu>(menu, playerInventory, title) {
    private lateinit var searchBox: EditBox
    private var searchQuery = ""
    private var parsedTerms: List<SearchTerm> = emptyList()

    init {
        imageWidth = StorageCrateMenu.PANEL_WIDTH
        imageHeight = StorageCrateMenu.panelHeight(menu.rows)
        titleLabelX = 8
        titleLabelY = 9
        inventoryLabelX = 8
        inventoryLabelY = StorageCrateMenu.playerLabelTop(menu.rows)
    }

    override fun init() {
        super.init()

        searchBox = EditBox(
            font,
            leftPos + SEARCH_X + 3,
            topPos + SEARCH_Y + 3,
            SEARCH_WIDTH - CLEAR_BUTTON_WIDTH - 4,
            SEARCH_HEIGHT - 4,
            Component.translatable("gui.$MODID.storage_crate.search")
        ).apply {
            setBordered(false)
            setMaxLength(MAX_QUERY_LENGTH)
            setTextColor(COLOR_SEARCH_TEXT)
            setTextColorUneditable(COLOR_SEARCH_TEXT)
            value = searchQuery
            setResponder(::updateQuery)
        }

        addRenderableWidget(searchBox)
    }

    fun setSearchQuery(query: String) {
        if (::searchBox.isInitialized) {
            searchBox.value = query
        }
        else {
            updateQuery(query)
        }
    }

    private fun updateQuery(raw: String) {
        searchQuery = raw
        parsedTerms = raw.trim()
            .lowercase(Locale.ROOT)
            .split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() }
            .map { token ->
                when {
                    token.startsWith("@") && token.length > 1 -> SearchTerm(TermKind.Mod, token.substring(1))
                    token.startsWith("#") && token.length > 1 -> SearchTerm(TermKind.Tag, token.substring(1))
                    else -> SearchTerm(TermKind.Name, token)
                }
            }
    }

    private fun matchesQuery(stack: ItemStack): Boolean {
        if (parsedTerms.isEmpty()) {
            return true
        }

        if (stack.isEmpty) {
            return false
        }

        val itemKey = ForgeRegistries.ITEMS.getKey(stack.item)
        val displayName = stack.hoverName.string.lowercase(Locale.ROOT)
        val registryPath = itemKey?.path?.lowercase(Locale.ROOT) ?: ""
        val namespace = itemKey?.namespace?.lowercase(Locale.ROOT) ?: ""
        val modDisplayName = ModList.get().getModContainerById(namespace)
            .map { it.modInfo.displayName.lowercase(Locale.ROOT) }
            .orElse(namespace)

        return parsedTerms.all { term ->
            when (term.kind) {
                TermKind.Name -> displayName.contains(term.value) || registryPath.contains(term.value)
                TermKind.Mod -> namespace.contains(term.value) || modDisplayName.contains(term.value)
                TermKind.Tag -> stack.tags.anyMatch { tagKey ->
                    val location = tagKey.location
                    location.toString().lowercase(Locale.ROOT).contains(term.value) ||
                        location.path.lowercase(Locale.ROOT).contains(term.value)
                }
            }
        }
    }

    private fun countCrateStats(): Pair<Int, Int> {
        var filled = 0
        var matched = 0

        for (index in 0 until menu.crateSlotCount) {
            val stack = menu.slots[index].item

            if (stack.isEmpty) {
                continue
            }

            filled++

            if (matchesQuery(stack)) {
                matched++
            }
        }

        return filled to matched
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
        renderTooltip(pGuiGraphics, pMouseX, pMouseY)
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        val x = leftPos
        val y = topPos
        val width = imageWidth
        val height = imageHeight

        drawPanelFrame(pGuiGraphics, x, y, width, height)

        drawSectionDivider(pGuiGraphics, x + 7, y + 23, width - 14)

        drawSlotGrid(
            pGuiGraphics,
            x + StorageCrateMenu.SLOT_LEFT - 1,
            y + StorageCrateMenu.CRATE_TOP - 1,
            StorageCrateOptions.COLUMNS,
            menu.rows
        )

        val playerTop = y + StorageCrateMenu.playerInventoryTop(menu.rows) - 1
        drawSlotGrid(
            pGuiGraphics,
            x + StorageCrateMenu.SLOT_LEFT - 1,
            playerTop,
            StorageCrateOptions.COLUMNS,
            StorageCrateMenu.PLAYER_ROWS
        )

        val hotbarTop = y + StorageCrateMenu.hotbarTop(menu.rows) - 1
        drawSlotGrid(
            pGuiGraphics,
            x + StorageCrateMenu.SLOT_LEFT - 1,
            hotbarTop,
            StorageCrateOptions.COLUMNS,
            1
        )

        drawSearchFieldChrome(pGuiGraphics, x + SEARCH_X, y + SEARCH_Y, pMouseX, pMouseY)

        if (parsedTerms.isNotEmpty()) {
            for (index in 0 until menu.crateSlotCount) {
                val slot = menu.slots[index]

                if (slot.hasItem() && matchesQuery(slot.item)) {
                    val slotX = x + slot.x - 1
                    val slotY = y + slot.y - 1
                    drawOutline(pGuiGraphics, slotX, slotY, 18, 18, COLOR_MATCH_OUTLINE)
                    pGuiGraphics.fill(slotX + 1, slotY + 1, slotX + 17, slotY + 17, COLOR_MATCH_TINT)
                }
            }
        }
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        if (parsedTerms.isNotEmpty()) {
            pGuiGraphics.flush()

            for (index in 0 until menu.crateSlotCount) {
                val slot = menu.slots[index]

                if (!matchesQuery(slot.item)) {
                    pGuiGraphics.fill(
                        RenderType.guiOverlay(),
                        slot.x,
                        slot.y,
                        slot.x + 16,
                        slot.y + 16,
                        COLOR_DIM_OVERLAY
                    )
                }
            }

            pGuiGraphics.flush()
        }

        val clippedTitle = font.plainSubstrByWidth(title.string, SEARCH_X - titleLabelX - 4)
        pGuiGraphics.drawString(font, clippedTitle, titleLabelX, titleLabelY, COLOR_TITLE, false)
        pGuiGraphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, COLOR_LABEL, false)

        val (filled, matched) = countCrateStats()
        val statusText = if (parsedTerms.isNotEmpty()) {
            Component.translatable("gui.$MODID.storage_crate.matches", matched, filled).string
        }
        else {
            "$filled/${menu.crateSlotCount}"
        }

        val statusWidth = font.width(statusText)
        val statusColor = if (parsedTerms.isNotEmpty() && matched == 0) {
            COLOR_NO_MATCH_TEXT
        }
        else {
            COLOR_STATUS_TEXT
        }

        pGuiGraphics.drawString(
            font,
            statusText,
            imageWidth - 8 - statusWidth,
            inventoryLabelY,
            statusColor,
            false
        )
    }

    private fun drawPanelFrame(graphics: GuiGraphics, x: Int, y: Int, width: Int, height: Int) {
        graphics.fill(x + 1, y, x + width - 1, y + height, COLOR_OUTER_BORDER)
        graphics.fill(x, y + 1, x + width, y + height - 1, COLOR_OUTER_BORDER)

        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, COLOR_PANEL_BODY)

        graphics.fill(x + 1, y + 1, x + width - 2, y + 2, COLOR_BEVEL_LIGHT)
        graphics.fill(x + 1, y + 1, x + 2, y + height - 2, COLOR_BEVEL_LIGHT)

        graphics.fill(x + 2, y + height - 2, x + width - 1, y + height - 1, COLOR_BEVEL_DARK)
        graphics.fill(x + width - 2, y + 2, x + width - 1, y + height - 1, COLOR_BEVEL_DARK)
    }

    private fun drawSectionDivider(graphics: GuiGraphics, x: Int, y: Int, width: Int) {
        graphics.fill(x, y, x + width, y + 1, COLOR_DIVIDER_DARK)
        graphics.fill(x, y + 1, x + width, y + 2, COLOR_DIVIDER_LIGHT)
    }

    private fun drawSlotGrid(graphics: GuiGraphics, x: Int, y: Int, columns: Int, rows: Int) {
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val slotX = x + column * StorageCrateMenu.SLOT_STEP
                val slotY = y + row * StorageCrateMenu.SLOT_STEP

                graphics.fill(slotX, slotY, slotX + 18, slotY + 18, COLOR_SLOT_BG)
                graphics.fill(slotX, slotY, slotX + 17, slotY + 1, COLOR_SLOT_BORDER_DARK)
                graphics.fill(slotX, slotY, slotX + 1, slotY + 17, COLOR_SLOT_BORDER_DARK)
                graphics.fill(slotX + 1, slotY + 17, slotX + 18, slotY + 18, COLOR_SLOT_BORDER_LIGHT)
                graphics.fill(slotX + 17, slotY + 1, slotX + 18, slotY + 18, COLOR_SLOT_BORDER_LIGHT)
            }
        }
    }

    private fun drawSearchFieldChrome(graphics: GuiGraphics, x: Int, y: Int, mouseX: Int, mouseY: Int) {
        val isFocused = searchBox.isFocused
        val borderColor = if (isFocused) {
            COLOR_SEARCH_BORDER_ACTIVE
        }
        else {
            COLOR_SEARCH_BORDER
        }

        drawOutline(graphics, x, y, SEARCH_WIDTH, SEARCH_HEIGHT, borderColor)
        graphics.fill(x + 1, y + 1, x + SEARCH_WIDTH - 1, y + SEARCH_HEIGHT - 1, COLOR_SEARCH_BG)

        if (searchQuery.isEmpty() && !isFocused) {
            val placeholder = Component.translatable("gui.$MODID.storage_crate.search_placeholder").string
            graphics.drawString(font, placeholder, x + 4, y + 3, COLOR_SEARCH_PLACEHOLDER, false)
        }

        if (searchQuery.isNotEmpty()) {
            val clearX = x + SEARCH_WIDTH - CLEAR_BUTTON_WIDTH
            val hovered = isOverClearButton(mouseX.toDouble(), mouseY.toDouble())
            val color = if (hovered) {
                COLOR_CLEAR_HOVER
            }
            else {
                COLOR_CLEAR_IDLE
            }

            graphics.drawString(font, "x", clearX + 3, y + 3, color, false)
        }
    }

    private fun drawOutline(graphics: GuiGraphics, x: Int, y: Int, width: Int, height: Int, color: Int) {
        graphics.fill(x, y, x + width, y + 1, color)
        graphics.fill(x, y + height - 1, x + width, y + height, color)
        graphics.fill(x, y + 1, x + 1, y + height - 1, color)
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, color)
    }

    private fun isInsideSearchField(mouseX: Double, mouseY: Double): Boolean {
        val fieldX = leftPos + SEARCH_X
        val fieldY = topPos + SEARCH_Y

        return mouseX >= fieldX && mouseX < fieldX + SEARCH_WIDTH &&
            mouseY >= fieldY && mouseY < fieldY + SEARCH_HEIGHT
    }

    private fun isOverClearButton(mouseX: Double, mouseY: Double): Boolean {
        if (searchQuery.isEmpty()) {
            return false
        }

        val clearX = leftPos + SEARCH_X + SEARCH_WIDTH - CLEAR_BUTTON_WIDTH
        val fieldY = topPos + SEARCH_Y

        return mouseX >= clearX && mouseX < clearX + CLEAR_BUTTON_WIDTH &&
            mouseY >= fieldY && mouseY < fieldY + SEARCH_HEIGHT
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (isOverClearButton(pMouseX, pMouseY) && pButton == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            searchBox.value = ""
            searchBox.isFocused = true
            focused = searchBox
            return true
        }

        if (isInsideSearchField(pMouseX, pMouseY)) {
            if (pButton == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                searchBox.value = ""
            }

            searchBox.isFocused = true
            focused = searchBox
            searchBox.mouseClicked(pMouseX, pMouseY, pButton)
            return true
        }

        if (searchBox.isFocused) {
            searchBox.isFocused = false
            focused = null
        }

        return super.mouseClicked(pMouseX, pMouseY, pButton)
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        if (pKeyCode == GLFW.GLFW_KEY_F && (pModifiers and GLFW.GLFW_MOD_CONTROL) != 0) {
            searchBox.isFocused = true
            focused = searchBox
            searchBox.moveCursorToEnd()
            searchBox.setHighlightPos(0)
            return true
        }

        if (searchBox.isFocused) {
            if (pKeyCode == GLFW.GLFW_KEY_ESCAPE || pKeyCode == GLFW.GLFW_KEY_ENTER || pKeyCode == GLFW.GLFW_KEY_KP_ENTER) {
                searchBox.isFocused = false
                focused = null
                return true
            }

            if (searchBox.keyPressed(pKeyCode, pScanCode, pModifiers)) {
                return true
            }

            if (minecraft?.options?.keyInventory?.matches(pKeyCode, pScanCode) == true) {
                return true
            }
        }

        return super.keyPressed(pKeyCode, pScanCode, pModifiers)
    }

    override fun charTyped(pCodePoint: Char, pModifiers: Int): Boolean {
        if (searchBox.isFocused) {
            return searchBox.charTyped(pCodePoint, pModifiers)
        }

        return super.charTyped(pCodePoint, pModifiers)
    }

    override fun containerTick() {
        super.containerTick()
        searchBox.tick()
    }

    private enum class TermKind {
        Name,
        Mod,
        Tag
    }

    private data class SearchTerm(val kind: TermKind, val value: String)

    companion object {
        private const val SEARCH_X = 84
        private const val SEARCH_Y = 6
        private const val SEARCH_WIDTH = 85
        private const val SEARCH_HEIGHT = 14
        private const val CLEAR_BUTTON_WIDTH = 11
        private const val MAX_QUERY_LENGTH = 64

        private const val COLOR_OUTER_BORDER = 0xFF25282D.toInt()
        private const val COLOR_PANEL_BODY = 0xFFD6D9DE.toInt()
        private const val COLOR_BEVEL_LIGHT = 0xFFF2F5F8.toInt()
        private const val COLOR_BEVEL_DARK = 0xFF6B7078.toInt()
        private const val COLOR_DIVIDER_DARK = 0xFF8B9099.toInt()
        private const val COLOR_DIVIDER_LIGHT = 0xFFEEF1F5.toInt()
        private const val COLOR_SLOT_BG = 0xFFAAB0BA.toInt()
        private const val COLOR_SLOT_BORDER_DARK = 0xFF5A606A.toInt()
        private const val COLOR_SLOT_BORDER_LIGHT = 0xFFF4F6F9.toInt()
        private const val COLOR_SEARCH_BG = 0xFF22262D.toInt()
        private const val COLOR_SEARCH_BORDER = 0xFF505763.toInt()
        private const val COLOR_SEARCH_BORDER_ACTIVE = 0xFF3A86DC.toInt()
        private const val COLOR_SEARCH_TEXT = 0xFFF2F4F8.toInt()
        private const val COLOR_SEARCH_PLACEHOLDER = 0xFF7B8392.toInt()
        private const val COLOR_CLEAR_IDLE = 0xFF8C94A3.toInt()
        private const val COLOR_CLEAR_HOVER = 0xFFFFFFFF.toInt()
        private const val COLOR_TITLE = 0xFF2B2F36.toInt()
        private const val COLOR_LABEL = 0xFF3B4049.toInt()
        private const val COLOR_STATUS_TEXT = 0xFF515864.toInt()
        private const val COLOR_NO_MATCH_TEXT = 0xFF9F3530.toInt()
        private const val COLOR_MATCH_OUTLINE = 0xFF3A86DC.toInt()
        private const val COLOR_MATCH_TINT = 0x2E3A86DC
        private const val COLOR_DIM_OVERLAY = 0xB2181C22.toInt()

        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
