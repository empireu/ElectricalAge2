package org.eln2.mc.client.handbook

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.client.Minecraft
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.resource
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

object HandbookRepository : ResourceManagerReloadListener {
    private const val DEFAULT_LANGUAGE = "en_us"

    private val WHITESPACE = Regex("\\s+")

    private var cachedDocument: HandbookDocument? = null
    private var itemToPageId: Map<String, String> = emptyMap()
    private var searchIndex: List<IndexedPage>? = null
    private var cachedSearch: Pair<String, List<HandbookPage>>? = null

    var lastOpenedPageId: String? = null

    val document: HandbookDocument
        get() {
            val existing = cachedDocument

            if (existing != null) {
                return existing
            }

            val loaded = loadFromClientOrClasspath()
            applyDocument(loaded)

            return loaded
        }

    override fun onResourceManagerReload(resourceManager: ResourceManager) {
        applyDocument(loadBestDocument(resourceManager, Minecraft.getInstance().languageManager.selected))
    }

    fun reloadFromClasspath(language: String = DEFAULT_LANGUAGE): HandbookDocument {
        val loaded = loadFromClasspath(language)
        applyDocument(loaded)

        return loaded
    }

    private fun applyDocument(document: HandbookDocument) {
        cachedDocument = document

        val items = HashMap<String, String>()

        for (page in document.allPages) {
            page.itemIds.forEach { items.putIfAbsent(normalizeItemId(it), page.id) }
        }

        for (page in document.allPages) {
            page.iconItemId?.let { items.putIfAbsent(normalizeItemId(it), page.id) }
        }

        itemToPageId = items
        searchIndex = null
        cachedSearch = null
    }

    fun defaultPage(): HandbookPage {
        val last = lastOpenedPageId?.let { document.pagesById[it] }

        if (last != null) {
            return last
        }

        return document.allPages.first()
    }

    fun pageForItemId(itemId: String): HandbookPage? {
        val pageId = itemToPageId[normalizeItemId(itemId)]
            ?: return null

        return document.pagesById[pageId]
    }

    fun pageForItem(item: Item): HandbookPage? {
        val key = ForgeRegistries.ITEMS.getKey(item)
            ?: return null

        val direct = pageForItemId(key.toString())

        if (direct != null) {
            return direct
        }

        if (key.namespace == MODID) {
            return pageForItemId(key.path)
        }

        return null
    }

    fun pageForItemStack(stack: ItemStack): HandbookPage? {
        if (stack.isEmpty) {
            return null
        }

        return pageForItem(stack.item)
    }

    fun pageForBlock(block: Block): HandbookPage? {
        val item = block.asItem()

        if (item != Items.AIR) {
            val fromItem = pageForItem(item)

            if (fromItem != null) {
                return fromItem
            }
        }

        val key = ForgeRegistries.BLOCKS.getKey(block)
            ?: return null

        return pageForItemId(key.toString())
    }

    fun pageForRecipeCategory(categoryUid: ResourceLocation, candidateItems: List<Item>): HandbookPage? {
        for (item in candidateItems) {
            val match = pageForItem(item)

            if (match != null) {
                return match
            }
        }

        val fallbackId = DEFAULT_CATEGORY_PAGE_MAP[categoryUid.path]
            ?: return null

        return document.pagesById[fallbackId]
    }

    fun search(query: String): List<HandbookPage> {
        val normalized = query.trim().lowercase()

        if (normalized.isEmpty()) {
            return document.allPages
        }

        val cached = cachedSearch

        if (cached != null && cached.first == normalized) {
            return cached.second
        }

        val index = searchIndex ?: document.allPages.map(::IndexedPage).also { searchIndex = it }
        val terms = normalized.split(WHITESPACE)
        val results = index
            .map { it.page to it.score(normalized, terms) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }

        cachedSearch = normalized to results

        return results
    }

    private class IndexedPage(val page: HandbookPage) {
        private val title = page.title.lowercase()
        private val summary = normalize(page.summary)
        private val keywords = page.keywords.joinToString(" ").lowercase()
        private val items = page.itemIds.joinToString(" ") { it.replace('_', ' ') }.lowercase()
        private val body = normalize(page.blocks.flatMap(::textsOf).joinToString(" "))

