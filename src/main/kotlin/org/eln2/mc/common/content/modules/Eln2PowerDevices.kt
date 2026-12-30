@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.AMPERE
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.FARAD
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KILO
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.KILOGRAM_METER2
import org.ageseries.libage.data.MEGA
import org.ageseries.libage.data.METER
import org.ageseries.libage.data.NEWTON_METER
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.REVOLUTION_PER_SECOND
import org.ageseries.libage.data.SECOND
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalSimulation
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.MODID
import org.eln2.mc.MonopoleMap
import org.eln2.mc.NodeFrictionDescription
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.monopolarMapPlanar
import org.eln2.mc.client.render.foundation.BasicSpecVisual
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setSpecVisualizer
import org.eln2.mc.client.render.foundation.TestBlockEntityVisual
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.AirStreamOptions
import org.eln2.mc.common.content.ChargeableLoadOptions
import org.eln2.mc.common.content.CoolingFanBlock
import org.eln2.mc.common.content.CoolingFanBlockEntity
import org.eln2.mc.common.content.CoolingFanBlockEntityVisual
import org.eln2.mc.common.content.CoolingFanCell
import org.eln2.mc.common.content.CoolingFanOptions
import org.eln2.mc.common.content.KineticCoolingFanBlock
import org.eln2.mc.common.content.KineticCoolingFanBlockEntity
import org.eln2.mc.common.content.KineticCoolingFanBlockEntityVisual
import org.eln2.mc.common.content.KineticCoolingFanCell
import org.eln2.mc.common.content.KineticCoolingFanOptions
import org.eln2.mc.common.content.DcToDcConverterModel
import org.eln2.mc.common.content.DcToDcConverterSpec
import org.eln2.mc.common.content.GridConverterBlock
import org.eln2.mc.common.content.GridConverterBlockEntity
import org.eln2.mc.common.content.GridConverterBlockEntityVisual
import org.eln2.mc.common.content.GridConverterCell
import org.eln2.mc.common.content.GridConverterOptions
import org.eln2.mc.common.content.GridConverterPortRating
import org.eln2.mc.common.content.GridConverterRating
import org.eln2.mc.common.content.GridSwitchBlock
import org.eln2.mc.common.content.GridSwitchBlockEntity
import org.eln2.mc.common.content.GridSwitchBlockEntityVisual
import org.eln2.mc.common.content.GridSwitchCell
import org.eln2.mc.common.content.GridSwitchOptions
import org.eln2.mc.common.content.HighPowerConverterBlock
import org.eln2.mc.common.content.HighPowerConverterBlockEntity
import org.eln2.mc.common.content.HighPowerConverterBlockEntityVisual
import org.eln2.mc.common.content.PrimitivePowerConverterBlock
import org.eln2.mc.common.content.PrimitivePowerConverterBlockEntity
import org.eln2.mc.common.content.PrimitiveRfExporterBlockEntity
import org.eln2.mc.common.content.PrimitiveRfExporterBlockEntityVisual
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.RfExporterBlock
import org.eln2.mc.common.content.RfExporterBlockEntity
import org.eln2.mc.common.content.RfExporterBlockEntityVisual
import org.eln2.mc.common.content.RfExporterCell
import org.eln2.mc.common.content.RfExporterOptions
import org.eln2.mc.common.content.SuctionCollectorBlock
import org.eln2.mc.common.content.SuctionCollectorBlockEntity
import org.eln2.mc.common.content.SuctionCollectorBlockEntityVisual
import org.eln2.mc.common.content.SuctionCollectorCell
import org.eln2.mc.common.content.SuctionCollectorOptions
import org.eln2.mc.common.content.SwitchArcOptions
import org.eln2.mc.common.content.TerminalDcToDcConverterCell
import org.eln2.mc.common.content.TeslaCoilBlock
import org.eln2.mc.common.content.TeslaCoilBlockEntity
import org.eln2.mc.common.content.TeslaCoilBlockEntityVisual
import org.eln2.mc.common.content.TeslaCoilCell
import org.eln2.mc.common.content.TeslaCoilOptions
import org.eln2.mc.common.content.TransporterBlock
import org.eln2.mc.common.content.TransporterBlockEntity
import org.eln2.mc.common.content.TransporterBlockEntityVisual
import org.eln2.mc.common.content.TransporterCardItem
import org.eln2.mc.common.content.TransporterCell
import org.eln2.mc.common.content.TransporterOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.extensions.transformFacingBlock
import org.eln2.mc.common.specs.SpecRegistry.specImmediateBB

