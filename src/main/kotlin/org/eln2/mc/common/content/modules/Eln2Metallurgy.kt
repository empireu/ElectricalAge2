package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar
import java.util.function.Supplier

object Eln2Metallurgy : ContentModule() {
    private val machinePort = Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }

    //#region Molten Salt Pot

    val MOLTEN_ELECTROLYSIS_RECIPE = RecipeRegistry.register<MoltenElectrolysisRecipe>("molten_electrolysis") {
        MoltenElectrolysisRecipe.Serializer(it)
    }

    val MOLTEN_SALT_POT_OPTIONS = MoltenSaltPotOptions(
        ratedPotential = Quantity(80.0, VOLT),
        frozenResistance = Quantity(0.4, OHM),
        moltenResistance = Quantity(0.2, OHM),
        decompositionPotential = Quantity(40.0, VOLT),
        bath = MoltenBathOptions(
            holdingPower = Quantity(5.0, KILO * WATT),
            heatCapacity = Quantity(3000.0, JOULE_PER_KELVIN),
            meltingHeat = Quantity(1.0, MEGA * JOULE)
        ),
        burstTemperature = Quantity(1750.0, KELVIN),
        tankCapacity = 4000.0
    )

    val MOLTEN_SALT_POT_CELL = cellMemoize("molten_salt_pot") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)

        CellFactory {
            MoltenSaltPotCell(it, electricalMap, MOLTEN_SALT_POT_OPTIONS)
        }
    }

    val MOLTEN_SALT_POT_BLOCK = blockOnly("molten_salt_pot", ::MoltenSaltPotBlock).withSelfDrop()

    val MOLTEN_SALT_POT_BLOCK_ENTITY =
        blockEntityOnly("molten_salt_pot", MOLTEN_SALT_POT_BLOCK, ::MoltenSaltPotBlockEntity)

    val MOLTEN_SALT_POT_DELEGATE_MAP = defineDelegateMap("molten_salt_pot") {
        principal(0, 0, -1, machinePort)
        principal(0, 0, 1, machinePort)

        for (z in -1..1) {
            delegate(0, 1, z, AABB(0.1, 0.0, 0.0, 0.9, 0.8, 1.0))
        }
    }

    val MOLTEN_SALT_POT_BLOCK_ITEM = blockItemOnly("molten_salt_pot") {
        BigBlockItem(MOLTEN_SALT_POT_DELEGATE_MAP.value, MOLTEN_SALT_POT_BLOCK.get())
    }

    val MOLTEN_SALT_POT_MENU = menu("molten_salt_pot", ::createMoltenSaltPotMenu)

    val MOLTEN_SALT_POT_SOUND = soundEventVariableRange("molten_salt_pot")

    //#endregion

    //#region Vacuum Arc Furnace

    val VACUUM_ARC_REMELTING_RECIPE = RecipeRegistry.register<ReactingRecipe>("vacuum_arc_remelting") {
        ReactingRecipe.Serializer(it)
    }

    val VACUUM_ARC_FURNACE_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(100.0, KILO * WATT),
                inputResistance = Quantity(0.01, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(1.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(1500.0, JOULE_PER_KELVIN),
            leakage = Quantity(20.0, WATT_PER_KELVIN),
            gain = Quantity(1500.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 0.0
    )

    val VACUUM_ARC_FURNACE_CELL = cellMemoize("vacuum_arc_furnace") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, VACUUM_ARC_FURNACE_OPTIONS.heater)
        }
    }

    val VACUUM_ARC_FURNACE_BLOCK = blockOnly("vacuum_arc_furnace", ::VacuumArcFurnaceBlock).withSelfDrop()

    val VACUUM_ARC_FURNACE_BLOCK_ENTITY =
        blockEntityOnly("vacuum_arc_furnace", VACUUM_ARC_FURNACE_BLOCK, ::VacuumArcFurnaceBlockEntity)

    val VACUUM_ARC_FURNACE_DELEGATE_MAP = defineDelegateMap("vacuum_arc_furnace") {
        for (y in 0..2) {
            if (y > 0) {
                principal(0, y, 0, machinePort)
            }

            principal(0, y, -1, machinePort)
        }
    }

    val VACUUM_ARC_FURNACE_BLOCK_ITEM = blockItemOnly("vacuum_arc_furnace") {
        BigBlockItem(VACUUM_ARC_FURNACE_DELEGATE_MAP.value, VACUUM_ARC_FURNACE_BLOCK.get())
    }

    val VACUUM_ARC_FURNACE: HeatedReactionMachine by lazy {
        HeatedReactionMachine(
            "vacuum_arc_furnace",
            VACUUM_ARC_FURNACE_OPTIONS,
            VACUUM_ARC_REMELTING_RECIPE,
            VACUUM_ARC_FURNACE_BLOCK,
            VACUUM_ARC_FURNACE_MENU,
            maxTemperature = 2773.15,
            driveColor = 0xFFA8C0FF.toInt()
        )
    }

    val VACUUM_ARC_FURNACE_MENU =
        menu("vacuum_arc_furnace") { id, inventory -> VACUUM_ARC_FURNACE.createClientMenu(id, inventory) }

    val VACUUM_ARC_FURNACE_SOUND = soundEventVariableRange("vacuum_arc_furnace")

    //#endregion

    override fun setupScreens() {
        MenuScreens.register(MOLTEN_SALT_POT_MENU.get(), ::MoltenSaltPotScreen)
        MenuScreens.register(VACUUM_ARC_FURNACE_MENU.get(), VACUUM_ARC_FURNACE::createScreen)
    }

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            MOLTEN_SALT_POT_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::MoltenSaltPotBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            VACUUM_ARC_FURNACE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::VacuumArcFurnaceBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(MOLTEN_SALT_POT_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(VACUUM_ARC_FURNACE_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
    }
}