        fun score(query: String, terms: List<String>): Int {
            var score = 0

            if (title == query) {
                score += 200
            }
            else if (title.contains(query)) {
                score += 120
            }

            if (items.contains(query)) {
                score += 90
            }

            if (keywords.contains(query)) {
                score += 70
            }

            if (summary.contains(query)) {
                score += 40
            }

            for (term in terms) {
                val termScore = scoreTerm(term)

                if (termScore == 0) {
                    return 0
                }

                score += termScore
            }

            return score
        }

        private fun scoreTerm(term: String): Int {
            var score = 0

            if (title.contains(term)) {
                score += 45
            }

            if (items.contains(term)) {
                score += 35
            }

            if (keywords.contains(term)) {
                score += 25
            }

            if (summary.contains(term)) {
                score += 18
            }

            if (body.contains(term)) {
                score += 8
            }

            return score
        }
    }

    private fun normalize(text: String) = InlineTextParser.stripMarkup(HandbookValues.strip(text)).lowercase()

    fun textsOf(block: HandbookBlock): List<String> {
        return when (block) {
            is HandbookBlock.Subheading -> listOf(block.text)
            is HandbookBlock.Paragraph -> listOf(block.text)
            is HandbookBlock.Steps -> listOfNotNull(block.title) + block.items
            is HandbookBlock.Bullets -> block.items
            is HandbookBlock.Callout -> listOf(block.title, block.text)
            is HandbookBlock.Table -> listOf(block.title) + block.rows.flatMap { listOf(it.label, it.value, it.note) }
            is HandbookBlock.Ports -> listOfNotNull(block.title) + block.ports.map { it.text }
            is HandbookBlock.ModelFigureRef -> listOf(block.caption)
            is HandbookBlock.SchematicFigureRef -> listOf(block.caption)
            is HandbookBlock.PlotFigureRef -> listOf(block.caption)
            is HandbookBlock.ProcessChart -> listOf(block.caption)
            is HandbookBlock.ItemRow -> listOfNotNull(block.title)
            is HandbookBlock.RelatedLinks -> emptyList()
        }
    }

    fun iconOf(page: HandbookPage): ItemStack {
        return (listOfNotNull(page.iconItemId) + page.itemIds)
            .map(::resolveItemStack)
            .firstOrNull { !it.isEmpty } ?: ItemStack.EMPTY
    }

    fun resolveItem(itemId: String): Item? {
        val location = parseItemLocation(itemId)
        val item = ForgeRegistries.ITEMS.getValue(location)

        if (item == null || item == Items.AIR) {
            return null
        }

        return item
    }

    fun resolveItemStack(itemId: String): ItemStack {
        val item = resolveItem(itemId)
            ?: return ItemStack.EMPTY

        return ItemStack(item)
    }

    fun resolveFluid(fluidId: String): Fluid? {
        val location = parseItemLocation(fluidId)

        if (!ForgeRegistries.FLUIDS.containsKey(location)) {
            return null
        }

        return ForgeRegistries.FLUIDS.getValue(location)
    }

    fun normalizeItemId(itemId: String): String {
        return if (itemId.contains(':')) {
            itemId
        }
        else {
            "$MODID:$itemId"
        }
    }

    fun parseItemLocation(itemId: String): ResourceLocation {
        return if (itemId.contains(':')) {
            ResourceLocation(itemId)
        }
        else {
            resource(itemId)
        }
    }

    private fun loadFromClientOrClasspath(): HandbookDocument {
        val minecraft: Minecraft? = Minecraft.getInstance()

        if (minecraft == null) {
            return loadFromClasspath(DEFAULT_LANGUAGE)
        }

        return loadBestDocument(minecraft.resourceManager, minecraft.languageManager.selected)
    }

    fun loadBestDocument(resourceManager: ResourceManager, language: String): HandbookDocument {
        for (candidate in linkedSetOf(language, DEFAULT_LANGUAGE)) {
            try {
                return loadFromResourceManager(resourceManager, candidate)
                    ?: continue
            }
            catch (exception: Exception) {
                LOG.error("The handbook for the language {} is broken and is not used", candidate, exception)
            }
        }

        return loadFromClasspath(DEFAULT_LANGUAGE)
    }

