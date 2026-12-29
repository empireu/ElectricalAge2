package org.eln2.mc

import net.minecraft.advancements.Advancement
import net.minecraft.advancements.AdvancementRewards
import net.minecraft.advancements.FrameType
import net.minecraft.advancements.RequirementsStrategy
import net.minecraft.advancements.critereon.InventoryChangeTrigger
import net.minecraft.core.HolderLookup
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraftforge.common.data.ExistingFileHelper
import net.minecraftforge.common.data.ForgeAdvancementProvider
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.common.content.Milestone
import java.util.function.Consumer

class Eln2AdvancementDatagen : ForgeAdvancementProvider.AdvancementGenerator {
    private lateinit var saver: Consumer<Advancement>
    private lateinit var fileHelper: ExistingFileHelper

    private fun item(name: String): Item {
        val id = resource(name)

        check(ForgeRegistries.ITEMS.containsKey(id)) {
            "No item $id for the advancements"
        }

        return ForgeRegistries.ITEMS.getValue(id)!!
    }

    private fun advancement(
        name: String,
        parent: Advancement?,
        icon: Item,
        frame: FrameType,
        isHidden: Boolean,
        experience: Int,
        addCriteria: (Advancement.Builder) -> Unit
    ): Advancement {
        val builder = Advancement.Builder.advancement()

        if (parent != null) {
            builder.parent(parent)
        }

        builder.display(
            icon,
            Component.translatable("advancements.$MODID.$name.title"),
            Component.translatable("advancements.$MODID.$name.description"),
            if (parent == null) {
                BACKGROUND
            }
            else {
                null
            },
            frame,
            parent != null,
            parent != null,
            isHidden
        )

        if (experience > 0) {
            builder.rewards(AdvancementRewards.Builder.experience(experience))
        }

        addCriteria(builder)

        return builder.save(saver, resource("$FOLDER/$name"), fileHelper)
    }

    private fun obtain(
        name: String,
        parent: Advancement?,
        vararg items: Item,
        icon: Item = items.first(),
        frame: FrameType = FrameType.TASK,
        isHidden: Boolean = false,
        experience: Int = 0
    ) = advancement(name, parent, icon, frame, isHidden, experience) { builder ->
        builder.requirements(RequirementsStrategy.OR)

        items.forEach { item ->
            builder.addCriterion(
                "has_${ForgeRegistries.ITEMS.getKey(item)!!.path}",
                InventoryChangeTrigger.TriggerInstance.hasItems(item)
            )
        }
    }

    private fun reach(
        name: String,
        parent: Advancement,
        milestone: Milestone,
        icon: Item,
        frame: FrameType = FrameType.TASK,
        isHidden: Boolean = false,
        experience: Int = 0
    ) = advancement(name, parent, icon, frame, isHidden, experience) { builder ->
        builder.addCriterion(milestone.id, milestone.createCriterion())
    }

    override fun generate(
        registries: HolderLookup.Provider,
        saver: Consumer<Advancement>,
        existingFileHelper: ExistingFileHelper
    ) {
        this.saver = saver
        this.fileHelper = existingFileHelper

        val root = obtain("root", null, Items.IRON_INGOT, icon = item("brushed_dc_motor"))

        obtain("handbook", root, item("handbook"))
        obtain("miners_compass", root, item("miners_compass"))
        generateMechanics(root)
        generateChemistry(root)
        generateOil(root)
    }

