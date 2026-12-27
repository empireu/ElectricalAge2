package org.eln2.mc.client.screens

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.player.Inventory
import org.ageseries.libage.data.*
import org.eln2.mc.ClientOnly
import org.eln2.mc.Eln2Config
import org.eln2.mc.MODID
import org.eln2.mc.client.handbook.HandbookGraphics
import org.eln2.mc.client.handbook.HandbookTheme
import org.eln2.mc.client.handbook.PaperEditBox
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.battery.BatteryControllerMenu
import org.eln2.mc.common.content.battery.BatteryControllerUpdateMessage
import org.eln2.mc.common.content.battery.BatteryHistory
import org.eln2.mc.common.content.battery.BatteryPreset
import org.eln2.mc.common.content.battery.BatteryRegulatorStatus
import org.eln2.mc.common.content.battery.BatterySample
import org.eln2.mc.common.content.battery.BatterySetting
import org.eln2.mc.common.content.battery.BatterySettingUnit
import org.eln2.mc.common.content.battery.BatterySettings
import org.eln2.mc.common.content.battery.component
import org.lwjgl.glfw.GLFW
import java.util.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

private const val TEXT_KEY = "gui.$MODID.battery_controller"
private const val SMALL = 0.75f
private const val MIN_SHOWN_CURRENT = 0.01
private const val GREEN = 0xFF3F7A45.toInt()
private const val GREEN_SOFT = 0xFFD5E7D3.toInt()
private const val AMBER = 0xFFB26B12.toInt()
private const val AMBER_SOFT = 0xFFF4E3C3.toInt()
private const val RED = 0xFFA5302A.toInt()
private const val RED_SOFT = 0xFFF0D3CE.toInt()

private fun text(key: String, vararg arguments: Any): String =
    Component.translatable("$TEXT_KEY.$key", *arguments).string

private fun GuiGraphics.small(font: Font, text: String, x: Int, y: Int, color: Int) =
    HandbookGraphics.drawScaledText(this, font, text, x.toFloat(), y.toFloat(), SMALL, color)

private fun GuiGraphics.smallCentered(font: Font, text: String, x: Int, y: Int, color: Int) =
    HandbookGraphics.drawScaledText(this, font, text, x.toFloat(), y.toFloat(), SMALL, color, centered = true)

private fun smallWidth(font: Font, text: String) = ceil(font.width(text) * SMALL).toInt()

private fun withoutLeakage(value: Double, threshold: Double) = if (abs(value) < threshold) 0.0 else value

private fun currentText(current: Double) = Quantity(withoutLeakage(current, MIN_SHOWN_CURRENT), AMPERE).classify()

private fun GuiGraphics.card(x: Int, y: Int, width: Int, height: Int) = HandbookGraphics.drawFramedBox(
    this, x, y, width, height, HandbookTheme.PAPER_CARD, HandbookTheme.PAPER_RULE_STRONG
)

//#region Units

/**
 * The unit a player types a setting in, which follows the unit overrides of the client.
 * */
private class EntryUnit(val symbol: String, private val scale: QuantityScale<*>?, private val factor: Double) {
    fun toEntry(value: Double) = if (scale == null) value * factor else scale.scale.map(value)

    fun fromEntry(entry: Double) = if (scale == null) entry / factor else scale.scale.unmap(entry)

    companion object {
        private fun ofDimension(type: Class<*>, symbol: String, factor: Double, toStandard: Double): EntryUnit {
            val override = Eln2Config.clientConfig.getScaleOverride(type)
                ?: return EntryUnit(symbol, null, factor)

            val scale = override.call()
            val name = AUXILIARY_CLASSIFIERS[type]?.one(override) ?: symbol

            return if (toStandard == 1.0) {
                EntryUnit(name, scale, 1.0)
            }
            else {
                EntryUnit(name, null, scale.scale.map(toStandard))
            }
        }

        fun of(unit: BatterySettingUnit) = when (unit) {
            BatterySettingUnit.Potential -> ofDimension(Potential::class.java, "V", 1.0, 1.0)
            BatterySettingUnit.Current -> ofDimension(Current::class.java, "A", 1.0, 1.0)
            BatterySettingUnit.Charge -> ofDimension(ElectricalCharge::class.java, "Ah", 1.0, SECONDS_PER_HOUR)
            BatterySettingUnit.Share -> EntryUnit("%", null, 100.0)
        }

        private const val SECONDS_PER_HOUR = 3600.0
    }
}

//#endregion

//#region Widgets

/**
 * A small flat button in the style of the handbook.
 * */
private class PaperButton(
    x: Int, y: Int, width: Int, height: Int,
    private val label: () -> String,
    private val isSelected: () -> Boolean = { false },
    private val onPress: () -> Unit
) : AbstractWidget(x, y, width, height, Component.empty()) {
    override fun renderWidget(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val isSelected = this.isSelected()

        val fill = when {
            isSelected -> HandbookTheme.ACCENT
            isHovered -> HandbookTheme.BUTTON_HOVER
            else -> HandbookTheme.BUTTON_BG
        }

        HandbookGraphics.drawFramedBox(pGuiGraphics, x, y, width, height, fill, HandbookTheme.BUTTON_BORDER)

        pGuiGraphics.smallCentered(
            Minecraft.getInstance().font, label(), x + width / 2, y + (height - 5) / 2,
            if (isSelected) HandbookTheme.HEADER_ON_ACCENT else HandbookTheme.INK_PRIMARY
        )
    }

    override fun onClick(pMouseX: Double, pMouseY: Double) = onPress()

    override fun updateWidgetNarration(pNarrationElementOutput: NarrationElementOutput) { }
}

