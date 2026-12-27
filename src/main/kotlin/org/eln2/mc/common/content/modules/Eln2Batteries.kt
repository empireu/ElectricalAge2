@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import org.ageseries.libage.data.AMPERE_HOUR
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT_PER_KELVIN
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.Datasets
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicPartVisual
import org.eln2.mc.client.render.foundation.BasicSpecVisual
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setSpecVisualizer
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.content.battery.BatteryChemistries
import org.eln2.mc.common.content.battery.BatteryMaterials
import org.eln2.mc.common.content.battery.BatteryModel
import org.eln2.mc.common.content.battery.BatteryPart
import org.eln2.mc.common.content.battery.BatterySpec
import org.eln2.mc.common.content.battery.OpenCircuitPotential
import org.eln2.mc.common.content.battery.PolarBatteryCell
import org.eln2.mc.common.content.battery.TerminalBatteryCell
import org.eln2.mc.common.content.battery.leadAcidOpenCircuitPotential
import org.eln2.mc.common.parts.PartRegistry.partImmediateBB
import org.eln2.mc.common.specs.SpecRegistry.specImmediateBB
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.PI

object Eln2Batteries : ContentModule() {
    override fun registerPartVisualizers() {
        setPartVisualizer<BatteryPart>(BATTERY_PART_12V.part.get()) { ctx, part ->
            BasicPartVisual(
                ctx, part,
                FlwModels.LEAD_ACID_BATTERY,
                rotation = PI
            )
        }
    }

    override fun registerSpecVisualizers() {
        setSpecVisualizer<BatterySpec>(BATTERY_SPEC_12V.spec.get()) { ctx, spec ->
            BasicSpecVisual(
                ctx, spec,
                FlwModels.SPEC_LEAD_ACID_BATTERY
            )
        }
    }

    private const val INITIAL_CHARGE = 0.9

    private val leadAcidDataset by lazy { leadAcidOpenCircuitPotential(Datasets.LEAD_ACID_VOLTAGE) }

    private val leadAcidPotential = OpenCircuitPotential { charge, temperature ->
        leadAcidDataset.evaluate(charge, temperature)
    }

    val LEAD_ACID_BATTERY_CELL_12V_840Wh = cellMemoize("lead_acid_battery_12v_840wh") {
        val model = BatteryModel(
            chemistry = BatteryChemistries.blockLeadAcid(leadAcidPotential),
            cellCount = 6,
            capacity = Quantity(70.0, AMPERE_HOUR),
            thermal = ThermalMassDefinition(
                BatteryMaterials.LEAD_ACID_BATTERY,
                mass = Quantity(21.0, KILOGRAM)
            ),
            leakage = ConnectionParameters(conductance = Quantity(2.5, WATT_PER_KELVIN)),
            blastRadius = 1.2
        )

        val plusDir = Base6Direction3d.Front
        val minusDir = Base6Direction3d.Back

        CellFactory {
            PolarBatteryCell(
                it, model, INITIAL_CHARGE, directionPoleMapPlanar(plusDir, minusDir), ElectricalSize.Standard
            )
        }
    }

    val GRID_LEAD_ACID_BATTERY_CELL_12V_80Wh = cellMemoize("lead_acid_battery_12v_80wh") {
        val model = BatteryModel(
            chemistry = BatteryChemistries.blockLeadAcid(leadAcidPotential),
            cellCount = 6,
            capacity = Quantity(6.7, AMPERE_HOUR),
            thermal = ThermalMassDefinition(
                BatteryMaterials.LEAD_ACID_BATTERY,
                mass = Quantity(2.6, KILOGRAM)
            ),
            leakage = ConnectionParameters(conductance = Quantity(0.5, WATT_PER_KELVIN)),
            blastRadius = 0.6
        )

        CellFactory {
            TerminalBatteryCell(it, model, INITIAL_CHARGE)
        }
    }

    val BATTERY_PART_12V = partImmediateBB("lead_acid_battery_12v", 6.0, 7.0, 10.0) {
        BatteryPart(it, LEAD_ACID_BATTERY_CELL_12V_840Wh.get())
    }

    val BATTERY_SPEC_12V = specImmediateBB("micro_grid_lead_acid_battery_12v", FlwModels.SPEC_LEAD_ACID_BATTERY, 1.5, 1.85, 3.0) {
        BatterySpec(it, GRID_LEAD_ACID_BATTERY_CELL_12V_80Wh.get(),
            7.5125, 1.6938, 6.6875, 0.15, 0.15, 0.225,
            8.3375,1.6938,6.6875, 0.15, 0.15,0.225
        )
    }
}