object Eln2PowerDevices : ContentModule() {
    override fun registerSpecVisualizers() {
        setSpecVisualizer<DcToDcConverterSpec>(Eln2PowerDevices.DC_TO_DC_CONVERTER_SPEC.spec.get()) { ctx, spec ->
            BasicSpecVisual(
                ctx, spec,
                FlwModels.SMALL_DC_TO_DC_CONVERTER
            )
        }
    }

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer({ ctx, blockEntity, partialTick ->
                TestBlockEntityVisual(ctx, blockEntity, partialTick, FlwModels.PRIMITIVE_DC_TO_DC_CONVERTER) { instance, renderer ->
                    instance.transformFacingBlock(renderer.visualPosition, blockEntity)
                }
            }) { true }
        )

        VisualizerRegistry.setVisualizer(
            HIGH_POWER_CONVERTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::HighPowerConverterBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            GRID_CONVERTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::GridConverterBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            GRID_SWITCH_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::GridSwitchBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            TESLA_COIL_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::TeslaCoilBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            COOLING_FAN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CoolingFanBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            KINETIC_COOLING_FAN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::KineticCoolingFanBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            SUCTION_COLLECTOR_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::SuctionCollectorBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            TRANSPORTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::TransporterBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            RF_EXPORTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::RfExporterBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            PRIMITIVE_RF_EXPORTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PrimitiveRfExporterBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            HIGH_POWER_CONVERTER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            GRID_CONVERTER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            GRID_SWITCH_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            TESLA_COIL_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            COOLING_FAN_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            KINETIC_COOLING_FAN_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            SUCTION_COLLECTOR_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            TRANSPORTER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            RF_EXPORTER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            PRIMITIVE_RF_EXPORTER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )
    }

    val TERMINAL_DC_TO_DC_CONVERTER_CELL_800W = cellMemoize("terminal_dc_to_dc_converter_800w") {
        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(1.0, KILOGRAM)
        )

        val environmentParameters = ConnectionParameters(
            conductance = Quantity(2.5)
        )

        val model = DcToDcConverterModel(
            Quantity(800.0, WATT),
            0.8,
            2.5,
            Quantity(800.0, VOLT),
            Quantity(5.0, VOLT),
            Quantity(0.0006571, OHM),
            Quantity(0.1027, FARAD),
            Quantity(0.0001167, OHM),
            Quantity(0.000891, OHM)
        )

        CellFactory {
            TerminalDcToDcConverterCell(it, thermalDef, environmentParameters, model)
        }
    }

    val DC_TO_DC_CONVERTER_SPEC = specImmediateBB(
        "micro_grid_dc_to_dc_converter_800w",
        FlwModels.SMALL_DC_TO_DC_CONVERTER,
        9.8, 2.625, 4.85,
        ::DcToDcConverterSpec
    )

    val PRIMITIVE_DC_TO_DC_CONVERTER_CELL_5KW = cellMemoize("primitive_dc_to_dc_converter_5kw") {
        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(8.0, KILOGRAM)
        )

        val environmentParameters = ConnectionParameters(
            conductance = Quantity(30.0),
            distance = Quantity(0.0)
        )

        val model = DcToDcConverterModel(
            Quantity(5000.0, WATT),
            0.7,
            1.5,
            Quantity(300.0, VOLT),
            Quantity(5.0, VOLT),
            Quantity(0.0075, OHM),
            Quantity(0.25, FARAD),
            Quantity(0.01, OHM),
            Quantity(0.0075, OHM),
            Quantity(600.0, VOLT)
        )

        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

        CellFactory {
            TerminalDcToDcConverterCell(it, thermalDef, environmentParameters, model, signalMap)
        }
    }

    val PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK = blockAndItem("primitive_dc_to_dc_converter", ::PrimitivePowerConverterBlock)
        .withSelfDrop()

    val PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK_ENTITY = blockEntityOnly(
        "primitive_dc_to_dc_converter",
        PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK.block,
        ::PrimitivePowerConverterBlockEntity
    )

    val POWER_ELECTROMAGNETIC_SOUND = soundEventVariableRange("power.electromagnetic")

    //#region High-Power Converter

    val HIGH_POWER_CONVERTER_MODEL = DcToDcConverterModel(
        powerRating = Quantity(50.0, KILO * WATT),
        eta = 0.95,
        energyK = 2.5,
        potentialRating = Quantity(600.0, VOLT),
        minPotentialRating = Quantity(5.0, VOLT),
        inputSeriesResistance = Quantity(0.001, OHM),
        inputSmoothingCapacitance = Quantity(0.15, FARAD),
        inputEquivalentResistance = Quantity(0.1, OHM),
        outputSeriesResistance = Quantity(0.001, OHM),
        breakdownPotential = Quantity(800.0, VOLT),
        outputBlendRegion = 0.98
    )

    val HIGH_POWER_CONVERTER_CELL = cellMemoize("high_power_converter") {
        val thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(60.0, KILOGRAM)
        )

        val leakage = ConnectionParameters(
            conductance = Quantity(60.0),
            distance = Quantity(0.0)
        )

        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            TerminalDcToDcConverterCell(it, thermalDefinition, leakage, HIGH_POWER_CONVERTER_MODEL, signalMap)
        }
    }

    val HIGH_POWER_CONVERTER_BLOCK = blockOnly("high_power_converter", ::HighPowerConverterBlock).withSelfDrop()

    val HIGH_POWER_CONVERTER_BLOCK_ENTITY =
        blockEntityOnly("high_power_converter", HIGH_POWER_CONVERTER_BLOCK, ::HighPowerConverterBlockEntity)

    val HIGH_POWER_CONVERTER_DELEGATE_MAP = defineDelegateMap("high_power_converter") {
        delegate(1, 0, 0, AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0))
    }

    val HIGH_POWER_CONVERTER_BLOCK_ITEM = blockItemOnly("high_power_converter") {
        BigBlockItem(HIGH_POWER_CONVERTER_DELEGATE_MAP.value, HIGH_POWER_CONVERTER_BLOCK.get())
    }

    //#endregion

    //#region Grid Converter

    val GRID_CONVERTER_OPTIONS = GridConverterOptions(
        rating = GridConverterRating(
            power = 500e3,
            efficiency = 0.97,
            low = GridConverterPortRating(
                minPotential = 100.0,
                maxPotential = 800.0,
                defaultPotential = 240.0,
                seriesResistance = 0.3e-3,
                capacitance = 0.6,
                minEquivalentResistance = 0.1,
                characteristicResistance = 1.0
            ),
            high = GridConverterPortRating(
                minPotential = 1000.0,
                maxPotential = 10000.0,
                defaultPotential = 10000.0,
                seriesResistance = 0.2,
                capacitance = 1e-3,
                minEquivalentResistance = 1.0,
                characteristicResistance = 10.0
            )
        ),
        lowBreakdownPotential = Quantity(1000.0, VOLT),
        highBreakdownPotential = Quantity(12.0, KILO * VOLT),
        limitingTemperature = Quantity(110.0, CELSIUS),
        maxTemperature = Quantity(130.0, CELSIUS),
        thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(400.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(
            conductance = Quantity(250.0),
            distance = Quantity(0.0)
        )
    )

    val GRID_CONVERTER_CELL = cellMemoize("grid_converter") {
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            GridConverterCell(it, signalMap, GRID_CONVERTER_OPTIONS)
        }
    }

    val GRID_CONVERTER_BLOCK = blockOnly("grid_converter", ::GridConverterBlock).withSelfDrop()

    val GRID_CONVERTER_BLOCK_ENTITY =
        blockEntityOnly("grid_converter", GRID_CONVERTER_BLOCK, ::GridConverterBlockEntity)

    val GRID_CONVERTER_DELEGATE_MAP = defineDelegateMap("grid_converter") {
        delegate(1, 0, 0, AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0))
        delegate(0, 0, -1, AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0))
        delegate(1, 0, -1, AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0))

        delegate(
            0, 1, 0,
            AABB(0.1, 0.0, 0.18, 1.0, 0.13, 0.82),
            AABB(0.15, 0.13, 0.28, 0.55, 1.0, 0.72),
            AABB(0.8, 0.13, 0.28, 1.0, 1.0, 0.72),
            AABB(0.06, 0.0, 0.87, 1.0, 0.5, 0.94)
        )

        delegate(
            1, 1, 0,
            AABB(0.0, 0.0, 0.18, 0.9, 0.13, 0.82),
            AABB(0.45, 0.13, 0.28, 0.85, 1.0, 0.72),
            AABB(0.0, 0.13, 0.28, 0.2, 1.0, 0.72),
            AABB(0.0, 0.0, 0.87, 0.94, 0.5, 0.94)
        )

        delegate(0, 1, -1, AABB(0.07, 0.0, 0.0, 1.0, 1.0, 0.88))
        delegate(1, 1, -1, AABB(0.0, 0.0, 0.0, 0.93, 1.0, 0.88))

        delegate(
            0, 2, 0,
            AABB(0.24, 0.0, 0.38, 0.46, 0.46, 0.62),
            AABB(0.88, 0.0, 0.38, 1.0, 0.46, 0.62),
            AABB(0.27, 0.46, 0.46, 1.0, 0.53, 0.54)
        )

        delegate(
            1, 2, 0,
            AABB(0.54, 0.0, 0.38, 0.76, 0.46, 0.62),
            AABB(0.0, 0.0, 0.38, 0.12, 0.46, 0.62),
            AABB(0.0, 0.46, 0.46, 0.73, 0.53, 0.54)
        )

        delegate(
            0, 2, -1,
            AABB(0.13, 0.0, 0.07, 1.0, 0.09, 0.93),
            AABB(0.28, 0.09, 0.28, 0.72, 1.0, 0.72),
            AABB(0.76, 0.09, 0.13, 1.0, 0.5, 0.45)
        )

        delegate(
            1, 2, -1,
            AABB(0.0, 0.0, 0.07, 0.87, 0.09, 0.93),
            AABB(0.28, 0.09, 0.28, 0.72, 1.0, 0.72),
            AABB(0.0, 0.09, 0.13, 0.24, 0.5, 0.45)
        )
    }

    val GRID_CONVERTER_BLOCK_ITEM = blockItemOnly("grid_converter") {
        BigBlockItem(GRID_CONVERTER_DELEGATE_MAP.value, GRID_CONVERTER_BLOCK.get())
    }

    //#endregion

    //#region Grid Switch

    val GRID_SWITCH_OPTIONS = GridSwitchOptions(
        closedResistance = Quantity(1e-4, OHM),
        openResistance = Quantity(ElectricalSimulation.MAX_RESISTANCE, OHM),
        arc = SwitchArcOptions(
            electrodePotential = Quantity(40.0, VOLT),
            potentialPerMeter = Quantity(4.0, KILO * VOLT),
            growth = 1.0,
            maxLength = Quantity(4.0, METER),
            minCurrent = Quantity(0.5, AMPERE)
        ),
        contactHeatShare = 0.5,
        breakdownPotential = Quantity(12.0, KILO * VOLT),
        breakdownTemperature = Quantity(500.0, CELSIUS),
        thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial,
            mass = Quantity(10.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(
            conductance = Quantity(20.0),
            distance = Quantity(0.0)
        )
    )

    val GRID_SWITCH_CELL = cellMemoize("grid_switch") {
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            GridSwitchCell(it, signalMap, GRID_SWITCH_OPTIONS)
        }
    }

    val GRID_SWITCH_BLOCK = blockOnly("grid_switch", ::GridSwitchBlock).withSelfDrop()

    val GRID_SWITCH_BLOCK_ENTITY = blockEntityOnly("grid_switch", GRID_SWITCH_BLOCK, ::GridSwitchBlockEntity)

    val GRID_SWITCH_DELEGATE_MAP = defineDelegateMap("grid_switch") {
        delegate(
            1, 0, 0,
            AABB(0.0, 0.0, 0.06, 0.98, 0.13, 0.98),
            AABB(0.0, 0.13, 0.28, 0.95, 0.65, 0.72),
            AABB(0.0, 0.13, 0.56, 0.44, 0.83, 0.94)
        )

        delegate(
            0, 1, 0,
            AABB(0.14, 0.0, 0.3, 0.55, 0.56, 0.7),
            AABB(0.0, 0.56, 0.19, 1.0, 0.85, 0.66)
        )

        delegate(
            1, 1, 0,
            AABB(0.45, 0.0, 0.3, 0.86, 0.56, 0.7),
            AABB(0.0, 0.56, 0.19, 1.0, 0.85, 0.66)
        )

        delegate(0, 2, 0, AABB(0.1, 0.0, 0.2, 0.62, 0.85, 0.3))
        delegate(1, 2, 0, AABB(0.38, 0.0, 0.2, 0.9, 0.85, 0.3))
    }

    val GRID_SWITCH_BLOCK_ITEM = blockItemOnly("grid_switch") {
        BigBlockItem(GRID_SWITCH_DELEGATE_MAP.value, GRID_SWITCH_BLOCK.get())
    }

    //#endregion

    //#region Tesla Coil

    val TESLA_COIL_OPTIONS = TeslaCoilOptions(
        charge = ChargeableLoadOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(5.0, KILO * WATT),
                inputResistance = Quantity(0.1, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(8.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            capacity = Quantity(60.0, KILO * JOULE),
            leakage = Quantity(100.0, WATT)
        ),
        strikeEnergy = Quantity(10.0, KILO * JOULE),
        reach = 10.0,
        strikeInterval = 20,
        damage = 12.0,
        jumpReach = 4.0,
        maxJumps = 2,
        jumpDamageFactor = 0.6
    )

    val TESLA_COIL_CELL = cellMemoize("tesla_coil") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            TeslaCoilCell(it, electricalMap, signalMap, TESLA_COIL_OPTIONS)
        }
    }

    val TESLA_COIL_BLOCK = blockOnly("tesla_coil", ::TeslaCoilBlock).withSelfDrop()

    val TESLA_COIL_BLOCK_ENTITY = blockEntityOnly("tesla_coil", TESLA_COIL_BLOCK, ::TeslaCoilBlockEntity)

    val TESLA_COIL_DELEGATE_MAP = defineDelegateMap("tesla_coil") {
        delegate(0, 1, 0, AABB(0.25, 0.0, 0.25, 0.75, 1.0, 0.75))
        delegate(0, 2, 0, AABB(0.03, 0.0, 0.03, 0.97, 0.9, 0.97))
    }

    val TESLA_COIL_BLOCK_ITEM = blockItemOnly("tesla_coil") {
        BigBlockItem(TESLA_COIL_DELEGATE_MAP.value, TESLA_COIL_BLOCK.get())
    }

    val TESLA_COIL_STRIKE_SOUND = soundEventVariableRange("tesla_coil.strike")

    //#endregion

    //#region Cooling Fan

    private val FAN_STREAM_OPTIONS = AirStreamOptions(
        reach = 8,
        coolingReach = 5,
        coolingFactor = 6.0,
        push = 0.12
    )

    val COOLING_FAN_OPTIONS = CoolingFanOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(1.0, KILO * WATT),
            inputResistance = Quantity(0.2, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(40.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        stream = FAN_STREAM_OPTIONS,
        spinUpTime = Quantity(1.0, SECOND)
    )

    val COOLING_FAN_CELL = cellMemoize("cooling_fan") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            CoolingFanCell(it, electricalMap, signalMap, COOLING_FAN_OPTIONS)
        }
    }

    val COOLING_FAN_BLOCK = blockAndItem("cooling_fan", ::CoolingFanBlock).withSelfDrop()

    val COOLING_FAN_BLOCK_ENTITY = blockEntityOnly("cooling_fan", COOLING_FAN_BLOCK, ::CoolingFanBlockEntity)

    val KINETIC_COOLING_FAN_OPTIONS = KineticCoolingFanOptions(
        node = FrictionNodeDescription(
            Quantity(1.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.02,
                Quantity(0.2, NEWTON_METER),
                Quantity(0.3, NEWTON_METER)
            )
        ),
        stream = FAN_STREAM_OPTIONS,
        ratedAngularVelocity = Quantity(5.0, REVOLUTION_PER_SECOND),
        ratedPower = Quantity(1.0, KILO * WATT),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND)
    )

    val KINETIC_COOLING_FAN_CELL = cellMemoize("kinetic_cooling_fan") {
        val map = directionPoleMapPlanar(Base6Direction3d.Right, Base6Direction3d.Left)

        CellFactory {
            KineticCoolingFanCell(it, map, KINETIC_COOLING_FAN_OPTIONS)
        }
    }

    val KINETIC_COOLING_FAN_BLOCK = blockAndItem("kinetic_cooling_fan", ::KineticCoolingFanBlock).withSelfDrop()

    val KINETIC_COOLING_FAN_BLOCK_ENTITY = blockEntityOnly(
        "kinetic_cooling_fan", KINETIC_COOLING_FAN_BLOCK, ::KineticCoolingFanBlockEntity
    )

    //#endregion

    //#region Suction Collector

    val SUCTION_COLLECTOR_OPTIONS = SuctionCollectorOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(1.0, KILO * WATT),
            inputResistance = Quantity(0.2, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(40.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        reach = 8.0,
        pullSpeed = 0.35,
        spinUpTime = Quantity(1.0, SECOND)
    )

    val SUCTION_COLLECTOR_CELL = cellMemoize("suction_collector") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            SuctionCollectorCell(it, electricalMap, signalMap, SUCTION_COLLECTOR_OPTIONS)
        }
    }

    val SUCTION_COLLECTOR_BLOCK = blockAndItem("suction_collector", ::SuctionCollectorBlock).withSelfDrop()

    val SUCTION_COLLECTOR_BLOCK_ENTITY =
        blockEntityOnly("suction_collector", SUCTION_COLLECTOR_BLOCK, ::SuctionCollectorBlockEntity)

    //#endregion

    //#region Transporter

    val TRANSPORTER_OPTIONS = TransporterOptions(
        charge = ChargeableLoadOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(10.0, KILO * WATT),
                inputResistance = Quantity(0.05, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(4.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            capacity = Quantity(3.0, MEGA * JOULE),
            leakage = Quantity(200.0, WATT)
        ),
        baseEnergy = Quantity(100.0, KILO * JOULE),
        energyPerCubicMeter = Quantity(300.0, KILO * JOULE),
        energyPerMeter = Quantity(50.0, JOULE),
        dimensionDistance = 10000.0,
        receptionEnergy = Quantity(50.0, KILO * JOULE),
        duration = 60
    )

    val TRANSPORTER_CELL = cellMemoize("transporter") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            TransporterCell(it, electricalMap, signalMap, TRANSPORTER_OPTIONS)
        }
    }

    val TRANSPORTER_BLOCK = blockOnly("transporter", ::TransporterBlock).withSelfDrop()

    val TRANSPORTER_BLOCK_ENTITY = blockEntityOnly("transporter", TRANSPORTER_BLOCK, ::TransporterBlockEntity)

    val TRANSPORTER_DELEGATE_MAP = defineDelegateMap("transporter") {
        for (x in -1..1) {
            for (z in -3..-1) {
                delegate(x, 0, z, AABB(0.0, 0.0, 0.0, 1.0, TransporterBlockEntity.DECK_HEIGHT, 1.0))
            }
        }

        for (x in listOf(-1, 1)) {
            for (z in listOf(-3, -1)) {
                val lowX = if (x < 0) 0.0 else 0.62
                val lowZ = if (z == -3) 0.0 else 0.62

                delegate(x, 1, z, AABB(lowX, 0.0, lowZ, lowX + 0.38, 1.0, lowZ + 0.38))
                delegate(x, 2, z, AABB(lowX, 0.0, lowZ, lowX + 0.38, 0.95, lowZ + 0.38))
            }
        }
    }

    val TRANSPORTER_BLOCK_ITEM = blockItemOnly("transporter") {
        BigBlockItem(TRANSPORTER_DELEGATE_MAP.value, TRANSPORTER_BLOCK.get())
    }

    val TRANSPORTER_CARD = item("transporter_card", ::TransporterCardItem)

    val TRANSPORTER_START_SOUND = soundEventVariableRange("transporter.start")
    val TRANSPORTER_RELEASE_SOUND = soundEventVariableRange("transporter.release")

    //#endregion

    //#region RF Exporter

    val RF_EXPORTER_OPTIONS = RfExporterOptions(
        charge = ChargeableLoadOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(10.0, KILO * WATT),
                inputResistance = Quantity(0.05, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(4.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            capacity = Quantity(20.0, KILO * JOULE),
            leakage = Quantity(0.0, WATT)
        ),
        efficiency = 0.9
    )

    val RF_EXPORTER_CELL = cellMemoize("rf_exporter") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            RfExporterCell(it, electricalMap, signalMap, RF_EXPORTER_OPTIONS)
        }
    }

    val RF_EXPORTER_BLOCK = blockAndItem("rf_exporter", ::RfExporterBlock).withSelfDrop()

    val RF_EXPORTER_BLOCK_ENTITY = blockEntityOnly("rf_exporter", RF_EXPORTER_BLOCK, ::RfExporterBlockEntity)

    val PRIMITIVE_RF_EXPORTER_OPTIONS = RfExporterOptions(
        charge = ChargeableLoadOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(2.0, KILO * WATT),
                inputResistance = Quantity(0.05, OHM),
                inputCapacitance = Quantity(0.002, FARAD),
                minEquivalentResistance = Quantity(0.8, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            capacity = Quantity(4.0, KILO * JOULE),
            leakage = Quantity(0.0, WATT)
        ),
        efficiency = 0.75
    )

    val PRIMITIVE_RF_EXPORTER_CELL = cellMemoize("primitive_rf_exporter") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = MonopoleMap { _, _ -> false }

        CellFactory {
            RfExporterCell(it, electricalMap, signalMap, PRIMITIVE_RF_EXPORTER_OPTIONS)
        }
    }

    val PRIMITIVE_RF_EXPORTER_BLOCK = blockAndItem("primitive_rf_exporter") {
        RfExporterBlock(
            cellProviderSupplier = { PRIMITIVE_RF_EXPORTER_CELL.get() },
            blockEntityFactory = ::PrimitiveRfExporterBlockEntity,
            options = PRIMITIVE_RF_EXPORTER_OPTIONS,
            purposeTranslationKey = "tooltip.$MODID.primitive_rf_exporter.purpose"
        )
    }.withSelfDrop()

    val PRIMITIVE_RF_EXPORTER_BLOCK_ENTITY = blockEntityOnly(
        "primitive_rf_exporter",
        PRIMITIVE_RF_EXPORTER_BLOCK,
        ::PrimitiveRfExporterBlockEntity
    )

    //#endregion

    init {
        assignCategory(ItemCategory.Machines, TRANSPORTER_CARD)
    }
}
