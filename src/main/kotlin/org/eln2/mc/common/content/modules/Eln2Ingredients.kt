@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.utils.addUnique
import org.ageseries.libage.utils.putUnique
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.ModEvents
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.CeramicPlateItem
import org.eln2.mc.common.content.modules.ContentManager.withItemTagDatagen
import org.eln2.mc.common.content.modules.world.Eln2Ores
import org.eln2.mc.common.content.processing.ReusableItem
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.items.ItemRegistry.itemDefault
import org.eln2.mc.common.content.fluid.BrushItem
import java.util.function.Supplier

object Eln2Ingredients : ContentModule() {
    //#region Registration Helpers

    /**
     * Item with a data-generated model (consisting of a base texture and a tint).
     * @param id The item registry path.
     * @param tint The color of the item.
     * @param item The item itself.
     * */
    data class IngredientInfo<Type>(
        val id: String,
        override val tint: MyColor,
        val item: RegistryObject<Item>
    ) : Supplier<Item> by item, ModEvents.ItemAndTint

    /**
     * Repository for intermediary items, that will get simple generated models.
     * */
    open class IngredientSet<Type> {
        /**
         * Read by [org.eln2.mc.Eln2ItemModelProviderDatagen] (specific implementation for the type of intermediary item).
         * This generates the simple model using a base texture and tint.
         * */
        val itemsForModelDatagen = LinkedHashSet<IngredientInfo<Type>>()

        /**
         * Registers an item with the ID [name], and adds it to the items for tint (picked up automatically by a generic routine) and to [itemsForModelDatagen] (needs a specific implementation in [org.eln2.mc.Eln2ItemModelProviderDatagen]).
         * */
        fun register(name: String, tint: MyColor) : IngredientInfo<Type> {
            ContentManager.requireInit()

            val ingredientItem = itemDefault(name)
            val obj = IngredientInfo<Type>(name, tint, ingredientItem)

            ContentManager.addItemForTint(obj)
            itemsForModelDatagen.addUnique(obj)

            return obj
        }
    }

    /**
     * Repository extending [IngredientSet] with additional information for generating recipes to obtain the ingredient.
     * */
    class IngredientSetWithRecipes<Type, Builder>(private val builderConstructor: (obj: IngredientInfo<Type>) -> Builder) : IngredientSet<Type>() {
        /**
         * Read by [org.eln2.mc.Eln2RecipeProviderDatagen] (specific implementation for the type of intermediary item).
         * This generates the recipes that convert some input items into this ingredient (e.g. if this repository stores plates, the builder would have data needed to make the recipes for hammering and rolling to get the plate).
         * */
        val itemsForRecipeDatagen = LinkedHashSet<Builder>()

        /**
         * Executes [register] to register the item, tint and model, and creates a builder to gather the recipes to obtain the ingredient and adds it to [itemsForRecipeDatagen].
         * */
        fun build(name: String, tint: MyColor, build: (Builder.() -> Unit)? = null) : IngredientInfo<Type> {
            ContentManager.requireInit()

            val result = register(name, tint)
            val builder = builderConstructor(result)
            build?.invoke(builder)

            itemsForRecipeDatagen.addUnique(builder)

            return result
        }
    }

    //#region Ingots

    interface Ingot
    val INGOTS = IngredientSet<Ingot>()

    //#endregion

    //#region Plates

    interface Plate
    val PLATES = IngredientSetWithRecipes(::PlateBuilder)

    class PlateBuilder(val info: IngredientInfo<Plate>) {
        /**
         * Registers a rolling recipe that turns [sourceItemForRolling] into [info] with duration [rollingDuration].
         * */
        var sourceItemForRolling: Supplier<Item>? = null
        var rollingDuration = 100.0

        fun allRecipes(sourceItem: Supplier<Item>) {
            sourceItemForRolling = sourceItem
        }
    }

    //#endregion

    //#region Hot Items

    interface HotIngot
    val HOT_INGOTS = IngredientSetWithRecipes<HotIngot, HotItemBuilder<HotIngot>>(::HotItemBuilder)

    interface HotPlate
    val HOT_PLATES = IngredientSetWithRecipes<HotPlate, HotItemBuilder<HotPlate>>(::HotItemBuilder)

    class HotItemBuilder<Type>(val info: IngredientInfo<Type>) {
        /**
         * Registers smelting and blasting recipes that turn [sourceItemForVanillaHeating] into [info].
         * */
        var sourceItemForVanillaHeating: Supplier<Item>? = null
    }

    //#endregion

    //#region Wires

    interface Wire
    val WIRES = IngredientSetWithRecipes(::WireBuilder)

    class WireBuilder(val info: IngredientInfo<Wire>) {
        /**
         * Registers extruding recipe that turns [sourceItemForExtruding] into [info].
         * */
        var sourceItemForExtruding: Supplier<Item>? = null
        var extrudingDuration = 10.0
        var extrudingCount = 1
    }