private class GaugeMarker(val setting: BatterySetting, val label: String, val color: Int)

private class GaugeZone(val low: Double, val high: Double, val color: Int)

/**
 * A vertical scale with a needle and markers that can be dragged.
 * */
private class VoltageGauge(
    x: Int, y: Int, width: Int, height: Int,
    private val screen: BatteryControllerScreen,
    private val title: String,
    private val markers: List<GaugeMarker>,
    private val minimumSpan: Double,
    private val zones: (BatterySettings, Double, Double) -> List<GaugeZone>,
    private val reading: () -> Double,
    private val current: () -> Double
) : AbstractWidget(x, y, width, height, Component.empty()) {
    private val trackX = x + 25
    private val trackTop = y + 16
    private val trackBottom = y + height - 27
    private var low = 0.0
    private var high = 1.0
    private var shownReading = reading()

    var dragged: GaugeMarker? = null
        private set

    private var draggedValue = 0.0

    init {
        fitScale()
    }

    private fun valueOf(marker: GaugeMarker) =
        if (marker === dragged) draggedValue else screen.settings[marker.setting]

    private fun fitScale() {
        val values = markers.map { screen.settings[it.setting] }
        val center = (values.min() + values.max()) / 2.0
        val span = max((values.max() - values.min()) * 1.35, minimumSpan)

        low = max(center - span / 2.0, 0.0)
        high = low + span
    }

    private fun toY(value: Double) =
        (trackBottom - (value - low) / (high - low) * (trackBottom - trackTop)).coerceIn(
            trackTop.toDouble(), trackBottom.toDouble()
        )

    private fun toValue(mouseY: Double) =
        (low + (trackBottom - mouseY) / (trackBottom - trackTop) * (high - low)).coerceIn(low, high)

    private fun labelPositions(): Map<GaugeMarker, Int> {
        val result = LinkedHashMap<GaugeMarker, Int>()
        var previous = trackTop - LABEL_HEIGHT

        markers.sortedByDescending(::valueOf).forEach {
            val position = max((toY(valueOf(it)) - 3.0).roundToInt(), previous + LABEL_HEIGHT)

            result[it] = position
            previous = position
        }

        val overflow = previous - (trackBottom + 2)

        return if (overflow > 0) result.mapValues { it.value - overflow } else result
    }

    private fun markerAt(mouseX: Double, mouseY: Double): GaugeMarker? {
        if (mouseX < trackX || mouseX > x + width) {
            return null
        }

        val labels = labelPositions()

        return markers
            .minByOrNull { minOf(abs(toY(valueOf(it)) - mouseY), abs(labels.getValue(it) + 3.0 - mouseY)) }
            ?.takeIf { minOf(abs(toY(valueOf(it)) - mouseY), abs(labels.getValue(it) + 3.0 - mouseY)) < GRAB_DISTANCE }
    }

    override fun renderWidget(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val font = Minecraft.getInstance().font

        if (dragged == null) {
            fitScale()
        }

        shownReading += (reading() - shownReading) * NEEDLE_SMOOTHING

        pGuiGraphics.card(x, y, width, height)
        pGuiGraphics.fill(x + 1, y + 1, x + width - 1, y + 11, HandbookTheme.PAPER_BAND)
        pGuiGraphics.small(font, title, x + 4, y + 3, HandbookTheme.INK_PRIMARY)

        pGuiGraphics.fill(trackX, trackTop, trackX + TRACK_WIDTH, trackBottom, HandbookTheme.PAPER_CARD_ALT)

        val shownSettings = dragged?.let { screen.settings.with(it.setting, draggedValue) } ?: screen.settings

        zones(shownSettings, low, high).forEach {
            val top = toY(it.high).roundToInt()
            val bottom = toY(it.low).roundToInt()

            pGuiGraphics.fill(trackX, top, trackX + TRACK_WIDTH, bottom, it.color)
        }

        renderTicks(pGuiGraphics, font)

        pGuiGraphics.renderOutline(
            trackX - 1, trackTop - 1, TRACK_WIDTH + 2, trackBottom - trackTop + 2, HandbookTheme.INK_MUTED
        )

        renderMarkers(pGuiGraphics, font, markerAt(pMouseX.toDouble(), pMouseY.toDouble()))
        renderNeedle(pGuiGraphics)

        pGuiGraphics.drawString(
            font, Quantity(reading(), VOLT).classify(), x + 4, y + height - 22, HandbookTheme.INK_PRIMARY, false
        )

        pGuiGraphics.small(
            font, currentText(abs(current())), x + 4, y + height - 10, HandbookTheme.INK_SECONDARY
        )
    }

    private fun renderTicks(graphics: GuiGraphics, font: Font) {
        val step = niceStep((high - low) / 5.0)
        var value = ceil(low / step) * step

        while (value <= high) {
            val tickY = toY(value).roundToInt()
            val label = value.roundToInt().toString()

            graphics.fill(trackX - 4, tickY, trackX - 1, tickY + 1, HandbookTheme.INK_MUTED)
            graphics.small(font, label, trackX - 6 - smallWidth(font, label), tickY - 2, HandbookTheme.INK_MUTED)
            value += step
        }
    }

    private fun renderMarkers(graphics: GuiGraphics, font: Font, hovered: GaugeMarker?) {
        val labels = labelPositions()
        val edge = trackX + TRACK_WIDTH + 1

        markers.forEach { marker ->
            val markerY = toY(valueOf(marker)).roundToInt()
            val labelY = labels.getValue(marker)
            val isActive = marker === dragged || (dragged == null && marker === hovered)

            graphics.fill(trackX, markerY, edge, markerY + 1, marker.color)

            for (offset in 0..2) {
                graphics.fill(edge + offset, markerY - offset, edge + offset + 1, markerY + offset + 1, marker.color)
            }

            HandbookGraphics.drawLine(
                graphics,
                edge + 3.0f, markerY + 0.5f,
                edge + 7.0f, labelY + 3.0f,
                0.7f, marker.color
            )

            graphics.small(
                font, marker.label, edge + 8, labelY, if (isActive) HandbookTheme.INK_PRIMARY else marker.color
            )

            if (isActive) {
                graphics.fill(edge + 8, labelY + 7, x + width - 3, labelY + 8, marker.color)
            }
        }
    }

    private fun renderNeedle(graphics: GuiGraphics) {
        val needleY = toY(shownReading).roundToInt()

        graphics.fill(trackX - 1, needleY, trackX + TRACK_WIDTH + 1, needleY + 1, HandbookTheme.INK_PRIMARY)

        for (offset in 0..3) {
            graphics.fill(
                trackX - 2 - offset, needleY - offset, trackX - 1 - offset, needleY + offset + 1, HandbookTheme.INK_PRIMARY
            )
        }
    }

    fun tooltip(mouseX: Double, mouseY: Double): GaugeMarker? = dragged ?: markerAt(mouseX, mouseY)

    fun markerValue(marker: GaugeMarker) = valueOf(marker)

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (pButton != GLFW.GLFW_MOUSE_BUTTON_LEFT || !isMouseOver(pMouseX, pMouseY)) {
            return false
        }

        val marker = markerAt(pMouseX, pMouseY)
            ?: return false

        draggedValue = screen.settings[marker.setting]
        dragged = marker

        return true
    }

    override fun mouseDragged(
        pMouseX: Double,
        pMouseY: Double,
        pButton: Int,
        pDragX: Double,
        pDragY: Double
    ): Boolean {
        if (dragged == null) {
            return false
        }

        draggedValue = (toValue(pMouseY) / DRAG_STEP).roundToInt() * DRAG_STEP

        return true
    }

    override fun mouseReleased(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        val marker = dragged
            ?: return false

        dragged = null
        screen.change(screen.settings.with(marker.setting, draggedValue))

        return true
    }

    override fun updateWidgetNarration(pNarrationElementOutput: NarrationElementOutput) { }

    companion object {
        private const val TRACK_WIDTH = 10
        private const val LABEL_HEIGHT = 8
        private const val GRAB_DISTANCE = 5.0
        private const val DRAG_STEP = 0.5
        private const val NEEDLE_SMOOTHING = 0.12

        private fun niceStep(raw: Double): Double {
            val magnitude = 10.0.pow(floor(log10(raw)))
            val fraction = raw / magnitude

            val rounded = when {
                fraction < 1.5 -> 1.0
                fraction < 3.5 -> 2.0
                fraction < 7.5 -> 5.0
                else -> 10.0
            }

            return max(rounded * magnitude, 1.0)
        }
    }
}