    private fun loadFromResourceManager(resourceManager: ResourceManager, language: String): HandbookDocument? {
        val manifestLocation = resource("handbook/$language/manifest.json")
        val manifestResource = resourceManager.getResource(manifestLocation).orElse(null)
            ?: return null

        val manifestJson = manifestResource.open().use { stream ->
            JsonParser.parseReader(InputStreamReader(stream, StandardCharsets.UTF_8)).asJsonObject
        }

        return parseDocument(manifestJson) { fileName ->
            val sectionLocation = resource("handbook/$language/$fileName")
            val sectionResource = resourceManager.getResource(sectionLocation).orElseThrow {
                IllegalStateException("Missing handbook section file $sectionLocation")
            }

            sectionResource.open().use { stream ->
                JsonParser.parseReader(InputStreamReader(stream, StandardCharsets.UTF_8)).asJsonObject
            }
        }
    }

    private fun loadFromClasspath(language: String): HandbookDocument {
        val basePath = "assets/$MODID/handbook/$language"
        val classLoader = HandbookRepository::class.java.classLoader
        val manifestStream = classLoader.getResourceAsStream("$basePath/manifest.json")
            ?: error("Missing handbook manifest at $basePath/manifest.json")

        val manifestJson = manifestStream.use { stream ->
            JsonParser.parseReader(InputStreamReader(stream, StandardCharsets.UTF_8)).asJsonObject
        }

        return parseDocument(manifestJson) { fileName ->
            val stream = classLoader.getResourceAsStream("$basePath/$fileName")
                ?: error("Missing handbook section at $basePath/$fileName")

            stream.use { input ->
                JsonParser.parseReader(InputStreamReader(input, StandardCharsets.UTF_8)).asJsonObject
            }
        }
    }

    private fun parseDocument(manifest: JsonObject, loadSection: (String) -> JsonObject): HandbookDocument {
        val title = manifest.get("title").asString
        val sections = ArrayList<HandbookSection>()

        for (entry in manifest.getAsJsonArray("sections")) {
            val fileName = entry.asString
            val sectionJson = loadSection(fileName)
            sections.add(parseSection(sectionJson))
        }

        val pageCount = sections.sumOf { it.pages.size }
        LOG.info("Loaded handbook '{}' with {} sections and {} pages", title, sections.size, pageCount)

        return HandbookDocument(title, sections)
    }

    private fun parseSection(json: JsonObject): HandbookSection {
        val id = json.get("id").asString
        val title = json.get("title").asString
        val icon = json.get("icon")?.asString
        val pages = ArrayList<HandbookPage>()

        for (element in json.getAsJsonArray("pages")) {
            pages.add(parsePage(element.asJsonObject, id, title))
        }

        return HandbookSection(id, title, icon, pages)
    }

    private fun parsePage(json: JsonObject, sectionId: String, sectionTitle: String): HandbookPage {
        val id = json.get("id").asString
        val title = json.get("title").asString
        val summary = json.get("summary").asString
        val icon = json.get("icon")?.asString
        val items = readStringList(json.get("items"))
        val keywords = readStringList(json.get("keywords"))
        val blocks = ArrayList<HandbookBlock>()

        for (element in json.getAsJsonArray("blocks")) {
            blocks.add(parseBlock(element.asJsonObject))
        }

        return HandbookPage(
            id = id,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            title = title,
            summary = summary,
            iconItemId = icon,
            itemIds = items,
            keywords = keywords,
            blocks = blocks
        )
    }

