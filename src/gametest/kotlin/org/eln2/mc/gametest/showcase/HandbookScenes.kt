package org.eln2.mc.gametest.showcase

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.ForgeHooksClient
import org.eln2.mc.LOG
import org.eln2.mc.client.handbook.HandbookBlock
import org.eln2.mc.client.handbook.HandbookCalloutKind
import org.eln2.mc.client.handbook.HandbookDomain
import org.eln2.mc.client.handbook.HandbookElement
import org.eln2.mc.client.handbook.HandbookNavigator
import org.eln2.mc.client.handbook.HandbookPage
import org.eln2.mc.client.handbook.HandbookPageLayouter
import org.eln2.mc.client.handbook.HandbookRenderContext
import org.eln2.mc.client.handbook.HandbookRepository
import org.eln2.mc.client.handbook.HandbookSide
import org.eln2.mc.client.handbook.HandbookTheme
import org.eln2.mc.client.handbook.HandbookValues
import org.eln2.mc.client.handbook.ModelViewportState
import org.eln2.mc.client.handbook.PlacedHandbookElement
import org.eln2.mc.client.handbook.ProcessChartElement
import org.eln2.mc.client.screens.HandbookScreen
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.integration.HandbookJeiButtonWidget
import org.eln2.mc.integration.HandbookJeiCategory
import org.eln2.mc.integration.HandbookJeiEntry
import org.lwjgl.glfw.GLFW

/**
 * Shows [columns] of handbook elements next to each other without the frame of the handbook.
 * */
private class HandbookSheetScreen(private val columns: List<List<PlacedHandbookElement>>) : Screen(Component.empty()) {
    override fun added() {
        checkNotNull(Minecraft.getInstance()).window.setGuiScale(GUI_SCALE)
    }

    override fun removed() {
        val minecraft = Minecraft.getInstance()
        val scale = minecraft.window.calculateScale(minecraft.options.guiScale().get(), minecraft.isEnforceUnicode)

        minecraft.window.setGuiScale(scale.toDouble())
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        val context = HandbookRenderContext(pGuiGraphics, font, -1, -1, 0, height)

        pGuiGraphics.fill(0, 0, width, height, HandbookTheme.PAPER_BG)

        columns.forEachIndexed { index, column ->
            val left = MARGIN + index * (COLUMN_WIDTH + MARGIN)

            column.forEach { it.element.render(context, left, it.y) }
        }
    }

    companion object {
        const val COLUMNS = 2
        const val COLUMN_WIDTH = 308
        private const val GUI_SCALE = 2.0
        private const val COLUMN_HEIGHT = 356
        private const val MARGIN = 6
        private const val SPACING = 5

        fun arrange(elements: List<HandbookElement>): List<List<List<PlacedHandbookElement>>> {
            val columns = ArrayList<ArrayList<PlacedHandbookElement>>()
            var nextY = COLUMN_HEIGHT

            for (element in elements) {
                if (nextY + element.height > COLUMN_HEIGHT) {
                    columns.add(ArrayList())
                    nextY = SPACING
                }

                columns.last().add(PlacedHandbookElement(element, nextY))
                nextY += element.height + SPACING
            }

            return columns.chunked(COLUMNS)
        }
    }
}

object HandbookScenes {
    private const val FIGURE_SHEETS = 40
    private const val PAGE_SHEETS = 130
    private const val SHEET_DELAY = 2
    private const val SCREEN_DELAY = 10
    private const val ANIMATION_SECONDS = 1.3f

    private object Navigator : HandbookNavigator {
        override fun openPage(pageId: String) {}

        override fun showRecipes(stack: ItemStack) {}

        override fun showRecipes(fluid: Fluid) {}
    }

    private fun shot(name: String, delay: Int = SCREEN_DELAY, openScreen: (Minecraft) -> Unit) =
        Shot(name, Vec3(2.0, 3.0, 8.0), Vec3(2.0, 0.0, 2.0), delay, openScreen)

    private fun layOut(pages: List<HandbookPage>): List<HandbookElement> {
        val document = HandbookRepository.document
        val states = HashMap<String, ModelViewportState>()
        val layouter = HandbookPageLayouter(Minecraft.getInstance().font, document, Navigator, states)

        val elements = pages.flatMap { page ->
            layouter.layout(page, HandbookSheetScreen.COLUMN_WIDTH).elements.map { it.element }
        }

        states.values.forEach { it.elapsedSeconds = ANIMATION_SECONDS }

        return elements
    }