/**
 * The last minutes of one quantity.
 * */
private class HistoryStrip(
    val x: Int, val y: Int, val width: Int, val height: Int,
    val title: String,
    private val value: (BatterySample) -> Double,
    private val range: (List<Double>) -> ClosedFloatingPointRange<Double>,
    private val color: (Double) -> Int,
    val format: (Double) -> String
) {
    private val plotLeft = x + 3
    private val plotRight = x + width - 3
    private val plotTop = y + 13
    private val plotBottom = y + height - 4

    private fun xOf(age: Int) = plotRight - 1 - age * (plotRight - plotLeft - 1).toDouble() / (BatteryHistory.CAPACITY - 1)

    fun sampleAt(samples: List<BatterySample>, mouseX: Int, mouseY: Int): Pair<Int, Double>? {
        if (mouseX !in plotLeft until plotRight || mouseY !in plotTop..plotBottom) {
            return null
        }

        val age = ((plotRight - 1 - mouseX).toDouble() / (plotRight - plotLeft - 1) * (BatteryHistory.CAPACITY - 1))
            .roundToInt()

        val sample = samples.getOrNull(samples.size - 1 - age)
            ?: return null

        return age to value(sample)
    }

    fun render(graphics: GuiGraphics, font: Font, samples: List<BatterySample>) {
        graphics.card(x, y, width, height)
        graphics.small(font, title, x + 4, y + 3, HandbookTheme.INK_SECONDARY)

        if (samples.isEmpty()) {
            graphics.smallCentered(font, text("no_history"), x + width / 2, y + height / 2, HandbookTheme.INK_MUTED)
            return
        }

        val values = samples.map(value)
        val range = range(values)
        val span = range.endInclusive - range.start
        val last = format(values.last())

        fun yOf(value: Double) =
            (plotBottom - (value - range.start) / span * (plotBottom - plotTop)).coerceIn(
                plotTop.toDouble(), plotBottom.toDouble()
            )

        graphics.small(font, last, x + width - 4 - smallWidth(font, last), y + 3, HandbookTheme.INK_PRIMARY)

        val base = yOf(0.0.coerceIn(range)).roundToInt()

        graphics.fill(plotLeft, base, plotRight, base + 1, HandbookTheme.PAPER_RULE)

        for (pixel in plotLeft until plotRight) {
            val age = (plotRight - 1 - pixel).toDouble() / (plotRight - plotLeft - 1) * (BatteryHistory.CAPACITY - 1)
            val index = samples.size - 1 - age.roundToInt()

            if (index < 0) {
                continue
            }

            val pixelY = yOf(values[index]).roundToInt()
            val lineColor = color(values[index])

            graphics.fill(pixel, minOf(pixelY, base), pixel + 1, max(pixelY, base), (lineColor and 0xFFFFFF) or SHADE)
        }

        for (index in 1 until values.size) {
            HandbookGraphics.drawLine(
                graphics,
                xOf(values.size - index).toFloat(), yOf(values[index - 1]).toFloat(),
                xOf(values.size - 1 - index).toFloat(), yOf(values[index]).toFloat(),
                1.0f, color(values[index])
            )
        }
    }

    companion object {
        private const val SHADE = 0x30000000
    }
}

