package org.eln2.mc.client.handbook

import com.mojang.blaze3d.vertex.PoseStack
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import org.joml.Vector3f

enum class HandbookDomain(val label: String, val color: Int, val softFill: Int) {
    Electrical("Electrical", 0xFFD07A12.toInt(), 0xFFFCF0DC.toInt()),
    Kinetic("Shaft / Kinetic", 0xFF4F6272.toInt(), 0xFFE9EEF2.toInt()),
    Thermal("Thermal / Heat", 0xFFC43A2B.toInt(), 0xFFFCE9E6.toInt()),
    Fluid("Fluid / Gas", 0xFF1F6FA8.toInt(), 0xFFE6F1FA.toInt()),
    Signal("Signal (0-100 V)", 0xFF178566.toInt(), 0xFFE4F6F0.toInt()),
    Item("Item / Belt", 0xFF8A5E34.toInt(), 0xFFF5ECE3.toInt()),
    Neutral("System", 0xFF3E4C59.toInt(), 0xFFECEFF2.toInt())
}

enum class HandbookCalloutKind(
    val badge: String,
    val accentColor: Int,
    val backgroundColor: Int,
    val borderColor: Int
) {
    Warning("WARNING", 0xFFC62828.toInt(), 0xFFFCE9E6.toInt(), 0xFFE59A9A.toInt()),
    Caution("CAUTION", 0xFFC97A10.toInt(), 0xFFFEF4DE.toInt(), 0xFFE6C27A.toInt()),
    Note("NOTE", 0xFF1D5D9B.toInt(), 0xFFE8F1FA.toInt(), 0xFFA6C6E6.toInt())
}

data class HandbookSpecRow(
    val label: String,
    val value: String,
    val note: String = ""
)

data class HandbookItemEntry(
    val itemId: String,
    val label: String? = null
)

data class HandbookPortCallout(
    val x: Float,
    val y: Float,
    val z: Float,
    val domain: HandbookDomain,
    val label: String,
    val detail: String
)

sealed interface Handbook3DPart {
    data class BlockModelPart(
        val x: Float,
        val y: Float,
        val z: Float,
        val stateProvider: () -> BlockState,
        val yawDegrees: Float = 0.0f,
        val pitchDegrees: Float = 0.0f,
        val scale: Float = 1.0f,
        val translucent: Boolean = false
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

    data class ItemModelPart(
        val x: Float,
        val y: Float,
        val z: Float,
        val stackProvider: () -> ItemStack,
        val scale: Float = 1.0f,
        val yawDegrees: Float = 0.0f,
        val pitchDegrees: Float = 0.0f
    ) : Handbook3DPart
}

data class Handbook3DScene(
    val parts: List<Handbook3DPart>,
    val callouts: List<HandbookPortCallout> = emptyList(),
    val center: Vector3f = Vector3f(0.5f, 0.5f, 0.5f),
    val defaultYaw: Float = -35.0f,
    val defaultPitch: Float = 26.0f,
    val defaultScale: Float = 42.0f,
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
    val color: Int,
    val isHorizontal: Boolean = false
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
        val xFormatter: (Double) -> String,
        val yFormatter: (Double) -> String,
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
    data class SpecTableRef(val id: String, val title: String?) : HandbookBlock
    data class ModelFigureRef(val id: String, val caption: String) : HandbookBlock
    data class SchematicFigureRef(val id: String, val caption: String) : HandbookBlock
    data class PlotFigureRef(val id: String, val caption: String) : HandbookBlock
    data class ItemRow(val title: String?, val items: List<HandbookItemEntry>) : HandbookBlock
    data class RelatedLinks(val pageIds: List<String>) : HandbookBlock
}

data class HandbookPage(
    val id: String,
    val code: String,
    val sectionId: String,
    val sectionTitle: String,
    val title: String,
    val subtitle: String,
    val summary: String,
    val iconItemId: String?,
    val itemIds: List<String>,
    val keywords: List<String>,
    val blocks: List<HandbookBlock>
)

data class HandbookSection(
    val id: String,
    val code: String,
    val title: String,
    val subtitle: String,
    val iconItemId: String?,
    val pages: List<HandbookPage>
)

data class HandbookDocument(
    val title: String,
    val edition: String,
    val sections: List<HandbookSection>
) {
    val allPages: List<HandbookPage> = sections.flatMap { it.pages }
    val pagesById: Map<String, HandbookPage> = allPages.associateBy { it.id }
}

sealed interface InlineSpan {
    data class Plain(val text: String) : InlineSpan
    data class Bold(val text: String) : InlineSpan
    data class Code(val text: String) : InlineSpan
    data class Link(val label: String, val pageId: String) : InlineSpan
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

    fun stripMarkup(text: String): String {
        val builder = StringBuilder()

        for (span in parse(text)) {
            when (span) {
                is InlineSpan.Plain -> builder.append(span.text)
                is InlineSpan.Bold -> builder.append(span.text)
                is InlineSpan.Code -> builder.append(span.text)
                is InlineSpan.Link -> builder.append(span.label)
            }
        }

        return builder.toString()
    }
}

interface HandbookItemLookup {
    fun resolveItem(itemId: String): Item?
    fun resolveItemStack(itemId: String): ItemStack
}