    //#endregion

    //#region Dusts

    interface Dust
    val DUSTS = IngredientSetWithRecipes(::DustBuilder)

    class DustBuilder(val info: IngredientInfo<Dust>) {
        data class CrushingInfo(
            val sourceItem: Supplier<Item>,
            val tier: Int,
            val duration: Double
        )

        var sourceItemsForCrushing = LinkedHashSet<CrushingInfo>()

        /**
         * Adds a recipe that transforms [sourceItem] into [info] via crushing.
         * */
        fun fromCrushing(sourceItem: Supplier<Item>, tier: Int = 0, duration: Double = 30.0) {
            sourceItemsForCrushing.add(CrushingInfo(sourceItem, tier, duration))
        }
    }

    //#endregion

    val CRUSHING_RECIPES_FOR_DATAGEN = LinkedHashMap<Supplier<Item>, Supplier<Item>>()

    fun<T : Supplier<Item>> T.withCrushingRecipeDatagen(result: Supplier<Item>) : T {
        CRUSHING_RECIPES_FOR_DATAGEN.putUnique(this, result)
        return this
    }

    //#endregion

    val COKE = itemDefault("coke")
        .withItemTagDatagen(Eln2ConventionTags.COAL_EQUIVALENT)

    val CALCIUM_CARBIDE = itemDefault("calcium_carbide")
    val QUICKLIME = itemDefault("quicklime")

    val COKE_DUST = DUSTS.build("coke_dust", MyColor(127, 127, 127)) {
        fromCrushing(COKE)
    }.withItemTagDatagen(Eln2ConventionTags.COAL_EQUIVALENT)

    val CARBON_PUTTY = itemDefault("carbon_putty")
    val RAW_CARBON_BRUSH = itemDefault("raw_carbon_brush")
    val CARBON_BRUSH = itemDefault("carbon_brush")

    val UNFIRED_RESISTOR = itemDefault("unfired_resistor")
    val RESISTOR = itemDefault("resistor")

    val CAPACITOR_SEPARATOR = itemDefault("capacitor_separator")
    val CAPACITOR = itemDefault("capacitor")

    val RAW_CIRCUIT_BOARD = itemDefault("raw_circuit_board")
    val PRIMITIVE_CIRCUIT = itemDefault("primitive_circuit")

    //#region Crushed Ores

    val CRUSHED_IRON_ORE = itemDefault("crushed_iron_ore")
    val CRUSHED_COPPER_ORE = itemDefault("crushed_copper_ore")
    val CRUSHED_GOLD_ORE = itemDefault("crushed_gold_ore")

    //#endregion

    //#region Lead

