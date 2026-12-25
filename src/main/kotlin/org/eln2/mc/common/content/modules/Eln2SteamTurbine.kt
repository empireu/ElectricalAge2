@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.MonopoleMap
import org.eln2.mc.NodeFrictionDescription
import org.eln2.mc.PoleMap
import org.eln2.mc.monopolarMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.KineticSize
import org.eln2.mc.common.cells.foundation.ThermalSize
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraftforge.client.event.EntityRenderersEvent
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import java.util.function.Supplier

object Eln2SteamTurbine : ContentModule() {
    val STEAM_TURBINE_STEAM_SOUND = soundEventVariableRange("turbine.steam")
    val STEAM_TURBINE_FRICTION_SOUND = soundEventVariableRange("turbine.friction")

    val STEAM_TURBINE_MODEL = SteamTurbineGeneratorModel(
        relativeEfficiency = 0.85,
        maxFlowRate = 220.0,
        maxTorque = Quantity(4200.0, NEWTON_METER),
        condenserMass = Quantity(1000.0, KILOGRAM),
        condenserMaterial = ChemicalElement.Copper.asMaterial.copy(
            thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)
        ),
        condenserLeakage = ConnectionParameters(conductance = Quantity(100.0, WATT_PER_KELVIN)),
        sprayConductance = Quantity(12000.0, WATT_PER_KELVIN),
        ratedAngularVelocity = Quantity(104.72, RADIAN_PER_SECOND),
        governorOpenAngularVelocity = Quantity(125.66, RADIAN_PER_SECOND),
        governorClosedAngularVelocity = Quantity(157.08, RADIAN_PER_SECOND),
        regulatorOpenTemperature = Quantity(120.0, CELSIUS),
        regulatorClosedTemperature = Quantity(160.0, CELSIUS),
        condensationBand = Quantity(30.0, KELVIN),
        breakdownAngularVelocity = Quantity(500.0, RADIAN_PER_SECOND),
        breakdownTemperature = Quantity(200.0, CELSIUS),
        breakdownExplosionRadius = 3.0f,
    )

    val SHAFT_FRICTION = FrictionNodeDescription(
        Quantity(10.0, KILOGRAM_METER2),
        NodeFrictionDescription(
            0.05,
            Quantity(0.5, NEWTON_METER),
            Quantity(1.0, NEWTON_METER)
        )
    )

    val STEAM_TURBINE_CELL = cellMemoize("steam_turbine") {
        CellFactory {
            SteamTurbineCell(it, STEAM_TURBINE_MODEL, SHAFT_FRICTION)
        }
    }

    val STEAM_TURBINE_BLOCK = blockOnly("steam_turbine", ::SteamTurbineBlock).withSelfDrop()

    val STEAM_TURBINE_BLOCK_ENTITY = blockEntityOnly(
        "steam_turbine",
        STEAM_TURBINE_BLOCK,
        ::SteamTurbineBlockEntity,
    )

    val STEAM_TURBINE_KINETIC_DELEGATE_CELL = cellMemoize("steam_turbine_kinetic_port") {
        val map = PoleMap { _, _ -> Pole.Positive }

        CellFactory {
            SteamTurbineKineticPortCell(it, map, KineticSize.Standard)
        }
    }

    val STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_LEFT =
        blockOnly("steam_turbine_kinetic_port_left") { SteamTurbineKineticDelegateBlock("Left Shaft") }

    val STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_RIGHT =
        blockOnly("steam_turbine_kinetic_port_right") { SteamTurbineKineticDelegateBlock("Right Shaft") }

    val STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_ENTITY = blockEntityOnly(
        "steam_turbine_kinetic_port",
        ::SteamTurbineKineticDelegateBlockEntity,
        { STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_LEFT.get() },
        { STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_RIGHT.get() },
    )

    val STEAM_TURBINE_THERMAL_DELEGATE_CELL = cellMemoize("steam_turbine_thermal_port") {
        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(20.0, KILOGRAM)
        )

        val map = MonopoleMap { _, _ -> true }

        CellFactory {
            SteamTurbineThermalPortCell(it, thermalDef, map, ThermalSize.Standard)
        }
    }

    val STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_A =
        blockOnly("steam_turbine_thermal_port_a") { SteamTurbineThermalDelegateBlock("Cooling A") }

    val STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_B =
        blockOnly("steam_turbine_thermal_port_b") { SteamTurbineThermalDelegateBlock("Cooling B") }

    val STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_ENTITY = blockEntityOnly(
        "steam_turbine_thermal_port",
        ::SteamTurbineThermalDelegateBlockEntity,
        { STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_A.get() },
        { STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_B.get() },
    )

    val STEAM_TURBINE_FLUID_DELEGATE_BLOCK_INPUT =
        blockOnly("steam_turbine_fluid_port_input") { SteamTurbineFluidDelegateBlock() }

    val STEAM_TURBINE_FLUID_DELEGATE_BLOCK_OUTPUT =
        blockOnly("steam_turbine_fluid_port_output") { SteamTurbineFluidDelegateBlock() }

    val STEAM_TURBINE_FLUID_DELEGATE_BLOCK_COOLING =
        blockOnly("steam_turbine_fluid_port_cooling") { SteamTurbineFluidDelegateBlock() }

    val STEAM_TURBINE_FLUID_DELEGATE_BLOCK_ENTITY = blockEntityOnly(
        "steam_turbine_fluid_port",
        ::SteamTurbineFluidDelegateBlockEntity,
        { STEAM_TURBINE_FLUID_DELEGATE_BLOCK_INPUT.get() },
        { STEAM_TURBINE_FLUID_DELEGATE_BLOCK_OUTPUT.get() },
        { STEAM_TURBINE_FLUID_DELEGATE_BLOCK_COOLING.get() },
    )

    val STEAM_TURBINE_DELEGATE_MAP = defineDelegateMap("steam_turbine") {
        principal(-1, 1, -1, STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_LEFT)
        principal(+2, 1, -1, STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_RIGHT)

        principal(0, 0, -2, STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_A)
        principal(+1, 0, -2, STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_B)

        principal(-1, 0, -1, STEAM_TURBINE_FLUID_DELEGATE_BLOCK_INPUT)
        principal(+2, 0, -1, STEAM_TURBINE_FLUID_DELEGATE_BLOCK_OUTPUT)
        principal(+1, 0, 0, STEAM_TURBINE_FLUID_DELEGATE_BLOCK_COOLING)

        for (x in -1..2) {
            for (y in 0..2) {
                for (z in -2..0) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue
                    }

                    val isPort = when (Triple(x, y, z)) {
                        Triple(-1, 1, -1) -> true
                        Triple(2, 1, -1) -> true
                        Triple(0, 0, -2) -> true
                        Triple(1, 0, -2) -> true
                        Triple(-1, 0, -1) -> true
                        Triple(2, 0, -1) -> true
                        Triple(1, 0, 0) -> true
                        else -> false
                    }

                    if (!isPort) {
                        delegateBlock(x, y, z)
                    }
                }
            }
        }
    }

    val STEAM_TURBINE_BLOCK_ITEM = blockItemOnly("steam_turbine") {
        BigBlockItem(
            STEAM_TURBINE_DELEGATE_MAP.value,
            STEAM_TURBINE_BLOCK.get()
        )
    }

    //#region Pressure Boiler

    val PRESSURE_BOILER_SOUND = soundEventVariableRange("pressure_boiler")
    val SAFETY_VALVE_SOUND = soundEventVariableRange("pressure_boiler.safety_valve")

    private val BOILER_STEEL = ChemicalElement.Iron.asMaterial.copy(
        thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)
    )

    val PRESSURE_BOILER_OPTIONS = PressureBoilerOptions(
        tubes = ThermalMassDefinition(BOILER_STEEL, mass = Quantity(200.0, KILOGRAM)),
        leakage = ConnectionParameters(conductance = Quantity(40.0, WATT_PER_KELVIN)),
        boilingConductance = Quantity(2600.0, WATT_PER_KELVIN),
        waterCapacity = 1200.0,
        steamCapacity = 3200.0,
        coveredFill = 0.25,
        dryFill = 0.05,
        superheat = 0.9,
        workingPressure = Quantity(3.98e6, PASCAL),
        burstPressure = Quantity(16.0e6, PASCAL),
        softeningTemperature = Quantity(500.0, CELSIUS),
        meltingTemperature = Quantity(900.0, CELSIUS),
        shockTemperature = Quantity(650.0, CELSIUS),
        crackDuration = 1.5,
        safetyValveTemperature = Quantity(265.0, CELSIUS),
        safetyValveOpenTemperature = Quantity(275.0, CELSIUS),
        safetyValveFlow = 6.0,
        minBlastRadius = 2.0,
        maxBlastRadius = 8.0,
        blastEnergy = Quantity(90.0e6, JOULE)
    )

    val PRESSURE_BOILER_CELL = cellMemoize("pressure_boiler") {
        CellFactory {
            PressureBoilerCell(it, PRESSURE_BOILER_OPTIONS)
        }
    }

    val PRESSURE_BOILER_BLOCK = blockOnly("pressure_boiler", ::PressureBoilerBlock).withSelfDrop()

    val PRESSURE_BOILER_BLOCK_ENTITY = blockEntityOnly(
        "pressure_boiler",
        PRESSURE_BOILER_BLOCK,
        ::PressureBoilerBlockEntity
    )

    private val PRESSURE_BOILER_HEAT_PORT = ThermalMassDefinition(BOILER_STEEL, mass = Quantity(10.0, KILOGRAM))

    val PRESSURE_BOILER_LEFT_HEAT_PORT_CELL = cellMemoize("pressure_boiler_left_heat_port") {
        val map = monopolarMapPlanar(Base6Direction3d.Left)

        CellFactory {
            PressureBoilerHeatPortCell(it, PRESSURE_BOILER_HEAT_PORT, map)
        }
    }

    val PRESSURE_BOILER_RIGHT_HEAT_PORT_CELL = cellMemoize("pressure_boiler_right_heat_port") {
        val map = monopolarMapPlanar(Base6Direction3d.Right)

        CellFactory {
            PressureBoilerHeatPortCell(it, PRESSURE_BOILER_HEAT_PORT, map)
        }
    }

    val PRESSURE_BOILER_LEFT_HEAT_PORT_BLOCK =
        blockOnly("pressure_boiler_left_heat_port") { PressureBoilerHeatPortBlock(isRight = false) }

    val PRESSURE_BOILER_RIGHT_HEAT_PORT_BLOCK =
        blockOnly("pressure_boiler_right_heat_port") { PressureBoilerHeatPortBlock(isRight = true) }

    val PRESSURE_BOILER_HEAT_PORT_BLOCK_ENTITY = blockEntityOnly(
        "pressure_boiler_heat_port",
        ::PressureBoilerHeatPortBlockEntity,
        { PRESSURE_BOILER_LEFT_HEAT_PORT_BLOCK.get() },
        { PRESSURE_BOILER_RIGHT_HEAT_PORT_BLOCK.get() }
    )

    val PRESSURE_BOILER_DELEGATE_MAP = defineDelegateMap("pressure_boiler") {
        principal(0, 0, -4, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })
        principal(0, 2, -2, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })

        for (z in -4..0) {
            principal(-1, 0, z, PRESSURE_BOILER_LEFT_HEAT_PORT_BLOCK)
            principal(+1, 0, z, PRESSURE_BOILER_RIGHT_HEAT_PORT_BLOCK)

            if (z != 0 && z != -4) {
                delegateBlock(0, 0, z)
            }

            for (x in -1..1) {
                delegateBlock(x, 1, z)

                if (x != 0 || z != -2) {
                    delegateBlock(x, 2, z)
                }
            }
        }
    }

    val PRESSURE_BOILER_BLOCK_ITEM = blockItemOnly("pressure_boiler") {
        BigBlockItem(PRESSURE_BOILER_DELEGATE_MAP.value, PRESSURE_BOILER_BLOCK.get())
    }

    //#endregion

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            PRESSURE_BOILER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PressureBoilerBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            STEAM_TURBINE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::SteamTurbineBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            PRESSURE_BOILER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            STEAM_TURBINE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )
    }
}
