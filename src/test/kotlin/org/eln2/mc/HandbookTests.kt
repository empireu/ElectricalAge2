package org.eln2.mc

import org.eln2.mc.client.handbook.Handbook3DScenes
import org.eln2.mc.client.handbook.HandbookBlock
import org.eln2.mc.client.handbook.HandbookDiagrams
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.handbook.HandbookSpecs
import org.eln2.mc.client.handbook.InlineSpan
import org.eln2.mc.client.handbook.InlineTextParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HandbookTests {
    @Test
    fun `loads handbook document with valid links and bindings`() {
        val document = HandbookRepository.reloadFromClasspath("en_us")

        assertTrue(document.sections.size >= 16, "Expected at least 16 sections")
        assertTrue(document.allPages.size >= 50, "Expected at least 50 pages")

        val seenPageIds = HashSet<String>()
        val seenCodes = HashSet<String>()

        for (page in document.allPages) {
            assertTrue(seenPageIds.add(page.id), "Duplicate page id: ${page.id}")
            assertTrue(seenCodes.add(page.code), "Duplicate page code: ${page.code}")
            assertFalse(page.title.isBlank(), "Blank title on ${page.id}")
            assertFalse(page.summary.isBlank(), "Blank summary on ${page.id}")
            assertTrue(page.blocks.isNotEmpty(), "Page ${page.id} has no blocks")

            for (block in page.blocks) {
                when (block) {
                    is HandbookBlock.SpecTableRef -> {
                        assertTrue(
                            HandbookSpecs.hasSpecTable(block.id),
                            "Page ${page.id} references missing spec table '${block.id}'"
                        )
                    }
                    is HandbookBlock.ModelFigureRef -> {
                        if (!block.id.startsWith("item:")) {
                            assertTrue(
                                Handbook3DScenes.hasNamedScene(block.id),
                                "Page ${page.id} references missing 3D scene '${block.id}'"
                            )
                        }
                    }
                    is HandbookBlock.SchematicFigureRef -> {
                        assertTrue(
                            HandbookDiagrams.hasSchematic(block.id),
                            "Page ${page.id} references missing schematic '${block.id}'"
                        )
                    }
                    is HandbookBlock.PlotFigureRef -> {
                        assertTrue(
                            HandbookDiagrams.hasPlot(block.id),
                            "Page ${page.id} references missing plot '${block.id}'"
                        )
                    }
                    is HandbookBlock.RelatedLinks -> {
                        for (target in block.pageIds) {
                            assertNotNull(
                                document.pagesById[target],
                                "Page ${page.id} has broken related link '$target'"
                            )
                        }
                    }
                    is HandbookBlock.Paragraph -> validateInlineLinks(page.id, block.text, document.pagesById.keys)
                    is HandbookBlock.Callout -> validateInlineLinks(page.id, block.text, document.pagesById.keys)
                    is HandbookBlock.Steps -> {
                        for (step in block.items) {
                            validateInlineLinks(page.id, step, document.pagesById.keys)
                        }
                    }
                    is HandbookBlock.Bullets -> {
                        for (bullet in block.items) {
                            validateInlineLinks(page.id, bullet, document.pagesById.keys)
                        }
                    }
                    is HandbookBlock.Subheading -> Unit
                    is HandbookBlock.ItemRow -> Unit
                }
            }
        }
    }

    @Test
    fun `search finds key machines and concepts`() {
        HandbookRepository.reloadFromClasspath("en_us")

        val queries = mapOf(
            "boiler" to "pressure_boiler",
            "pumpjack" to "oil_and_gas_prospecting",
            "railgun" to "guns_and_attachments",
            "pid" to "controllers_and_math",
            "diamond" to "diamond_press",
            "fractionating" to "fractionating_column"
        )

        for ((query, expectedPageId) in queries) {
            val results = HandbookRepository.search(query)
            assertTrue(results.isNotEmpty(), "Expected search results for '$query'")
            assertTrue(
                results.take(3).any { it.id == expectedPageId },
                "Expected '$expectedPageId' in top 3 results for '$query', got ${results.take(3).map { it.id }}"
            )
        }
    }

    @Test
    fun `inline parser handles bold code and links`() {
        val spans = InlineTextParser.parse("Wire **240 V** to `Left (+)` and see [Pressure Boiler](pressure_boiler).")

        assertEquals(7, spans.size)
        assertEquals(InlineSpan.Bold("240 V"), spans[1])
        assertEquals(InlineSpan.Code("Left (+)"), spans[3])
        assertEquals(InlineSpan.Link("Pressure Boiler", "pressure_boiler"), spans[5])
        assertEquals("Wire 240 V to Left (+) and see Pressure Boiler.", InlineTextParser.stripMarkup("Wire **240 V** to `Left (+)` and see [Pressure Boiler](pressure_boiler)."))
    }

    private fun validateInlineLinks(pageId: String, text: String, validPageIds: Set<String>) {
        for (span in InlineTextParser.parse(text)) {
            if (span is InlineSpan.Link) {
                assertTrue(
                    span.pageId in validPageIds,
                    "Page '$pageId' has broken inline link '[${span.label}](${span.pageId})'"
                )
            }
        }
    }
}