//#endregion

//#region Screen

class BatteryControllerScreen(menu: BatteryControllerMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<BatteryControllerMenu>(menu, playerInventory, title)
{
    private enum class Page {
        Overview,
        Settings
    }

    private class SettingField(val setting: BatterySetting, val unit: EntryUnit, val box: EditBox, val labelX: Int)

    private var page = Page.Overview
    private var gauges = emptyList<VoltageGauge>()
    private var strips = emptyList<HistoryStrip>()
    private var fields = emptyList<SettingField>()
    private var preset = BatteryPreset.TubularLeadAcid
    private var cellsBox: EditBox? = null

    val settings get() = menu.settings

    init {
        imageWidth = WIDTH
        imageHeight = HEIGHT
    }

    fun change(settings: BatterySettings) {
        menu.changeSettings(settings)
        refreshFields()
    }

    override fun init() {
        super.init()
        gauges = emptyList()
        strips = emptyList()
        fields = emptyList()
        cellsBox = null

        addTab(Page.Overview, 6)
        addTab(Page.Settings, 6 + TAB_WIDTH + 2)

        addRenderableWidget(
            PaperButton(
                leftPos + WIDTH - 40, topPos + 4, 34, 12,
                label = { text(if (settings.isEnabled) "on" else "off") },
                isSelected = { settings.isEnabled },
                onPress = { change(settings.copy(isEnabled = !settings.isEnabled)) }
            )
        )

        when (page) {
            Page.Overview -> createOverview()
            Page.Settings -> createSettings()
        }
    }

    private fun addTab(tab: Page, x: Int) {
        addRenderableWidget(
            PaperButton(
                leftPos + x, topPos + 21, TAB_WIDTH, 12,
                label = { text("page.${tab.name.lowercase(Locale.ROOT)}") },
                isSelected = { page == tab },
                onPress = {
                    page = tab
                    rebuildWidgets()
                }
            )
        )
    }

    //#region Overview

    private fun createOverview() {
        val gaugeY = topPos + CONTENT_Y

        val busGauge = VoltageGauge(
            leftPos + 6, gaugeY, GAUGE_WIDTH, GAUGE_HEIGHT,
            screen = this,
            title = text("bus"),
            markers = listOf(
                GaugeMarker(BatterySetting.BusChargePotential, text("marker.charge_above"), GREEN),
                GaugeMarker(BatterySetting.BusDischargePotential, text("marker.discharge_below"), AMBER)
            ),
            minimumSpan = 40.0,
            zones = { settings, low, high ->
                listOf(
                    GaugeZone(settings[BatterySetting.BusChargePotential], high, GREEN_SOFT),
                    GaugeZone(low, settings[BatterySetting.BusDischargePotential], AMBER_SOFT)
                )
            },
            reading = { menu.readout.busPotential },
            current = { menu.readout.busCurrent }
        )

        val batteryGauge = VoltageGauge(
            leftPos + WIDTH - 6 - GAUGE_WIDTH, gaugeY, GAUGE_WIDTH, GAUGE_HEIGHT,
            screen = this,
            title = text("battery"),
            markers = listOf(
                GaugeMarker(BatterySetting.ChargePotential, text("marker.charge"), GREEN),
                GaugeMarker(BatterySetting.FloatPotential, text("marker.float"), HandbookTheme.ACCENT),
                GaugeMarker(BatterySetting.ReconnectPotential, text("marker.reconnect"), AMBER),
                GaugeMarker(BatterySetting.CutoffPotential, text("marker.cutoff"), RED)
            ),
            minimumSpan = 4.0,
            zones = { settings, low, high ->
                listOf(
                    GaugeZone(settings[BatterySetting.ChargePotential], high, RED_SOFT),
                    GaugeZone(
                        settings[BatterySetting.ReconnectPotential],
                        settings[BatterySetting.ChargePotential],
                        GREEN_SOFT
                    ),
                    GaugeZone(
                        settings[BatterySetting.CutoffPotential],
                        settings[BatterySetting.ReconnectPotential],
                        AMBER_SOFT
                    ),
                    GaugeZone(low, settings[BatterySetting.CutoffPotential], RED_SOFT)
                )
            },
            reading = { menu.readout.batteryPotential },
            current = { menu.readout.batteryCurrent }
        )

        gauges = listOf(busGauge, batteryGauge)
        gauges.forEach { addRenderableWidget(it) }

        val stripY = gaugeY + GAUGE_HEIGHT + 4
        val stripWidth = (WIDTH - 12 - 2 * 4) / 3
        val stripHeight = topPos + HEIGHT - 6 - stripY

        fun strip(
            index: Int,
            key: String,
            value: (BatterySample) -> Double,
            range: (List<Double>) -> ClosedFloatingPointRange<Double>,
            color: (Double) -> Int,
            format: (Double) -> String
        ) = HistoryStrip(
            leftPos + 6 + index * (stripWidth + 4), stripY, stripWidth, stripHeight,
            text("history.$key"), value, range, color, format
        )

        strips = listOf(
            strip(0, "charge", { it.charge * 100.0 }, { 0.0..100.0 }, { GREEN }) { "${it.roundToInt()}%" },
            strip(1, "voltage", { it.potential.toDouble() }, ::paddedRange, { HandbookTheme.ACCENT }) {
                Quantity(it, VOLT).classify()
            },
            strip(2, "current", { it.current.toDouble() }, ::rangeAroundZero, { if (it < 0.0) AMBER else GREEN }) {
                currentText(it)
            }
        )
    }

    private fun paddedRange(values: List<Double>): ClosedFloatingPointRange<Double> {
        val padding = max((values.max() - values.min()) * 0.15, 1.0)

        return values.min() - padding..values.max() + padding
    }

    private fun rangeAroundZero(values: List<Double>): ClosedFloatingPointRange<Double> {
        val padding = max((values.max() - values.min()) * 0.1, 0.5)

        return minOf(values.min(), 0.0) - padding..max(values.max(), 0.0) + padding
    }

    private fun renderFlow(graphics: GuiGraphics, partialTick: Float) {
        val left = leftPos + 6 + GAUGE_WIDTH + 4
        val width = WIDTH - 12 - 2 * GAUGE_WIDTH - 8
        val top = topPos + CONTENT_Y
        val center = left + width / 2
        val readout = menu.readout
        val percent = "${if (readout.isCalibrated) "" else "~"}${(readout.charge * 100.0).roundToInt()}%"

        graphics.card(left, top, width, GAUGE_HEIGHT)
        HandbookGraphics.drawScaledText(
            graphics, font, percent, center.toFloat(), top + 7.0f, 2.0f, HandbookTheme.INK_PRIMARY, centered = true
        )

        val barLeft = left + 8
        val barRight = left + width - 8
        val barWidth = barRight - barLeft
        val barTop = top + 27
        val reserve = settings[BatterySetting.Reserve]

        HandbookGraphics.drawFramedBox(
            graphics, barLeft, barTop, barWidth, 7, HandbookTheme.PAPER_CARD_ALT, HandbookTheme.INK_MUTED
        )

        graphics.fill(
            barLeft + 1, barTop + 1,
            barLeft + 1 + ((barWidth - 2) * readout.charge).roundToInt(), barTop + 6,
            if (readout.charge <= reserve + 0.05) AMBER else GREEN
        )

        if (reserve > 0.0) {
            val reserveX = barLeft + (barWidth * reserve).roundToInt()

            graphics.fill(reserveX, barTop - 2, reserveX + 1, barTop + 9, HandbookTheme.INK_PRIMARY)
        }

        renderArrow(graphics, barLeft, barRight, top + 58, partialTick)

        graphics.smallCentered(font, timeText(), center, top + 73, HandbookTheme.INK_SECONDARY)

        if (!readout.isCalibrated) {
            graphics.smallCentered(font, text("estimate"), center, top + 84, HandbookTheme.INK_MUTED)
        }

        graphics.smallCentered(
            font, text("temperature", readout.temperature.classify()), center, top + GAUGE_HEIGHT - 10,
            if (readout.status == BatteryRegulatorStatus.Hot) RED else HandbookTheme.INK_MUTED
        )
    }

    private fun renderArrow(graphics: GuiGraphics, left: Int, right: Int, y: Int, partialTick: Float) {
        val power = menu.readout.batteryPower
        val center = (left + right) / 2
        val isFlowing = abs(power) > MIN_SHOWN_POWER
        val color = if (!isFlowing) HandbookTheme.PAPER_RULE_STRONG else if (power > 0.0) GREEN else AMBER

        graphics.drawCenteredText(
            Quantity(withoutLeakage(abs(power), MIN_SHOWN_POWER), WATT).classify(), center, y - 14
        )

        val time = (Minecraft.getInstance().level!!.gameTime % ARROW_PERIOD + partialTick) / ARROW_PERIOD

        for (index in 0 until ARROW_COUNT) {
            val spacing = (right - left - 6).toDouble() / ARROW_COUNT
            val shift = if (!isFlowing) 0.5 else if (power > 0.0) time.toDouble() else 1.0 - time
            val chevronX = left + 3 + ((index + shift) * spacing).toFloat()
            val direction = if (power > 0.0 || !isFlowing) 1.0f else -1.0f

            if (!isFlowing) {
                graphics.fill(chevronX.toInt() - 2, y + 2, chevronX.toInt() + 3, y + 3, color)
                continue
            }

            HandbookGraphics.drawLine(
                graphics, chevronX - 2.0f * direction, y - 2.0f, chevronX + 2.0f * direction, y + 2.5f, 1.4f, color
            )

            HandbookGraphics.drawLine(
                graphics, chevronX + 2.0f * direction, y + 2.5f, chevronX - 2.0f * direction, y + 7.0f, 1.4f, color
            )
        }
    }

    private fun GuiGraphics.drawCenteredText(text: String, x: Int, y: Int) =
        this.drawString(font, text, x - font.width(text) / 2, y, HandbookTheme.INK_PRIMARY, false)

    private fun timeText(): String {
        val readout = menu.readout
        val capacity = settings[BatterySetting.Capacity]
        val current = readout.batteryCurrent

        if (abs(current) < capacity * MIN_SHOWN_RATE) {
            return ""
        }

        val hours = if (current > 0.0) {
            (1.0 - readout.charge) * capacity / current
        }
        else {
            max(readout.charge - settings[BatterySetting.Reserve], 0.0) * capacity / -current
        }

        val minutes = (hours * 60.0).roundToInt()

        val duration = if (minutes < 60) {
            text("minutes", minutes)
        }
        else {
            text("hours", minutes / 60, minutes % 60)
        }

        return text(if (current > 0.0) "full_in" else "empty_in", duration)
    }

    //#endregion

    //#region Settings

    private fun createSettings() {
        val top = topPos + CONTENT_Y + 14
        val leftColumn = leftPos + 12
        val rightColumn = leftPos + WIDTH / 2 + 8

        fun field(setting: BatterySetting, x: Int, row: Int): SettingField {
            val unit = EntryUnit.of(setting.unit)
            val box = numberBox(x + LABEL_WIDTH, top + row * ROW_HEIGHT, setting.key)

            return SettingField(setting, unit, box, x)
        }

        val batterySettings = BatterySetting.entries.filter { it !in BUS_SETTINGS }

        fields = batterySettings.mapIndexed { row, setting -> field(setting, leftColumn, row) } +
            BUS_SETTINGS.mapIndexed { row, setting -> field(setting, rightColumn, row) }

        fields.forEach { it.box.value = format(it.unit.toEntry(settings[it.setting])) }

        val presetTop = top + PRESET_ROW * ROW_HEIGHT

        addRenderableWidget(
            PaperButton(
                rightColumn, presetTop, COLUMN_WIDTH - 2, 12,
                label = { text("preset.${preset.translationKey}") },
                onPress = { preset = BatteryPreset.entries[(preset.ordinal + 1) % BatteryPreset.entries.size] }
            )
        )

        cellsBox = numberBox(rightColumn + LABEL_WIDTH, presetTop + ROW_HEIGHT, "cells").also {
            it.value = DEFAULT_CELLS.toString()
        }

        addRenderableWidget(
            PaperButton(
                rightColumn, presetTop + 2 * ROW_HEIGHT + 1, COLUMN_WIDTH - 2, 12,
                label = { text("preset.apply") },
                onPress = ::applyPreset
            )
        )
    }

    private fun numberBox(x: Int, y: Int, name: String): EditBox {
        val box = PaperEditBox(font, x + 3, y + 2, BOX_WIDTH - 6, 9, Component.literal(name))

        box.setMaxLength(9)
        box.setFilter { it.isEmpty() || it.toDoubleOrNull()?.takeIf { number -> number >= 0.0 } != null }

        return addRenderableWidget(box)
    }

    private fun format(value: Double) = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')

    private fun refreshFields() {
        fields.filter { !it.box.isFocused }.forEach {
            val shown = format(it.unit.toEntry(settings[it.setting]))

            if (it.box.value != shown) {
                it.box.value = shown
            }
        }
    }

    private fun commitFields() {
        val changed = fields.fold(settings) { result, field ->
            val entry = field.box.value.toDoubleOrNull()

            if (entry == null || field.box.value == format(field.unit.toEntry(settings[field.setting]))) {
                result
            }
            else {
                result.with(field.setting, field.unit.fromEntry(entry))
            }
        }

        if (changed != settings) {
            change(changed)
        }

        fields.filter { it.box.isFocused }.forEach { it.box.value = format(it.unit.toEntry(settings[it.setting])) }
    }

    private fun applyPreset() {
        commitFields()

        val cells = cellsBox?.value?.toDoubleOrNull()?.roundToInt()?.coerceAtLeast(1)
            ?: return

        change(preset.apply(cells, settings[BatterySetting.Capacity], settings))
    }

    private fun renderBoxFrame(graphics: GuiGraphics, box: EditBox) = HandbookGraphics.drawFramedBox(
        graphics, box.x - 3, box.y - 2, BOX_WIDTH, 12, HandbookTheme.PAPER_BG,
        if (box.isFocused) HandbookTheme.ACCENT else HandbookTheme.PAPER_RULE_STRONG
    )

    private fun renderSettings(graphics: GuiGraphics) {
        val top = topPos + CONTENT_Y
        val rightColumn = leftPos + WIDTH / 2 + 8
        val height = HEIGHT - CONTENT_Y - 6

        graphics.card(leftPos + 6, top, WIDTH / 2 - 8, height)
        graphics.card(leftPos + WIDTH / 2 + 2, top, WIDTH / 2 - 8, height)
        graphics.small(font, text("battery"), leftPos + 12, top + 4, HandbookTheme.INK_PRIMARY)
        graphics.small(font, text("bus"), rightColumn, top + 4, HandbookTheme.INK_PRIMARY)

        fields.forEach {
            renderBoxFrame(graphics, it.box)

            graphics.small(
                font, text("setting.${it.setting.key}"), it.labelX, it.box.y + 2, HandbookTheme.INK_SECONDARY
            )

            graphics.small(
                font, it.unit.symbol, it.box.x + BOX_WIDTH, it.box.y + 2, HandbookTheme.INK_MUTED
            )
        }

        cellsBox?.also { renderBoxFrame(graphics, it) }

        val presetTop = top + 14 + PRESET_ROW * ROW_HEIGHT

        graphics.fill(
            rightColumn, presetTop - 13, rightColumn + COLUMN_WIDTH - 2, presetTop - 12, HandbookTheme.PAPER_RULE
        )

        graphics.small(font, text("preset"), rightColumn, presetTop - 8, HandbookTheme.INK_PRIMARY)

        graphics.small(
            font, text("preset.cells"), rightColumn, presetTop + ROW_HEIGHT + 4, HandbookTheme.INK_SECONDARY
        )

        font.split(Component.translatable("$TEXT_KEY.preset.hint"), ((COLUMN_WIDTH - 2) / SMALL).toInt())
            .forEachIndexed { index, line ->
                val pose = graphics.pose()

                pose.pushPose()
                pose.translate(
                    rightColumn.toDouble(), (presetTop + 3 * ROW_HEIGHT + 4 + index * 8).toDouble(), 0.0
                )
                pose.scale(SMALL, SMALL, 1.0f)
                graphics.drawString(font, line, 0, 0, HandbookTheme.INK_MUTED, false)
                pose.popPose()
            }
    }

    //#endregion

    override fun containerTick() {
        super.containerTick()
        refreshFields()
        fields.forEach { it.box.tick() }
        cellsBox?.tick()
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        val status = menu.readout.status

        HandbookGraphics.drawFramedBox(
            pGuiGraphics, leftPos, topPos, WIDTH, HEIGHT, HandbookTheme.PAPER_BG, HandbookTheme.BINDER_OUTER
        )

        pGuiGraphics.fill(leftPos + 1, topPos + 1, leftPos + WIDTH - 1, topPos + 18, HandbookTheme.HEADER_BAR)
        pGuiGraphics.fill(leftPos + 1, topPos + 18, leftPos + WIDTH - 1, topPos + 19, HandbookTheme.HEADER_RULE)

        val statusText = status.component.string
        val statusX = leftPos + WIDTH - 8 - smallWidth(font, statusText)

        pGuiGraphics.fill(statusX - 9, topPos + 24, statusX - 3, topPos + 30, statusColor(status))
        pGuiGraphics.small(font, statusText, statusX, topPos + 24, HandbookTheme.INK_PRIMARY)

        when (page) {
            Page.Overview -> {
                renderFlow(pGuiGraphics, pPartialTick)
                strips.forEach { it.render(pGuiGraphics, font, menu.history.samples) }
            }

            Page.Settings -> renderSettings(pGuiGraphics)
        }
    }

    private fun statusColor(status: BatteryRegulatorStatus) = when (status) {
        BatteryRegulatorStatus.Charging, BatteryRegulatorStatus.Floating -> GREEN
        BatteryRegulatorStatus.Discharging, BatteryRegulatorStatus.Empty, BatteryRegulatorStatus.Hot -> AMBER
        BatteryRegulatorStatus.Standby, BatteryRegulatorStatus.Idle -> HandbookTheme.INK_MUTED
        else -> RED
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        pGuiGraphics.drawString(font, title, 7, 6, HandbookTheme.HEADER_TEXT, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        gauges.firstNotNullOfOrNull { gauge ->
            gauge.tooltip(pMouseX.toDouble(), pMouseY.toDouble())
                ?.takeIf { gauge.dragged != null || gauge.isMouseOver(pMouseX.toDouble(), pMouseY.toDouble()) }
                ?.let { gauge to it }
        }?.also { (gauge, marker) ->
            showHelp(pGuiGraphics, marker.setting, gauge.markerValue(marker), pMouseX, pMouseY)
            return
        }

        fields.firstOrNull { pMouseX in it.labelX..it.box.x && pMouseY in it.box.y..it.box.y + 12 }?.also {
            showHelp(pGuiGraphics, it.setting, settings[it.setting], pMouseX, pMouseY)
            return
        }

        strips.forEach { strip ->
            val (age, value) = strip.sampleAt(menu.history.samples, pMouseX, pMouseY)
                ?: return@forEach

            val seconds = age * BatteryHistory.INTERVAL_TICKS / 20
            val time = text("ago", seconds / 60, String.format(Locale.ROOT, "%02d", seconds % 60))

            pGuiGraphics.renderTooltip(
                font, listOf(Component.literal(strip.format(value)), Component.literal(time)), Optional.empty(),
                pMouseX, pMouseY
            )
        }
    }

    private fun showHelp(graphics: GuiGraphics, setting: BatterySetting, value: Double, mouseX: Int, mouseY: Int) {
        val unit = EntryUnit.of(setting.unit)
        val name = text("setting.${setting.key}")
        val lines = ArrayList<FormattedCharSequence>()

        lines.add(Component.literal("$name: ${format(unit.toEntry(value))} ${unit.symbol}").visualOrderText)
        lines.addAll(font.split(Component.translatable("$TEXT_KEY.help.${setting.key}"), HELP_WIDTH))
        graphics.renderTooltip(font, lines, mouseX, mouseY)
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        commitFields()

        val isHandled = super.mouseClicked(pMouseX, pMouseY, pButton)

        if (focused is EditBox && !(focused as EditBox).isMouseOver(pMouseX, pMouseY)) {
            focused = null
        }

        return isHandled
    }

    override fun mouseDragged(
        pMouseX: Double,
        pMouseY: Double,
        pButton: Int,
        pDragX: Double,
        pDragY: Double
    ): Boolean {
        gauges.firstOrNull { it.dragged != null }?.also {
            return it.mouseDragged(pMouseX, pMouseY, pButton, pDragX, pDragY)
        }

        return super.mouseDragged(pMouseX, pMouseY, pButton, pDragX, pDragY)
    }

    override fun mouseReleased(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        gauges.firstOrNull { it.dragged != null }?.also {
            return it.mouseReleased(pMouseX, pMouseY, pButton)
        }

        return super.mouseReleased(pMouseX, pMouseY, pButton)
    }

    override fun keyPressed(pKeyCode: Int, pScanCode: Int, pModifiers: Int): Boolean {
        val box = focused as? EditBox

        if (box == null || pKeyCode == GLFW.GLFW_KEY_ESCAPE) {
            return super.keyPressed(pKeyCode, pScanCode, pModifiers)
        }

        if (pKeyCode == GLFW.GLFW_KEY_ENTER || pKeyCode == GLFW.GLFW_KEY_KP_ENTER) {
            commitFields()
            focused = null

            return true
        }

        if (pKeyCode == GLFW.GLFW_KEY_TAB) {
            commitFields()

            return super.keyPressed(pKeyCode, pScanCode, pModifiers)
        }

        return box.keyPressed(pKeyCode, pScanCode, pModifiers) || box.canConsumeInput()
    }

    override fun removed() {
        commitFields()
        super.removed()
    }

    companion object {
        private const val WIDTH = 316
        private const val HEIGHT = 232
        private const val CONTENT_Y = 37
        private const val TAB_WIDTH = 54
        private const val GAUGE_WIDTH = 98
        private const val GAUGE_HEIGHT = 130
        private const val LABEL_WIDTH = 78
        private const val BOX_WIDTH = 42
        private const val COLUMN_WIDTH = 140
        private const val ROW_HEIGHT = 17
        private const val PRESET_ROW = 4
        private const val DEFAULT_CELLS = 120
        private const val HELP_WIDTH = 190
        private const val MIN_SHOWN_POWER = 1.0
        private const val MIN_SHOWN_RATE = 1e-3
        private const val ARROW_COUNT = 5
        private const val ARROW_PERIOD = 20

        private val BUS_SETTINGS = listOf(BatterySetting.BusChargePotential, BatterySetting.BusDischargePotential)

        @ClientOnly
        fun onUpdate(message: BatteryControllerUpdateMessage) {
            val menu = Minecraft.getInstance().player?.containerMenu as? BatteryControllerMenu

            if (menu?.containerId == message.containerId) {
                menu.onUpdate(message)
            }
        }
    }
}

//#endregion
