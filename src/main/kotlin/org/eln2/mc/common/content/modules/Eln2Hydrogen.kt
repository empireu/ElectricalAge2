package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.FuelCellBlock
import org.eln2.mc.common.content.FuelCellBlockEntity
import org.eln2.mc.common.content.FuelCellBlockEntityVisual
import org.eln2.mc.common.content.FuelCellCell
import org.eln2.mc.common.content.FuelCellOptions
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.processing.PressureElectrolyzerBlock
import org.eln2.mc.common.content.processing.PressureElectrolyzerBlockEntity
import org.eln2.mc.common.content.processing.PressureElectrolyzerBlockEntityVisual
import org.eln2.mc.common.content.processing.PressureElectrolyzerOptions
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar

object Eln2Hydrogen : ContentModule() {
    private const val HYDROGEN_ENERGY = 50.0
    private const val HYDROGEN_PER_WATER = 200.0

    //#region Pressure Electrolyzer

    val PRESSURE_ELECTROLYZER_SOUND = soundEventVariableRange("pressure_electrolyzer")

    val PRESSURE_ELECTROLYZER_OPTIONS = PressureElectrolyzerOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(20.0, KILO * WATT),
            inputResistance = Quantity(0.02, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(2.5, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        energyPerHydrogen = Quantity(HYDROGEN_ENERGY, JOULE),
        pressureShare = 0.0087,
        hydrogenPerWater = HYDROGEN_PER_WATER,
        oxygenPerHydrogen = 0.5
    )

    val PRESSURE_ELECTROLYZER_CELL = cellMemoize("pressure_electrolyzer") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ContinuousLoadCell(it, electricalMap, signalMap, PRESSURE_ELECTROLYZER_OPTIONS.load)
        }
    }

    val PRESSURE_ELECTROLYZER_BLOCK = blockAndItem("pressure_electrolyzer", ::PressureElectrolyzerBlock)
        .withSelfDrop()

    val PRESSURE_ELECTROLYZER_BLOCK_ENTITY = blockEntityOnly(
        "pressure_electrolyzer", PRESSURE_ELECTROLYZER_BLOCK, ::PressureElectrolyzerBlockEntity
    )

    //#endregion

    //#region Fuel Cells

    val FUEL_CELL_SOUND = soundEventVariableRange("fuel_cell")

    private val FUEL_CELL_THERMAL_DEFINITION = ThermalMassDefinition(
        ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
        mass = Quantity(60.0, KILOGRAM)
    )

    val HYDROGEN_FUEL_CELL_OPTIONS = FuelCellOptions(
        fuelSupplier = { Eln2ForgeFluids.HYDROGEN.source.get() },
        fuelEnergy = Quantity(HYDROGEN_ENERGY, JOULE),
        waterPerFuel = 1.0 / HYDROGEN_PER_WATER,
        fuelCapacity = 4000.0,
        openPotential = Quantity(70.0, VOLT),
        thermoneutralPotential = Quantity(87.5, VOLT),
        resistance = Quantity(0.106, OHM),
        ratedCurrent = Quantity(208.0, AMPERE),
        maxCurrent = Quantity(230.0, AMPERE),
        breakdownPotential = Quantity(600.0, VOLT),
        throttleTemperature = Quantity(90.0, CELSIUS),
        shutdownTemperature = Quantity(110.0, CELSIUS),
        breakdownTemperature = Quantity(180.0, CELSIUS),
        thermalDefinition = FUEL_CELL_THERMAL_DEFINITION,
        leakage = ConnectionParameters(conductance = Quantity(8.0, WATT_PER_KELVIN))
    )

    val METHANOL_FUEL_CELL_OPTIONS = FuelCellOptions(
        fuelSupplier = { Eln2ForgeFluids.METHANOL.source.get() },
        fuelEnergy = Quantity(15.0, KILO * JOULE),
        waterPerFuel = 0.9,
        fuelCapacity = 1000.0,
        openPotential = Quantity(78.0, VOLT),
        thermoneutralPotential = Quantity(150.0, VOLT),
        resistance = Quantity(0.71, OHM),
        ratedCurrent = Quantity(42.0, AMPERE),
        maxCurrent = Quantity(48.0, AMPERE),
        breakdownPotential = Quantity(600.0, VOLT),
        throttleTemperature = Quantity(90.0, CELSIUS),
        shutdownTemperature = Quantity(110.0, CELSIUS),
        breakdownTemperature = Quantity(180.0, CELSIUS),
        thermalDefinition = FUEL_CELL_THERMAL_DEFINITION,
        leakage = ConnectionParameters(conductance = Quantity(8.0, WATT_PER_KELVIN))
    )

    private fun fuelCell(name: String, options: FuelCellOptions) = cellMemoize(name) {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val thermalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            FuelCellCell(it, electricalMap, thermalMap, options)
        }
    }

    val HYDROGEN_FUEL_CELL_CELL = fuelCell("hydrogen_fuel_cell", HYDROGEN_FUEL_CELL_OPTIONS)

    val HYDROGEN_FUEL_CELL_BLOCK = blockAndItem("hydrogen_fuel_cell") {
        FuelCellBlock(HYDROGEN_FUEL_CELL_OPTIONS) { HYDROGEN_FUEL_CELL_CELL.get() }
    }.withSelfDrop()

    val HYDROGEN_FUEL_CELL_BLOCK_ENTITY = blockEntityOnly(
        "hydrogen_fuel_cell", HYDROGEN_FUEL_CELL_BLOCK, ::FuelCellBlockEntity
    )

    val METHANOL_FUEL_CELL_CELL = fuelCell("methanol_fuel_cell", METHANOL_FUEL_CELL_OPTIONS)

    val METHANOL_FUEL_CELL_BLOCK = blockAndItem("methanol_fuel_cell") {
        FuelCellBlock(METHANOL_FUEL_CELL_OPTIONS) { METHANOL_FUEL_CELL_CELL.get() }
    }.withSelfDrop()

    val METHANOL_FUEL_CELL_BLOCK_ENTITY = blockEntityOnly(
        "methanol_fuel_cell", METHANOL_FUEL_CELL_BLOCK, ::FuelCellBlockEntity
    )

    //#endregion

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            PRESSURE_ELECTROLYZER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PressureElectrolyzerBlockEntityVisual) { true }
        )

        fun fuelCell(
            type: RegistryObject<BlockEntityType<FuelCellBlockEntity>>,
            body: PartialModel,
            fan: PartialModel
        ) = VisualizerRegistry.setVisualizer(
            type.get(),
            SimpleBlockEntityVisualizer({ context, cell, partialTick ->
                FuelCellBlockEntityVisual(context, cell, partialTick, body, fan)
            }) { true }
        )

        fuelCell(
            HYDROGEN_FUEL_CELL_BLOCK_ENTITY, FlwModels.HYDROGEN_FUEL_CELL_BODY, FlwModels.HYDROGEN_FUEL_CELL_FAN
        )
        fuelCell(
            METHANOL_FUEL_CELL_BLOCK_ENTITY, FlwModels.METHANOL_FUEL_CELL_BODY, FlwModels.METHANOL_FUEL_CELL_FAN
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        listOf(
            PRESSURE_ELECTROLYZER_BLOCK_ENTITY, HYDROGEN_FUEL_CELL_BLOCK_ENTITY, METHANOL_FUEL_CELL_BLOCK_ENTITY
        ).forEach {
            event.registerBlockEntityRenderer(it.get(), DummyBlockEntityRendererProvider())
        }
    }
}
