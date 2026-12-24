package org.eln2.mc.client.guns

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunSwitchMessage
import org.eln2.mc.common.network.Networking

@ClientOnly
class GunMenuScreen : Screen(Component.translatable("gui.$MODID.gun_menu")) {
    private val gunStack: ItemStack get() = Minecraft.getInstance().player?.mainHandItem ?: ItemStack.EMPTY

    private val slots get() = (gunStack.item as? GunItem)?.options?.slots ?: emptyList()

    private val left get() = (width - PANEL_WIDTH) / 2

    private val top get() = (height - panelHeight) / 2

    private val panelHeight get() = HEADER_HEIGHT + slots.size * ROW_HEIGHT + PADDING

    private val buttons = HashMap<AttachmentSlot, Button>()

    override fun init() {
        buttons.clear()

        slots.forEachIndexed { index, slot ->
            buttons[slot] = addRenderableWidget(
                Button.builder(Component.empty()) { toggle(slot) }
                    .bounds(
                        left + PANEL_WIDTH - PADDING - BUTTON_WIDTH,
                        top + HEADER_HEIGHT + index * ROW_HEIGHT + (ROW_HEIGHT - BUTTON_HEIGHT) / 2,
                        BUTTON_WIDTH,
                        BUTTON_HEIGHT
                    )
                    .build()
            )
        }

        updateButtons()
    }

    private fun toggle(slot: AttachmentSlot) {
        val isOn = !GunAttachments.isSwitchedOn(GunAttachments.get(gunStack, slot))

        if (GunAttachments.setSwitchedOn(gunStack, slot, isOn)) {
            Networking.sendToServer(GunSwitchMessage(slot, isOn))
        }

        updateButtons()
    }

    private fun updateButtons() {
        buttons.forEach { (slot, button) ->
            val attachment = GunAttachments.get(gunStack, slot)
            val isSwitchable = (attachment.item as? GunAttachmentItem)?.attachment?.isSwitchable == true

            button.visible = isSwitchable

            button.message = Component.translatable(
                if (GunAttachments.isSwitchedOn(attachment)) {
                    "gui.$MODID.switch.on"
                }
                else {
                    "gui.$MODID.switch.off"
                }
            )
        }
    }

    override fun tick() {
        if (gunStack.item !is GunItem) {
            onClose()
            return
        }

        updateButtons()
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        if (GunClient.MENU.matches(pKeyCode, pScanCode)) {
            onClose()
            return true
        }

        return super.keyPressed(pKeyCode, pScanCode, pModifiers)
    }

    override fun isPauseScreen() = false

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val stack = gunStack
        val gun = stack.item as? GunItem ?: return

        pGuiGraphics.fill(left - 1, top - 1, left + PANEL_WIDTH + 1, top + panelHeight + 1, BORDER_COLOR)
        pGuiGraphics.fill(left, top, left + PANEL_WIDTH, top + panelHeight, PANEL_COLOR)
        pGuiGraphics.drawString(font, stack.hoverName, left + PADDING, top + PADDING, TITLE_COLOR, false)

        val status = Component.translatable(
            "gui.$MODID.gun_menu.status",
            Quantity(gun.getEnergy(stack), JOULE).classify(),
            gun.options.storeCapacity.classify(),
            gun.countAmmunition(Minecraft.getInstance().player!!),
            gun.options.ammunition.get().description
        )

        pGuiGraphics.drawString(font, status, left + PADDING, top + PADDING + 12, TEXT_COLOR, false)

        slots.forEachIndexed { index, slot -> renderRow(pGuiGraphics, stack, slot, index) }

        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
    }

    private fun renderRow(graphics: GuiGraphics, stack: ItemStack, slot: AttachmentSlot, index: Int) {
        val rowTop = top + HEADER_HEIGHT + index * ROW_HEIGHT
        val attachment = GunAttachments.get(stack, slot)

        graphics.fill(left + 4, rowTop, left + PANEL_WIDTH - 4, rowTop + ROW_HEIGHT - 2, ROW_COLOR)
        graphics.drawString(font, slot.component, left + PADDING + 20, rowTop + 3, SLOT_COLOR, false)

        if (attachment.isEmpty) {
            graphics.drawString(
                font, Component.translatable("gui.$MODID.gun_menu.empty"),
                left + PADDING + 20, rowTop + 13, SLOT_COLOR, false
            )
        }
        else {
            graphics.renderItem(attachment, left + PADDING - 1, rowTop + 3)
            graphics.drawString(font, attachment.hoverName, left + PADDING + 20, rowTop + 13, TEXT_COLOR, false)
        }
    }

    companion object {
        private const val PANEL_WIDTH = 220
        private const val PADDING = 8
        private const val HEADER_HEIGHT = 34
        private const val ROW_HEIGHT = 26
        private const val BUTTON_WIDTH = 44
        private const val BUTTON_HEIGHT = 18
        private const val PANEL_COLOR = 0xD0181C20.toInt()
        private const val BORDER_COLOR = 0xFF60C4E8.toInt()
        private const val ROW_COLOR = 0x60303840
        private const val TITLE_COLOR = 0xFFFFFF
        private const val TEXT_COLOR = 0xD8E4EA
        private const val SLOT_COLOR = 0x8898A2
    }
}
