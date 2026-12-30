package org.eln2.mc.common.content

import com.mojang.math.Axis
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import org.eln2.mc.MODID
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.resource
import kotlin.math.abs
import kotlin.math.roundToInt

class AnalogOscilloscopeScreen(
    menu: AnalogOscilloscopeMenu,
    playerInventory: Inventory,
    title: Component
) : MyAbstractContainerScreen<AnalogOscilloscopeMenu>(menu, playerInventory, title) {
    private abstract inner class Control(private val column: Int, private val row: Int, private val label: String) {
        val x get() = leftPos + COLUMNS[column]
        val y get() = topPos + ROWS[row] + CONTROL_Y

        abstract val halfWidth: Int
        abstract val value: Component

        fun contains(mouseX: Double, mouseY: Double) = abs(mouseX - x) <= halfWidth && abs(mouseY - y) <= KNOB_RADIUS

        open fun render(graphics: GuiGraphics) {
            drawSmall(graphics, title, x, y - LABEL_DISTANCE, INK)
        }

        val title: Component = Component.translatable("gui.$MODID.analog_oscilloscope.$label")
        val hint: Component = Component.translatable("gui.$MODID.analog_oscilloscope.$label.hint")

        abstract fun turn(steps: Int)
    }

    private inner class Knob(
        column: Int,
        row: Int,
        label: String,
        private val range: IntRange,
        private val get: (ScopeSettings) -> Int,
        private val set: (ScopeSettings, Int) -> ScopeSettings,
        private val describe: (ScopeSettings) -> String
    ) : Control(column, row, label) {
        override val halfWidth = KNOB_RADIUS
        override val value: Component get() = Component.literal(describe(settings))

        override fun render(graphics: GuiGraphics) {
            super.render(graphics)

            val progress = (get(settings) - range.first) / (range.last - range.first).toFloat()

            graphics.pose().pushPose()
            graphics.pose().translate(x + 0.5f, y + 0.5f, 0.0f)
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(-KNOB_ANGLE + 2.0f * KNOB_ANGLE * progress))
            graphics.fill(-1, -KNOB_RADIUS + 1, 1, -3, POINTER)
            graphics.pose().popPose()

            drawSmall(graphics, value, x, y + VALUE_DISTANCE, INK)
        }

        override fun turn(steps: Int) = change(set(settings, (get(settings) + steps).coerceIn(range)))
    }

    private inner class Selector(
        column: Int,
        row: Int,
        label: String,
        private val options: List<String>,
        private val get: (ScopeSettings) -> Int,
        private val set: (ScopeSettings, Int) -> ScopeSettings
    ) : Control(column, row, label) {
        override val halfWidth = SELECTOR_WIDTH / 2
        override val value: Component
            get() = Component.translatable("gui.$MODID.analog_oscilloscope.${options[get(settings)]}")

        override fun render(graphics: GuiGraphics) {
            super.render(graphics)

            val left = x - halfWidth
            val top = y - SELECTOR_HEIGHT / 2

            graphics.fill(left, top, left + SELECTOR_WIDTH, top + SELECTOR_HEIGHT, 0xFF1A1C20.toInt())
            graphics.fill(left + 1, top + 1, left + SELECTOR_WIDTH - 1, top + SELECTOR_HEIGHT - 1, 0xFF3A3E46.toInt())
            drawSmall(graphics, value, x, y - 2, 0xFFF0F0EC.toInt())

            options.indices.forEach { index ->
                val color = if (index == get(settings)) {
                    0xFFFF743C.toInt()
                }
                else {
                    0xFF6C7478.toInt()
                }

                val lampX = x - options.size * 5 / 2 + index * 5 + 1

                graphics.fill(lampX, top + SELECTOR_HEIGHT + 2, lampX + 3, top + SELECTOR_HEIGHT + 4, color)
            }
        }

        override fun turn(steps: Int) = change(set(settings, Math.floorMod(get(settings) + steps, options.size)))
    }

    private val controls: List<Control> = listOf(
        voltsKnob(0, { it.first }) { settings, channel -> settings.copy(first = channel) },
        positionKnob(0, { it.first }) { settings, channel -> settings.copy(first = channel) },
        couplingSelector(0, { it.first }) { settings, channel -> settings.copy(first = channel) },
        voltsKnob(1, { it.second }) { settings, channel -> settings.copy(second = channel) },
        positionKnob(1, { it.second }) { settings, channel -> settings.copy(second = channel) },
        couplingSelector(1, { it.second }) { settings, channel -> settings.copy(second = channel) },
        Knob(
            0, 2, "time", ScopeSettings.SECONDS_PER_DIVISION.indices,
            { it.timeBase }, { settings, value -> settings.copy(timeBase = value) },
            { describeTime(it.secondsPerDivision) }
        ),
        Knob(
            1, 2, "brightness", 1..ScopeSettings.MAX_BRIGHTNESS,
            { it.brightness }, { settings, value -> settings.copy(brightness = value) },
            { "${it.brightness}" }
        ),
        Selector(
            2, 2, "view", ScopeView.entries.map { "view.${it.translationKey}" },
            { it.view.ordinal }, { settings, value -> settings.copy(view = ScopeView.entries[value]) }
        ),
        Knob(
            0, 3, "level", -ScopeSettings.MAX_POSITION..ScopeSettings.MAX_POSITION,
            { it.triggerLevel }, { settings, value -> settings.copy(triggerLevel = value) },
            { describePotential(it.triggerPotential) }
        ),
        Selector(
            1, 3, "source",
            ScopeSlope.entries.flatMap { slope ->
                listOf("source.first_${slope.translationKey}", "source.second_${slope.translationKey}")
            },
            { SOURCES.indexOf(it.slope to it.isTriggeredBySecond) },
            { settings, value ->
                settings.copy(slope = SOURCES[value].first, isTriggeredBySecond = SOURCES[value].second)
            }
        ),
        Selector(
            2, 3, "trigger", ScopeTriggerMode.entries.map { "trigger.${it.translationKey}" },
            { it.triggerMode.ordinal },
            { settings, value -> settings.copy(triggerMode = ScopeTriggerMode.entries[value]) }
        )
    )

    private val settings get() = menu.part?.beam?.settings ?: ScopeSettings()
    private var dragged: Control? = null
    private var dragDistance = 0.0
    private var hasTurned = false

    init {
        imageWidth = 344
        imageHeight = 206
    }

    private fun voltsKnob(
        row: Int,
        get: (ScopeSettings) -> ScopeChannelSettings,
        set: (ScopeSettings, ScopeChannelSettings) -> ScopeSettings
    ) = Knob(
        0, row, "volts", ScopeSettings.VOLTS_PER_DIVISION.indices,
        { get(it).scale }, { settings, value -> set(settings, get(settings).copy(scale = value)) },
        { describePotential(get(it).voltsPerDivision) }
    )

    private fun positionKnob(
        row: Int,
        get: (ScopeSettings) -> ScopeChannelSettings,
        set: (ScopeSettings, ScopeChannelSettings) -> ScopeSettings
    ) = Knob(
        1, row, "position", -ScopeSettings.MAX_POSITION..ScopeSettings.MAX_POSITION,
        { get(it).position }, { settings, value -> set(settings, get(settings).copy(position = value)) },
        { trimmed(get(it).offset) }
    )

    private fun couplingSelector(
        row: Int,
        get: (ScopeSettings) -> ScopeChannelSettings,
        set: (ScopeSettings, ScopeChannelSettings) -> ScopeSettings
    ) = Selector(
        2, row, "coupling", ScopeCoupling.entries.map { "coupling.${it.translationKey}" },
        { get(it).coupling.ordinal },
        { settings, value -> set(settings, get(settings).copy(coupling = ScopeCoupling.entries[value])) }
    )

    private fun change(changed: ScopeSettings) {
        if (changed != settings) {
            menu.part?.changeSettings(changed)
        }
    }

    private fun trimmed(value: Double) = if (value == value.roundToInt().toDouble()) {
        "${value.roundToInt()}"
    }
    else {
        "$value"
    }

    private fun describePotential(value: Double) = if (value != 0.0 && abs(value) < 1.0) {
        "${(value * 1000.0).roundToInt()} mV"
    }
    else {
        "${trimmed((value * 100.0).roundToInt() / 100.0)} V"
    }

    private fun describeTime(value: Double) = if (value < 1.0) {
        "${(value * 1000.0).roundToInt()} ms"
    }
    else {
        "${trimmed(value)} s"
    }

    private fun drawSmall(graphics: GuiGraphics, text: Component, x: Int, y: Int, color: Int) {
        val width = font.width(text)

        graphics.pose().pushPose()
        graphics.pose().translate(x + 0.5f, y.toFloat(), 0.0f)
        graphics.pose().scale(TEXT_SCALE, TEXT_SCALE, 1.0f)
        graphics.drawString(font, text, -width / 2, 0, color, false)
        graphics.pose().popPose()
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) { }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        pGuiGraphics.blit(TEXTURE, leftPos, topPos, 0.0f, 0.0f, imageWidth, imageHeight, 512, 256)
        drawSmall(pGuiGraphics, title, leftPos + SCREEN_LEFT + SCREEN_WIDTH / 2, topPos + 8, INK)
        controls.forEach { it.render(pGuiGraphics) }
        drawSmall(pGuiGraphics, Component.literal("1"), leftPos + 24, topPos + 186, INK)
        drawSmall(pGuiGraphics, Component.literal("2"), leftPos + 94, topPos + 186, INK)

        val part = menu.part ?: return
        val time = part.updateBeam()

        if (!time.isNaN()) {
            ScopeBeamRenderer.drawInMenu(
                part.beam, time, pGuiGraphics,
                leftPos + SCREEN_LEFT, topPos + SCREEN_TOP + SCREEN_HEIGHT, DIVISION.toFloat()
            )
        }

        drawMarkers(pGuiGraphics)
    }

    private fun heightOf(divisions: Double) =
        topPos + SCREEN_TOP + SCREEN_HEIGHT / 2 - (divisions * DIVISION).roundToInt()

    private fun drawMarkers(graphics: GuiGraphics) {
        val view = settings.view
        val left = leftPos + SCREEN_LEFT

        if (view == ScopeView.XY) {
            return
        }

        if (view != ScopeView.Second) {
            drawGround(graphics, "1", heightOf(settings.first.offset), Eln2Signal.OSCILLOSCOPE_FIRST_COLOR.data)
        }

        if (view != ScopeView.First) {
            drawGround(graphics, "2", heightOf(settings.second.offset), Eln2Signal.OSCILLOSCOPE_SECOND_COLOR.data)
        }

        val level = heightOf(settings.level)
        val right = left + SCREEN_WIDTH

        for (step in 0 until 4) {
            graphics.fill(right - 1 - step, level - step, right - step, level + step + 1, LEVEL_COLOR)
        }
    }

    private fun drawGround(graphics: GuiGraphics, name: String, y: Int, color: Int) {
        val left = leftPos + SCREEN_LEFT

        graphics.fill(left, y, left + 3, y + 1, color)
        drawSmall(graphics, Component.literal(name), left + 6, y - 2, color)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        if (dragged == null) {
            findControl(pMouseX.toDouble(), pMouseY.toDouble())?.let {
                pGuiGraphics.renderComponentTooltip(font, listOf(it.title, it.hint), pMouseX, pMouseY)
            }
        }
    }

    private fun findControl(mouseX: Double, mouseY: Double) = controls.firstOrNull { it.contains(mouseX, mouseY) }

    override fun mouseScrolled(pMouseX: Double, pMouseY: Double, pDelta: Double): Boolean {
        val control = findControl(pMouseX, pMouseY) ?: return super.mouseScrolled(pMouseX, pMouseY, pDelta)

        control.turn(
            if (pDelta > 0.0) {
                1
            }
            else {
                -1
            }
        )

        return true
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        val control = findControl(pMouseX, pMouseY) ?: return super.mouseClicked(pMouseX, pMouseY, pButton)

        dragged = control
        dragDistance = 0.0
        hasTurned = false

        return true
    }

    override fun mouseDragged(
        pMouseX: Double, pMouseY: Double, pButton: Int, pDragX: Double, pDragY: Double
    ): Boolean {
        val control = dragged as? Knob ?: return super.mouseDragged(pMouseX, pMouseY, pButton, pDragX, pDragY)

        dragDistance += pDragX - pDragY

        val steps = (dragDistance / DRAG_STEP).toInt()

        if (steps != 0) {
            dragDistance -= steps * DRAG_STEP
            hasTurned = true
            control.turn(steps)
        }

        return true
    }

    override fun mouseReleased(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        val control = dragged ?: return super.mouseReleased(pMouseX, pMouseY, pButton)

        dragged = null

        if (!hasTurned && control.contains(pMouseX, pMouseY)) {
            val isBackward = if (control is Knob) {
                pMouseX < control.x
            }
            else {
                pButton == 1
            }

            control.turn(
                if (isBackward) {
                    -1
                }
                else {
                    1
                }
            )
        }

        return true
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/analog_oscilloscope.png")
        private val COLUMNS = listOf(225, 267, 309)
        private val ROWS = listOf(8, 56, 104, 152)
        private val SOURCES = ScopeSlope.entries.flatMap { listOf(it to false, it to true) }

        private const val SCREEN_LEFT = 14
        private const val SCREEN_TOP = 24
        private const val SCREEN_WIDTH = 180
        private const val SCREEN_HEIGHT = 144
        private const val DIVISION = 18
        private const val CONTROL_Y = 26
        private const val KNOB_RADIUS = 9
        private const val KNOB_ANGLE = 135.0f
        private const val SELECTOR_WIDTH = 38
        private const val SELECTOR_HEIGHT = 11
        private const val LABEL_DISTANCE = 20
        private const val VALUE_DISTANCE = 12
        private const val TEXT_SCALE = 0.75f
        private const val DRAG_STEP = 6.0
        private const val INK = 0xFF22262A.toInt()
        private const val POINTER = 0xFFF0F0EC.toInt()
        private const val LEVEL_COLOR = 0xFFE05038.toInt()
    }
}
