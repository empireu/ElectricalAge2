@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT_PER_KELVIN
import org.ageseries.libage.data.WATT_PER_METER_KELVIN
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.ThermalTint
import org.eln2.mc.common.LightFieldPrimitives
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.cells.foundation.RadiantBodyEmissionDescription
import org.eln2.mc.common.cells.foundation.ThermalSize
import org.eln2.mc.common.content.ElectricalWireBuilder
import org.eln2.mc.common.content.HeatValveCell
import org.eln2.mc.common.content.HeatValveOptions
import org.eln2.mc.common.content.HeatValvePart
import org.eln2.mc.common.content.RadiatorPart
import org.eln2.mc.common.content.ThermalConduitBlock
import org.eln2.mc.common.content.ThermalConduitCell
import org.eln2.mc.common.content.ThermalJointBlockEntity
import org.eln2.mc.common.content.ThermalJointBlockItem
import org.eln2.mc.common.content.ThermalRadiatorBlock
import org.eln2.mc.common.content.ThermalRadiatorBlockEntity
import org.eln2.mc.common.content.ThermalRadiatorBlockEntityVisual
import org.eln2.mc.common.content.ThermalWireBuilder
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.WireRenderModel
import org.eln2.mc.common.content.WireThermalProperties
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.parts.PartRegistry.partImmediateBB
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar

object Eln2Wires : ContentModule() {
    val UNINSULATED_WIRE_LIGHT_FIELD = LightFieldPrimitives.sourceOnlyStart(15)

    val STANDARD_UNINSULATED_COPPER_THERMAL_WIRE = ThermalWireBuilder("standard_uninsulated_copper_thermal_wire").applyAndRegister {
        temperatureThreshold = Quantity(800.0, CELSIUS)

        material = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial.copy(
                label = "Copper Thermal Conductor",
                thermalConductivity = Quantity(3500.0, WATT_PER_METER_KELVIN),
            )
        )

        leakageParameters = ConnectionParameters.DEFAULT.copy(
            conductance = Quantity(0.05, WATT_PER_KELVIN)
        )

        radiantDescription = RadiantBodyEmissionDescription(
            UNINSULATED_WIRE_LIGHT_FIELD
        )

