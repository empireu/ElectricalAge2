package org.eln2.mc

import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.PackResources
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceManager
import org.eln2.mc.client.handbook.Handbook3DScenes
import org.eln2.mc.client.handbook.HandbookBlock
import org.eln2.mc.client.handbook.HandbookDiagrams
import org.eln2.mc.client.handbook.HandbookPage
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.handbook.HandbookValues
import org.eln2.mc.client.handbook.InlineSpan
import org.eln2.mc.client.handbook.InlineTextParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.function.Predicate
import java.util.stream.Stream

class HandbookTests {
    private val document = HandbookRepository.reloadFromClasspath()

    private fun textsOf(page: HandbookPage) =
        listOf(page.title, page.summary) + page.blocks.flatMap(HandbookRepository::textsOf)

    @Test
    fun `pages are complete and unique`() {
        val pages = document.allPages

        assertTrue(pages.size >= 50, "There are only ${pages.size} pages")
        assertEquals(pages.size, pages.distinctBy { it.id }.size, "Some pages have the same id")
        assertEquals(emptyList<String>(), pages.filter { it.summary.isBlank() || it.blocks.isEmpty() }.map { it.id })
    }

    @Test
    fun `links lead to pages`() {
        val broken = document.allPages.flatMap { page ->
            val inlineTargets = textsOf(page)
                .flatMap(InlineTextParser::parse)
                .filterIsInstance<InlineSpan.Link>()
                .map { it.pageId }

            val relatedTargets = page.blocks.filterIsInstance<HandbookBlock.RelatedLinks>().flatMap { it.pageIds }

            (inlineTargets + relatedTargets)
                .filter { it !in document.pagesById || it == page.id }
                .map { "${page.id} -> $it" }
        }

        assertEquals(emptyList<String>(), broken)
    }

    @Test
    fun `every figure exists and is used`() {
        val blocks = document.allPages.flatMap { it.blocks }

        assertEquals(
            Handbook3DScenes.sceneIds,
            blocks.filterIsInstance<HandbookBlock.ModelFigureRef>().map { it.id }.toSet()
        )
        assertEquals(
            HandbookDiagrams.schematicIds,
            blocks.filterIsInstance<HandbookBlock.SchematicFigureRef>().map { it.id }.toSet()
        )
        assertEquals(
            HandbookDiagrams.plotIds,
            blocks.filterIsInstance<HandbookBlock.PlotFigureRef>().map { it.id }.toSet()
        )
    }

    @Test
    fun `every value exists and is used`() {
        val placeholders = document.allPages.flatMap(::textsOf).flatMap(HandbookValues::placeholdersIn).toSet()

        assertEquals(emptyList<String>(), placeholders.filter { !HandbookValues.isKnown(it) })
        assertEquals(emptySet<String>(), HandbookValues.keys - placeholders)
    }

    @Test
    fun `search finds machines and ideas`() {
        val queries = mapOf(
            "boiler" to "pressure_boiler",
            "pumpjack" to "oil_and_gas_prospecting",
            "railgun" to "guns_and_attachments",
            "pid" to "controllers_and_math",
            "diamond" to "diamond_press",
            "fractionating" to "fractionating_column",
            "  Steam   TURBINE " to "steam_turbine"
        )

        for ((query, expectedPageId) in queries) {
            val results = HandbookRepository.search(query).take(3).map { it.id }

            assertTrue(expectedPageId in results, "Searching for '$query' finds $results")
        }

        assertEquals(document.allPages, HandbookRepository.search("  "))
        assertEquals(emptyList<HandbookPage>(), HandbookRepository.search("zzzz"))
    }

    @Test
    fun `inline parser handles bold code and links`() {
        val text = "Wire **240 V** to `Left (+)` and see [Pressure Boiler](pressure_boiler)."
        val spans = InlineTextParser.parse(text)

        assertEquals(7, spans.size)
        assertEquals(InlineSpan.Bold("240 V"), spans[1])
        assertEquals(InlineSpan.Code("Left (+)"), spans[3])
        assertEquals(InlineSpan.Link("Pressure Boiler", "pressure_boiler"), spans[5])
        assertEquals("Wire 240 V to Left (+) and see Pressure Boiler.", InlineTextParser.stripMarkup(text))
    }

    @Test
    fun `inline parser keeps unfinished markup as text`() {
        val text = "2 ** 3, a [bracket] and a ` tick"

        assertEquals(listOf(InlineSpan.Plain(text)), InlineTextParser.parse(text))
    }

    private class FakeResourceManager(private val files: Map<String, String>) : ResourceManager {
        override fun getResource(pLocation: ResourceLocation): Optional<Resource> {
            val text = files[pLocation.path]
                ?: return Optional.empty()

            return Optional.of(Resource(null) { text.byteInputStream() })
        }

        override fun getNamespaces() = setOf(MODID)

        override fun getResourceStack(pLocation: ResourceLocation): List<Resource> = emptyList()

        override fun listResources(
            pPath: String,
            pFilter: Predicate<ResourceLocation>
        ): Map<ResourceLocation, Resource> = emptyMap()

        override fun listResourceStacks(
            pPath: String,
            pFilter: Predicate<ResourceLocation>
        ): Map<ResourceLocation, List<Resource>> = emptyMap()

        override fun listPacks(): Stream<PackResources> = Stream.empty()
    }

    @Test
    fun `translated handbook is used`() {
        val section = """
            {
                "id": "start",
                "title": "Anfang",
                "pages": [
                    {
                        "id": "welcome",
                        "title": "Willkommen",
                        "summary": "Hallo.",
                        "blocks": [{ "type": "paragraph", "text": "Hallo." }]
                    }
                ]
            }
        """

        val resourceManager = FakeResourceManager(
            mapOf(
                "handbook/de_de/manifest.json" to """{ "title": "Handbuch", "sections": ["start.json"] }""",
                "handbook/de_de/start.json" to section
            )
        )

        assertEquals("Handbuch", HandbookRepository.loadBestDocument(resourceManager, "de_de").title)
        assertEquals(document, HandbookRepository.loadBestDocument(resourceManager, "fr_fr"))
    }

    @Test
    fun `broken handbook falls back to the built-in one`() {
        val brokenManifests = listOf(
            "{",
            "[]",
            "{}",
            """{ "title": "Handbuch", "sections": ["missing.json"] }"""
        )

        for (manifest in brokenManifests) {
            val resourceManager = FakeResourceManager(
                mapOf(
                    "handbook/de_de/manifest.json" to manifest,
                    "handbook/en_us/manifest.json" to manifest
                )
            )

            assertEquals(document, HandbookRepository.loadBestDocument(resourceManager, "de_de"), manifest)
        }
    }
}
