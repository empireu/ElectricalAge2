package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.world.item.Item
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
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
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar
import java.util.function.Supplier

object Eln2ThinFilms : ContentModule() {
    private val machinePort = Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }

    //#region Coating Chamber

    val VACUUM_COATING_RECIPE = RecipeRegistry.register<ReactingRecipe>("vacuum_coating") {
        ReactingRecipe.Serializer(it)
    }

    val COATING_CHAMBER_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(25.0, KILO * WATT),
                inputResistance = Quantity(0.02, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(2.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(600.0, JOULE_PER_KELVIN),
            leakage = Quantity(12.0, WATT_PER_KELVIN),
            gain = Quantity(600.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 4000.0
    )

    val COATING_CHAMBER_CELL = cellMemoize("coating_chamber") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, COATING_CHAMBER_OPTIONS.heater)
        }
    }

    val COATING_CHAMBER_BLOCK = blockOnly("coating_chamber", ::CoatingChamberBlock).withSelfDrop()

    val COATING_CHAMBER_BLOCK_ENTITY =
        blockEntityOnly("coating_chamber", COATING_CHAMBER_BLOCK, ::CoatingChamberBlockEntity)

    val COATING_CHAMBER_DELEGATE_MAP = defineDelegateMap("coating_chamber") {
        principal(0, 1, 0, machinePort)
    }

    val COATING_CHAMBER_BLOCK_ITEM = blockItemOnly("coating_chamber") {
        BigBlockItem(COATING_CHAMBER_DELEGATE_MAP.value, COATING_CHAMBER_BLOCK.get())
    }

    val COATING_CHAMBER: HeatedReactionMachine by lazy {
        HeatedReactionMachine(
            "coating_chamber",
            COATING_CHAMBER_OPTIONS,
            VACUUM_COATING_RECIPE,
            COATING_CHAMBER_BLOCK,
            COATING_CHAMBER_MENU,
            maxTemperature = 1773.15,
            driveColor = 0xFFC878F0.toInt()
        )
    }

    val COATING_CHAMBER_MENU =
        menu("coating_chamber") { id, inventory -> COATING_CHAMBER.createClientMenu(id, inventory) }

    val COATING_CHAMBER_SOUND = soundEventVariableRange("coating_chamber")

    private val CHARGE_COLORS by lazy {
        mapOf(
            Eln2Ingredients.DOPED_WAFER.get() to MyColor(58, 164, 148),
            Eln2Ingredients.COATED_WAFER.get() to MyColor(52, 84, 176),
            Eln2Ingredients.PASSIVATED_WAFER.get() to MyColor(40, 46, 78)
        )
    }

    fun chargeColor(item: Item) = CHARGE_COLORS[item] ?: MyColor(150, 156, 170)

    //#endregion

    override fun setupScreens() {
        MenuScreens.register(COATING_CHAMBER_MENU.get(), COATING_CHAMBER::createScreen)
    }

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            COATING_CHAMBER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CoatingChamberBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(COATING_CHAMBER_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
    }
}