    private val pageSheets by lazy {
        HandbookSheetScreen.arrange(layOut(HandbookRepository.document.allPages))
    }

    private val figureSheets by lazy {
        val figures = HandbookRepository.document.allPages.flatMap { page ->
            page.blocks.filter {
                it is HandbookBlock.ModelFigureRef ||
                    it is HandbookBlock.SchematicFigureRef ||
                    it is HandbookBlock.PlotFigureRef ||
                    it is HandbookBlock.ProcessChart
            }
        }

        val page = HandbookRepository.document.allPages.first().copy(id = "figures", blocks = figures)

        HandbookSheetScreen.arrange(layOut(listOf(page)))
    }

    private fun showSheet(minecraft: Minecraft, sheets: List<List<List<PlacedHandbookElement>>>, index: Int, max: Int) {
        check(sheets.size <= max) {
            "The handbook needs ${sheets.size} sheets"
        }

        minecraft.setScreen(HandbookSheetScreen(sheets.getOrNull(index).orEmpty()))
    }

    private fun checkTexts() {
        val values = HandbookValues.keys.associateWith { HandbookValues.resolve("{$it}") }

        values.forEach { (key, value) -> LOG.info("HANDBOOK VALUE $key = $value") }

        check(values.values.none { it.isBlank() || '?' in it }) {
            "Some handbook values can't be read"
        }

        val labels = HandbookDomain.values().map { it.label } +
            HandbookSide.values().map { it.label } +
            HandbookCalloutKind.values().map { it.label }

        check(labels.none { it.startsWith("handbook.") }) {
            "Some handbook labels have no translation: $labels"
        }

        val pages = HandbookRepository.document.allPages.filter { page ->
            page.blocks.any { it is HandbookBlock.ProcessChart }
        }

        pages.forEach { page ->
            val charts = page.blocks.filterIsInstance<HandbookBlock.ProcessChart>()
            val shownCharts = layOut(listOf(page)).count { it is ProcessChartElement }

            check(shownCharts == charts.size) {
                "The page ${page.id} only shows $shownCharts of the charts $charts"
            }
        }
    }

    private fun showPage(pageId: String, scroll: Double): (Minecraft) -> Unit = { minecraft ->
        val screen = HandbookScreen(pageId)

        minecraft.setScreen(screen)
        screen.scrollTo(scroll)
    }

    private fun click(minecraft: Minecraft, x: Int, y: Int) {
        val screen = checkNotNull(minecraft.screen)

        if (!ForgeHooksClient.onScreenMouseClickedPre(screen, x.toDouble(), y.toDouble(), 0)) {
            screen.mouseClicked(x.toDouble(), y.toDouble(), 0)
        }

        if (!ForgeHooksClient.onScreenMouseReleasedPre(screen, x.toDouble(), y.toDouble(), 0)) {
            screen.mouseReleased(x.toDouble(), y.toDouble(), 0)
        }
    }

    private fun checkHandbookPage(minecraft: Minecraft, pageId: String) {
        check(minecraft.screen is HandbookScreen && HandbookRepository.lastOpenedPageId == pageId) {
            "The button opened ${minecraft.screen} at ${HandbookRepository.lastOpenedPageId} instead of $pageId"
        }
    }

    private fun clickInFirstRecipe(minecraft: Minecraft, x: Int, y: Int, pageId: String) {
        val area = ShowcaseJeiPlugin.firstRecipe(minecraft).rect

        HandbookRepository.lastOpenedPageId = null
        click(minecraft, area.x + x, area.y + y)
        checkHandbookPage(minecraft, pageId)
    }

    private fun clickProcessButton(minecraft: Minecraft) {
        val (x, y) = ShowcaseJeiPlugin.processButtonPosition(minecraft)
        val offset = HandbookJeiButtonWidget.ICON_SIZE / 2

        clickInFirstRecipe(minecraft, x + offset, y + offset, "pressure_boiler")
    }

