package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.monopolarMapPlanar
import java.util.function.Supplier

object Eln2Chemistry : ContentModule() {
    private val machinePort = Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }

    //#region Birkeland-Eyde Furnaces

    val BIRKELAND_EYDE_SOUND = soundEventVariableRange("birkeland_eyde_furnace")

    val BIRKELAND_EYDE_OUTLET_TEMPERATURE = Quantity(350.0, KELVIN)

    val PRIMITIVE_BIRKELAND_EYDE_OPTIONS = AirMachineOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(25.0, KILO * WATT),
            inputResistance = Quantity(0.02, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(2.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        products = listOf(
            AirProduct({ Eln2ForgeFluids.NITROGEN_DIOXIDE.get() }, amount = 2.0, BIRKELAND_EYDE_OUTLET_TEMPERATURE)
        ),
        tankCapacity = 8000.0
    )

    val PRIMITIVE_BIRKELAND_EYDE_CELL = cellMemoize("primitive_birkeland_eyde_furnace") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ContinuousLoadCell(it, electricalMap, signalMap, PRIMITIVE_BIRKELAND_EYDE_OPTIONS.load)
        }
    }

    val PRIMITIVE_BIRKELAND_EYDE_BLOCK =
        blockOnly("primitive_birkeland_eyde_furnace", ::PrimitiveBirkelandEydeBlock).withSelfDrop()

    val PRIMITIVE_BIRKELAND_EYDE_BLOCK_ENTITY = blockEntityOnly(
        "primitive_birkeland_eyde_furnace", PRIMITIVE_BIRKELAND_EYDE_BLOCK, ::PrimitiveBirkelandEydeBlockEntity
    )

    val PRIMITIVE_BIRKELAND_EYDE_DELEGATE_MAP = defineDelegateMap("primitive_birkeland_eyde_furnace") {
        principal(0, 1, 0, machinePort)
        principal(0, 2, 0, machinePort)
    }

    val PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM = blockItemOnly("primitive_birkeland_eyde_furnace") {
        BigBlockItem(PRIMITIVE_BIRKELAND_EYDE_DELEGATE_MAP.value, PRIMITIVE_BIRKELAND_EYDE_BLOCK.get())
    }

    val BIRKELAND_EYDE_OPTIONS = AirMachineOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(100.0, KILO * WATT),
            inputResistance = Quantity(0.01, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(1.4, OHM),
            breakdownPotential = Quantity(1000.0, VOLT)
        ),
        products = listOf(
            AirProduct({ Eln2ForgeFluids.NITROGEN_DIOXIDE.get() }, amount = 2.5, BIRKELAND_EYDE_OUTLET_TEMPERATURE)
        ),
        tankCapacity = 16000.0
    )

    val HOT_GAS_OPTIONS = HotGasOptions(
        port = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(20.0, KILOGRAM)
        ),
        gasTemperature = Quantity(1200.0, KELVIN),
        powerShare = 0.7
    )

    val BIRKELAND_EYDE_CELL = cellMemoize("birkeland_eyde_furnace") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ContinuousLoadCell(it, electricalMap, signalMap, BIRKELAND_EYDE_OPTIONS.load)
        }
    }

    val HOT_GAS_PORT_CELL = cellMemoize("hot_gas_port") {
        val thermalMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            HotGasPortCell(it, thermalMap, HOT_GAS_OPTIONS)
        }
    }

    val BIRKELAND_EYDE_BLOCK = blockOnly("birkeland_eyde_furnace", ::MagneticBirkelandEydeBlock).withSelfDrop()

    val BIRKELAND_EYDE_BLOCK_ENTITY =
        blockEntityOnly("birkeland_eyde_furnace", BIRKELAND_EYDE_BLOCK, ::MagneticBirkelandEydeBlockEntity)

    val HOT_GAS_PORT_BLOCK = blockOnly("hot_gas_port", ::HotGasPortBlock)

    val HOT_GAS_PORT_BLOCK_ENTITY = blockEntityOnly("hot_gas_port", HOT_GAS_PORT_BLOCK, ::HotGasPortBlockEntity)

    val BIRKELAND_EYDE_DELEGATE_MAP = defineDelegateMap("birkeland_eyde_furnace") {
        principal(0, 0, -MagneticBirkelandEydeBlockEntity.HOT_GAS_PORT_DISTANCE, HOT_GAS_PORT_BLOCK)

        for (x in -1..1) {
            for (y in 0..2) {
                for (z in listOf(-1, -MagneticBirkelandEydeBlockEntity.HOT_GAS_PORT_DISTANCE)) {
                    if (x != 0 || y != 0 || z != -MagneticBirkelandEydeBlockEntity.HOT_GAS_PORT_DISTANCE) {
                        principal(x, y, z, machinePort)
                    }
                }
            }
        }
    }

    val BIRKELAND_EYDE_BLOCK_ITEM = blockItemOnly("birkeland_eyde_furnace") {
        BigBlockItem(BIRKELAND_EYDE_DELEGATE_MAP.value, BIRKELAND_EYDE_BLOCK.get())
    }

    //#endregion

    //#region Air Separator

    val AIR_SEPARATOR_OPTIONS = AirMachineOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(40.0, KILO * WATT),
            inputResistance = Quantity(0.02, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(1.25, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        products = listOf(
            AirProduct({ Eln2ForgeFluids.NITROGEN.get() }, amount = 21.0),
            AirProduct({ Eln2ForgeFluids.OXYGEN.get() }, amount = 5.6),
            AirProduct({ Eln2ForgeFluids.ARGON.get() }, amount = 0.25)
        ),
        tankCapacity = 16000.0
    )

    val AIR_SEPARATOR_CELL = cellMemoize("air_separator") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ContinuousLoadCell(it, electricalMap, signalMap, AIR_SEPARATOR_OPTIONS.load)
        }
    }

    val AIR_SEPARATOR_BLOCK = blockOnly("air_separator", ::AirSeparatorBlock).withSelfDrop()

    val AIR_SEPARATOR_BLOCK_ENTITY =
        blockEntityOnly("air_separator", AIR_SEPARATOR_BLOCK, ::AirSeparatorBlockEntity)

    val AIR_SEPARATOR_DELEGATE_MAP = defineDelegateMap("air_separator") {
        for (y in 0..2) {
            principal(0, y, -1, machinePort)
        }
    }

    val AIR_SEPARATOR_BLOCK_ITEM = blockItemOnly("air_separator") {
        BigBlockItem(AIR_SEPARATOR_DELEGATE_MAP.value, AIR_SEPARATOR_BLOCK.get())
    }

    val AIR_SEPARATOR_SOUND = soundEventVariableRange("air_separator")

    //#endregion

    //#region Absorption Column

    val ABSORBING_RECIPE = RecipeRegistry.register<ReactingRecipe>("absorbing") {
        ReactingRecipe.Serializer(it)
    }

    const val ABSORPTION_COLUMN_CAPACITY = 8000.0

    val ABSORPTION_COLUMN_BLOCK = blockOnly("absorption_column", ::AbsorptionColumnBlock).withSelfDrop()

    val ABSORPTION_COLUMN_BLOCK_ENTITY =
        blockEntityOnly("absorption_column", ABSORPTION_COLUMN_BLOCK, ::AbsorptionColumnBlockEntity)

    val ABSORPTION_COLUMN_DELEGATE_MAP = defineDelegateMap("absorption_column") {
        principal(0, 1, 0, machinePort)
        principal(0, 2, 0, machinePort)
    }

    val ABSORPTION_COLUMN_BLOCK_ITEM = blockItemOnly("absorption_column") {
        BigBlockItem(ABSORPTION_COLUMN_DELEGATE_MAP.value, ABSORPTION_COLUMN_BLOCK.get())
    }

    val ABSORPTION_COLUMN_SOUND = soundEventVariableRange("absorption_column")

    //#endregion

    //#region Hydrogen Chloride Oven

    val GAS_BURNING_RECIPE = RecipeRegistry.register<ReactingRecipe>("gas_burning") {
        ReactingRecipe.Serializer(it)
    }

    const val HYDROGEN_CHLORIDE_OVEN_CAPACITY = 8000.0

    val HYDROGEN_CHLORIDE_OVEN_BLOCK = blockOnly("hydrogen_chloride_oven", ::HydrogenChlorideOvenBlock).withSelfDrop()

    val HYDROGEN_CHLORIDE_OVEN_BLOCK_ENTITY = blockEntityOnly(
        "hydrogen_chloride_oven", HYDROGEN_CHLORIDE_OVEN_BLOCK, ::HydrogenChlorideOvenBlockEntity
    )

    val HYDROGEN_CHLORIDE_OVEN_DELEGATE_MAP = defineDelegateMap("hydrogen_chloride_oven") {
        principal(0, 1, 0, machinePort)
    }

    val HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM = blockItemOnly("hydrogen_chloride_oven") {
        BigBlockItem(HYDROGEN_CHLORIDE_OVEN_DELEGATE_MAP.value, HYDROGEN_CHLORIDE_OVEN_BLOCK.get())
    }

    val HYDROGEN_CHLORIDE_OVEN_SOUND = soundEventVariableRange("hydrogen_chloride_oven")

    //#endregion

    //#region Rotary Kiln

    val CALCINING_RECIPE = RecipeRegistry.register<ReactingRecipe>("calcining") {
        ReactingRecipe.Serializer(it)
    }

    val ROTARY_KILN_OPTIONS = ShaftDrivenReactionOptions(
        node = FrictionNodeDescription(
            Quantity(3.0, KILOGRAM_METER2),
            0.01,
            Quantity(2.0, NEWTON_METER),
            Quantity(4.0, NEWTON_METER)
        ),
        ratedAngularVelocity = Quantity(2.0, REVOLUTION_PER_SECOND),
        drivingTorque = Quantity(120.0, NEWTON_METER),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(20.0, REVOLUTION_PER_SECOND),
        vessel = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(15.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(6.0, WATT_PER_KELVIN)),
        breakdownTemperature = Quantity(1700.0, KELVIN),
        minimumDrive = 0.2,
        tankCapacity = 8000.0
    )

    val ROTARY_KILN_CELL = cellMemoize("rotary_kiln") {
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Back)
        val thermalMap = monopolarMapPlanar(Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT)

        CellFactory {
            ShaftDrivenReactionCell(it, kineticMap, thermalMap, ROTARY_KILN_OPTIONS)
        }
    }

    val ROTARY_KILN_BLOCK = blockOnly("rotary_kiln", ::RotaryKilnBlock).withSelfDrop()

    val ROTARY_KILN_BLOCK_ENTITY = blockEntityOnly("rotary_kiln", ROTARY_KILN_BLOCK, ::RotaryKilnBlockEntity)

    val ROTARY_KILN_DELEGATE_MAP = defineDelegateMap("rotary_kiln") {
        principal(0, 1, 0, machinePort)

        for (z in 1..2) {
            principal(0, 0, -z, machinePort)
            principal(0, 1, -z, machinePort)
        }
    }

    val ROTARY_KILN_BLOCK_ITEM = blockItemOnly("rotary_kiln") {
        BigBlockItem(ROTARY_KILN_DELEGATE_MAP.value, ROTARY_KILN_BLOCK.get())
    }

    val ROTARY_KILN_MENU = menu("rotary_kiln", ::RotaryKilnMenu)

    val ROTARY_KILN_SOUND = soundEventVariableRange("rotary_kiln")

    //#endregion

    //#region Catalytic Reactor

    val CATALYSIS_RECIPE = RecipeRegistry.register<ReactingRecipe>("catalysis") {
        ReactingRecipe.Serializer(it)
    }

    val CATALYTIC_REACTOR_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(30.0, KILO * WATT),
                inputResistance = Quantity(0.02, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(1.6, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(1500.0, JOULE_PER_KELVIN),
            leakage = Quantity(40.0, WATT_PER_KELVIN),
            gain = Quantity(800.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 8000.0
    )

    val CATALYTIC_REACTOR_CELL = cellMemoize("catalytic_reactor") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, CATALYTIC_REACTOR_OPTIONS.heater)
        }
    }

    val CATALYTIC_REACTOR_BLOCK = blockOnly("catalytic_reactor", ::CatalyticReactorBlock).withSelfDrop()

    val CATALYTIC_REACTOR_BLOCK_ENTITY =
        blockEntityOnly("catalytic_reactor", CATALYTIC_REACTOR_BLOCK, ::CatalyticReactorBlockEntity)

    val CATALYTIC_REACTOR_DELEGATE_MAP = defineDelegateMap("catalytic_reactor") {
        principal(0, 1, 0, machinePort)
        principal(0, 2, 0, machinePort)
    }

    val CATALYTIC_REACTOR_BLOCK_ITEM = blockItemOnly("catalytic_reactor") {
        BigBlockItem(CATALYTIC_REACTOR_DELEGATE_MAP.value, CATALYTIC_REACTOR_BLOCK.get())
    }

    val CATALYTIC_REACTOR: HeatedReactionMachine by lazy {
        HeatedReactionMachine(
            "catalytic_reactor",
            CATALYTIC_REACTOR_OPTIONS,
            CATALYSIS_RECIPE,
            CATALYTIC_REACTOR_BLOCK,
            CATALYTIC_REACTOR_MENU,
            maxTemperature = 1273.15,
            driveColor = 0xFFFFC04A.toInt()
        )
    }

    val CATALYTIC_REACTOR_MENU = menu("catalytic_reactor") { id, inventory ->
        CATALYTIC_REACTOR.createClientMenu(id, inventory)
    }

    val CATALYTIC_REACTOR_SOUND = soundEventVariableRange("catalytic_reactor")

    private val CATALYST_COLORS by lazy {
        mapOf(
            Eln2Ingredients.VANADIUM_PENTOXIDE.get() to MyColor(232, 142, 40),
            Eln2Ingredients.IRON_CATALYST.get() to MyColor(92, 88, 92),
            Eln2Ingredients.CHROMIUM_OXIDE.get() to MyColor(84, 138, 76),
            Eln2Ingredients.COPPER_DUST.get() to MyColor(196, 108, 66),
            Items.CHARCOAL to MyColor(58, 52, 48),
            Eln2Ingredients.ALUMINA.get() to MyColor(236, 236, 230),
            Eln2Ingredients.PLATINUM_GAUZE.get() to MyColor(214, 216, 222),
            Eln2Ingredients.NICKEL_CATALYST.get() to MyColor(106, 99, 74)
        )
    }

    fun catalystColor(item: Item) = CATALYST_COLORS[item] ?: MyColor.WHITE

    //#endregion

    //#region Acheson Furnace

    val ACHESON_PROCESS_RECIPE = RecipeRegistry.register<ReactingRecipe>("acheson_process") {
        ReactingRecipe.Serializer(it)
    }

    val ACHESON_FURNACE_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(80.0, KILO * WATT),
                inputResistance = Quantity(0.02, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(1.9, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(2500.0, JOULE_PER_KELVIN),
            leakage = Quantity(12.0, WATT_PER_KELVIN),
            gain = Quantity(1500.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 0.0
    )

    val ACHESON_FURNACE_CELL = cellMemoize("acheson_furnace") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, ACHESON_FURNACE_OPTIONS.heater)
        }
    }

    val ACHESON_FURNACE_BLOCK = blockOnly("acheson_furnace", ::AchesonFurnaceBlock).withSelfDrop()

    val ACHESON_FURNACE_BLOCK_ENTITY = blockEntityOnly(
        "acheson_furnace", ACHESON_FURNACE_BLOCK, ::AchesonFurnaceBlockEntity
    )

    val ACHESON_FURNACE_DELEGATE_MAP = defineDelegateMap("acheson_furnace") {
        delegate(0, 1, 0, AABB(0.05, 0.0, 0.0, 0.95, 0.9, 0.95))

        for (x in -1..1) {
            for (z in -2..-1) {
                principal(x, 0, z, machinePort)
            }
        }
    }

    val ACHESON_FURNACE_BLOCK_ITEM = blockItemOnly("acheson_furnace") {
        BigBlockItem(ACHESON_FURNACE_DELEGATE_MAP.value, ACHESON_FURNACE_BLOCK.get())
    }

    val ACHESON_FURNACE: HeatedReactionMachine by lazy {
        HeatedReactionMachine(
            "acheson_furnace",
            ACHESON_FURNACE_OPTIONS,
            ACHESON_PROCESS_RECIPE,
            ACHESON_FURNACE_BLOCK,
            ACHESON_FURNACE_MENU,
            maxTemperature = 3273.15,
            driveColor = 0xFFFF8A3A.toInt()
        )
    }

    val ACHESON_FURNACE_MENU = menu("acheson_furnace") { id, inventory ->
        ACHESON_FURNACE.createClientMenu(id, inventory)
    }

    val ACHESON_FURNACE_SOUND = soundEventVariableRange("acheson_furnace")

    //#endregion

    //#region Hot Press

    val HOT_PRESSING_RECIPE = RecipeRegistry.register<ReactingRecipe>("hot_pressing") {
        ReactingRecipe.Serializer(it)
    }

    val HOT_PRESS_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(50.0, KILO * WATT),
                inputResistance = Quantity(0.015, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(1.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(800.0, JOULE_PER_KELVIN),
            leakage = Quantity(14.0, WATT_PER_KELVIN),
            gain = Quantity(900.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 0.0
    )

    val HOT_PRESS_CELL = cellMemoize("hot_press") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, HOT_PRESS_OPTIONS.heater)
        }
    }

    val HOT_PRESS_BLOCK = blockOnly("hot_press", ::HotPressBlock).withSelfDrop()

    val HOT_PRESS_BLOCK_ENTITY = blockEntityOnly("hot_press", HOT_PRESS_BLOCK, ::HotPressBlockEntity)

    val HOT_PRESS_DELEGATE_MAP = defineDelegateMap("hot_press") {
        principal(0, 1, 0, machinePort)
        principal(0, 2, 0, machinePort)
    }

    val HOT_PRESS_BLOCK_ITEM = blockItemOnly("hot_press") {
        BigBlockItem(HOT_PRESS_DELEGATE_MAP.value, HOT_PRESS_BLOCK.get())
    }

    val HOT_PRESS: HeatedReactionMachine by lazy {
        HeatedReactionMachine(
            "hot_press",
            HOT_PRESS_OPTIONS,
            HOT_PRESSING_RECIPE,
            HOT_PRESS_BLOCK,
            HOT_PRESS_MENU,
            maxTemperature = 2773.15,
            driveColor = 0xFFFF9A4A.toInt()
        )
    }

    val HOT_PRESS_MENU = menu("hot_press") { id, inventory -> HOT_PRESS.createClientMenu(id, inventory) }

    val HOT_PRESS_SOUND = soundEventVariableRange("hot_press")

    //#endregion

    override fun setupScreens() {
        MenuScreens.register(ROTARY_KILN_MENU.get(), ::rotaryKilnScreen)
        MenuScreens.register(CATALYTIC_REACTOR_MENU.get(), CATALYTIC_REACTOR::createScreen)
        MenuScreens.register(ACHESON_FURNACE_MENU.get(), ACHESON_FURNACE::createScreen)
        MenuScreens.register(HOT_PRESS_MENU.get(), HOT_PRESS::createScreen)
    }

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            PRIMITIVE_BIRKELAND_EYDE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PrimitiveBirkelandEydeBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            BIRKELAND_EYDE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::MagneticBirkelandEydeBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            AIR_SEPARATOR_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::AirSeparatorBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ABSORPTION_COLUMN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::AbsorptionColumnBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            HYDROGEN_CHLORIDE_OVEN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::HydrogenChlorideOvenBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ROTARY_KILN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::RotaryKilnBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            CATALYTIC_REACTOR_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CatalyticReactorBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ACHESON_FURNACE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::AchesonFurnaceBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            HOT_PRESS_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::HotPressBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            PRIMITIVE_BIRKELAND_EYDE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(BIRKELAND_EYDE_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(AIR_SEPARATOR_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(ABSORPTION_COLUMN_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(HYDROGEN_CHLORIDE_OVEN_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(ROTARY_KILN_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(CATALYTIC_REACTOR_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(ACHESON_FURNACE_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(HOT_PRESS_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
    }
}
