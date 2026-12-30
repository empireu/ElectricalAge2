package org.eln2.mc.client.recipes

import net.minecraft.world.item.crafting.RecipeManager
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import org.eln2.mc.common.content.processing.TreeExtractionManager

object Eln2RecipePages {
    class Entry<T : Any>(val page: RecipePage<T>, private val findRecipes: (RecipeManager) -> List<T>) {
        fun recipes(recipeManager: RecipeManager) = findRecipes(recipeManager)
    }

    private val airProcesses by lazy {
        listOf(
            AirProcess(
                Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get(), Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_OPTIONS
            ),
            AirProcess(Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ITEM.get(), Eln2Chemistry.BIRKELAND_EYDE_OPTIONS),
            AirProcess(Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get(), Eln2Chemistry.AIR_SEPARATOR_OPTIONS)
        )
    }

    val entries: List<Entry<*>> by lazy {
        listOf(
            Entry(
                SingleItemPage(
                    "crushing",
                    listOf(
                        Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.CRUSHER_BRUSHED_DC_MOTOR.blockAndItem.item.get(),
                        Eln2Processing.CRUSHER_STEEL_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.CRUSHER_INDUSTRIAL_DC_MOTOR.blockAndItem.item.get()
                    )
                )
            ) { it.getAllRecipesFor(Eln2Processing.CRUSHING_RECIPE) },
            Entry(
                SingleItemPage(
                    "rolling",
                    listOf(
                        Eln2Processing.ROLLING_MACHINE_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.ROLLING_MACHINE_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                    )
                )
            ) { it.getAllRecipesFor(Eln2Processing.ROLLING_RECIPE) },
            Entry(
                OilPressingPage(
                    listOf(
                        Eln2Processing.OIL_PRESS_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.OIL_PRESS_BRUSHED_DC_MOTOR.blockAndItem.item.get(),
                        Eln2Processing.OIL_PRESS_STEEL_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.OIL_PRESS_INDUSTRIAL_DC_MOTOR.blockAndItem.item.get()
                    )
                )
            ) { it.getAllRecipesFor(Eln2Processing.OIL_PRESSING_RECIPE) },
            Entry(
                CatalyzedPage(
                    "extruding",
                    listOf(
                        Eln2Processing.EXTRUDER_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.EXTRUDER_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                    )
                )
            ) { it.getAllRecipesFor(Eln2Processing.EXTRUDING_RECIPE) },
            Entry(
                CatalyzedPage(
                    "turning",
                    listOf(
                        Eln2Processing.LATHE_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                        Eln2Processing.LATHE_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                    )
                )
            ) { it.getAllRecipesFor(Eln2Processing.TURNING_RECIPE) },
            Entry(
                CokingPage(listOf(Eln2Processing.COKE_OVEN_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Processing.COKING_RECIPE) },
            Entry(
                AlloyingPage(listOf(Eln2Processing.ALLOYING_SMELTER_BLOCK.item.get()))
            ) { it.getAllRecipesFor(Eln2Processing.ALLOYING_RECIPE) },
            Entry(
                CruciblePage(listOf(Eln2Processing.CRUCIBLE_FURNACE_BLOCK.item.get()))
            ) { it.getAllRecipesFor(Eln2Processing.CRUCIBLE_RECIPE) },
            Entry(
                WeldingPage(listOf(Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Processing.WELDING_RECIPE) },
            Entry(
                ReactingPage(listOf(Eln2Processing.STIRRED_REACTOR_BLOCK.item.get()))
            ) { it.getAllRecipesFor(Eln2Processing.REACTING_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "gas_treating",
                    Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.item.get(),
                    Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS,
                    rows = 2
                )
            ) { it.getAllRecipesFor(Eln2Processing.GAS_TREATING_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "crystal_pulling",
                    Eln2Processing.CRYSTAL_PULLER_BLOCK_ITEM.get(),
                    Eln2Processing.CRYSTAL_PULLER_OPTIONS
                )
            ) { it.getAllRecipesFor(Eln2Processing.CRYSTAL_PULLING_RECIPE) },
            Entry(
                CrackingPage(listOf(Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Processing.CRACKING_RECIPE) },
            Entry(
                ArcSmeltingPage(listOf(Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Processing.ARC_SMELTING_RECIPE) },
            Entry(
                VulcanizingPage(listOf(Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Processing.VULCANIZING_RECIPE) },
            Entry(
                BurningPage(listOf(Eln2Processing.BURNER_BLOCK.item.get()))
            ) { it.getAllRecipesFor(Eln2Processing.BURNING_RECIPE) },
            Entry(
                HydrogenReductionPage(listOf(Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.item.get()))
            ) { it.getAllRecipesFor(Eln2Processing.HYDROGEN_REDUCTION_RECIPE) },
            Entry(
                ElectrolysisPage(listOf(Eln2Processing.ELECTROLYSIS_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Processing.ELECTROLYSIS_RECIPE) },
            Entry(
                SingleItemPage(
                    "vacuum_sealing",
                    listOf(Eln2Processing.VACUUM_SEALING_BRUSHED_DC_MOTOR.blockAndItem.item.get())
                )
            ) { it.getAllRecipesFor(Eln2Processing.VACUUM_SEALING_RECIPE) },
            Entry(
                PhaseChangePage(
                    listOf(
                        Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.item.get(),
                        Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.item.get(),
                        Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get()
                    )
                )
            ) { PhaseChange.all() },
            Entry(
                FractionationPage(
                    listOf(
                        Eln2Processing.FRACTIONATING_BASE_BLOCK.item.get(),
                        Eln2Processing.FRACTIONATING_TRAY_BLOCK.item.get(),
                        Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.item.get()
                    )
                )
            ) { Fractionation.all() },
            Entry(
                TreeExtractionPage(listOf(Eln2Processing.TREE_TAP_PART.item.get()))
            ) { TreeExtractionManager.getEntries().toList() },
            Entry(AirPage(airProcesses)) { airProcesses },
            Entry(
                FluidReactionPage(
                    "absorbing", listOf(Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get())
                )
            ) { it.getAllRecipesFor(Eln2Chemistry.ABSORBING_RECIPE) },
            Entry(
                FluidReactionPage(
                    "gas_burning", listOf(Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get())
                )
            ) { it.getAllRecipesFor(Eln2Chemistry.GAS_BURNING_RECIPE) },
            Entry(
                CalciningPage(listOf(Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get()))
            ) { it.getAllRecipesFor(Eln2Chemistry.CALCINING_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "catalysis",
                    Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get(),
                    Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS,
                    rows = 2
                )
            ) { it.getAllRecipesFor(Eln2Chemistry.CATALYSIS_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "acheson_process",
                    Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get(),
                    Eln2Chemistry.ACHESON_FURNACE_OPTIONS,
                    rows = 2,
                    hasCatalysts = false,
                    factRows = 3
                )
            ) { it.getAllRecipesFor(Eln2Chemistry.ACHESON_PROCESS_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "hot_pressing",
                    Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get(),
                    Eln2Chemistry.HOT_PRESS_OPTIONS,
                    factRows = 3
                )
            ) { it.getAllRecipesFor(Eln2Chemistry.HOT_PRESSING_RECIPE) },
            Entry(
                MoltenElectrolysisPage(
                    Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ITEM.get(),
                    Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS
                )
            ) { it.getAllRecipesFor(Eln2Metallurgy.MOLTEN_ELECTROLYSIS_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "vacuum_arc_remelting",
                    Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get(),
                    Eln2Metallurgy.VACUUM_ARC_FURNACE_OPTIONS,
                    hasCatalysts = false,
                    factRows = 3
                )
            ) { it.getAllRecipesFor(Eln2Metallurgy.VACUUM_ARC_REMELTING_RECIPE) },
            Entry(
                HeatedReactionPage(
                    "vacuum_coating",
                    Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get(),
                    Eln2ThinFilms.COATING_CHAMBER_OPTIONS,
                    rows = 2,
                    factRows = 3
                )
            ) { it.getAllRecipesFor(Eln2ThinFilms.VACUUM_COATING_RECIPE) },
            Entry(
                LeadChamberPage(listOf(Eln2Processing.LEAD_CHAMBER_BLOCK.item.get()))
            ) { listOf(LeadChamberProcess) },
            Entry(
                PumpingPage(listOf(Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get()))
            ) { listOf(OilPumping) },
            Entry(
                GasExtractionPage(listOf(Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get()))
            ) { listOf(GasExtraction) },
            Entry(
                SteamBoilingPage(listOf(Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get()))
            ) { listOf(SteamBoiling) },
            Entry(
                SteamExpandingPage(listOf(Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get()))
            ) { listOf(SteamExpanding) },
            Entry(
                FertilizerPage(listOf(Eln2Processing.FERTILIZER_PLANT_BLOCK_ITEM.get()))
            ) { listOf(FertilizerProduction) },
            Entry(
                DiamondPressingPage(listOf(Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get()))
            ) { listOf(DiamondPressing) }
        )
    }
}