    private fun generateMechanics(root: Advancement) {
        val crank = reach("hand_crank", root, Milestone.HandCrankTurned, item("hand_crank"))

        reach(
            "machine_destroyed", crank, Milestone.MachineDestroyed, Items.GUNPOWDER,
            isHidden = true
        )

        val crusher = obtain("crusher", crank, item("primitive_kinetic_crusher"))

        val rollingMachine = obtain("rolling_machine", crusher, item("primitive_kinetic_rolling_machine"))
        val voltaicPile = obtain("voltaic_pile", rollingMachine, item("voltaic_pile"))

        obtain("metal_detector", voltaicPile, item("metal_detector"))
        obtain(
            "cobblestone_generator", crusher,
            item("primitive_kinetic_cobblestone_generator"), item("brushed_dc_motor_cobblestone_generator")
        )
        generateElectricity(obtain("copper_wire", crusher, item("copper_wire")))

        obtain("wooden_joint", crank, item("wooden_straight_joint"), item("wooden_gearbox_2"), item("wooden_gearbox_4"))
        reach("water_wheel", crank, Milestone.WaterWheelTurning, item("water_wheel"))
        obtain("stirling_engine", crank, item("stirling_engine"))

        val windTurbine = obtain("wind_turbine", crank, item("basic_wind_turbine"))
        val joint = obtain("joint", windTurbine, item("primitive_standard_iron_straight_joint"))

        obtain("gearbox", joint, item("iron_gearbox_2"), item("iron_gearbox_4"))
        obtain("centrifugal_pump", joint, item("centrifugal_pump"))
        obtain("harvester", joint, item("harvester"))

        val conveyorBelt = obtain("conveyor_belt", joint, item("conveyor_belt"))

        obtain("sorting_belt", conveyorBelt, item("sorting_belt"))
        obtain("suction_collector", conveyorBelt, item("suction_collector"))
        obtain("bucket_elevator", conveyorBelt, item("bucket_elevator"))

        val flywheel = obtain("flywheel", joint, item("iron_flywheel"))

        reach(
            "flywheel_burst", flywheel, Milestone.FlywheelBurst, Items.TNT,
            isHidden = true
        )
    }

    private fun generateElectricity(copperWire: Advancement) {
        val generator = obtain("generator", copperWire, item("electrical_heat_engine"))
        val cable = obtain("grid_cable", generator, item("micro_grid_copper_cable"), item("micro_grid_iron_cable"))

        obtain("power_grid", cable, item("power_grid_copper_cable"), item("power_grid_iron_cable"))

        reach(
            "cable_melted", cable, Milestone.CableMelted, Items.BLAZE_POWDER,
            isHidden = true
        )

        obtain("burnt_fuse", generator, item("burnt_fuse"), icon = item("fuse_panel"))
        val motor = obtain("motor", generator, item("brushed_dc_motor"))

        obtain("cooling_fan", motor, item("cooling_fan"))

        val electrolysis = obtain("electrolysis", generator, item("electrolysis"))
        val filament = obtain("tungsten_filament", electrolysis, item("tungsten_filament"))

        obtain("diving_gear", electrolysis, item("oxygen_tank"), icon = item("diving_helmet"))
        obtain("brine", electrolysis, item("brine_bucket"))

        reach("lamp_lit", filament, Milestone.LampLit, item("light_bulb_240v_100w"), FrameType.GOAL)

        val circuit = obtain("circuit", filament, item("primitive_circuit"))

        val controller = obtain("controller", circuit, item("signal_pid"))

        obtain("flow_control", controller, item("flow_controller"))

        val thyratron = obtain("thyratron", circuit, item("thyratron"))

        obtain("rf_exporter", thyratron, item("rf_exporter"))
        obtain("air_separator", thyratron, item("air_separator"))

        val catalyticReactor = obtain("catalytic_reactor", thyratron, item("catalytic_reactor"))

        obtain(
            "contact_process", catalyticReactor,
            item("concentrated_sulfuric_acid_bucket"), item("concentrated_sulfuric_acid_bottle")
        )

        val hydrogenFluoride = obtain(
            "hydrogen_fluoride", catalyticReactor,
            item("hydrofluoric_acid_bucket"), item("hydrofluoric_acid_bottle"), item("hydrogen_fluoride_bucket")
        )

        obtain("ptfe", hydrogenFluoride, item("ptfe_sheet"), frame = FrameType.GOAL)

        val achesonFurnace = obtain("acheson_furnace", thyratron, item("acheson_furnace"))

        obtain("silicon_carbide", achesonFurnace, item("silicon_carbide"))

        val graphite = obtain("synthetic_graphite", achesonFurnace, item("synthetic_graphite"))

        obtain("boron_carbide_plate", graphite, item("boron_carbide_plate"), frame = FrameType.GOAL)

        val moltenSaltPot = obtain("molten_salt_pot", graphite, item("molten_salt_pot"))

        obtain("aluminium", moltenSaltPot, item("aluminium_ingot"), frame = FrameType.GOAL)

        val sodium = obtain("sodium", moltenSaltPot, item("sodium_ingot"))

        val titanium = obtain("titanium", sodium, item("titanium_ingot"), frame = FrameType.CHALLENGE)

        val nickel = obtain("nickel", moltenSaltPot, item("nickel_ingot"))

        obtain("superalloy", titanium, item("superalloy_ingot"), frame = FrameType.CHALLENGE)
        obtain("cemented_carbide", nickel, item("cemented_carbide"))

        val platinum = obtain("platinum", nickel, item("platinum_ingot"), frame = FrameType.GOAL)

        obtain("platinum_gauze", platinum, item("platinum_gauze"))
        obtain("metal_oxide_electrode", platinum, item("metal_oxide_electrode"), frame = FrameType.GOAL)

        val ammonia = obtain("ammonia", catalyticReactor, item("ammonia_bucket"), frame = FrameType.GOAL)

        obtain("fertilizer", ammonia, item("fertilizer"))

        val birkelandEyde = obtain("birkeland_eyde", thyratron, item("primitive_birkeland_eyde_furnace"))

        val nitricAcid =
            obtain("nitric_acid", birkelandEyde, item("nitric_acid_bucket"), item("nitric_acid_bottle"))

        val automaticRifle = obtain("automatic_rifle", nitricAcid, item("automatic_rifle"))

        obtain("sniper_rifle", automaticRifle, item("sniper_rifle"))
        obtain("large_birkeland_eyde", birkelandEyde, item("birkeland_eyde_furnace"), frame = FrameType.GOAL)

        val controlUnit = obtain("control_unit", circuit, item("control_unit"))
        val arcFurnace = obtain("arc_furnace", controlUnit, item("arc_furnace"))

        obtain("tungsten_carbide", arcFurnace, item("tungsten_carbide"))
        generateSilicon(arcFurnace)

        val instruments = obtain("redstone_signals", circuit, item("redstone_receiver"), item("redstone_emitter"))

        obtain("nixie_display", instruments, item("nixie_display"))
        obtain("signal_radio", instruments, item("radio_transmitter"), item("radio_receiver"))
        obtain("mining_rig", controlUnit, item("mining_rig"))
        obtain("assembler", controlUnit, item("assembler"))
        obtain("tesla_coil", circuit, item("tesla_coil"))

        val pressureBoiler = obtain("pressure_boiler", circuit, item("pressure_boiler"))

        reach(
            "boiler_burst", pressureBoiler, Milestone.BoilerBurst, Items.TNT,
            isHidden = true
        )

        reach(
            "steam_turbine", pressureBoiler, Milestone.SteamTurbineRunning, item("steam_turbine"), FrameType.GOAL,
            experience = 50
        )
    }

