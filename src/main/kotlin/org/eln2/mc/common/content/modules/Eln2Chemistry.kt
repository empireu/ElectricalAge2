package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar
import java.util.function.Supplier

object Eln2Chemistry : ContentModule() {
    private val machinePort = Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }

    //#region Birkeland-Eyde Furnaces

    val BIRKELAND_EYDE_SOUND = soundEventVariableRange("birkeland_eyde_furnace")

    val PRIMITIVE_BIRKELAND_EYDE_OPTIONS = AirMachineOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(25.0, KILO * WATT),
            inputResistance = Quantity(0.02, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(2.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        products = listOf(AirProduct({ Eln2ForgeFluids.NITROGEN_DIOXIDE.get() }, amount = 12.0)),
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
        products = listOf(AirProduct({ Eln2ForgeFluids.NITROGEN_DIOXIDE.get() }, amount = 14.0)),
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
    }
}
