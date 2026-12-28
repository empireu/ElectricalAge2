@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import org.ageseries.libage.data.METER2
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.requireLocator
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicPartVisual
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.PhotovoltaicGeneratorCell
import org.eln2.mc.common.content.PhotovoltaicModel
import org.eln2.mc.common.content.PhotovoltaicPanelPart
import org.eln2.mc.common.parts.PartRegistry.partImmediateBB
import org.eln2.mc.Locators
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.extensions.vector3d

object Eln2Solar : ContentModule() {
    override fun registerPartVisualizers() {
        listOf(
            PHOTOVOLTAIC_PANEL_PART to FlwModels.SOLAR_PANEL_ONE_BLOCK,
            COATED_PHOTOVOLTAIC_PANEL_PART to FlwModels.COATED_PHOTOVOLTAIC_PANEL,
            PASSIVATED_PHOTOVOLTAIC_PANEL_PART to FlwModels.PASSIVATED_PHOTOVOLTAIC_PANEL
        ).forEach { (panel, model) ->
            setPartVisualizer<PhotovoltaicPanelPart>(panel.part.get()) { ctx, part ->
                BasicPartVisual(ctx, part, model)
            }
        }
    }

    /**
     * All panels have the same potential, so that they can be connected in parallel.
     * */
    private fun panelModel(efficiency: Double, parallelResistance: Double) = PhotovoltaicModel(
        openCircuitPotential = Quantity(32.0, VOLT),
        efficiency = efficiency,
        surfaceArea = Quantity(1.0, METER2),
        seriesResistance = Quantity(0.01, OHM),
        bypassResistance = Quantity(0.025, OHM),
        parallelResistance = Quantity(parallelResistance, OHM)
    )

    private fun generatorCell(name: String, model: PhotovoltaicModel) = cellMemoize(name) {
        val map = directionPoleMapPlanar()

        CellFactory {
            PhotovoltaicGeneratorCell(it, map, model) { cell ->
                cell.locator.requireLocator(Locators.SUBSTRATE_FACE).vector3d
            }
        }
    }

    val PHOTOVOLTAIC_PANEL_MODEL = panelModel(efficiency = 0.06, parallelResistance = 600.0)
    val COATED_PHOTOVOLTAIC_PANEL_MODEL = panelModel(efficiency = 0.15, parallelResistance = 1500.0)
    val PASSIVATED_PHOTOVOLTAIC_PANEL_MODEL = panelModel(efficiency = 0.22, parallelResistance = 3000.0)

    val PHOTOVOLTAIC_GENERATOR_CELL = generatorCell("photovoltaic_generator", PHOTOVOLTAIC_PANEL_MODEL)

    val COATED_PHOTOVOLTAIC_GENERATOR_CELL =
        generatorCell("coated_photovoltaic_generator", COATED_PHOTOVOLTAIC_PANEL_MODEL)

    val PASSIVATED_PHOTOVOLTAIC_GENERATOR_CELL =
        generatorCell("passivated_photovoltaic_generator", PASSIVATED_PHOTOVOLTAIC_PANEL_MODEL)

    val PHOTOVOLTAIC_PANEL_PART = partImmediateBB("photovoltaic_panel", 16.0, 2.0, 16.0) {
        PhotovoltaicPanelPart(it, PHOTOVOLTAIC_GENERATOR_CELL.get())
    }

    val COATED_PHOTOVOLTAIC_PANEL_PART = partImmediateBB("coated_photovoltaic_panel", 16.0, 2.0, 16.0) {
        PhotovoltaicPanelPart(it, COATED_PHOTOVOLTAIC_GENERATOR_CELL.get())
    }

    val PASSIVATED_PHOTOVOLTAIC_PANEL_PART = partImmediateBB("passivated_photovoltaic_panel", 16.0, 2.0, 16.0) {
        PhotovoltaicPanelPart(it, PASSIVATED_PHOTOVOLTAIC_GENERATOR_CELL.get())
    }
}
