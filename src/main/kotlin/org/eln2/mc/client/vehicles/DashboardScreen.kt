package org.eln2.mc.client.vehicles

import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.content.vehicles.VehicleSwitch
import org.eln2.mc.common.content.vehicles.VehicleSwitchMessage
import org.eln2.mc.common.network.Networking
import org.eln2.mc.resource
import kotlin.math.abs

@ClientOnly
class DashboardScreen(private val vehicle: VehicleEntity) : Screen(vehicle.displayName) {
    private val left get() = (width - PANEL_WIDTH) / 2
    private val top get() = (height - PANEL_HEIGHT) / 2

    override fun init() {
        VehicleSwitch.entries.forEachIndexed { index, switch ->
            addRenderableWidget(ToggleSwitch(left + SWITCH_X + index * SWITCH_SPACING, top + SWITCH_Y, switch))
        }
    }

    override fun isPauseScreen() = false

    override fun tick() {
        val player = Minecraft.getInstance().player

        if (vehicle.isRemoved || player == null || vehicle.controllingPassenger !== player) {
            onClose()
        }
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        if (Minecraft.getInstance().options.keyInventory.matches(pKeyCode, pScanCode)) {
            onClose()
            return true
        }

        return super.keyPressed(pKeyCode, pScanCode, pModifiers)
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (pButton == RIGHT_BUTTON) {
            onClose()
            return true
        }

        return super.mouseClicked(pMouseX, pMouseY, pButton)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        pGuiGraphics.blit(TEXTURE, left, top, 0, 0, PANEL_WIDTH, PANEL_HEIGHT)
        pGuiGraphics.drawCenteredString(font, title, left + PANEL_WIDTH / 2, top + 7, TITLE_COLOR)

        val speed = abs(vehicle.speed) * 3.6

        drawDial(pGuiGraphics, 0, "fuel", vehicle.fuelLevel, "%.0f%%".format(vehicle.fuelLevel * 100.0))

        drawDial(
            pGuiGraphics, 1, "condition", vehicle.partHealth.condition,
            "%.0f%%".format(vehicle.partHealth.condition * 100.0)
        )

        drawDial(
            pGuiGraphics, 2, "speed", abs(vehicle.speed) / !vehicle.options.speedometerRange, "%.0f km/h".format(speed)
        )

        drawParts(pGuiGraphics)

        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
    }

    private fun drawDial(graphics: GuiGraphics, index: Int, name: String, value: Double, text: String) {
        val x = left + DIAL_X + index * DIAL_SPACING
        val y = top + DIAL_Y
        val angle = Mth.lerp(value.coerceIn(0.0, 1.0), -DIAL_ANGLE, DIAL_ANGLE)
        val pose = graphics.pose()

        pose.pushPose()
        pose.translate(x + 0.5, y + 0.5, 0.0)
        pose.mulPose(Axis.ZP.rotationDegrees(angle.toFloat()))
        graphics.fill(-1, -NEEDLE_LENGTH, 1, 4, NEEDLE_COLOR)
        pose.popPose()

        graphics.fill(x - 2, y - 2, x + 3, y + 3, HUB_COLOR)
        drawSmall(graphics, Component.literal(text), x, y + 9, TEXT_COLOR)
        drawSmall(graphics, Component.translatable("gui.$MODID.dashboard.$name"), x, y + 27, LABEL_COLOR)
    }

    private fun drawSmall(graphics: GuiGraphics, text: Component, x: Int, y: Int, color: Int) {
        val pose = graphics.pose()

        pose.pushPose()
        pose.translate(x.toDouble(), y.toDouble(), 0.0)
        pose.scale(SMALL_TEXT, SMALL_TEXT, 1.0f)
        graphics.drawString(font, text, -font.width(text) / 2, 0, color, false)
        pose.popPose()
    }

