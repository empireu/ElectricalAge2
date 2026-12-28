package org.eln2.mc.integration

import mezz.jei.api.IModPlugin
import mezz.jei.api.JeiPlugin
import mezz.jei.api.constants.RecipeTypes
import mezz.jei.api.helpers.IGuiHelper
import mezz.jei.api.registration.IAdvancedRegistration
import mezz.jei.api.registration.IRecipeCatalystRegistration
import mezz.jei.api.registration.IRecipeCategoryRegistration
import mezz.jei.api.registration.IRecipeRegistration
import mezz.jei.api.registration.IRecipeTransferRegistration
import mezz.jei.api.runtime.IJeiRuntime
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeManager
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.processing.AssemblerInventory
import org.eln2.mc.common.content.processing.AssemblerMenu
import org.eln2.mc.common.content.processing.TreeExtractionManager
import org.eln2.mc.resource

@JeiPlugin
class Eln2Jei : IModPlugin {
    class Entry<T : Any>(val page: RecipePage<T>, private val findRecipes: (RecipeManager) -> List<T>) {
        fun registerRecipes(registration: IRecipeRegistration, recipeManager: RecipeManager) {
            registration.addRecipes(page.recipeType, findRecipes(recipeManager))
        }

        fun registerCatalysts(registration: IRecipeCatalystRegistration) {
            page.machines.forEach {
                registration.addRecipeCatalyst(ItemStack(it), page.recipeType)
            }
        }
    }

    private var entries = emptyList<Entry<*>>()

    override fun getPluginUid() = resource("jei_plugin")

    private val airProcesses by lazy {
        listOf(
            AirProcess(
                Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get(), Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_OPTIONS
            ),
            AirProcess(Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ITEM.get(), Eln2Chemistry.BIRKELAND_EYDE_OPTIONS),
            AirProcess(Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get(), Eln2Chemistry.AIR_SEPARATOR_OPTIONS)
        )
    }

