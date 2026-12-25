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
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.resource
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

object HandbookRepository : ResourceManagerReloadListener, HandbookItemLookup {
    private const val DEFAULT_LANGUAGE = "en_us"

    private var cachedDocument: HandbookDocument? = null
    private var itemToPageId: Map<String, String> = emptyMap()
    private var categoryToPageId: Map<String, String> = emptyMap()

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
        val language = Minecraft.getInstance().languageManager.selected
        val loaded = loadFromResourceManager(resourceManager, language)
            ?: loadFromResourceManager(resourceManager, DEFAULT_LANGUAGE)
            ?: loadFromClasspath(DEFAULT_LANGUAGE)

        applyDocument(loaded)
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
            for (itemId in page.itemIds) {
                items.putIfAbsent(normalizeItemId(itemId), page.id)
            }

            val iconId = page.iconItemId

            if (iconId != null) {
                items.putIfAbsent(normalizeItemId(iconId), page.id)
            }
        }

        itemToPageId = items
        categoryToPageId = DEFAULT_CATEGORY_PAGE_MAP
    }

    fun pageById(pageId: String): HandbookPage? {
        return document.pagesById[pageId]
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

        val fallbackId = categoryToPageId[categoryUid.path]
            ?: return null

        return document.pagesById[fallbackId]
    }

    fun search(query: String): List<HandbookPage> {
        val trimmed = query.trim().lowercase()

        if (trimmed.isEmpty()) {
            return document.allPages
        }

        val terms = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val scored = ArrayList<Pair<Int, HandbookPage>>()

        for (page in document.allPages) {
            val score = scorePage(page, trimmed, terms)

            if (score > 0) {
                scored.add(score to page)
            }
        }

        scored.sortWith(compareByDescending<Pair<Int, HandbookPage>> { it.first }.thenBy { it.second.code })

        return scored.map { it.second }
    }

    private fun scorePage(page: HandbookPage, fullQuery: String, terms: List<String>): Int {
        val titleLower = page.title.lowercase()
        val subtitleLower = page.subtitle.lowercase()
        val summaryLower = page.summary.lowercase()
        val keywordsLower = page.keywords.joinToString(" ").lowercase()
        val itemsLower = page.itemIds.joinToString(" ") { it.replace('_', ' ') }.lowercase()
        val bodyLower = extractPlainBody(page).lowercase()

        var score = 0

        if (titleLower == fullQuery) {
            score += 200
        }
        else if (titleLower.contains(fullQuery)) {
            score += 120
        }

        if (itemsLower.contains(fullQuery)) {
            score += 90
        }

        if (keywordsLower.contains(fullQuery)) {
            score += 70
        }

        if (summaryLower.contains(fullQuery)) {
            score += 40
        }

        var matchedAll = true

        for (term in terms) {
            var termScore = 0

            if (titleLower.contains(term)) {
                termScore += 45
            }

            if (itemsLower.contains(term)) {
                termScore += 35
            }

            if (keywordsLower.contains(term)) {
                termScore += 25
            }

            if (subtitleLower.contains(term) || summaryLower.contains(term)) {
                termScore += 18
            }

            if (bodyLower.contains(term)) {
                termScore += 8
            }

            if (termScore == 0) {
                matchedAll = false
            }

            score += termScore
        }

        if (!matchedAll && terms.size > 1) {
            return 0
        }

        return score
    }

    private fun extractPlainBody(page: HandbookPage): String {
        val builder = StringBuilder()

        for (block in page.blocks) {
            when (block) {
                is HandbookBlock.Subheading -> builder.append(' ').append(block.text)
                is HandbookBlock.Paragraph -> builder.append(' ').append(InlineTextParser.stripMarkup(block.text))
                is HandbookBlock.Steps -> {
                    if (block.title != null) {
                        builder.append(' ').append(block.title)
                    }

                    for (item in block.items) {
                        builder.append(' ').append(InlineTextParser.stripMarkup(item))
                    }
                }
                is HandbookBlock.Bullets -> {
                    for (item in block.items) {
                        builder.append(' ').append(InlineTextParser.stripMarkup(item))
                    }
                }
                is HandbookBlock.Callout -> {
                    builder.append(' ').append(block.title).append(' ').append(InlineTextParser.stripMarkup(block.text))
                }
                is HandbookBlock.ModelFigureRef -> builder.append(' ').append(block.caption)
                is HandbookBlock.SchematicFigureRef -> builder.append(' ').append(block.caption)
                is HandbookBlock.PlotFigureRef -> builder.append(' ').append(block.caption)
                is HandbookBlock.SpecTableRef -> {
                    if (block.title != null) {
                        builder.append(' ').append(block.title)
                    }
                }
                is HandbookBlock.ItemRow -> {
                    if (block.title != null) {
                        builder.append(' ').append(block.title)
                    }
                }
                is HandbookBlock.RelatedLinks -> Unit
            }
        }

        return builder.toString()
    }

    override fun resolveItem(itemId: String): Item? {
        val location = parseItemLocation(itemId)
        val item = ForgeRegistries.ITEMS.getValue(location)

        if (item == null || item == Items.AIR) {
            return null
        }

        return item
    }

    override fun resolveItemStack(itemId: String): ItemStack {
        val item = resolveItem(itemId)
            ?: return ItemStack.EMPTY

        return ItemStack(item)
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
        val minecraft = try {
            Minecraft.getInstance()
        }
        catch (_: Throwable) {
            null
        }

        if (minecraft != null) {
            val language = minecraft.languageManager.selected
            val fromResources = loadFromResourceManager(minecraft.resourceManager, language)
                ?: loadFromResourceManager(minecraft.resourceManager, DEFAULT_LANGUAGE)

            if (fromResources != null) {
                return fromResources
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
        val edition = manifest.get("edition")?.asString ?: "REV 2"
        val sections = ArrayList<HandbookSection>()

        for (entry in manifest.getAsJsonArray("sections")) {
            val fileName = entry.asString
            val sectionJson = loadSection(fileName)
            sections.add(parseSection(sectionJson))
        }

        LOG.info("Loaded handbook '{}' with {} sections and {} pages", title, sections.size, sections.sumOf { it.pages.size })

        return HandbookDocument(title, edition, sections)
    }

    private fun parseSection(json: JsonObject): HandbookSection {
        val id = json.get("id").asString
        val code = json.get("code").asString
        val title = json.get("title").asString
        val subtitle = json.get("subtitle")?.asString ?: ""
        val icon = json.get("icon")?.asString
        val pages = ArrayList<HandbookPage>()

        for (element in json.getAsJsonArray("pages")) {
            pages.add(parsePage(element.asJsonObject, id, title))
        }

        return HandbookSection(id, code, title, subtitle, icon, pages)
    }

    private fun parsePage(json: JsonObject, sectionId: String, sectionTitle: String): HandbookPage {
        val id = json.get("id").asString
        val code = json.get("code").asString
        val title = json.get("title").asString
        val subtitle = json.get("subtitle")?.asString ?: ""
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
            code = code,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            title = title,
            subtitle = subtitle,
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
            "callout" -> {
                val kind = when (json.get("kind").asString.lowercase()) {
                    "warning" -> HandbookCalloutKind.Warning
                    "caution" -> HandbookCalloutKind.Caution
                    else -> HandbookCalloutKind.Note
                }

                HandbookBlock.Callout(
                    kind = kind,
                    title = json.get("title").asString,
                    text = json.get("text").asString
                )
            }
            "specs" -> HandbookBlock.SpecTableRef(
                id = json.get("id").asString,
                title = json.get("title")?.asString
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
            "items" -> {
                val entries = ArrayList<HandbookItemEntry>()

                for (element in json.getAsJsonArray("items")) {
                    if (element.isJsonPrimitive) {
                        entries.add(HandbookItemEntry(element.asString))
                    }
                    else {
                        val obj = element.asJsonObject
                        entries.add(HandbookItemEntry(obj.get("id").asString, obj.get("label")?.asString))
                    }
                }

                HandbookBlock.ItemRow(json.get("title")?.asString, entries)
            }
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
        "pumping" to "oil_and_gas_prospecting",
        "gas_extraction" to "oil_and_gas_prospecting",
        "steam_boiling" to "pressure_boiler",
        "steam_expanding" to "steam_turbine",
        "fertilizer" to "fertilizer_and_sprinkler",
        "diamond_pressing" to "diamond_press"
    )
}
