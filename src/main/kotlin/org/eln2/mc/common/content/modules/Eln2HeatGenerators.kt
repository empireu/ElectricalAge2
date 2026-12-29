@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.FARAD
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.KILO
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT
import org.ageseries.libage.data.WATT_PER_KELVIN
import org.ageseries.libage.data.WATT_PER_METER_KELVIN
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.PIDGains
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.screens.BasicProgressScreen
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateBlock
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.monopolarMapPlanar
import org.eln2.mc.resource

object Eln2HeatGenerators : ContentModule() {
    val BURNER_DRAFT_SOUND = soundEventVariableRange("burner.draft")

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            PRIMITIVE_BURNER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PrimitiveBurnerBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ADVANCED_COAL_BURNER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::AdvancedCoalBurnerMainBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            PRIMITIVE_BURNER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            ADVANCED_COAL_BURNER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )
    }

    override fun setupScreens() {
        MenuScreens.register(ADVANCED_COAL_BURNER_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/advanced_coal_burner/base.png"),
                resource("textures/gui/container/advanced_coal_burner/progress.png"),
                79.0f,
                96.0f
            )
        }
    }

    //#region Primitive Burner

    const val PRIMITIVE_BURNER_MAX_DRAFT = 0.05

    val PRIMITIVE_BURNER_CELL = cellMemoize("primitive_burner") {
        val options = BurnerCellOptions(
            BurnerDeviceDescription(
                Quantity(15.0, WATT_PER_METER_KELVIN),
                Quantity(171.6, WATT_PER_METER_KELVIN),
                Quantity(0.05, WATT_PER_KELVIN),
                Quantity(1.21, WATT_PER_METER_KELVIN)
            ),
            ThermalMassDefinition(
                ChemicalElement.Iron.asMaterial,
                mass = Quantity(14.019, KILOGRAM)
            ),
            ConnectionParameters(
                conductance = Quantity(9.1, WATT_PER_KELVIN)
            )
        )

        val map = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            PrimitiveBurnerCell(it, options, map, PRIMITIVE_BURNER_MAX_DRAFT)
        }
    }

    val PRIMITIVE_BURNER_BLOCK = blockAndItem("primitive_burner", ::PrimitiveBurnerBlock)
        .withSelfDrop()

    val PRIMITIVE_BURNER_BLOCK_ENTITY = blockEntityOnly("primitive_burner", PRIMITIVE_BURNER_BLOCK.block, ::PrimitiveBurnerBlockEntity)

    //#endregion

    //#region Advanced Coal Burner

    const val ADVANCED_COAL_BURNER_MAX_DRAFT = 0.15

    val ADVANCED_COAL_BURNER_CELL = cellMemoize("advanced_coal_burner") {
        val options = BurnerCellOptions(
            BurnerDeviceDescription(
                Quantity(15.0, WATT_PER_METER_KELVIN),
                Quantity(171.6, WATT_PER_METER_KELVIN),
                Quantity(0.05, WATT_PER_KELVIN),
                Quantity(1.21, WATT_PER_METER_KELVIN)
            ),
            ThermalMassDefinition(
                ChemicalElement.Iron.asMaterial,
                mass = Quantity(30.0, KILOGRAM)
            ),
            ConnectionParameters(
                conductance = Quantity(9.1, WATT_PER_KELVIN)
            )
        )

        val map = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

        val pidGains = PIDGains(
            kP = 0.002,
            kI = 0.00001,
            kD = 0.0001
        )

        CellFactory {
            AdvancedBurnerCell(it, options, map, ADVANCED_COAL_BURNER_MAX_DRAFT, pidGains)
        }
    }

    val ADVANCED_COAL_BURNER_DELEGATE_MAP = defineDelegateMap("advanced_coal_burner") {
        delegateBlock(0, 1, 0)
    }

    val ADVANCED_COAL_BURNER_DELEGATE_BLOCK_ENTITY = blockEntityOnly(
        "advanced_coal_burner_delegate",
        ::AdvancedCoalBurnerDelegateBlockEntity
    ) {
        ADVANCED_COAL_BURNER_DELEGATE_MAP.value.getBlocksOfType<MultiblockDelegateBlock>()
    }

    val ADVANCED_COAL_BURNER_BLOCK = blockOnly("advanced_coal_burner", ::AdvancedCoalBurnerBlock)
        .withSelfDrop()

    val ADVANCED_COAL_BURNER_BLOCK_ENTITY = blockEntityOnly(
        "advanced_coal_burner",
        ADVANCED_COAL_BURNER_BLOCK,
        ::AdvancedCoalBurnerBlockEntity
    )

    val ADVANCED_COAL_BURNER_BLOCK_ITEM = blockItemOnly("advanced_coal_burner") {
        BigBlockItem(
            ADVANCED_COAL_BURNER_DELEGATE_MAP.value,
            ADVANCED_COAL_BURNER_BLOCK.get()
        )
    }

    val ADVANCED_COAL_BURNER_MENU = menu("advanced_coal_burner", ::AdvancedCoalBurnerMenu)

    //#endregion

    //#region Fuel Burner

    val BASIC_FUEL_BURNER_OPTIONS = BasicFuelBurnerOptions(
        liquidFuelFlow = 0.025,
        breakdownTemperature = Quantity(1800.0, CELSIUS),
        hullDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(20.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(2.0, WATT_PER_KELVIN)),
        tankCapacity = 4000.0
    )

    val BASIC_FUEL_BURNER_CELL = cellMemoize("basic_fuel_burner") {
        val thermalMap = monopolarMapPlanar(
            Base6Direction3dMask.FRONT + Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT
        )

        CellFactory {
            BasicFuelBurnerCell(it, thermalMap, BASIC_FUEL_BURNER_OPTIONS)
        }
    }

    val BASIC_FUEL_BURNER_BLOCK = blockAndItem("basic_fuel_burner", ::BasicFuelBurnerBlock)
        .withSelfDrop()

    val BASIC_FUEL_BURNER_BLOCK_ENTITY = blockEntityOnly(
        "basic_fuel_burner",
        BASIC_FUEL_BURNER_BLOCK,
        ::BasicFuelBurnerBlockEntity
    )

    val FUEL_BURNER_OPTIONS = FuelBurnerOptions(
        ratedPower = Quantity(150.0, KILO * WATT),
        flameTemperature = Quantity(2200.0, KELVIN),
        thermostatBand = Quantity(10.0, KELVIN),
        minSetpoint = Quantity(300.0, KELVIN),
        maxSetpoint = Quantity(1500.0, KELVIN),
        defaultSetpoint = Quantity(800.0, KELVIN),
        breakdownTemperature = Quantity(1800.0, CELSIUS),
        hullDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(60.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(5.0, WATT_PER_KELVIN)),
        tankCapacity = 4000.0
    )

    val FUEL_BURNER_CELL = cellMemoize("fuel_burner") {
        val thermalMap = monopolarMapPlanar(
            Base6Direction3dMask.FRONT + Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT
        )

        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            FuelBurnerCell(it, thermalMap, signalMap, FUEL_BURNER_OPTIONS)
        }
    }

    val FUEL_BURNER_BLOCK = blockAndItem("fuel_burner", ::FuelBurnerBlock)
        .withSelfDrop()

    val FUEL_BURNER_BLOCK_ENTITY = blockEntityOnly("fuel_burner", FUEL_BURNER_BLOCK, ::FuelBurnerBlockEntity)

    //#endregion

    //#region Electric Heaters

    val RHEOSTAT_HEAT_SIDES get() = Base6Direction3dMask.FRONT + Base6Direction3dMask.BACK

    val HEATER_HEAT_SIDES get() = Base6Direction3dMask.FRONT

    private fun heaterBody(mass: Double) = ThermalMassDefinition(
        ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
        mass = Quantity(mass, KILOGRAM)
    )

    val RHEOSTAT_OPTIONS = ResistanceHeaterOptions(
        minResistance = Quantity(0.1, OHM),
        maxResistance = Quantity(10000.0, OHM),
        defaultResistance = Quantity(100.0, OHM),
        breakdownPotential = Quantity(1000.0, VOLT),
        breakdownTemperature = Quantity(500.0, CELSIUS),
        glowTemperature = Quantity(650.0, KELVIN),
        thermalDefinition = heaterBody(20.0),
        leakage = ConnectionParameters(conductance = Quantity(20.0, WATT_PER_KELVIN))
    )

    val RHEOSTAT_CELL = cellMemoize("rheostat") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val thermalMap = monopolarMapPlanar(RHEOSTAT_HEAT_SIDES)

        CellFactory {
            ResistanceHeaterCell(it, electricalMap, thermalMap, RHEOSTAT_OPTIONS)
        }
    }

    val RHEOSTAT_BLOCK = blockAndItem("rheostat", ::RheostatBlock)
        .withSelfDrop()

    val RHEOSTAT_BLOCK_ENTITY = blockEntityOnly("rheostat", RHEOSTAT_BLOCK, ::RheostatBlockEntity)

    val RESISTANCE_HEATER_OPTIONS = ResistanceHeaterOptions(
        minResistance = Quantity(0.1, OHM),
        maxResistance = Quantity(10000.0, OHM),
        defaultResistance = Quantity(100.0, OHM),
        breakdownPotential = Quantity(1000.0, VOLT),
        breakdownTemperature = Quantity(1100.0, CELSIUS),
        glowTemperature = Quantity(800.0, KELVIN),
        thermalDefinition = heaterBody(20.0),
        leakage = ConnectionParameters(conductance = Quantity(1.0, WATT_PER_KELVIN))
    )

    val RESISTANCE_HEATER_CELL = cellMemoize("resistance_heater") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val thermalMap = monopolarMapPlanar(HEATER_HEAT_SIDES)

        CellFactory {
            ResistanceHeaterCell(it, electricalMap, thermalMap, RESISTANCE_HEATER_OPTIONS)
        }
    }

    val RESISTANCE_HEATER_BLOCK = blockAndItem("resistance_heater", ::ResistanceHeaterBlock)
        .withSelfDrop()

    val RESISTANCE_HEATER_BLOCK_ENTITY = blockEntityOnly(
        "resistance_heater",
        RESISTANCE_HEATER_BLOCK,
        ::InsulatedHeaterBlockEntity
    )

    val ELECTRIC_HEATER_OPTIONS = ThermostatHeaterOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(50.0, KILO * WATT),
            inputResistance = Quantity(0.01, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(1.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        thermostatBand = Quantity(10.0, KELVIN),
        minSetpoint = Quantity(300.0, KELVIN),
        maxSetpoint = Quantity(1300.0, KELVIN),
        defaultSetpoint = Quantity(800.0, KELVIN),
        breakdownTemperature = Quantity(1100.0, CELSIUS),
        glowTemperature = Quantity(800.0, KELVIN),
        thermalDefinition = heaterBody(40.0),
        leakage = ConnectionParameters(conductance = Quantity(2.0, WATT_PER_KELVIN))
    )

    val ELECTRIC_HEATER_CELL = cellMemoize("electric_heater") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)
        val thermalMap = monopolarMapPlanar(HEATER_HEAT_SIDES)

        CellFactory {
            ThermostatHeaterCell(it, electricalMap, signalMap, thermalMap, ELECTRIC_HEATER_OPTIONS)
        }
    }

    val ELECTRIC_HEATER_BLOCK = blockAndItem("electric_heater", ::ThermostatHeaterBlock)
        .withSelfDrop()

    val ELECTRIC_HEATER_BLOCK_ENTITY = blockEntityOnly(
        "electric_heater",
        ELECTRIC_HEATER_BLOCK,
        ::ThermostatHeaterBlockEntity
    )

    //#endregion
}