    val LEAD_INGOT = INGOTS.register("lead_ingot", MyColor(150, 150, 160))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_LEAD)

    val LEAD_PLATE = PLATES.build("lead_plate", MyColor(165, 165, 180)) {
        allRecipes(LEAD_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_LEAD)

    val LEAD_WIRE = WIRES.build("lead_wire", MyColor(110, 110, 130)) {
        sourceItemForExtruding = LEAD_INGOT
    }

    val LEAD_DUST = DUSTS.build("lead_dust", MyColor(110, 110, 130)) {
        fromCrushing(LEAD_INGOT, duration = 15.0)
        fromCrushing(LEAD_WIRE, duration = 8.0)
    }.withItemTagDatagen(Eln2ConventionTags.DUST_LEAD)

    //#endregion

    //#region Tin

    val TIN_INGOT = INGOTS.register("tin_ingot", MyColor(244, 235, 231))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_TIN)

    val TIN_PLATE = PLATES.build("tin_plate", TIN_INGOT.tint) {
        allRecipes(TIN_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_TIN)

    val TIN_WIRE = WIRES.build("tin_wire", TIN_INGOT.tint) {
        sourceItemForExtruding = TIN_INGOT
    }

    val TIN_DUST = DUSTS.build("tin_dust", MyColor(205, 195, 193)) {
        fromCrushing(TIN_INGOT, duration = 20.0)
        fromCrushing(TIN_WIRE, duration = 15.0)
    }.withItemTagDatagen(Eln2ConventionTags.DUST_TIN)

    //#endregion

    //#region Iron

    val HOT_IRON_INGOT = HOT_INGOTS.build("hot_iron_ingot", MyColor(255, 192, 0)) {
        sourceItemForVanillaHeating = Supplier { Items.IRON_INGOT }
    }

    val IRON_PLATE = PLATES.build("iron_plate", MyColor.WHITE) {
        allRecipes(HOT_IRON_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_IRON)

    val IRON_DUST = DUSTS.build("iron_dust", MyColor(200, 200, 200)) {
        fromCrushing(Items::IRON_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.DUST_IRON)

    val IRON_WIRE = WIRES.build("iron_wire", MyColor(180, 180, 190)) {
        sourceItemForExtruding = HOT_IRON_INGOT
    }

    //#endregion

    //#region Copper

    val HOT_COPPER_INGOT = HOT_INGOTS.build("hot_copper_ingot", MyColor(255, 127, 80)) {
        sourceItemForVanillaHeating = Supplier { Items.COPPER_INGOT }
    }

    val COPPER_PLATE = PLATES.build("copper_plate", MyColor(184, 115, 51)) {
        allRecipes(HOT_COPPER_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_COPPER)

    val HOT_COPPER_PLATE = HOT_PLATES.build("hot_copper_plate", MyColor(240, 110, 70)) {
        sourceItemForVanillaHeating = COPPER_PLATE
    }

    val COPPER_OXIDE_PLATE = PLATES.build("copper_oxide_plate", MyColor(132, 44, 40))

    val COPPER_WIRE = WIRES.build("copper_wire", MyColor(284, 185, 135)) {
        sourceItemForExtruding = HOT_COPPER_INGOT
    }

    val ENAMELED_COPPER_WIRE = WIRES.register("enameled_copper_wire", MyColor(184, 115, 51))

    val COPPER_DUST = DUSTS.build("copper_dust", COPPER_WIRE.tint) {
        fromCrushing(Items::COPPER_INGOT)
        fromCrushing(COPPER_WIRE)
        fromCrushing(ENAMELED_COPPER_WIRE)
    }.withItemTagDatagen(Eln2ConventionTags.DUST_COPPER)

    //#endregion

    //#region Bronze

    val BRONZE_INGOT = INGOTS.register("bronze_ingot", MyColor(206, 137, 70))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_BRONZE)

    val HOT_BRONZE_INGOT = HOT_INGOTS.build("hot_bronze_ingot", BRONZE_INGOT.tint) {
        sourceItemForVanillaHeating = BRONZE_INGOT
    }

    val BRONZE_PLATE = PLATES.build("bronze_plate", BRONZE_INGOT.tint) {
        allRecipes(HOT_BRONZE_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_BRONZE)

    //#endregion

    //#region Steel

    val STEEL_INGOT = INGOTS.register("steel_ingot", MyColor(112, 124, 142))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_STEEL)

    val HOT_STEEL_INGOT = HOT_INGOTS.build("hot_steel_ingot", MyColor(255, 214, 120)) {
        sourceItemForVanillaHeating = STEEL_INGOT
    }

    val STEEL_PLATE = PLATES.build("steel_plate", MyColor(136, 148, 166)) {
        allRecipes(HOT_STEEL_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_STEEL)

    val STEEL_WIRE = WIRES.build("steel_wire", MyColor(136, 148, 166)) {
        sourceItemForExtruding = HOT_STEEL_INGOT
        extrudingCount = 2
    }

    val STEEL_SHAFT = itemDefault("steel_shaft")
    val STEEL_TUBE = itemDefault("steel_tube")
    val STEEL_GEAR = itemDefault("steel_gear")
    val STEEL_BLADE = itemDefault("steel_blade")
    val BEARING_RACE = itemDefault("bearing_race")
    val BALL_BEARING = itemDefault("ball_bearing")
    val CRANKSHAFT = itemDefault("crankshaft")
    val ENGINE_CYLINDER = itemDefault("engine_cylinder")
    val IMPELLER = itemDefault("impeller")
    val LENS = itemDefault("lens")
    val BLOWER = itemDefault("blower")
    val CARBIDE_LAMP = itemDefault("carbide_lamp")
    val PHENOLIC_RESIN = itemDefault("phenolic_resin")
    val BAKELITE = itemDefault("bakelite")
    val POLYETHYLENE = itemDefault("polyethylene")
    val OIL_FILLED_POLYETHYLENE = itemDefault("oil_filled_polyethylene")
    val POLYETHYLENE_FILM = itemDefault("polyethylene_film")
    val BATTERY_SEPARATOR = itemDefault("battery_separator")
    val SYNTHETIC_RUBBER = itemDefault("synthetic_rubber")
    val BUBBLE_CAP = itemDefault("bubble_cap")
    val RAW_TIRE = itemDefault("raw_tire")
    val TIRE = itemDefault("tire")
    val FUEL_INJECTOR = itemDefault("fuel_injector")
    val ENGINE_BLOCK = itemDefault("engine_block")
    val VEHICLE_CHASSIS = itemDefault("vehicle_chassis")
    val ARMOR_PLATE = itemDefault("armor_plate")
    val UNCURED_CIRCUIT_BOARD = itemDefault("uncured_circuit_board")
    val SOLDER = itemDefault("solder")
    val CONTROL_UNIT = itemDefault("control_unit")
    val SERVO_ACTUATOR = itemDefault("servo_actuator")
    val TUNGSTEN_CARBIDE = itemDefault("tungsten_carbide")
    val DRILL_BIT = itemDefault("drill_bit")
    val DRILL_HEAD = itemDefault("drill_head")
    val UNSEALED_CATHODE_RAY_TUBE = itemDefault("unsealed_cathode_ray_tube")
    val CATHODE_RAY_TUBE = itemDefault("cathode_ray_tube")
    val UNSEALED_NIXIE_TUBE = itemDefault("unsealed_nixie_tube")
    val NIXIE_TUBE = itemDefault("nixie_tube")
    val HIGH_VOLTAGE_COIL = itemDefault("high_voltage_coil")
    val SILICON = itemDefault("silicon")
    val POLYSILICON = itemDefault("polysilicon")
    val SILICON_BOULE = itemDefault("silicon_boule")
    val DIAMOND_SAW_BLADE = itemDefault("diamond_saw_blade")
    val ROUGH_SILICON_WAFER = itemDefault("rough_silicon_wafer")
    val SILICON_WAFER = itemDefault("silicon_wafer")
    val JUNCTION_WAFER = itemDefault("junction_wafer")
    val OXIDIZED_WAFER = itemDefault("oxidized_wafer")
    val PATTERNED_WAFER = itemDefault("patterned_wafer")
    val ETCHED_WAFER = itemDefault("etched_wafer")
    val DOPED_WAFER = itemDefault("doped_wafer")
    val MOSFET_WAFER = itemDefault("mosfet_wafer")
    val COATED_WAFER = itemDefault("coated_wafer")
    val TEXTURED_WAFER = itemDefault("textured_wafer")
    val TEXTURED_JUNCTION_WAFER = itemDefault("textured_junction_wafer")
    val PASSIVATED_WAFER = itemDefault("passivated_wafer")
    val DIODE_DIE = itemDefault("diode_die")
    val MOSFET_DIE = itemDefault("mosfet_die")
    val SILICON_DIODE = itemDefault("silicon_diode")
    val PHOTOVOLTAIC_CELL = itemDefault("photovoltaic_cell")
    val COATED_PHOTOVOLTAIC_CELL = itemDefault("coated_photovoltaic_cell")
    val PASSIVATED_PHOTOVOLTAIC_CELL = itemDefault("passivated_photovoltaic_cell")
    val LASER_DIODE = itemDefault("laser_diode")
    val PHOTORESIST = itemDefault("photoresist")
    val POWER_MOSFET = itemDefault("power_mosfet")
    val TRANSISTOR = itemDefault("transistor")
    val SOLID_STATE_CIRCUIT = itemDefault("solid_state_circuit")
    val HEAT_SINK = itemDefault("heat_sink")
    val POWER_MODULE = itemDefault("power_module")
    val PULSE_CAPACITOR = itemDefault("pulse_capacitor")
    val GUN_RECEIVER = itemDefault("gun_receiver")
    val GUN_BARREL = itemDefault("gun_barrel")
    val RAILGUN_RAIL = itemDefault("railgun_rail")
    val EXOSKELETON_FRAME = itemDefault("exoskeleton_frame")
    val PHOTOMASK = item("photomask", ::ReusableItem)
    val STEEL_FRAME = itemDefault("steel_frame")
    val PRESSURE_VESSEL = itemDefault("pressure_vessel")
    val LAMINATED_CORE = itemDefault("laminated_core")
    val STATOR_WINDING = itemDefault("stator_winding")
    val WELDING_HEAD = itemDefault("welding_head")

    //#endregion
    val SULFUR_DUST = DUSTS.build("sulfur_dust", MyColor(200, 180, 50)) {
        fromCrushing(Eln2Ores.SULFUR_ORE.rawOreItem, duration = 15.0)
    }.withItemTagDatagen(Eln2ConventionTags.DUST_SULFUR)

    val POTASSIUM_NITRATE_DUST = DUSTS.build("potassium_nitrate_dust", MyColor(255, 230, 200)) {
        fromCrushing(Eln2Ores.SALTPETER_ORE.rawOreItem, duration = 15.0)
    }

    val MAGNETITE_DUST = DUSTS.build("magnetite_dust", MyColor(50, 50, 55)) {
        fromCrushing(Eln2Ores.MAGNETITE_ORE.rawOreItem, duration = 15.0)
    }

    val SCHEELITE_DUST = DUSTS.build("scheelite_dust", MyColor(255, 240, 180)) {
        fromCrushing(Eln2Ores.SCHEELITE_ORE.rawOreItem, duration = 15.0)
    }

    val SODIUM_CARBONATE_DUST = DUSTS.build("sodium_carbonate_dust", MyColor(240, 235, 230)) {
        fromCrushing(Eln2Ores.TRONA_ORE.rawOreItem, duration = 15.0)
    }

    val ROCK_SALT_DUST = DUSTS.build("rock_salt_dust", MyColor(250, 226, 220)) {
        fromCrushing(Eln2Ores.HALITE_ORE.rawOreItem, duration = 15.0)
    }

    val BORAX_DUST = DUSTS.build("borax_dust", MyColor(226, 240, 244)) {
        fromCrushing(Eln2Ores.BORAX_ORE.rawOreItem, duration = 15.0)
    }

    val FLUORITE_DUST = DUSTS.build("fluorite_dust", MyColor(178, 138, 214)) {
        fromCrushing(Eln2Ores.FLUORITE_ORE.rawOreItem, duration = 15.0)
    }

    val CHROMITE_DUST = DUSTS.build("chromite_dust", MyColor(72, 60, 58)) {
        fromCrushing(Eln2Ores.CHROMITE_ORE.rawOreItem, duration = 15.0)
    }

    val SODIUM_CHROMATE = DUSTS.build("sodium_chromate", MyColor(246, 212, 48))
    val CHROMIUM_OXIDE = DUSTS.build("chromium_oxide", MyColor(84, 138, 76))

    val PTFE_POWDER = DUSTS.build("ptfe_powder", MyColor(244, 247, 250))
    val PTFE_BILLET = itemDefault("ptfe_billet")
    val PTFE_SHEET = itemDefault("ptfe_sheet")
    val ION_EXCHANGE_MEMBRANE = itemDefault("ion_exchange_membrane")

    val PVC = itemDefault("pvc")

    val ADIPIC_ACID = DUSTS.build("adipic_acid", MyColor(240, 242, 246))
    val NYLON = itemDefault("nylon")

    val BISPHENOL_A = DUSTS.build("bisphenol_a", MyColor(238, 226, 204))
    val EPOXY_RESIN = itemDefault("epoxy_resin")
    val PLATINUM_BUSHING = itemDefault("platinum_bushing")
    val GLASS_FIBER = itemDefault("glass_fiber")
    val UNCURED_EPOXY_CIRCUIT_BOARD = itemDefault("uncured_epoxy_circuit_board")
    val EPOXY_CIRCUIT_BOARD = itemDefault("epoxy_circuit_board")

    val SILICONE_RUBBER = itemDefault("silicone_rubber")

    val BORIC_ACID = DUSTS.build("boric_acid", MyColor(236, 240, 238))
    val BORON_OXIDE = DUSTS.build("boron_oxide", MyColor(208, 224, 230))
    val BORON_CARBIDE = DUSTS.build("boron_carbide", MyColor(66, 68, 76))

    val BORON_CARBIDE_PLATE = item<Item>("boron_carbide_plate") { CeramicPlateItem(ArmorMaterial.BoronCarbide) }
        .withItemTagDatagen(Eln2ConventionTags.PLATE_BORON_CARBIDE)

    val SILICON_CARBIDE = itemDefault("silicon_carbide")

    val SILICON_CARBIDE_PLATE = item<Item>("silicon_carbide_plate") { CeramicPlateItem(ArmorMaterial.SiliconCarbide) }
        .withItemTagDatagen(Eln2ConventionTags.PLATE_SILICON_CARBIDE)

    val SYNTHETIC_GRAPHITE = itemDefault("synthetic_graphite")
    val GRAPHITE_MOLD = itemDefault("graphite_mold")

    val GYPSUM = itemDefault("gypsum")

    //#region Light Metals

    val BAUXITE_DUST = DUSTS.build("bauxite_dust", MyColor(188, 104, 70)) {
        fromCrushing(Eln2Ores.BAUXITE_ORE.rawOreItem, duration = 15.0)
    }

    val ALUMINIUM_HYDROXIDE = DUSTS.build("aluminium_hydroxide", MyColor(228, 230, 236))
    val ALUMINA = DUSTS.build("alumina", MyColor(250, 250, 252))
    val CRYOLITE = itemDefault("cryolite")
    val RAW_CARBON_ANODE = itemDefault("raw_carbon_anode")
    val CARBON_ANODE = itemDefault("carbon_anode")

    val ALUMINA_PLATE = item<Item>("alumina_plate") { CeramicPlateItem(ArmorMaterial.Alumina) }
        .withItemTagDatagen(Eln2ConventionTags.PLATE_ALUMINA)

    val ALUMINIUM_INGOT = INGOTS.register("aluminium_ingot", MyColor(214, 220, 228))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_ALUMINIUM)

    val ALUMINIUM_PLATE = PLATES.build("aluminium_plate", ALUMINIUM_INGOT.tint) {
        allRecipes(ALUMINIUM_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_ALUMINIUM)

    val ALUMINIUM_WIRE = WIRES.build("aluminium_wire", ALUMINIUM_INGOT.tint) {
        sourceItemForExtruding = ALUMINIUM_INGOT
        extrudingCount = 2
    }

    val SODIUM_INGOT = INGOTS.register("sodium_ingot", MyColor(226, 222, 206))

    val RUTILE_DUST = DUSTS.build("rutile_dust", MyColor(120, 50, 44)) {
        fromCrushing(Eln2Ores.RUTILE_ORE.rawOreItem, duration = 15.0)
    }

    val CRUDE_TITANIUM_SPONGE = itemDefault("crude_titanium_sponge")
    val TITANIUM_SPONGE = itemDefault("titanium_sponge")

    val TITANIUM_INGOT = INGOTS.register("titanium_ingot", MyColor(152, 150, 158))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_TITANIUM)

    val HOT_TITANIUM_INGOT = HOT_INGOTS.build("hot_titanium_ingot", MyColor(255, 176, 96)) {
        sourceItemForVanillaHeating = TITANIUM_INGOT
    }

    val TITANIUM_PLATE = PLATES.build("titanium_plate", TITANIUM_INGOT.tint) {
        allRecipes(HOT_TITANIUM_INGOT)
    }.withItemTagDatagen(Eln2ConventionTags.PLATE_TITANIUM)

    //#endregion

    //#region Nickel and Precious Metals

    val PENTLANDITE_DUST = DUSTS.build("pentlandite_dust", MyColor(178, 152, 96)) {
        fromCrushing(Eln2Ores.PENTLANDITE_ORE.rawOreItem, duration = 15.0)
    }

    val CRUDE_NICKEL_OXIDE = DUSTS.build("crude_nickel_oxide", MyColor(78, 92, 70))
    val CRUDE_NICKEL = DUSTS.build("crude_nickel", MyColor(132, 128, 116))
    val NICKEL_RESIDUE = DUSTS.build("nickel_residue", MyColor(56, 52, 56))
    val PRECIOUS_METAL_CONCENTRATE = DUSTS.build("precious_metal_concentrate", MyColor(92, 90, 104))
    val RUTHENIUM_IRIDIUM_RESIDUE = DUSTS.build("ruthenium_iridium_residue", MyColor(48, 46, 58))
    val RUTHENIUM_IRIDIUM_CHLORIDE = DUSTS.build("ruthenium_iridium_chloride", MyColor(112, 44, 34))
    val AMMONIUM_CHLOROPLATINATE = DUSTS.build("ammonium_chloroplatinate", MyColor(244, 188, 40))

    val NICKEL_INGOT = INGOTS.register("nickel_ingot", MyColor(212, 206, 182))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_NICKEL)

    val COBALT_INGOT = INGOTS.register("cobalt_ingot", MyColor(126, 146, 190))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_COBALT)

    val CHROMIUM_INGOT = INGOTS.register("chromium_ingot", MyColor(196, 210, 226))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_CHROMIUM)

    val PLATINUM_SPONGE = itemDefault("platinum_sponge")

    val PLATINUM_INGOT = INGOTS.register("platinum_ingot", MyColor(228, 230, 230))
        .withItemTagDatagen(Eln2ConventionTags.INGOT_PLATINUM)

    val PLATINUM_WIRE = WIRES.build("platinum_wire", PLATINUM_INGOT.tint) {
        sourceItemForExtruding = PLATINUM_INGOT
        extrudingCount = 4
    }

    val PLATINUM_GAUZE = itemDefault("platinum_gauze")
    val RAW_METAL_OXIDE_ELECTRODE = itemDefault("raw_metal_oxide_electrode")

    val NICHROME_INGOT = INGOTS.register("nichrome_ingot", MyColor(186, 178, 160))

    val NICHROME_WIRE = WIRES.build("nichrome_wire", NICHROME_INGOT.tint) {
        sourceItemForExtruding = NICHROME_INGOT
        extrudingCount = 2
    }

    val CRUDE_SUPERALLOY_INGOT = INGOTS.register("crude_superalloy_ingot", MyColor(128, 122, 116))
    val SUPERALLOY_INGOT = INGOTS.register("superalloy_ingot", MyColor(172, 178, 190))
    val SUPERALLOY_BLADE = itemDefault("superalloy_blade")
    val GAS_TURBINE_WHEEL = itemDefault("gas_turbine_wheel")
    val COMPRESSOR_ROTOR = itemDefault("compressor_rotor")
    val CARBIDE_BLEND = DUSTS.build("carbide_blend", MyColor(94, 98, 112))
    val CEMENTED_CARBIDE = itemDefault("cemented_carbide")

    //#endregion

    val PHOSPHORUS_DUST = DUSTS.build("phosphorus_dust", MyColor(186, 74, 58))

    //#region Lithium

    val SPODUMENE_DUST = DUSTS.build("spodumene_dust", MyColor(196, 178, 204)) {
        fromCrushing(Eln2Ores.SPODUMENE_ORE.rawOreItem, duration = 15.0)
    }

    val ROASTED_SPODUMENE = DUSTS.build("roasted_spodumene", MyColor(232, 214, 196))
    val LITHIUM_CARBONATE = DUSTS.build("lithium_carbonate", MyColor(246, 246, 250))
    val COBALT_HYDROXIDE = DUSTS.build("cobalt_hydroxide", MyColor(214, 110, 150))
    val LITHIUM_COBALT_OXIDE = DUSTS.build("lithium_cobalt_oxide", MyColor(48, 46, 74))
    val IRON_PHOSPHATE = DUSTS.build("iron_phosphate", MyColor(226, 206, 150))
    val LITHIUM_IRON_PHOSPHATE = DUSTS.build("lithium_iron_phosphate", MyColor(84, 96, 88))

    val LITHIUM_COBALT_BATTERY_CELL = itemDefault("lithium_cobalt_battery_cell")
    val LITHIUM_IRON_PHOSPHATE_BATTERY_CELL = itemDefault("lithium_iron_phosphate_battery_cell")

    //#endregion

    val TUNGSTEN_TRIOXIDE_DUST = DUSTS.build("tungsten_trioxide_dust", MyColor(220, 200, 50))

    val VANADIUM_PENTOXIDE = DUSTS.build("vanadium_pentoxide", MyColor(232, 142, 40))

    val IRON_CATALYST = itemDefault("iron_catalyst")
    val NICKEL_CATALYST = itemDefault("nickel_catalyst")
    val GOLD_CATALYST = itemDefault("gold_catalyst")
    val PLATINUM_CATALYST = itemDefault("platinum_catalyst")
    val PLATINUM_RUTHENIUM_CATALYST = itemDefault("platinum_ruthenium_catalyst")
    val HYDROGEN_CELL_MEMBRANE = itemDefault("hydrogen_cell_membrane")
    val METHANOL_CELL_MEMBRANE = itemDefault("methanol_cell_membrane")
    val GRAPHITE_FLOW_PLATE = itemDefault("graphite_flow_plate")

    val TUNGSTEN_TRIOXIDE_PASTE = itemDefault("tungsten_trioxide_paste")
    val FILAMENT_SHAPED_TUNGSTEN_TRIOXIDE_PASTE = itemDefault("filament_shaped_tungsten_trioxide_paste")
    val TUNGSTEN_FILAMENT = itemDefault("tungsten_filament")

    val GLASS_ENVELOPE = itemDefault("glass_envelope")
    val UNSEALED_VACUUM_TUBE = itemDefault("unsealed_vacuum_tube")
    val VACUUM_TUBE = itemDefault("vacuum_tube")
    val UNSEALED_THYRATRON = itemDefault("unsealed_thyratron")
    val THYRATRON = itemDefault("thyratron")
    val TUBE_INVERTER = itemDefault("tube_inverter")
    val UNSEALED_240V_100W_LIGHT_BULB = itemDefault("unsealed_240v_100w_light_bulb")

    val SCHEELITE_FUSION_MIX = DUSTS.build("scheelite_fusion_mix", MyColor(245, 235, 195))
    val SODIUM_TUNGSTENATE_MELT = DUSTS.build("sodium_tungstenate_melt", MyColor(215, 210, 200))
    val TUNGSTIC_ACID = DUSTS.build("tungstic_acid", MyColor(235, 230, 215))

    val CRUDE_MAGNET = itemDefault("crude_magnet")
    val COPPER_COIL = itemDefault("copper_coil")
    val INDUCTOR = itemDefault("inductor")
    val ROTOR_COIL_ASSEMBLY = itemDefault("rotor_coil_assembly")
    val ROTOR_COMMUTATOR = itemDefault("rotor_commutator")
    val COPPER_ROTOR = itemDefault("copper_rotor")
    val CRUDE_MOTOR_STATOR = itemDefault("crude_motor_stator")
    val BRUSHED_DC_MOTOR = itemDefault("brushed_dc_motor")

    val IRON_SHAFT = itemDefault("iron_shaft")

    val COPPER_ROD = itemDefault("copper_rod")

    val IRON_AXLE_MOUNT = itemDefault("iron_axle_mount")

    val IRON_GEAR = itemDefault("iron_gear")

    val HARDWOOD_GEAR = itemDefault("hardwood_gear")

    val CRUSHER_DRUM = itemDefault("crusher_drum")

    val CRUSHER_ASSEMBLY = itemDefault("crusher_assembly")

    val MACHINE_FRAME = itemDefault("machine_frame")

    val EXTRUDING_PORT = itemDefault("extruding_port")

    val EXTRUDING_ASSEMBLY = itemDefault("extruding_assembly")

    val ROLLING_ASSEMBLY = itemDefault("rolling_assembly")

    val PIPE_HEAT_EXCHANGE_ASSEMBLY = itemDefault("pipe_heat_exchange_assembly")

    //#region Tree Extraction

    val RAW_LATEX = itemDefault("raw_latex")
    val RAW_RESIN = itemDefault("raw_resin")
        .withItemTagDatagen(Eln2ConventionTags.GLUE)

    //#endregion

    //#region Rubber

    val RUBBER_COMPOUND = item("rubber_compound") { Item(Item.Properties().stacksTo(8)) }
    val RUBBER = itemDefault("rubber")
    val BURNT_RUBBER = itemDefault("burnt_rubber")

    //#endregion

    //#region Asbestos

    val ASBESTOS_FIBER = itemDefault("asbestos_fiber")

    //#endregion

    val AUTOCLAVE_TRAY = itemDefault("autoclave_tray")
    val AUTOCLAVE_RADIATOR = itemDefault("autoclave_radiator")
    val AUTOCLAVE_SHELL = itemDefault("autoclave_shell")
    val AUTOCLAVE_DOOR = itemDefault("autoclave_door")
    val WIND_TURBINE_BLADE = itemDefault("wind_turbine_blade")
    val WIND_TURBINE_CORE = itemDefault("wind_turbine_core")

    //#region Lead-Acid Battery

    val LEAD_ACID_BATTERY_CELL = itemDefault("lead_acid_battery_cell")
    val LEAD_ACID_BATTERY_CHASSIS = itemDefault("lead_acid_battery_chassis")
    val LEAD_ACID_BATTERY_BASE_12V = itemDefault("lead_acid_battery_base_12v")

    //#endregion

    //#region Rubber-Wood Panel

    val RUBBER_WOOD_PANEL = itemDefault("rubber_wood_panel")

    //#endregion

    //#region Advanced Coal Burner

    val INSULATED_COMBUSTION_CHAMBER = itemDefault("insulated_combustion_chamber")
    val BURNER_CONTROLLER_UNIT = itemDefault("burner_controller_unit")
    val BURNER_FUEL_HOPPER = itemDefault("burner_fuel_hopper")

    //#endregion

    //#region Probes

    val PROBE_BODY = itemDefault("probe_body")

    //#endregion

    //#region Steam Turbine

    val TURBINE_ROTOR = itemDefault("turbine_rotor")
    val STEAM_INJECTOR = itemDefault("steam_injector")
    val CONDENSER_UNIT = itemDefault("condenser_unit")
    val BEARING_ASSEMBLY = itemDefault("bearing_assembly")
    val TURBINE_CASING = itemDefault("turbine_casing")
    val TURBINE_CONTROLLER = itemDefault("turbine_controller")

    //#endregion

    //#region Brushes

    val CREOSOTE_BRUSH = item("creosote_brush") { BrushItem(32) }
    val ENAMEL_BRUSH = item("enamel_brush") { BrushItem(32) }

    //#endregion

    init {
        assignCategory(
            ItemCategory.Chemicals,
            CALCIUM_CARBIDE, QUICKLIME, SULFUR_DUST.item, POTASSIUM_NITRATE_DUST.item, SODIUM_CARBONATE_DUST.item,
            SCHEELITE_DUST.item, SCHEELITE_FUSION_MIX.item, SODIUM_TUNGSTENATE_MELT.item, TUNGSTIC_ACID.item,
            TUNGSTEN_TRIOXIDE_DUST.item, VANADIUM_PENTOXIDE.item, FLUORITE_DUST.item, CHROMITE_DUST.item,
            SODIUM_CHROMATE.item, CHROMIUM_OXIDE.item, PTFE_POWDER.item,
            BORIC_ACID.item, BORON_OXIDE.item, BORON_CARBIDE.item,
            BAUXITE_DUST.item, ALUMINIUM_HYDROXIDE.item, ALUMINA.item, CRYOLITE, RUTILE_DUST.item,
            PENTLANDITE_DUST.item, CRUDE_NICKEL_OXIDE.item, CRUDE_NICKEL.item, NICKEL_RESIDUE.item,
            PRECIOUS_METAL_CONCENTRATE.item, RUTHENIUM_IRIDIUM_RESIDUE.item, RUTHENIUM_IRIDIUM_CHLORIDE.item,
            AMMONIUM_CHLOROPLATINATE.item, CARBIDE_BLEND.item,
            SPODUMENE_DUST.item, ROASTED_SPODUMENE.item, LITHIUM_CARBONATE.item, COBALT_HYDROXIDE.item,
            LITHIUM_COBALT_OXIDE.item, IRON_PHOSPHATE.item, LITHIUM_IRON_PHOSPHATE.item
        )
    }
}
