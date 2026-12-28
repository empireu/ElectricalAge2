package org.eln2.mc.client.handbook

import com.mojang.blaze3d.vertex.PoseStack
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.world.level.block.state.BlockState
import org.joml.Vector3f

enum class HandbookDomain(private val id: String, val color: Int, val softFill: Int) {
    Electrical("power", 0xFFB06210.toInt(), 0xFFFAF2E4.toInt()),
    Kinetic("shaft", 0xFF4C5E6B.toInt(), 0xFFECEFF2.toInt()),
    Thermal("heat", 0xFFA6362B.toInt(), 0xFFF9ECEA.toInt()),
    Fluid("fluid", 0xFF27638C.toInt(), 0xFFEBF2F7.toInt()),
    Signal("signal", 0xFF2F6E5B.toInt(), 0xFFEBF3F0.toInt()),
    Item("items", 0xFF7D5834.toInt(), 0xFFF4EEE7.toInt()),
    ForgeEnergy("fe", 0xFF8F1F46.toInt(), 0xFFF8EAF0.toInt()),
    Neutral("general", 0xFF4A525A.toInt(), 0xFFEFEFED.toInt());

    val label: String get() = HandbookText.translate("domain.$id")

    companion object {
        fun parse(id: String) = values().firstOrNull { it.id == id } ?: error("Unknown handbook port kind '$id'")
    }
}

enum class HandbookCalloutKind(
    private val id: String,
    val accentColor: Int,
    val backgroundColor: Int,
    val borderColor: Int
) {
    Warning("warning", 0xFFA4332A.toInt(), 0xFFFBF0EE.toInt(), 0xFFD4A29C.toInt()),
    Caution("caution", 0xFF9E6410.toInt(), 0xFFFBF5E6.toInt(), 0xFFD6BC82.toInt()),
    Note("note", 0xFF335E82.toInt(), 0xFFEFF3F7.toInt(), 0xFFB0C4D6.toInt());

    val label: String get() = HandbookText.translate("callout.$id")

    companion object {
        fun parse(id: String) = values().firstOrNull { it.id == id } ?: error("Unknown handbook callout kind '$id'")
    }
}

enum class HandbookSide(private val id: String) {
    Front("front"),
    Back("back"),
    Left("left"),
    Right("right"),
    Top("top"),
    Bottom("bottom"),
    Any("any");

    val label: String get() = HandbookText.translate("side.$id")

    companion object {
        fun parse(id: String) = values().firstOrNull { it.id == id } ?: error("Unknown handbook side '$id'")
    }
}

data class HandbookPort(
    val sides: List<HandbookSide>,
    val domain: HandbookDomain,
    val text: String
) {
    val sideLabel: String
        get() = sides.joinToString(", ") { it.label }.lowercase().replaceFirstChar { it.uppercase() }
}

data class HandbookTableRow(
    val label: String,
    val value: String,
    val note: String = ""
)

data class HandbookPortCallout(
    val x: Float,
    val y: Float,
    val z: Float,
    val domain: HandbookDomain,
    val label: String,
    val detail: String,
    val normal: Vector3f? = null
)

sealed interface Handbook3DPart {
    data class BlockModelPart(
        val x: Float,
        val y: Float,
        val z: Float,
        val stateProvider: () -> BlockState,
        val yawDegrees: Float = 0.0f
    ) : Handbook3DPart

    data class PartialModelPart(
        val x: Float,
        val y: Float,
        val z: Float,
        val modelProvider: () -> PartialModel,
        val scale: Float = 1.0f,
        val yawDegrees: Float = 0.0f,
        val translucent: Boolean = false,
        val tintRed: Float = 1.0f,
        val tintGreen: Float = 1.0f,
        val tintBlue: Float = 1.0f,
        val animation: ((PoseStack, Float) -> Unit)? = null,
        val worldX: Float = 0.0f,
        val worldY: Float = 0.0f,
        val worldZ: Float = 0.0f
    ) : Handbook3DPart
}

data class Handbook3DScene(
    val parts: List<Handbook3DPart>,
    val callouts: List<HandbookPortCallout> = emptyList(),
    val defaultYaw: Float = -35.0f,
    val defaultPitch: Float = 26.0f,
    val height: Int = 148,
    val autoRotate: Boolean = true
)

data class SchematicNode(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val title: String,
    val subtitle: String = "",
    val domain: HandbookDomain = HandbookDomain.Neutral,
    val itemId: String? = null
)

data class SchematicEdge(
    val points: List<Pair<Float, Float>>,
    val domain: HandbookDomain,
    val label: String = "",
    val labelX: Float? = null,
    val labelY: Float? = null,
    val arrowEnd: Boolean = true,
    val dashed: Boolean = false
)

data class HandbookSchematic(
    val title: String,
    val height: Int,
    val nodes: List<SchematicNode>,
    val edges: List<SchematicEdge>,
    val legendDomains: List<HandbookDomain> = emptyList()
)