    private fun drawParts(graphics: GuiGraphics) {
        val parts = vehicle.options.parts

        parts.forEachIndexed { index, part ->
            val x = left + PARTS_X + index % PART_COLUMNS * PART_WIDTH
            val y = top + PARTS_Y + index / PART_COLUMNS * PART_HEIGHT
            val fraction = vehicle.partHealth.fraction(part.id)
            val width = PART_WIDTH - 6

            graphics.fill(x, y + 7, x + width, y + 10, BAR_BACKGROUND)
            graphics.fill(x, y + 7, x + (width * fraction).toInt(), y + 10, colorOf(fraction))

            val pose = graphics.pose()

            pose.pushPose()
            pose.translate(x.toDouble(), y.toDouble(), 0.0)
            pose.scale(SMALL_TEXT, SMALL_TEXT, 1.0f)
            graphics.drawString(font, part.component, 0, 0, LABEL_COLOR, false)
            pose.popPose()
        }
    }

    private fun colorOf(fraction: Double): Int = when {
        fraction > 0.6 -> GOOD_COLOR
        fraction > 0.25 -> WORN_COLOR
        else -> BAD_COLOR
    }

    private inner class ToggleSwitch(x: Int, y: Int, private val switch: VehicleSwitch) : AbstractButton(
        x, y, SWITCH_WIDTH, SWITCH_HEIGHT, Component.translatable("gui.$MODID.dashboard.${switch.id}")
    ) {
        private val isOn
            get() = when (switch) {
                VehicleSwitch.Engine -> vehicle.isIgnitionOn
                VehicleSwitch.Headlights -> vehicle.areHeadlightsOn
            }

        private val isLit
            get() = when (switch) {
                VehicleSwitch.Engine -> vehicle.isEngineRunning
                VehicleSwitch.Headlights -> vehicle.areHeadlightsOn
            }

        override fun onPress() = Networking.sendToServer(VehicleSwitchMessage(switch, !isOn))

        override fun renderWidget(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
            val column = if (isOn) {
                1
            }
            else {
                0
            }

            pGuiGraphics.blit(TEXTURE, x, y, column * SWITCH_WIDTH, PANEL_HEIGHT, SWITCH_WIDTH, SWITCH_HEIGHT)

            if (isLit) {
                pGuiGraphics.blit(TEXTURE, x + 8, y + 2, 2 * SWITCH_WIDTH, PANEL_HEIGHT, 6, 6)
            }

            if (isHoveredOrFocused) {
                pGuiGraphics.renderOutline(x - 1, y - 1, SWITCH_WIDTH + 2, SWITCH_HEIGHT + 2, HOVER_COLOR)
            }

            drawSmall(pGuiGraphics, message, x + SWITCH_WIDTH / 2, y + SWITCH_HEIGHT + 3, LABEL_COLOR)
        }

        override fun updateWidgetNarration(pNarrationElementOutput: NarrationElementOutput) =
            defaultButtonNarrationText(pNarrationElementOutput)
    }

    companion object {
        private val TEXTURE = resource("textures/gui/dashboard.png")
        const val PANEL_WIDTH = 248
        const val PANEL_HEIGHT = 124
        private const val DIAL_X = 34
        private const val DIAL_Y = 46
        private const val DIAL_SPACING = 56
        private const val DIAL_ANGLE = 120.0
        private const val NEEDLE_LENGTH = 17
        private const val SWITCH_X = 182
        private const val SWITCH_Y = 24
        private const val SWITCH_SPACING = 30
        private const val SWITCH_WIDTH = 22
        private const val SWITCH_HEIGHT = 40
        private const val PARTS_X = 12
        private const val PARTS_Y = 86
        private const val PART_COLUMNS = 4
        private const val PART_WIDTH = 57
        private const val PART_HEIGHT = 15
        private const val SMALL_TEXT = 0.7f
        private const val RIGHT_BUTTON = 1
        private const val TITLE_COLOR = 0xFFD8E0E4.toInt()
        private const val TEXT_COLOR = 0xFFE8E4D4.toInt()
        private const val LABEL_COLOR = 0xFFA8B0B4.toInt()
        private const val NEEDLE_COLOR = 0xFFE04A28.toInt()
        private const val HUB_COLOR = 0xFF202428.toInt()
        private const val HOVER_COLOR = 0xFFE8E4D4.toInt()
        private const val BAR_BACKGROUND = 0xFF101214.toInt()
        private const val GOOD_COLOR = 0xFF5CB85C.toInt()
        private const val WORN_COLOR = 0xFFE0A030.toInt()
        private const val BAD_COLOR = 0xFFD04030.toInt()
    }
}