    private fun generateSilicon(arcFurnace: Advancement) {
        val silicon = obtain("silicon", arcFurnace, item("silicon"))
        val polysilicon = obtain("polysilicon", silicon, item("polysilicon"))
        val boule = obtain("silicon_boule", polysilicon, item("silicon_boule"), frame = FrameType.GOAL)
        val coatingChamber = obtain("coating_chamber", boule, item("coating_chamber"))
        val mosfet = obtain("power_mosfet", coatingChamber, item("power_mosfet"))
        val powerModule = obtain("power_module", mosfet, item("power_module"))
        val coilgun = obtain("coilgun", powerModule, item("coilgun"))

        val solarPanel = obtain("solar_panel", boule, item("photovoltaic_panel"))

        obtain(
            "passivated_solar_panel", solarPanel, item("passivated_photovoltaic_panel"), frame = FrameType.CHALLENGE
        )

        obtain("coated_cutting_tool", coatingChamber, item("coated_cutting_tool"), frame = FrameType.GOAL)
        obtain("variable_speed_motor", powerModule, item("variable_speed_motor"))
        obtain("exoskeleton", powerModule, item("exoskeleton"))
        obtain("railgun", coilgun, item("railgun"), frame = FrameType.GOAL)

        reach(
            "transported", powerModule, Milestone.Transported, item("transporter"), FrameType.CHALLENGE,
            experience = 100
        )
    }

