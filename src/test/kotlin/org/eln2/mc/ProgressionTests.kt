package org.eln2.mc

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ProgressionTests {
    /**
     * Needs one alternative of every requirement.
     * */
    private class Process(val name: String, val requirements: List<Set<String>>, val products: Set<String>)

    private fun jsonFiles(path: String) = DATA_ROOTS
        .flatMap { File(it, path).walkTopDown() }
        .filter { it.extension == "json" }

    private fun read(file: File): JsonObject = JsonParser.parseString(file.readText()).asJsonObject

    private fun fluid(id: String) = "$FLUID$id"

    private val tags: Map<String, Set<String>> = DATA_ROOTS
        .flatMap { root -> File(root).listFiles()!!.map { File(it, "tags/items") } }
        .flatMap { directory ->
            directory.walkTopDown().filter { it.extension == "json" }.map { file ->
                val path = file.relativeTo(directory).invariantSeparatorsPath.removeSuffix(".json")

                "${directory.parentFile.parentFile.name}:$path" to
                    read(file).getAsJsonArray("values").map { it.asString }
            }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, values) -> values.flatten().toSet() }

    private fun itemsInTag(id: String): Set<String> {
        val members = tags[id]
            ?: return setOf("minecraft:$id")

        return members.flatMap { member ->
            if (member.startsWith("#")) {
                itemsInTag(member.removePrefix("#"))
            }
            else {
                setOf(member)
            }
        }.toSet()
    }

    private fun alternatives(element: JsonElement): Set<String> {
        if (element is JsonArray) {
            return element.flatMap { alternatives(it) }.toSet()
        }

        val json = element.asJsonObject

        return when {
            json.has("options") -> json.getAsJsonArray("options")
                .flatMap { alternatives(it.asJsonObject.get("ingredient")) }
                .toSet()
            json.has("item") -> setOf(json.get("item").asString)
            json.has("tag") -> itemsInTag(json.get("tag").asString)
            json.has("fluid") -> setOf(fluid(json.get("fluid").asString))
            else -> error("Can't read the ingredient $json")
        }
    }

    private fun products(element: JsonElement): Set<String> = when {
        element is JsonArray -> element.flatMap { products(it) }.toSet()
        element is JsonObject -> alternatives(element)
        else -> setOf(element.asString)
    }

    private fun isProduct(key: String) = key.contains("output", ignoreCase = true) || key.startsWith("result")

    private fun readRecipe(file: File): Process {
        val json = read(file)
        val type = json.get("type").asString
        val requirements = ArrayList<Set<String>>()

        json.entrySet().filter { (key, value) -> !isProduct(key) && !value.isJsonPrimitive }.forEach { (key, value) ->
            when (key) {
                "pattern" -> { }
                "key" -> value.asJsonObject.entrySet().mapTo(requirements) { alternatives(it.value) }
                "ingredients", "inputItems", "inputFluids" -> value.asJsonArray.mapTo(requirements) { alternatives(it) }
                else -> requirements.add(alternatives(value))
            }
        }

        if (json.has("hydrogenAmount")) {
            requirements.add(setOf(fluid("eln2:hydrogen")))
        }

        val machines = MACHINES[type]
            ?: error("The recipe type $type of ${file.name} has no machine in this test")

        return Process(
            file.nameWithoutExtension,
            requirements + machines.map { machine -> machine.map { "eln2:$it" }.toSet() },
            json.entrySet().filter { isProduct(it.key) }.flatMap { products(it.value) }.toSet()
        )
    }

    private fun readFluidTransformation(file: File): Process {
        val json = read(file)

        val products = listOf("boiling", "condensation")
            .filter { json.has(it) }
            .flatMap { json.getAsJsonObject(it).entrySet() }
            .filter { (key, value) -> key.startsWith("result") && value.asJsonPrimitive.isString }
            .map { fluid(it.value.asString) }

        return Process(
            file.nameWithoutExtension,
            listOf(setOf(fluid(json.get("fluid").asString)), DISTILLATION_MACHINES),
            products.toSet()
        )
    }

    private fun readTreeExtraction(file: File) = Process(
        file.nameWithoutExtension,
        listOf(setOf("eln2:tree_tap")),
        setOf(read(file).get("resultItem").asString)
    )

    private fun createContainerProcesses(processes: List<Process>): List<Process> {
        val names = processes.flatMap { it.products + it.requirements.flatten() }.toSet()

        return names.filter { it.startsWith("eln2:") }.flatMap { container ->
            val suffix = CONTAINER_SUFFIXES.firstOrNull { container.endsWith(it) }
                ?: return@flatMap emptyList()

            val content = fluid(container.removeSuffix(suffix))

            listOf(
                Process("fill $container", listOf(setOf(content)), setOf(container)),
                Process("empty $container", listOf(setOf(container)), setOf(content))
            )
        }
    }

    private val processes: List<Process> = run {
        val processes = jsonFiles("eln2/recipes").map { readRecipe(it) } +
            jsonFiles("eln2/physical_fluid_transformation").map { readFluidTransformation(it) } +
            jsonFiles("eln2/tree_extraction").map { readTreeExtraction(it) } +
            PROCESSES_WITHOUT_RECIPE.map { (name, requirements, products) ->
                Process(name, requirements.map { setOf(it) }, products.toSet())
            }

        processes + createContainerProcesses(processes)
    }

    private val products = processes.flatMap { it.products }.toSet()

    private fun isVanilla(id: String) = id.removePrefix(FLUID).startsWith("minecraft:")

    private fun obtainableWithout(vararg excluded: String): Set<String> {
        val banned = excluded.map { "eln2:$it" }.toSet()
        val obtained = HashSet(NATURAL)

        fun isObtained(id: String) = id !in banned && (isVanilla(id) || id in obtained)

        do {
            val previousCount = obtained.size

            processes
                .filter { process -> process.requirements.all { alternatives -> alternatives.any { isObtained(it) } } }
                .forEach { obtained.addAll(it.products - banned) }
        } while (obtained.size > previousCount)

        return obtained
    }

    private fun assertObtainable(items: List<String>, obtained: Set<String>, reason: String) {
        val missing = items.filter { "eln2:$it" !in obtained }

        assertTrue(missing.isEmpty()) { "$reason: $missing" }
    }

    @Test
    fun everyRecipeIsRead() {
        assertTrue(processes.size > 500) { "Only ${processes.size} processes were read" }

        val empty = processes.filter { it.products.isEmpty() }.map { it.name }

        assertTrue(empty.isEmpty()) { "These processes make nothing: $empty" }
    }

    @Test
    fun everythingThatIsNeededHasASource() {
        val needed = processes.flatMap { it.requirements }
            .filter { alternatives -> alternatives.none { isVanilla(it) || it in products || it in NATURAL } }
            .flatten()
            .toSet()

        assertEquals(emptySet<String>(), needed) { "Nothing makes these" }
    }

    @Test
    fun everythingCanBeObtainedInSurvival() {
        val missing = (products - obtainableWithout()).filter { !isVanilla(it) }.toSet()

        assertEquals(emptySet<String>(), missing) { "These need themselves" }
    }

    @Test
    fun sulfurSpringsReplaceTheSaltpeterOfDeserts() {
        val obtained = obtainableWithout("raw_saltpeter", "saltpeter_ore", "deepslate_saltpeter_ore")

        assertObtainable(
            listOf("lead_acid_battery_12v", "industrial_battery"),
            obtained,
            "These should not need a desert"
        )
    }

    @Test
    fun vacuumTubesNeedNoSteelAndNoCircuit() {
        listOf("steel_ingot", "primitive_circuit", "control_unit").forEach { excluded ->
            assertObtainable(listOf("vacuum_tube"), obtainableWithout(excluded), "Needs $excluded")
        }
    }

    @Test
    fun powerElectronicsNeedTubes() {
        val obtained = obtainableWithout("vacuum_tube", "thyratron")
        val early = POWER_ELECTRONICS.filter { "eln2:$it" in obtained }

        assertTrue(early.isEmpty()) { "These switch a lot of power without a tube: $early" }
    }

    @Test
    fun highPowerMachinesNeedThyratrons() {
        val obtained = obtainableWithout("thyratron", "power_module")
        val early = HIGH_POWER_MACHINES.filter { "eln2:$it" in obtained }

        assertTrue(early.isEmpty()) { "These switch a lot of power with small tubes: $early" }
    }

    @Test
    fun chemistryNeedsNoTransistors() {
        assertObtainable(
            CHEMISTRY_MACHINES + HIGH_POWER_MACHINES, obtainableWithout("mosfet_die"), "These need transistors"
        )
    }

    @Test
    fun mechanicalChemistryNeedsNoTubes() {
        assertObtainable(
            MECHANICAL_CHEMISTRY_MACHINES, obtainableWithout("vacuum_tube"), "These should not need electronics"
        )
    }

    @Test
    fun transistorsNeedHydrofluoricAcid() {
        val obtained = obtainableWithout("raw_fluorite", "fluorite_ore", "deepslate_fluorite_ore")

        assertTrue("eln2:mosfet_die" !in obtained) { "Something else opens the oxide of a wafer" }

        assertObtainable(
            CHEMISTRY_MACHINES + HIGH_POWER_MACHINES + listOf("silicon_diode", "photovoltaic_panel"),
            obtained,
            "These should not need fluorite"
        )
    }

    @Test
    fun transistorsNeedAluminiumContacts() {
        val obtained = obtainableWithout("raw_bauxite", "bauxite_ore", "deepslate_bauxite_ore")

        assertTrue("eln2:mosfet_die" !in obtained) { "Something else gives a transistor its contacts" }
        assertTrue("eln2:coated_photovoltaic_panel" !in obtained) { "Something else gives a solar cell its contacts" }
        assertObtainable(listOf("coating_chamber", "photovoltaic_panel"), obtained, "These should not need bauxite")
    }

    companion object {
        private const val FLUID = "fluid:"

        private val DATA_ROOTS = listOf("src/generated/resources/data", "src/main/resources/data")
        private val CONTAINER_SUFFIXES = listOf("_bucket", "_bottle")

        private val POWER_ELECTRONICS = listOf(
            "primitive_dc_to_dc_converter",
            "primitive_battery_controller",
            "battery_controller",
            "tesla_coil",
            "variable_speed_motor"
        )

        private val HIGH_POWER_MACHINES = listOf(
            "arc_furnace",
            "rf_exporter",
            "high_power_converter",
            "grid_converter",
            "primitive_birkeland_eyde_furnace",
            "birkeland_eyde_furnace",
            "air_separator",
            "catalytic_reactor",
            "acheson_furnace",
            "hot_press",
            "vacuum_arc_furnace",
            "coating_chamber"
        )

        private val CHEMISTRY_MACHINES = listOf(
            "stirred_reactor",
            "steam_cracker",
            "controlled_atmosphere_furnace",
            "crystal_puller",
            "electrolysis",
            "fertilizer_plant",
            "diamond_press",
            "lead_chamber",
            "absorption_column",
            "hydrogen_chloride_oven",
            "rotary_kiln"
        )

        private val MECHANICAL_CHEMISTRY_MACHINES = listOf(
            "absorption_column",
            "hydrogen_chloride_oven",
            "rotary_kiln"
        )

        /**
         * Found in the world, or made by the world.
         * */
        private val NATURAL = listOf(
            "magnetite", "lead", "tin", "sulfur", "saltpeter", "asbestos", "scheelite", "trona", "halite", "borax",
            "fluorite", "bauxite", "rutile", "pentlandite", "chromite", "spodumene", "uraninite"
        ).flatMap { oreItems(it) }.toSet() + setOf(
            "eln2:gypsum",
            "fluid:eln2:acidic_water",
            "eln2:coffee_beans",
            "eln2:ephedra_seeds",
            "eln2:ephedra_herb",
            "eln2:flax_seeds",
            "eln2:flax_fiber",
            "eln2:rapeseed",
            "eln2:soybean"
        )

        private fun oreItems(ore: String) = listOf("eln2:raw_$ore", "eln2:${ore}_ore", "eln2:deepslate_${ore}_ore")

        private val DISTILLATION_MACHINES = setOf(
            "eln2:insulated_distillation_module",
            "eln2:condenser_distillation_module",
            "eln2:fractionating_base"
        )

        /**
         * One machine of every group is needed.
         * */
        private val MACHINES: Map<String, List<List<String>>> = mapOf(
            "minecraft:crafting_shaped" to emptyList(),
            "minecraft:crafting_shapeless" to emptyList(),
            "minecraft:smelting" to emptyList(),
            "minecraft:blasting" to emptyList(),
            "minecraft:smoking" to emptyList(),
            "minecraft:campfire_cooking" to emptyList(),
            "eln2:crushing" to listOf(
                listOf(
                    "primitive_kinetic_crusher",
                    "brushed_dc_motor_crusher",
                    "steel_kinetic_crusher",
                    "industrial_dc_motor_crusher"
                )
            ),
            "eln2:oil_pressing" to listOf(
                listOf(
                    "primitive_kinetic_oil_press",
                    "brushed_dc_motor_oil_press",
                    "steel_kinetic_oil_press",
                    "industrial_dc_motor_oil_press"
                )
            ),
            "eln2:rolling" to listOf(listOf("primitive_kinetic_rolling_machine", "brushed_dc_motor_rolling_machine")),
            "eln2:extruding" to listOf(listOf("primitive_kinetic_extruder", "brushed_dc_motor_extruder")),
            "eln2:turning" to listOf(listOf("primitive_kinetic_lathe", "brushed_dc_motor_lathe")),
            "eln2:vacuum_sealing" to listOf(listOf("brushed_dc_motor_vacuum_sealing")),
            "eln2:vulcanizing" to listOf(listOf("vulcanizing_autoclave")),
            "eln2:alloying" to listOf(listOf("alloying_smelter")),
            "eln2:coking" to listOf(listOf("coke_oven")),
            "eln2:burning" to listOf(listOf("burner_reactor")),
            "eln2:crucible" to listOf(listOf("crucible_furnace")),
            "eln2:welding" to listOf(listOf("heavy_assembly_station"), listOf("welding_rod")),
            "eln2:hydrogen_reduction" to listOf(listOf("hydrogen_reduction_furnace")),
            "eln2:electrolysis" to listOf(listOf("electrolysis")),
            "eln2:arc_smelting" to listOf(listOf("arc_furnace"), listOf("graphite_electrode")),
            "eln2:reacting" to listOf(listOf("stirred_reactor")),
            "eln2:cracking" to listOf(listOf("steam_cracker")),
            "eln2:gas_treating" to listOf(listOf("controlled_atmosphere_furnace")),
            "eln2:crystal_pulling" to listOf(listOf("crystal_puller")),
            "eln2:absorbing" to listOf(listOf("absorption_column")),
            "eln2:gas_burning" to listOf(listOf("hydrogen_chloride_oven")),
            "eln2:calcining" to listOf(listOf("rotary_kiln")),
            "eln2:catalysis" to listOf(listOf("catalytic_reactor")),
            "eln2:acheson_process" to listOf(listOf("acheson_furnace")),
            "eln2:hot_pressing" to listOf(listOf("hot_press")),
            "eln2:molten_electrolysis" to listOf(listOf("molten_salt_pot")),
            "eln2:vacuum_arc_remelting" to listOf(listOf("vacuum_arc_furnace")),
            "eln2:vacuum_coating" to listOf(listOf("coating_chamber"))
        )

        /**
         * The name, the requirements and the products of what machines do without a recipe file.
         * */
        private val PROCESSES_WITHOUT_RECIPE = listOf(
            Triple(
                "pumping",
                listOf("eln2:pumpjack", "eln2:well_casing"),
                listOf("fluid:eln2:crude_oil", "fluid:eln2:methane")
            ),
            Triple(
                "gas extraction",
                listOf("eln2:gas_wellhead", "eln2:well_casing"),
                listOf("fluid:eln2:methane")
            ),
            Triple(
                "steam boiling",
                listOf("eln2:pressure_boiler"),
                listOf("fluid:eln2:pressure_steam")
            ),
            Triple(
                "lead chamber",
                listOf(
                    "eln2:lead_chamber",
                    "fluid:eln2:sulfur_dioxide",
                    "fluid:eln2:nitrogen_dioxide",
                    "fluid:eln2:steam"
                ),
                listOf("fluid:eln2:dilute_sulfuric_acid")
            ),
            Triple(
                "arcs in air",
                listOf("eln2:primitive_birkeland_eyde_furnace"),
                listOf("fluid:eln2:nitrogen_dioxide")
            ),
            Triple(
                "arc disc in air",
                listOf("eln2:birkeland_eyde_furnace"),
                listOf("fluid:eln2:nitrogen_dioxide")
            ),
            Triple(
                "air separation",
                listOf("eln2:air_separator"),
                listOf("fluid:eln2:nitrogen", "fluid:eln2:oxygen", "fluid:eln2:argon")
            ),
            Triple(
                "fertilizer",
                listOf("eln2:fertilizer_plant", "fluid:eln2:ammonia", "fluid:eln2:dilute_sulfuric_acid"),
                listOf("eln2:fertilizer")
            )
        )
    }
}
