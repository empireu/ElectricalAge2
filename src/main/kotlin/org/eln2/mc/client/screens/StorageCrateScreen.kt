package org.eln2.mc.client.screens

import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.renderer.RenderType
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.StorageCrateMenu
import org.lwjgl.glfw.GLFW
import java.util.Locale

@ClientOnly
class StorageCrateScreen(
    menu: StorageCrateMenu,
    playerInventory: Inventory,
    title: Component
) : MyAbstractContainerScreen<StorageCrateMenu>(menu, playerInventory, title) {
    private lateinit var searchBox: EditBox
    private var searchQuery = ""
    private var parsedTerms: List<SearchTerm> = emptyList()
    private var matchingSlots: Set<Slot> = emptySet()

    private val crateSlots get() = menu.slots.subList(0, menu.crateSlotCount)
    private val isSearching get() = parsedTerms.isNotEmpty()

    init {
        imageWidth = StorageCrateMenu.PANEL_WIDTH
        imageHeight = StorageCrateMenu.panelHeight(menu.rows)
        inventoryLabelY = StorageCrateMenu.playerLabelTop(menu.rows)
    }

    override fun init() {
        super.init()

        searchBox = EditBox(
            font,
            leftPos + SEARCH_X + SEARCH_PADDING,
            topPos + SEARCH_Y + SEARCH_PADDING,
            SEARCH_WIDTH - CLEAR_BUTTON_WIDTH - SEARCH_PADDING,
            font.lineHeight,
            Component.translatable("gui.$MODID.storage_crate.search")
        ).apply {
            setBordered(false)
            setMaxLength(MAX_QUERY_LENGTH)
            setTextColor(SEARCH_TEXT_COLOR)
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
        if (stack.isEmpty) {
            return false
        }

        val itemKey = ForgeRegistries.ITEMS.getKey(stack.item)
        val displayName = stack.hoverName.string.lowercase(Locale.ROOT)
        val registryPath = itemKey?.path ?: ""
        val namespace = itemKey?.namespace ?: ""
        val modDisplayName = ModList.get().getModContainerById(namespace)
            .map { it.modInfo.displayName.lowercase(Locale.ROOT) }
            .orElse(namespace)

        return parsedTerms.all { term ->
            when (term.kind) {
                TermKind.Name -> displayName.contains(term.value) || registryPath.contains(term.value)
                TermKind.Mod -> namespace.contains(term.value) || modDisplayName.contains(term.value)
                TermKind.Tag -> stack.tags.anyMatch { it.location.toString().contains(term.value) }
            }
        }
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        matchingSlots = if (isSearching) {
            crateSlots.filterTo(HashSet()) { matchesQuery(it.item) }
        }
        else {
            emptySet()
        }

        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        val crateHeight = StorageCrateMenu.CRATE_TOP - 1 + menu.rows * StorageCrateMenu.SLOT_STEP

        pGuiGraphics.blit(CHEST_TEXTURE, leftPos, topPos, 0, 0, imageWidth, crateHeight)
        pGuiGraphics.blit(
            CHEST_TEXTURE, leftPos, topPos + crateHeight, 0, PLAYER_PANEL_V, imageWidth, imageHeight - crateHeight
        )
        pGuiGraphics.blit(
            SEARCH_TEXTURE, leftPos + SEARCH_X, topPos + SEARCH_Y, SEARCH_X, SEARCH_Y, SEARCH_WIDTH, SEARCH_HEIGHT
        )

        if (searchQuery.isNotEmpty()) {
            val color = if (isOverClearButton(pMouseX.toDouble(), pMouseY.toDouble())) {
                SEARCH_TEXT_COLOR
            }
            else {
                CLEAR_BUTTON_COLOR
            }

            pGuiGraphics.drawString(
                font, "x", leftPos + CLEAR_BUTTON_X + SEARCH_PADDING, topPos + SEARCH_Y + SEARCH_PADDING - 1, color
            )
        }
        else if (!searchBox.isFocused) {
            pGuiGraphics.drawString(
                font, Component.translatable("gui.$MODID.storage_crate.search_placeholder"),
                searchBox.x, searchBox.y, PLACEHOLDER_COLOR, false
            )
        }
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        if (isSearching) {
            pGuiGraphics.flush()

            crateSlots.filter { it.hasItem() && it !in matchingSlots }.forEach {
                pGuiGraphics.fill(RenderType.guiOverlay(), it.x, it.y, it.x + 16, it.y + 16, FADE_COLOR)
            }

            pGuiGraphics.flush()
        }

        val shownTitle = Language.getInstance().getVisualOrder(
            font.ellipsize(title, SEARCH_X - titleLabelX - SEARCH_PADDING)
        )

        pGuiGraphics.drawString(font, shownTitle, titleLabelX, titleLabelY, LABEL_COLOR, false)
        pGuiGraphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL_COLOR, false)

        val filledSlots = crateSlots.count { it.hasItem() }
        val status = if (isSearching) {
            Component.translatable("gui.$MODID.storage_crate.matches", matchingSlots.size, filledSlots)
        }
        else {
            Component.literal("$filledSlots/${menu.crateSlotCount}")
        }

        val statusColor = if (isSearching && matchingSlots.isEmpty()) {
            NO_MATCH_COLOR
        }
        else {
            LABEL_COLOR
        }

        pGuiGraphics.drawString(
            font, status, imageWidth - titleLabelX - font.width(status), inventoryLabelY, statusColor, false
        )
    }

    private fun isOverSearchField(mouseX: Double, mouseY: Double) =
        isHovering(SEARCH_X, SEARCH_Y, SEARCH_WIDTH, SEARCH_HEIGHT, mouseX, mouseY)

    private fun isOverClearButton(mouseX: Double, mouseY: Double) = searchQuery.isNotEmpty() &&
        isHovering(CLEAR_BUTTON_X, SEARCH_Y, CLEAR_BUTTON_WIDTH, SEARCH_HEIGHT, mouseX, mouseY)

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (!isOverSearchField(pMouseX, pMouseY)) {
            focused = null

            return super.mouseClicked(pMouseX, pMouseY, pButton)
        }

        if (pButton == GLFW.GLFW_MOUSE_BUTTON_RIGHT || isOverClearButton(pMouseX, pMouseY)) {
            searchBox.value = ""
        }
        else {
            searchBox.mouseClicked(pMouseX, pMouseY, pButton)
        }

        focused = searchBox

        return true
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        if (pKeyCode == GLFW.GLFW_KEY_F && hasControlDown()) {
            focused = searchBox
            searchBox.moveCursorToEnd()
            searchBox.setHighlightPos(0)

            return true
        }

        if (!searchBox.isFocused) {
            return super.keyPressed(pKeyCode, pScanCode, pModifiers)
        }

        when (pKeyCode) {
            GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> focused = null
            else -> searchBox.keyPressed(pKeyCode, pScanCode, pModifiers)
        }

        return true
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
        private val CHEST_TEXTURE = ResourceLocation("textures/gui/container/generic_54.png")
        private val SEARCH_TEXTURE = ResourceLocation("textures/gui/container/creative_inventory/tab_item_search.png")
        private val WHITESPACE_REGEX = Regex("\\s+")

        private const val PLAYER_PANEL_V = 126
        private const val SEARCH_X = 80
        private const val SEARCH_Y = 4
        private const val SEARCH_WIDTH = 90
        private const val SEARCH_HEIGHT = 12
        private const val SEARCH_PADDING = 2
        private const val CLEAR_BUTTON_WIDTH = 9
        private const val CLEAR_BUTTON_X = SEARCH_X + SEARCH_WIDTH - CLEAR_BUTTON_WIDTH
        private const val MAX_QUERY_LENGTH = 64

        private const val LABEL_COLOR = 0x404040
        private const val NO_MATCH_COLOR = 0x9F3530
        private const val SEARCH_TEXT_COLOR = 0xFFFFFF
        private const val CLEAR_BUTTON_COLOR = 0xC6C6C6
        private const val PLACEHOLDER_COLOR = 0x555555
        private const val FADE_COLOR = 0xC88B8B8B.toInt()
    }
}