        renderer {
            WireRenderModel(
                FlwModels.UNINSULATED_THERMAL_WIRE_HUB,
                FlwModels.UNINSULATED_THERMAL_WIRE_CONNECTION,
                ThermalTint.DEFAULT
            )
        }
    }

    val STANDARD_INSULATED_COPPER_THERMAL_WIRE = ThermalWireBuilder("standard_insulated_copper_thermal_wire").applyAndRegister {
        isIncandescent = false

        temperatureThreshold = Quantity(700.0, CELSIUS)

        material = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial.copy(
                label = "Copper Thermal Conductor",
                thermalConductivity = Quantity(3500.0, WATT_PER_METER_KELVIN),
            )
        )

        leakageParameters = ConnectionParameters.DEFAULT.copy(
            conductance = Quantity(0.01, WATT_PER_KELVIN) // Asbestos insulation
        )

        renderer {
            WireRenderModel(
                FlwModels.INSULATED_THERMAL_WIRE_HUB,
                FlwModels.INSULATED_THERMAL_WIRE_CONNECTION,
                ThermalTint.DEFAULT
            )
        }
    }

    private fun ElectricalWireBuilder.insulatedCopper(maximumTemperature: Double, maximumPotential: Double) {
        isIncandescent = false

        temperatureThreshold = Quantity(maximumTemperature, CELSIUS)

        material = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial.copy(
                label = "Copper Electrical Conductor",
                thermalConductivity = Quantity(3500.0, WATT_PER_METER_KELVIN),
            )
        )

        leakageParameters = ConnectionParameters.DEFAULT.copy(
            conductance = Quantity(0.08, WATT_PER_KELVIN) // Insulation
        )

        resistance = 1.71e-4
        breakdownPotential = maximumPotential
    }

    val STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE = ElectricalWireBuilder("standard_insulated_copper_electrical_wire").applyAndRegister {
        insulatedCopper(maximumTemperature = 150.0, maximumPotential = 800.0)

        renderer {
            WireRenderModel(
                FlwModels.ELECTRICAL_WIRE_HUB,
                FlwModels.ELECTRICAL_WIRE_CONNECTION
            )
        }
    }

    val SILICONE_INSULATED_COPPER_ELECTRICAL_WIRE = ElectricalWireBuilder("silicone_insulated_copper_electrical_wire").applyAndRegister {
        insulatedCopper(maximumTemperature = 250.0, maximumPotential = 1500.0)

        renderer {
            WireRenderModel(
                FlwModels.SILICONE_ELECTRICAL_WIRE_HUB,
                FlwModels.SILICONE_ELECTRICAL_WIRE_CONNECTION
            )
        }
    }

    val SIGNAL_WIRE = ElectricalWireBuilder("signal_wire").applyAndRegister {
        isIncandescent = false

        temperatureThreshold = Quantity(133.0, CELSIUS)
        material = ThermalMassDefinition(ChemicalElement.Copper.asMaterial)
        leakageParameters = ConnectionParameters.DEFAULT.copy(conductance = Quantity(0.001, WATT_PER_KELVIN))
        breakdownPotential = 150.0

        size = ElectricalSize.Signal
        hubSize = Vector3d(1.5, 0.625, 1.5) / 16.0
        connectionSize = Vector3d(0.6, 0.4, 7.25) / 16.0

        renderer {
            WireRenderModel(
                FlwModels.SIGNAL_WIRE_HUB,
                FlwModels.SIGNAL_WIRE_CONNECTION
            )
        }
    }

    val THERMAL_RADIATOR_CELL = cellMemoize("thermal_radiator") {
        val thermalProperties = WireThermalProperties(
            ThermalMassDefinition(
                ChemicalElement.Copper.asMaterial,
                mass = Quantity(50.0, KILOGRAM)
            ),
            Quantity(900.0, CELSIUS),
            replicatesInternalTemperature = true,
            replicatesExternalTemperature = true,
            null, // TODO maybe it does radiate?
            leakageParameters = ConnectionParameters(
                conductance = Quantity(25.0, WATT_PER_KELVIN),
                area = 5.0
            )
        )

        CellFactory {
            ThermalWireCell(
                it,
                Double.POSITIVE_INFINITY,
                ThermalSize.Any,
                thermalProperties
            )
        }
    }

    val THERMAL_RADIATOR_PART = partImmediateBB("thermal_radiator", 16.0, 3.0, 16.0, ::RadiatorPart)

    val HEAT_VALVE_OPTIONS = HeatValveOptions(
        conductance = Quantity(3500.0, WATT_PER_KELVIN),
        halfDefinition = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial.copy(
                label = "Copper Thermal Conductor",
                thermalConductivity = Quantity(3500.0, WATT_PER_METER_KELVIN),
            ),
            mass = Quantity(5.0, KILOGRAM)
        ),
        halfLeakage = ConnectionParameters.DEFAULT.copy(conductance = Quantity(0.05, WATT_PER_KELVIN)),
        breakdownTemperature = Quantity(800.0, CELSIUS)
    )

    val HEAT_VALVE_SIGNAL_DIRECTION = Base6Direction3d.Right

    val HEAT_VALVE_CONNECTION_MODELS = mapOf(
        HEAT_VALVE_SIGNAL_DIRECTION to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val HEAT_VALVE_CELL = cellMemoize("heat_valve") {
        val thermalMap = directionPoleMapPlanar(Base6Direction3d.Back, Base6Direction3d.Front)
        val signalMap = monopolarMapPlanar(HEAT_VALVE_SIGNAL_DIRECTION)

        CellFactory {
            HeatValveCell(it, thermalMap, signalMap, HEAT_VALVE_OPTIONS)
        }
    }

    val HEAT_VALVE_PART = partImmediateBB("heat_valve", 10.0, 11.0, 16.0) {
        HeatValvePart(it, HEAT_VALVE_CELL)
    }

    val THERMAL_CONDUIT_BLOCK_CELL = cellMemoize("thermal_conduit_block") {
        val thermalProperties = WireThermalProperties(
            ThermalMassDefinition(
                ChemicalElement.Copper.asMaterial.copy(
                    label = "Copper Thermal Conductor",
                    thermalConductivity = Quantity(3500.0, WATT_PER_METER_KELVIN)
                )
            ),
            Quantity(800.0, CELSIUS),
            replicatesInternalTemperature = false,
            replicatesExternalTemperature = false,
            null,
            leakageParameters = ConnectionParameters.DEFAULT.copy(conductance = Quantity(0.05, WATT_PER_KELVIN))
        )

        CellFactory {
            ThermalConduitCell(it, thermalProperties)
        }
    }

    val THERMAL_CONDUIT_BLOCK = blockAndItem("thermal_conduit_block", ::ThermalJointBlockItem, ::ThermalConduitBlock)
        .withSelfDrop()

    val THERMAL_CONDUIT_BLOCK_ENTITY: RegistryObject<BlockEntityType<ThermalJointBlockEntity>> = blockEntityOnly(
        "thermal_conduit_block",
        THERMAL_CONDUIT_BLOCK,
        ::createThermalConduitBlockEntity
    )

    private fun createThermalConduitBlockEntity(pos: BlockPos, state: BlockState) =
        ThermalJointBlockEntity(pos, state, THERMAL_CONDUIT_BLOCK_ENTITY.get())

    val THERMAL_RADIATOR_BLOCK_CELL = cellMemoize("thermal_radiator_block") {
        val thermalProperties = WireThermalProperties(
            ThermalMassDefinition(
                ChemicalElement.Copper.asMaterial,
                mass = Quantity(200.0, KILOGRAM)
            ),
            Quantity(900.0, CELSIUS),
            replicatesInternalTemperature = true,
            replicatesExternalTemperature = false,
            null,
            leakageParameters = ConnectionParameters(
                conductance = Quantity(100.0, WATT_PER_KELVIN),
                area = 20.0
            )
        )

        CellFactory {
            ThermalConduitCell(it, thermalProperties)
        }
    }

    val THERMAL_RADIATOR_BLOCK = blockAndItem("thermal_radiator_block", ::ThermalJointBlockItem, ::ThermalRadiatorBlock)
        .withSelfDrop()

    val THERMAL_RADIATOR_BLOCK_ENTITY = blockEntityOnly(
        "thermal_radiator_block",
        THERMAL_RADIATOR_BLOCK,
        ::ThermalRadiatorBlockEntity
    )

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            THERMAL_RADIATOR_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::ThermalRadiatorBlockEntityVisual) { false }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            THERMAL_RADIATOR_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider(true)
        )
    }
}