data class PlotPoint(val x: Double, val y: Double)

data class PlotSeries(
    val label: String,
    val color: Int,
    val points: List<PlotPoint>,
    val dashed: Boolean = false
)

data class PlotMarker(
    val value: Double,
    val label: String,
    val color: Int
)

data class PlotBand(
    val startX: Double,
    val endX: Double,
    val label: String,
    val color: Int
)

data class PlotBar(
    val label: String,
    val value: Double,
    val formattedValue: String,
    val color: Int
)

sealed interface HandbookPlot {
    val title: String
    val height: Int

    data class LinePlot(
        override val title: String,
        val xLabel: String,
        val yLabel: String,
        val xMin: Double,
        val xMax: Double,
        val yMin: Double,
        val yMax: Double,
        val xUnit: String,
        val yUnit: String,
        val series: List<PlotSeries>,
        val markers: List<PlotMarker> = emptyList(),
        val bands: List<PlotBand> = emptyList(),
        override val height: Int = 132
    ) : HandbookPlot

    data class BarPlot(
        override val title: String,
        val axisLabel: String,
        val minValue: Double,
        val maxValue: Double,
        val bars: List<PlotBar>,
        override val height: Int = 136
    ) : HandbookPlot
}

sealed interface HandbookBlock {
    data class Subheading(val text: String) : HandbookBlock
    data class Paragraph(val text: String) : HandbookBlock
    data class Steps(val title: String?, val items: List<String>) : HandbookBlock
    data class Bullets(val items: List<String>) : HandbookBlock
    data class Callout(val kind: HandbookCalloutKind, val title: String, val text: String) : HandbookBlock
    data class Table(val title: String, val rows: List<HandbookTableRow>) : HandbookBlock
    data class Ports(val machine: String, val title: String?, val ports: List<HandbookPort>) : HandbookBlock
    data class ModelFigureRef(val id: String, val caption: String) : HandbookBlock
    data class SchematicFigureRef(val id: String, val caption: String) : HandbookBlock
    data class PlotFigureRef(val id: String, val caption: String) : HandbookBlock
    data class ProcessChart(
        val itemId: String?,
        val fluidId: String?,
        val startItemIds: List<String>,
        val startFluidIds: List<String>,
        val caption: String
    ) : HandbookBlock
    data class ItemRow(val title: String?, val itemIds: List<String>) : HandbookBlock
    data class RelatedLinks(val pageIds: List<String>) : HandbookBlock
}

data class HandbookPage(
    val id: String,
    val sectionId: String,
    val sectionTitle: String,
    val title: String,
    val summary: String,
    val iconItemId: String?,
    val itemIds: List<String>,
    val keywords: List<String>,
    val blocks: List<HandbookBlock>
)

data class HandbookSection(
    val id: String,
    val title: String,
    val iconItemId: String?,
    val pages: List<HandbookPage>
)

data class HandbookDocument(
    val title: String,
    val sections: List<HandbookSection>
) {
    val allPages: List<HandbookPage> = sections.flatMap { it.pages }
    val pagesById: Map<String, HandbookPage> = allPages.associateBy { it.id }
}

sealed interface InlineSpan {
    val text: String

    data class Plain(override val text: String) : InlineSpan
    data class Bold(override val text: String) : InlineSpan
    data class Code(override val text: String) : InlineSpan
    data class Link(override val text: String, val pageId: String) : InlineSpan
}

object InlineTextParser {
    fun parse(text: String): List<InlineSpan> {
        val result = ArrayList<InlineSpan>()
        val buffer = StringBuilder()
        var index = 0

        fun flushPlain() {
            if (buffer.isNotEmpty()) {
                result.add(InlineSpan.Plain(buffer.toString()))
                buffer.clear()
            }
        }

        while (index < text.length) {
            if (text.startsWith("**", index)) {
                val close = text.indexOf("**", index + 2)

                if (close > index + 2) {
                    flushPlain()
                    result.add(InlineSpan.Bold(text.substring(index + 2, close)))
                    index = close + 2
                    continue
                }
            }

            if (text[index] == '`') {
                val close = text.indexOf('`', index + 1)

                if (close > index + 1) {
                    flushPlain()
                    result.add(InlineSpan.Code(text.substring(index + 1, close)))
                    index = close + 1
                    continue
                }
            }

            if (text[index] == '[') {
                val closeBracket = text.indexOf(']', index + 1)

                if (closeBracket > index + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)

                    if (closeParen > closeBracket + 2) {
                        flushPlain()
                        val label = text.substring(index + 1, closeBracket)
                        val target = text.substring(closeBracket + 2, closeParen)
                        result.add(InlineSpan.Link(label, target))
                        index = closeParen + 1
                        continue
                    }
                }
            }

            buffer.append(text[index])
            index++
        }

        flushPlain()

        return result
    }

    fun stripMarkup(text: String) = parse(text).joinToString("") { it.text }
}
