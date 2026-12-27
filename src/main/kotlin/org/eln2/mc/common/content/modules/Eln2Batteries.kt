@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.Datasets
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicPartVisual
import org.eln2.mc.client.render.foundation.BasicSpecVisual
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setSpecVisualizer
import org.eln2.mc.client.screens.BatteryControllerScreen
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.battery.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.parts.PartRegistry.partImmediateBB
import org.eln2.mc.common.specs.SpecRegistry.specImmediateBB
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar
import kotlin.math.PI

object Eln2Batteries : ContentModule() {
    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            INDUSTRIAL_BATTERY_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::IndustrialBatteryBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            BATTERY_CONTROLLER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::BatteryControllerBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            INDUSTRIAL_BATTERY_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            BATTERY_CONTROLLER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )
    }

    override fun setupScreens() {
        MenuScreens.register(BATTERY_CONTROLLER_MENU.get(), ::BatteryControllerScreen)
    }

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

    //#region Industrial Battery

    val INDUSTRIAL_BATTERY_MODEL = BatteryModel(
        chemistry = BatteryChemistries.tubularLeadAcid(leadAcidPotential),
        cellCount = 24,
        capacity = Quantity(225.0, AMPERE_HOUR),
        thermal = ThermalMassDefinition(
            BatteryMaterials.LEAD_ACID_BATTERY,
            mass = Quantity(425.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(40.0, WATT_PER_KELVIN)),
        blastRadius = 2.5
    )

    val INDUSTRIAL_BATTERY_CELL = cellMemoize("industrial_battery") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Front, Base6Direction3d.Back)

        CellFactory {
            IndustrialBatteryCell(
                it, INDUSTRIAL_BATTERY_MODEL, INITIAL_CHARGE, electricalMap, ElectricalSize.Standard
            )
        }
    }

    val INDUSTRIAL_BATTERY_BLOCK = blockAndItem("industrial_battery", ::IndustrialBatteryBlock).withSelfDrop()

    val INDUSTRIAL_BATTERY_BLOCK_ENTITY = blockEntityOnly(
        "industrial_battery", INDUSTRIAL_BATTERY_BLOCK, ::IndustrialBatteryBlockEntity
    )

    //#endregion

    //#region Battery Controllers

    private const val CONTROLLER_BUS_CHARGE_POTENTIAL = 236.0
    private const val CONTROLLER_BUS_DISCHARGE_POTENTIAL = 232.0
    private const val CONTROLLER_DEFAULT_CELLS = 120

    private fun batteryControllerOptions(
        rating: BatteryRegulatorRating,
        mass: Double,
        leakage: Double
    ) = BatteryControllerOptions(
        rating = rating,
        defaultSettings = BatteryPreset.TubularLeadAcid.apply(
            CONTROLLER_DEFAULT_CELLS,
            INDUSTRIAL_BATTERY_MODEL.capacity .. AMPERE_HOUR,
            BatterySettings.forBus(CONTROLLER_BUS_CHARGE_POTENTIAL, CONTROLLER_BUS_DISCHARGE_POTENTIAL)
        ),
        thermal = ThermalMassDefinition(ChemicalElement.Copper.asMaterial, mass = Quantity(mass, KILOGRAM)),
        leakage = ConnectionParameters(conductance = Quantity(leakage, WATT_PER_KELVIN)),
        deratingTemperature = Quantity(90.0, CELSIUS),
        shutdownTemperature = Quantity(110.0, CELSIUS),
        breakdownPotential = Quantity(600.0, VOLT)
    )

    private fun batteryControllerCell(name: String, options: BatteryControllerOptions) = cellMemoize(name) {
        val signalInputMap = monopolarMapPlanar(Base6Direction3d.Left)
        val signalOutputMap = monopolarMapPlanar(Base6Direction3d.Right)

        CellFactory {
            BatteryControllerCell(it, signalInputMap, signalOutputMap, options)
        }
    }

    val PRIMITIVE_BATTERY_CONTROLLER_OPTIONS = batteryControllerOptions(
        BatteryRegulatorRating(
            power = 10e3,
            efficiency = 0.85,
            maxCurrent = 50.0,
            maxPotential = 400.0,
            portResistance = 0.115,
            linkCapacity = 2e3
        ),
        mass = 40.0,
        leakage = 30.0
    )

    val BATTERY_CONTROLLER_OPTIONS = batteryControllerOptions(
        BatteryRegulatorRating(
            power = 50e3,
            efficiency = 0.95,
            maxCurrent = 250.0,
            maxPotential = 400.0,
            portResistance = 0.023,
            linkCapacity = 10e3
        ),
        mass = 60.0,
        leakage = 45.0
    )

    val PRIMITIVE_BATTERY_CONTROLLER_CELL = batteryControllerCell(
        "primitive_battery_controller", PRIMITIVE_BATTERY_CONTROLLER_OPTIONS
    )

    val BATTERY_CONTROLLER_CELL = batteryControllerCell("battery_controller", BATTERY_CONTROLLER_OPTIONS)

    val PRIMITIVE_BATTERY_CONTROLLER_VARIANT = BatteryControllerVariant(
        PRIMITIVE_BATTERY_CONTROLLER_OPTIONS,
        { PRIMITIVE_BATTERY_CONTROLLER_CELL.get() }
    ) {
        BatteryControllerModels(
            FlwModels.PRIMITIVE_BATTERY_CONTROLLER_BODY,
            FlwModels.PRIMITIVE_BATTERY_CONTROLLER_GLOW,
            FlwModels.PRIMITIVE_BATTERY_CONTROLLER_GLASS
        )
    }

    val BATTERY_CONTROLLER_VARIANT = BatteryControllerVariant(
        BATTERY_CONTROLLER_OPTIONS,
        { BATTERY_CONTROLLER_CELL.get() }
    ) {
        BatteryControllerModels(FlwModels.BATTERY_CONTROLLER_BODY, FlwModels.BATTERY_CONTROLLER_GLOW)
    }

    val PRIMITIVE_BATTERY_CONTROLLER_BLOCK = blockAndItem("primitive_battery_controller") {
        BatteryControllerBlock(PRIMITIVE_BATTERY_CONTROLLER_VARIANT)
    }.withSelfDrop()

    val BATTERY_CONTROLLER_BLOCK = blockAndItem("battery_controller") {
        BatteryControllerBlock(BATTERY_CONTROLLER_VARIANT)
    }.withSelfDrop()

    val BATTERY_CONTROLLER_BLOCK_ENTITY = blockEntityOnly(
        "battery_controller",
        ::BatteryControllerBlockEntity,
        { PRIMITIVE_BATTERY_CONTROLLER_BLOCK.get() },
        { BATTERY_CONTROLLER_BLOCK.get() }
    )

    val BATTERY_CONTROLLER_MENU = menu("battery_controller", BatteryControllerMenu::read)

    //#endregion
}