    private fun createPages(guiHelper: IGuiHelper) = listOf(
        Entry(
            SingleItemPage(
                "crushing", guiHelper,
                listOf(
                    Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                    Eln2Processing.CRUSHER_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                )
            )
        ) { it.getAllRecipesFor(Eln2Processing.CRUSHING_RECIPE) },
        Entry(
            SingleItemPage(
                "rolling", guiHelper,
                listOf(
                    Eln2Processing.ROLLING_MACHINE_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                    Eln2Processing.ROLLING_MACHINE_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                )
            )
        ) { it.getAllRecipesFor(Eln2Processing.ROLLING_RECIPE) },
        Entry(
            CatalyzedPage(
                "extruding", guiHelper,
                listOf(
                    Eln2Processing.EXTRUDER_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                    Eln2Processing.EXTRUDER_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                )
            )
        ) { it.getAllRecipesFor(Eln2Processing.EXTRUDING_RECIPE) },
        Entry(
            CatalyzedPage(
                "turning", guiHelper,
                listOf(
                    Eln2Processing.LATHE_PRIMITIVE_KINETIC.blockAndItem.item.get(),
                    Eln2Processing.LATHE_BRUSHED_DC_MOTOR.blockAndItem.item.get()
                )
            )
        ) { it.getAllRecipesFor(Eln2Processing.TURNING_RECIPE) },
        Entry(
            CokingPage(guiHelper, listOf(Eln2Processing.COKE_OVEN_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.COKING_RECIPE) },
        Entry(
            AlloyingPage(guiHelper, listOf(Eln2Processing.ALLOYING_SMELTER_BLOCK.item.get()))
        ) { it.getAllRecipesFor(Eln2Processing.ALLOYING_RECIPE) },
        Entry(
            CruciblePage(guiHelper, listOf(Eln2Processing.CRUCIBLE_FURNACE_BLOCK.item.get()))
        ) { it.getAllRecipesFor(Eln2Processing.CRUCIBLE_RECIPE) },
        Entry(
            WeldingPage(guiHelper, listOf(Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.WELDING_RECIPE) },
        Entry(
            ReactingPage(guiHelper, listOf(Eln2Processing.STIRRED_REACTOR_BLOCK.item.get()))
        ) { it.getAllRecipesFor(Eln2Processing.REACTING_RECIPE) },
        Entry(
            GasTreatingPage(guiHelper, listOf(Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.item.get()))
        ) { it.getAllRecipesFor(Eln2Processing.GAS_TREATING_RECIPE) },
        Entry(
            CrystalPullingPage(guiHelper, listOf(Eln2Processing.CRYSTAL_PULLER_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.CRYSTAL_PULLING_RECIPE) },
        Entry(
            CrackingPage(guiHelper, listOf(Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.CRACKING_RECIPE) },
        Entry(
            ArcSmeltingPage(guiHelper, listOf(Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.ARC_SMELTING_RECIPE) },
        Entry(
            VulcanizingPage(guiHelper, listOf(Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.VULCANIZING_RECIPE) },
        Entry(
            BurningPage(guiHelper, listOf(Eln2Processing.BURNER_BLOCK.item.get()))
        ) { it.getAllRecipesFor(Eln2Processing.BURNING_RECIPE) },
        Entry(
            HydrogenReductionPage(guiHelper, listOf(Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.item.get()))
        ) { it.getAllRecipesFor(Eln2Processing.HYDROGEN_REDUCTION_RECIPE) },
        Entry(
            ElectrolysisPage(guiHelper, listOf(Eln2Processing.ELECTROLYSIS_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Processing.ELECTROLYSIS_RECIPE) },
        Entry(
            SingleItemPage(
                "vacuum_sealing", guiHelper,
                listOf(Eln2Processing.VACUUM_SEALING_BRUSHED_DC_MOTOR.blockAndItem.item.get())
            )
        ) { it.getAllRecipesFor(Eln2Processing.VACUUM_SEALING_RECIPE) },
        Entry(
            PhaseChangePage(
                guiHelper,
                listOf(
                    Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.item.get(),
                    Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.item.get(),
                    Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get()
                )
            )
        ) { PhaseChange.all() },
        Entry(
            FractionationPage(
                guiHelper,
                listOf(
                    Eln2Processing.FRACTIONATING_BASE_BLOCK.item.get(),
                    Eln2Processing.FRACTIONATING_TRAY_BLOCK.item.get(),
                    Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.item.get()
                )
            )
        ) { Fractionation.all() },
        Entry(
            TreeExtractionPage(guiHelper, listOf(Eln2Processing.TREE_TAP_PART.item.get()))
        ) { TreeExtractionManager.getEntries().toList() },
        Entry(AirPage(guiHelper, airProcesses)) { airProcesses },
        Entry(
            FluidReactionPage(
                "absorbing", guiHelper, listOf(Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get())
            )
        ) { it.getAllRecipesFor(Eln2Chemistry.ABSORBING_RECIPE) },
        Entry(
            FluidReactionPage(
                "gas_burning", guiHelper, listOf(Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get())
            )
        ) { it.getAllRecipesFor(Eln2Chemistry.GAS_BURNING_RECIPE) },
        Entry(
            CalciningPage(guiHelper, listOf(Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Chemistry.CALCINING_RECIPE) },
        Entry(
            CatalysisPage(guiHelper, listOf(Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get()))
        ) { it.getAllRecipesFor(Eln2Chemistry.CATALYSIS_RECIPE) },
        Entry(
            LeadChamberPage(guiHelper, listOf(Eln2Processing.LEAD_CHAMBER_BLOCK.item.get()))
        ) { listOf(LeadChamberProcess) },
        Entry(
            PumpingPage(guiHelper, listOf(Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get()))
        ) { listOf(OilPumping) },
        Entry(
            GasExtractionPage(guiHelper, listOf(Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get()))
        ) { listOf(GasExtraction) },
        Entry(
            SteamBoilingPage(guiHelper, listOf(Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get()))
        ) { listOf(SteamBoiling) },
        Entry(
            SteamExpandingPage(guiHelper, listOf(Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get()))
        ) { listOf(SteamExpanding) },
        Entry(
            FertilizerPage(guiHelper, listOf(Eln2Processing.FERTILIZER_PLANT_BLOCK_ITEM.get()))
        ) { listOf(FertilizerProduction) },
        Entry(
            DiamondPressingPage(guiHelper, listOf(Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get()))
        ) { listOf(DiamondPressing) }
    )

    override fun registerCategories(registration: IRecipeCategoryRegistration) {
        val guiHelper = registration.jeiHelpers.guiHelper
        entries = createPages(guiHelper)
        val handbook = HandbookJeiCategory(guiHelper)
        registration.addRecipeCategories(*entries.map { it.page }.toTypedArray(), handbook)
    }

    override fun registerRecipes(registration: IRecipeRegistration) {
        val level = Minecraft.getInstance().level
            ?: return

        entries.forEach { it.registerRecipes(registration, level.recipeManager) }
        registration.addRecipes(HandbookJeiCategory.RECIPE_TYPE, HandbookJeiCategory.createEntries())
    }

    override fun registerAdvanced(registration: IAdvancedRegistration) {
        HandbookJeiClickTracker.ensureRegistered()
        registration.addRecipeCategoryDecorator(RecipeTypes.CRAFTING, HandbookRecipeDecorator(64, 39))
        registration.addRecipeCategoryDecorator(RecipeTypes.SMELTING, HandbookRecipeDecorator(29, 39))
        registration.addRecipeCategoryDecorator(RecipeTypes.BLASTING, HandbookRecipeDecorator(29, 39))
    }

    override fun onRuntimeAvailable(jeiRuntime: IJeiRuntime) {
        HandbookJeiRuntimeHook.attach(jeiRuntime)
    }

    override fun onRuntimeUnavailable() {
        HandbookJeiRuntimeHook.detach()
    }

    override fun registerRecipeCatalysts(registration: IRecipeCatalystRegistration) {
        entries.forEach { it.registerCatalysts(registration) }
        registration.addRecipeCatalyst(ItemStack(Eln2Processing.ASSEMBLER_BLOCK_ITEM.get()), RecipeTypes.CRAFTING)
    }

    override fun registerRecipeTransferHandlers(registration: IRecipeTransferRegistration) {
        registration.addRecipeTransferHandler(
            AssemblerMenu::class.java,
            Eln2Processing.ASSEMBLER_MENU.get(),
            RecipeTypes.CRAFTING,
            0,
            AssemblerInventory.GRID_SIZE,
            AssemblerMenu.FIRST_PLAYER_SLOT,
            AssemblerMenu.PLAYER_SLOT_COUNT
        )
    }
}