    private fun checkReturn(minecraft: Minecraft) {
        val handbook = checkNotNull(minecraft.screen)
        handbook.onClose()
        ShowcaseJeiPlugin.checkIsOpen(minecraft)

        clickProcessButton(minecraft)
        (minecraft.screen as HandbookScreen).showRecipes(ItemStack(Eln2Kinetic.HAND_CRANK_PART.item.get()))
        ShowcaseJeiPlugin.checkIsOpen(minecraft)
        checkNotNull(minecraft.screen).onClose()

        check(minecraft.screen == null) {
            "JEI returned to ${minecraft.screen}"
        }
    }

    private fun checkSearch(minecraft: Minecraft) {
        val screen = HandbookScreen("welcome")

        minecraft.setScreen(screen)
        screen.charTyped('/', 0)

        val searchBox = checkNotNull(screen.focused as? EditBox) { "The slash key doesn't open the search" }

        check(searchBox.value.isEmpty()) { "The slash key types a slash" }

        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0)
        checkHandbookPage(minecraft, "welcome")
        "pressure boiler".forEach { screen.charTyped(it, 0) }
        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0)
        checkHandbookPage(minecraft, "pressure_boiler")
    }

    private val HANDBOOK = Scene(
        "handbook",
        listOf(
            shot("page_welcome") {
                checkTexts()
                showPage("welcome", 0.0)(it)
            },
            shot("page_steam_turbine", openScreen = showPage("steam_turbine", 0.0)),
            shot("page_steam_turbine_end", openScreen = showPage("steam_turbine", 1e6)),
            shot("page_fractionating_column", openScreen = showPage("fractionating_column", 60.0)),
            shot("page_troubleshooting", openScreen = showPage("diagnostics_checklist", 0.0)),
            shot("search", openScreen = ::checkSearch),
            shot("jei_process") {
                it.setScreen(null)
                ShowcaseJeiPlugin.showPage("steam_boiling")
            },
            shot("jei_process_clicked", openScreen = ::clickProcessButton),
            shot("jei_returned", openScreen = ::checkReturn),
            shot("jei_handbook_tab") {
                ShowcaseJeiPlugin.showPage("handbook")
            },
            shot("jei_handbook_tab_clicked") {
                val entry = ShowcaseJeiPlugin.firstRecipe(it).recipe as HandbookJeiEntry
                clickInFirstRecipe(it, HandbookJeiCategory.WIDTH / 2, HandbookJeiCategory.HEIGHT - 14, entry.page.id)
            },
            shot("jei_crafting") {
                ShowcaseJeiPlugin.showRecipesFor(ItemStack(Eln2Kinetic.HAND_CRANK_PART.item.get()))
            },
            shot("jei_crafting_clicked") { clickInFirstRecipe(it, 71, 46, "hand_crank_and_renewables") },
            shot("jei_smelting") {
                ShowcaseJeiPlugin.showRecipesFor(ItemStack(Eln2Ingredients.BORON_OXIDE.item.get()))
            },
            shot("jei_smelting_clicked") { clickInFirstRecipe(it, 36, 46, "ceramics") }
        )
    ) {
        floor(4, 4)

        return@Scene null
    }

    private val HANDBOOK_VEHICLES = Scene(
        "handbook_vehicles",
        listOf(
            shot("buggy_1", openScreen = showPage("buggy", 0.0)),
            shot("buggy_2", openScreen = showPage("buggy", 300.0)),
            shot("armored_car_1", openScreen = showPage("armored_car", 0.0)),
            shot("armored_car_2", openScreen = showPage("armored_car", 1e6))
        )
    ) {
        floor(4, 4)

        return@Scene null
    }

    private val HANDBOOK_CHARTS = Scene(
        "handbook_charts",
        listOf(
            shot("wafer_1", openScreen = showPage("silicon_pipeline", 260.0)),
            shot("wafer_2", openScreen = showPage("silicon_pipeline", 530.0)),
            shot("wafer_3", openScreen = showPage("silicon_pipeline", 800.0)),
            shot("mosfet_1", openScreen = showPage("wafers_and_circuits", 520.0)),
            shot("mosfet_2", openScreen = showPage("wafers_and_circuits", 1e6)),
            shot("filament_1", openScreen = showPage("vacuum_and_filaments", 250.0)),
            shot("filament_2", openScreen = showPage("vacuum_and_filaments", 520.0)),
            shot("filament_3", openScreen = showPage("vacuum_and_filaments", 790.0)),
            shot("filament_4", openScreen = showPage("vacuum_and_filaments", 1060.0)),
            shot("bakelite_1", openScreen = showPage("autoclave_and_plastics", 780.0)),
            shot("bakelite_2", openScreen = showPage("autoclave_and_plastics", 520.0)),
            shot("flow_control_1", openScreen = showPage("flow_control", 0.0)),
            shot("flow_control_2", openScreen = showPage("flow_control", 300.0)),
            shot("flow_control_3", openScreen = showPage("flow_control", 600.0)),
            shot("minerals", openScreen = showPage("minerals", 0.0)),
            shot("magnetite_1", openScreen = showPage("magnetite", 0.0)),
            shot("magnetite_2", openScreen = showPage("magnetite", 300.0)),
            shot("finding_ore_1", openScreen = showPage("finding_ore", 0.0)),
            shot("finding_ore_2", openScreen = showPage("finding_ore", 300.0)),
            shot("cobblestone_1", openScreen = showPage("cobblestone_generator", 0.0)),
            shot("cobblestone_2", openScreen = showPage("cobblestone_generator", 300.0)),
            shot("firearms_1", openScreen = showPage("firearms", 0.0)),
            shot("firearms_2", openScreen = showPage("firearms", 300.0)),
            shot("firearms_3", openScreen = showPage("firearms", 620.0)),
            shot("firearms_4", openScreen = showPage("firearms", 960.0)),
            shot("motorbike_1", openScreen = showPage("motorbike", 0.0)),
            shot("motorbike_2", openScreen = showPage("motorbike", 300.0)),
            shot("helicopter_1", openScreen = showPage("helicopter", 0.0)),
            shot("helicopter_2", openScreen = showPage("helicopter", 340.0)),
            shot("helicopter_3", openScreen = showPage("helicopter", 680.0)),
            shot("vehicle_operation", openScreen = showPage("vehicle_operation", 260.0)),
            shot("plate_carrier_1", openScreen = showPage("plate_carrier", 0.0)),
            shot("plate_carrier_2", openScreen = showPage("plate_carrier", 300.0)),
            shot("fertilizer", openScreen = showPage("fertilizer_and_sprinkler", 600.0)),
            shot("fluorine_1", openScreen = showPage("fluorine", 0.0)),
            shot("fluorine_2", openScreen = showPage("fluorine", 260.0)),
            shot("fluorine_3", openScreen = showPage("fluorine", 520.0)),
            shot("fluorine_4", openScreen = showPage("fluorine", 780.0)),
            shot("fluorine_5", openScreen = showPage("fluorine", 1040.0)),
            shot("fluorine_6", openScreen = showPage("fluorine", 1300.0)),
            shot("ceramics_1", openScreen = showPage("ceramics", 0.0)),
            shot("ceramics_2", openScreen = showPage("ceramics", 300.0)),
            shot("ceramics_3", openScreen = showPage("ceramics", 600.0)),
            shot("ceramics_4", openScreen = showPage("ceramics", 900.0)),
            shot("ceramics_5", openScreen = showPage("ceramics", 1200.0)),
            shot("ceramics_6", openScreen = showPage("ceramics", 1500.0)),
            shot("molten_salt_pot_1", openScreen = showPage("molten_salt_pot", 0.0)),
            shot("molten_salt_pot_2", openScreen = showPage("molten_salt_pot", 300.0)),
            shot("molten_salt_pot_3", openScreen = showPage("molten_salt_pot", 600.0)),
            shot("molten_salt_pot_4", openScreen = showPage("molten_salt_pot", 900.0)),
            shot("molten_salt_pot_5", openScreen = showPage("molten_salt_pot", 1200.0)),
            shot("molten_salt_pot_6", openScreen = showPage("molten_salt_pot", 1500.0)),
            shot("molten_salt_pot_7", openScreen = showPage("molten_salt_pot", 1800.0)),
            shot("titanium_1", openScreen = showPage("vacuum_arc_furnace", 0.0)),
            shot("titanium_2", openScreen = showPage("vacuum_arc_furnace", 300.0)),
            shot("titanium_3", openScreen = showPage("vacuum_arc_furnace", 600.0)),
            shot("titanium_4", openScreen = showPage("vacuum_arc_furnace", 900.0)),
            shot("nickel_1", openScreen = showPage("nickel_and_platinum", 0.0)),
            shot("nickel_2", openScreen = showPage("nickel_and_platinum", 320.0)),
            shot("nickel_3", openScreen = showPage("nickel_and_platinum", 640.0)),
            shot("nickel_4", openScreen = showPage("nickel_and_platinum", 960.0)),
            shot("nickel_5", openScreen = showPage("nickel_and_platinum", 1280.0)),
            shot("nickel_6", openScreen = showPage("nickel_and_platinum", 1600.0)),
            shot("nickel_7", openScreen = showPage("nickel_and_platinum", 1920.0)),
            shot("nickel_8", openScreen = showPage("nickel_and_platinum", 2240.0)),
            shot("nickel_9", openScreen = showPage("nickel_and_platinum", 2560.0)),
            shot("superalloys_1", openScreen = showPage("superalloys_and_carbide", 0.0)),
            shot("superalloys_2", openScreen = showPage("superalloys_and_carbide", 320.0)),
            shot("superalloys_3", openScreen = showPage("superalloys_and_carbide", 640.0)),
            shot("superalloys_4", openScreen = showPage("superalloys_and_carbide", 960.0)),
            shot("superalloys_5", openScreen = showPage("superalloys_and_carbide", 1280.0)),
            shot("solar_1", openScreen = showPage("solar_panels", 0.0)),
            shot("solar_2", openScreen = showPage("solar_panels", 320.0)),
            shot("solar_3", openScreen = showPage("solar_panels", 640.0)),
            shot("solar_4", openScreen = showPage("solar_panels", 960.0)),
            shot("solar_5", openScreen = showPage("solar_panels", 1280.0)),
            shot("coating_1", openScreen = showPage("coating_chamber", 0.0)),
            shot("coating_2", openScreen = showPage("coating_chamber", 320.0)),
            shot("coating_3", openScreen = showPage("coating_chamber", 640.0)),
            shot("coating_4", openScreen = showPage("coating_chamber", 960.0)),
            shot("gas_turbine_1", openScreen = showPage("gas_turbine", 0.0)),
            shot("gas_turbine_2", openScreen = showPage("gas_turbine", 300.0)),
            shot("gas_turbine_3", openScreen = showPage("gas_turbine", 600.0)),
            shot("gas_turbine_4", openScreen = showPage("gas_turbine", 900.0)),
            shot("plastics_1", openScreen = showPage("plastics_overview", 0.0)),
            shot("plastics_2", openScreen = showPage("plastics_overview", 320.0)),
            shot("plastics_3", openScreen = showPage("plastics_overview", 640.0)),
            shot("pvc_1", openScreen = showPage("pvc", 0.0)),
            shot("pvc_2", openScreen = showPage("pvc", 320.0)),
            shot("pvc_3", openScreen = showPage("pvc", 640.0)),
            shot("nylon_1", openScreen = showPage("nylon", 0.0)),
            shot("nylon_2", openScreen = showPage("nylon", 320.0)),
            shot("nylon_3", openScreen = showPage("nylon", 640.0)),
            shot("epoxy_1", openScreen = showPage("epoxy_and_fiberglass", 0.0)),
            shot("epoxy_2", openScreen = showPage("epoxy_and_fiberglass", 320.0)),
            shot("epoxy_3", openScreen = showPage("epoxy_and_fiberglass", 640.0)),
            shot("epoxy_4", openScreen = showPage("epoxy_and_fiberglass", 960.0)),
            shot("silicone_1", openScreen = showPage("silicone", 0.0)),
            shot("silicone_2", openScreen = showPage("silicone", 320.0)),
            shot("silicone_3", openScreen = showPage("silicone", 640.0))
        )
    ) {
        floor(4, 4)

        return@Scene null
    }

    private val HANDBOOK_FIGURES = Scene(
        "handbook_figures",
        List(FIGURE_SHEETS) { index ->
            shot("$index", SHEET_DELAY) { showSheet(it, figureSheets, index, FIGURE_SHEETS) }
        }
    ) {
        floor(4, 4)

        return@Scene null
    }

    private val HANDBOOK_PAGES = Scene(
        "handbook_pages",
        List(PAGE_SHEETS) { index ->
            shot("$index", SHEET_DELAY) { showSheet(it, pageSheets, index, PAGE_SHEETS) }
        }
    ) {
        floor(4, 4)

        return@Scene null
    }

    val ALL = listOf(HANDBOOK, HANDBOOK_VEHICLES, HANDBOOK_CHARTS, HANDBOOK_FIGURES, HANDBOOK_PAGES)
}