    private fun generateChemistry(root: Advancement) {
        val burner = obtain("burner", root, item("primitive_burner"))

        obtain("bronze", burner, item("bronze_ingot"))

        val coke = obtain("coke", burner, item("coke"))
        val distillation = obtain("distillation", coke, item("insulated_distillation_module"))

        val steel = obtain("steel", coke, item("steel_ingot"), icon = item("crucible_furnace"))
        val lathe = obtain(
            "lathe", steel,
            item("primitive_kinetic_lathe"), item("brushed_dc_motor_lathe")
        )
        val assemblyStation = obtain("heavy_assembly_station", lathe, item("heavy_assembly_station"))

        obtain("alternator", assemblyStation, item("alternator"))

        val stirredReactor = obtain("stirred_reactor", lathe, item("stirred_reactor"))

        obtain("bakelite", stirredReactor, item("bakelite"))

        obtain("steel_flywheel", steel, item("steel_flywheel"))
        obtain("miners_helmet", steel, item("miners_helmet"))
        obtain("chainsaw", steel, item("chainsaw"))
        obtain("plate_carrier", steel, item("plate_carrier"))
        obtain("diamond_press", steel, item("diamond_press"), frame = FrameType.GOAL)

        val column = obtain("fractionating_column", distillation, item("fractionating_base"))

        obtain("creosote", column, item("creosote_bottle"), item("creosote_bucket"))
        obtain("fuel_burner", distillation, item("basic_fuel_burner"), item("fuel_burner"))

        val sulfuricAcid = obtain(
            "sulfuric_acid", coke,
            item("dilute_sulfuric_acid_bucket"), item("dilute_sulfuric_acid_bottle")
        )

        obtain("acidic_water", coke, item("acidic_water_bucket"))
        obtain("hydrogen_chloride_oven", sulfuricAcid, item("hydrogen_chloride_oven"))
        obtain("rotary_kiln", sulfuricAcid, item("rotary_kiln"))

        val battery = obtain(
            "battery", sulfuricAcid, item("lead_acid_battery_12v"), item("micro_grid_lead_acid_battery_12v")
        )

        val industrialBattery = obtain("industrial_battery", battery, item("industrial_battery"))

        obtain(
            "battery_controller", industrialBattery,
            item("primitive_battery_controller"), item("battery_controller")
        )

        val treeTap = obtain("tree_tap", burner, item("raw_latex"), item("raw_resin"), icon = item("tree_tap"))
        val rubber = obtain("rubber", treeTap, item("rubber"))

        val insulatedWire = obtain("insulated_wire", rubber, item("standard_insulated_copper_electrical_wire"))

        obtain("silicone_cable", insulatedWire, item("silicone_insulated_copper_electrical_wire"))
        obtain("burnt_rubber", rubber, item("burnt_rubber"), isHidden = true)
        obtain("motorbike", rubber, item("motorbike"))
    }

    private fun generateOil(root: Advancement) {
        val crudeOil = obtain("crude_oil", root, item("crude_oil_bucket"), item("crude_oil_bottle"))
        val oilStruck = reach("oil_struck", crudeOil, Milestone.OilStruck, item("pumpjack"), FrameType.GOAL)
        val diesel = obtain("diesel", oilStruck, item("diesel_bucket"), item("diesel_bottle"))

        obtain("asphalt", diesel, item("asphalt"))
        obtain("flare_stack", oilStruck, item("flare_stack"))

        val gasWellhead = obtain("gas_wellhead", oilStruck, item("gas_wellhead"))
        val steamCracker = obtain("steam_cracker", gasWellhead, item("steam_cracker"))

        obtain("polyethylene", steamCracker, item("polyethylene"))
        obtain("synthetic_rubber", steamCracker, item("synthetic_rubber"))
        obtain("pvc", steamCracker, item("pvc"))
        obtain("nylon", steamCracker, item("nylon"), frame = FrameType.GOAL)
        obtain("epoxy_circuit_board", steamCracker, item("epoxy_circuit_board"), frame = FrameType.GOAL)

        val dieselEngine = reach(
            "diesel_engine", diesel, Milestone.DieselEngineRunning, item("diesel_engine"), FrameType.GOAL
        )

        val buggy = obtain("buggy", dieselEngine, item("buggy"))

        obtain("armored_car", buggy, item("armored_car"))

        val gasTurbine = reach(
            "gas_turbine", dieselEngine, Milestone.GasTurbineLoaded, item("gas_turbine"), FrameType.CHALLENGE,
            experience = 100
        )

        obtain("helicopter", gasTurbine, item("helicopter"))

        reach(
            "oil_baron", dieselEngine, Milestone.DieselEngineLoaded, Items.GOLD_BLOCK, FrameType.CHALLENGE,
            experience = 100
        )
    }

    companion object {
        const val FOLDER = "electrical_age"

        private val BACKGROUND = ResourceLocation("minecraft", "textures/block/cut_copper.png")
    }
}