    private fun parseBlock(json: JsonObject): HandbookBlock {
        return when (val type = json.get("type").asString) {
            "subheading" -> HandbookBlock.Subheading(json.get("text").asString)
            "paragraph" -> HandbookBlock.Paragraph(json.get("text").asString)
            "steps" -> HandbookBlock.Steps(
                title = json.get("title")?.asString,
                items = readStringList(json.get("items"))
            )
            "bullets" -> HandbookBlock.Bullets(readStringList(json.get("items")))
            "callout" -> HandbookBlock.Callout(
                kind = HandbookCalloutKind.parse(json.get("kind").asString),
                title = json.get("title").asString,
                text = json.get("text").asString
            )
            "table" -> HandbookBlock.Table(
                title = json.get("title").asString,
                rows = json.getAsJsonArray("rows").map { row ->
                    val cells = readStringList(row)
                    check(cells.size in 2..3) { "A table row needs 2 or 3 cells, but has $cells" }
                    HandbookTableRow(cells[0], cells[1], cells.getOrElse(2) { "" })
                }
            )
            "ports" -> HandbookBlock.Ports(
                machine = json.get("machine").asString,
                title = json.get("title")?.asString,
                ports = json.getAsJsonArray("ports").map { element ->
                    val port = element.asJsonObject

                    HandbookPort(
                        readStringList(port.get("sides")).map(HandbookSide::parse),
                        HandbookDomain.parse(port.get("kind").asString),
                        port.get("text").asString
                    )
                }
            )
            "model" -> HandbookBlock.ModelFigureRef(
                id = json.get("id").asString,
                caption = json.get("caption")?.asString ?: ""
            )
            "schematic" -> HandbookBlock.SchematicFigureRef(
                id = json.get("id").asString,
                caption = json.get("caption")?.asString ?: ""
            )
            "plot" -> HandbookBlock.PlotFigureRef(
                id = json.get("id").asString,
                caption = json.get("caption")?.asString ?: ""
            )
            "chain" -> {
                val itemId = json.get("item")?.asString
                val fluidId = json.get("fluid")?.asString

                check((itemId == null) != (fluidId == null)) { "A chain needs either an item or a fluid" }

                HandbookBlock.ProcessChart(
                    itemId,
                    fluidId,
                    readStringList(json.get("from")),
                    readStringList(json.get("from_fluids")),
                    json.get("caption")?.asString ?: ""
                )
            }
            "items" -> HandbookBlock.ItemRow(json.get("title")?.asString, readStringList(json.get("items")))
            "related" -> HandbookBlock.RelatedLinks(readStringList(json.get("pages")))
            else -> error("Unknown handbook block type '$type'")
        }
    }

    private fun readStringList(element: JsonElement?): List<String> {
        if (element == null || element.isJsonNull) {
            return emptyList()
        }

        return element.asJsonArray.map { it.asString }
    }

    private val DEFAULT_CATEGORY_PAGE_MAP = mapOf(
        "crushing" to "ore_and_shaping",
        "rolling" to "ore_and_shaping",
        "extruding" to "ore_and_shaping",
        "turning" to "lathe",
        "coking" to "coke_oven_and_burner_reactor",
        "alloying" to "smelting_and_steel",
        "crucible" to "smelting_and_steel",
        "welding" to "heavy_assembly_station",
        "reacting" to "stirred_reactor",
        "gas_treating" to "controlled_atmosphere_furnace",
        "crystal_pulling" to "crystal_puller",
        "cracking" to "steam_cracker",
        "arc_smelting" to "arc_furnace",
        "vulcanizing" to "autoclave_and_plastics",
        "burning" to "coke_oven_and_burner_reactor",
        "hydrogen_reduction" to "vacuum_and_filaments",
        "electrolysis" to "electrolysis",
        "vacuum_sealing" to "vacuum_and_filaments",
        "phase_change" to "distillation_modules",
        "fractionation" to "fractionating_column",
        "tree_extraction" to "autoclave_and_plastics",
        "lead_chamber" to "lead_chamber",
        "air_processing" to "birkeland_eyde_furnace",
        "absorbing" to "absorption_column",
        "gas_burning" to "hydrogen_chloride_oven",
        "calcining" to "rotary_kiln",
        "catalysis" to "catalytic_reactor",
        "acheson_process" to "acheson_furnace",
        "hot_pressing" to "hot_press",
        "molten_electrolysis" to "molten_salt_pot",
        "vacuum_arc_remelting" to "vacuum_arc_furnace",
        "vacuum_coating" to "coating_chamber",
        "pumping" to "oil_and_gas_prospecting",
        "gas_extraction" to "oil_and_gas_prospecting",
        "steam_boiling" to "pressure_boiler",
        "steam_expanding" to "steam_turbine",
        "fertilizer" to "fertilizer_and_sprinkler",
        "diamond_pressing" to "diamond_press"
    )
}
