@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.world.phys.AABB
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.METER2
import org.ageseries.libage.data.MILLI
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.OHM_METER
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT_PER_METER_KELVIN
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.ChemicalElement
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicSpecVisual
import org.eln2.mc.client.render.foundation.ConnectedPartVisual
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setSpecVisualizer
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry.cellImmediate
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.content.GridAnchorCell
import org.eln2.mc.common.content.GridAnchorSpec
import org.eln2.mc.common.content.GridInterfaceCell
import org.eln2.mc.common.content.GridInterfacePart
import org.eln2.mc.common.content.GridPoleBlock
import org.eln2.mc.common.content.GridPoleBlockEntity
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.grids.GridCablePliersItem
import org.eln2.mc.common.grids.GridMaterial
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridMaterials
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.parts.PartRegistry.partMemoizeBB
import org.eln2.mc.common.parts.foundation.PartFactory
import org.eln2.mc.common.specs.SpecRegistry.specMemoizeBB
import org.eln2.mc.common.specs.foundation.SpecFactory
import kotlin.math.PI

object Eln2Grid : ContentModule() {
    override fun registerPartVisualizers() {
        setPartVisualizer<GridInterfacePart>(POWER_GRID_INTERFACE_PART.part.get()) { ctx, part ->
            ConnectedPartVisual(
                ctx, part,
                FlwModels.POWER_GRID_INTERFACE,
                FlwModels.STANDARD_CONNECTION
            )
        }

        setPartVisualizer<GridInterfacePart>(MICRO_GRID_INTERFACE_PART.part.get()) { ctx, part ->
            ConnectedPartVisual(
                ctx, part,
                FlwModels.MICRO_GRID_INTERFACE,
                FlwModels.STANDARD_CONNECTION
            )
        }

        setPartVisualizer<GridInterfacePart>(SIGNAL_GRID_INTERFACE_PART.part.get()) { ctx, part ->
            ConnectedPartVisual(
                ctx, part,
                FlwModels.SIGNAL_GRID_INTERFACE,
                FlwModels.SIGNAL_WIRE_CONNECTION.hub
            )
        }
    }

    override fun registerSpecVisualizers() {
        setSpecVisualizer<GridAnchorSpec>(Eln2Grid.MICRO_GRID_ANCHOR_SPEC.spec.get()) { ctx, spec ->
            BasicSpecVisual(
                ctx, spec,
                FlwModels.MICRO_GRID_ANCHOR
            )
        }

        setSpecVisualizer<GridAnchorSpec>(Eln2Grid.SIGNAL_GRID_ANCHOR_SPEC.spec.get()) { ctx, spec ->
            BasicSpecVisual(
                ctx, spec,
                FlwModels.SIGNAL_GRID_ANCHOR
            )
        }
    }

    val GRID_CABLE_PLIERS = item("grid_cable_pliers", ::GridCablePliersItem)

    // PS. this is a supplier, it's fine on the server side.
    val GRID_COPPER_TEXTURE = GridMaterials.gridAtlasSprite("copper_cable")
    val GRID_IRON_TEXTURE = GridMaterials.gridAtlasSprite("iron_cable")
    val GRID_ALUMINIUM_TEXTURE = GridMaterials.gridAtlasSprite("aluminium_cable")
    val GRID_INSULATED_TEXTURE = GridMaterials.gridAtlasSprite("insulated_cable")

    //#region Grid Render Shapes

    val POWER_GRID_SHAPE = GridMaterial.Catenary(
        8, 0.05,
        2.0 * PI * 0.1, 0.25
    )

    val HEAVY_POWER_GRID_SHAPE = GridMaterial.Catenary(
        8, 0.1,
        2.0 * PI * 0.1, 0.25
    )

    val MICRO_GRID_SHAPE = GridMaterial.Straight(
        8, 0.01,
        2.0 * PI * 0.1, 1.0
    )

    val SIGNAL_GRID_SHAPE = GridMaterial.Straight(
        4, 0.01,
        2.0 * PI * 0.1, 1.0
    )

    //#endregion

    //#region Simulation Materials (physical properties of conductor material)

    private val GRID_COPPER_MATERIAL = ChemicalElement.Copper.asMaterial.copy(
        label = "Grid Copper Wire",
        electricalResistivity = Quantity(1.68e-8, OHM_METER)
    )

    private val GRID_IRON_MATERIAL = ChemicalElement.Iron.asMaterial.copy(
        label = "Grid Iron Wire",
        electricalResistivity = Quantity(9.7e-8, OHM_METER)
    )

    private val GRID_ALUMINIUM_MATERIAL = ChemicalElement.Aluminum.asMaterial.copy(
        label = "Grid Aluminium Wire",
        electricalResistivity = Quantity(2.7e-8, OHM_METER)
    )

    private val GRID_SIGNAL_MATERIAL = GRID_COPPER_MATERIAL.copy(
        label = "Signal Copper Wire"
    )

    private val POWER_GRID_CONDUCTOR_AREA = Quantity(150e-6, METER2)
    private val HEAVY_POWER_GRID_CONDUCTOR_AREA = Quantity(300e-6, METER2)
    private val MICRO_GRID_CONDUCTOR_AREA = Quantity(16e-6, METER2)
    private val SIGNAL_GRID_CONDUCTOR_AREA = Quantity(2.5e-6, METER2)

    private val POWER_GRID_COOLING = Quantity(0.5, WATT_PER_METER_KELVIN)
    private val HEAVY_POWER_GRID_COOLING = Quantity(0.7, WATT_PER_METER_KELVIN)
    private val MICRO_GRID_COOLING = Quantity(0.2, WATT_PER_METER_KELVIN)
    private val SIGNAL_GRID_COOLING = Quantity(0.1, WATT_PER_METER_KELVIN)

    val MICRO_GRID_BREAKDOWN_POTENTIAL = Quantity(1000.0, VOLT)

    //#endregion

    //#region Connects (cable items and materials)

    val POWER_GRID_CONNECT_COPPER = GridMaterials.gridConnect(
        "power_grid_copper_cable",
        GridMaterial(
            GRID_COPPER_TEXTURE,
            GRID_COPPER_MATERIAL,
            POWER_GRID_SHAPE,
            GridMaterialCategory.PowerGrid,
            POWER_GRID_CONDUCTOR_AREA,
            POWER_GRID_COOLING,
            null,
            ChemicalElement.Copper.meltingPoint * 0.9,
            25
        )
    )

    val POWER_GRID_CONNECT_IRON = GridMaterials.gridConnect(
        "power_grid_iron_cable",
        GridMaterial(
            GRID_IRON_TEXTURE,
            GRID_IRON_MATERIAL,
            POWER_GRID_SHAPE,
            GridMaterialCategory.PowerGrid,
            POWER_GRID_CONDUCTOR_AREA,
            POWER_GRID_COOLING,
            null,
            ChemicalElement.Iron.meltingPoint * 0.9,
            150
        )
    )

    val POWER_GRID_CONNECT_ALUMINIUM = GridMaterials.gridConnect(
        "power_grid_aluminium_cable",
        GridMaterial(
            GRID_ALUMINIUM_TEXTURE,
            GRID_ALUMINIUM_MATERIAL,
            HEAVY_POWER_GRID_SHAPE,
            GridMaterialCategory.PowerGrid,
            HEAVY_POWER_GRID_CONDUCTOR_AREA,
            HEAVY_POWER_GRID_COOLING,
            null,
            ChemicalElement.Aluminum.meltingPoint * 0.9,
            25
        )
    )

    val MICRO_GRID_CONNECT_COPPER = GridMaterials.gridConnect(
        "micro_grid_copper_cable",
        GridMaterial(
            GRID_COPPER_TEXTURE,
            GRID_COPPER_MATERIAL,
            MICRO_GRID_SHAPE,
            GridMaterialCategory.MicroGrid,
            MICRO_GRID_CONDUCTOR_AREA,
            MICRO_GRID_COOLING,
            MICRO_GRID_BREAKDOWN_POTENTIAL,
            ChemicalElement.Copper.meltingPoint * 0.9,
            10
        )
    )

    val MICRO_GRID_CONNECT_IRON = GridMaterials.gridConnect(
        "micro_grid_iron_cable",
        GridMaterial(
            GRID_IRON_TEXTURE,
            GRID_IRON_MATERIAL,
            MICRO_GRID_SHAPE,
            GridMaterialCategory.MicroGrid,
            MICRO_GRID_CONDUCTOR_AREA,
            MICRO_GRID_COOLING,
            MICRO_GRID_BREAKDOWN_POTENTIAL,
            ChemicalElement.Iron.meltingPoint * 0.9,
            35
        )
    )

    val SIGNAL_GRID_CONNECT = GridMaterials.gridConnect(
        "signal_grid_cable",
        GridMaterial(
            GRID_INSULATED_TEXTURE,
            GRID_SIGNAL_MATERIAL,
            SIGNAL_GRID_SHAPE,
            GridMaterialCategory.SignalGrid,
            SIGNAL_GRID_CONDUCTOR_AREA,
            SIGNAL_GRID_COOLING,
            null,
            Quantity(140.0, CELSIUS),
            5
        )
    )

    //#endregion

    //#region Anchors (anchor cells and anchor specs)

    val MICRO_GRID_ANCHOR_CELL = cellImmediate("micro_grid_anchor") {
        GridAnchorCell(
            it,
            !Quantity(1e-5, OHM)
        )
    }

    val SIGNAL_GRID_ANCHOR_CELL = cellImmediate("signal_grid_anchor") {
        GridAnchorCell(
            it,
            !Quantity(1e-5, OHM)
        )
    }

    val MICRO_GRID_ANCHOR_SPEC = specMemoizeBB("micro_grid_anchor", FlwModels.MICRO_GRID_ANCHOR, 1.0, 1.5, 1.0) {
        val terminalSize = Vector3d(1.0 / 16.0, 1.5 / 16.0, 1.0 / 16.0)
        val categories = listOf(GridMaterialCategory.MicroGrid)

        SpecFactory {
            GridAnchorSpec(
                it,
                terminalSize,
                categories
            )
        }
    }

    val SIGNAL_GRID_ANCHOR_SPEC = specMemoizeBB("signal_grid_anchor", FlwModels.SIGNAL_GRID_ANCHOR, 1.0, 1.5, 1.0) {
        val terminalSize = Vector3d(1.0 / 16.0, 1.5 / 16.0, 1.0 / 16.0)
        val categories = listOf(GridMaterialCategory.SignalGrid)

        SpecFactory {
            GridAnchorSpec(
                it,
                terminalSize,
                categories
            )
        }
    }

    //#endregion

    //#region Interfaces (interface cells and interface parts)

    val POWER_GRID_INTERFACE_CELL = cellImmediate("power_grid_interface") {
        GridInterfaceCell(
            it,
            !Quantity(0.25, MILLI * OHM),
            !Quantity(0.2, MILLI * OHM),
            ElectricalSize.Standard
        )
    }

    val POWER_GRID_INTERFACE_PART = partMemoizeBB("power_grid_interface", 4.0, 8.0, 4.0) {
        val terminalSize = Vector3d(4.0 / 16.0, 8.0 / 16.0, 4.0 / 16.0) * 1.01
        val categories = listOf(GridMaterialCategory.PowerGrid)

        PartFactory {
            GridInterfacePart(
                it,
                terminalSize,
                categories,
                POWER_GRID_INTERFACE_CELL
            )
        }
    }

    val MICRO_GRID_INTERFACE_CELL = cellImmediate("micro_grid_interface") {
        GridInterfaceCell(
            it,
            !Quantity(0.05, MILLI * OHM),
            !Quantity(0.0156, MILLI * OHM),
            ElectricalSize.Standard
        )
    }

    val SIGNAL_GRID_INTERFACE_CELL = cellImmediate("signal_grid_interface") {
        GridInterfaceCell(
            it,
            !Quantity(3.5, MILLI * OHM),
            !Quantity(6.1, MILLI * OHM),
            ElectricalSize.Signal
        )
    }

    val MICRO_GRID_INTERFACE_PART = partMemoizeBB("micro_grid_interface", 4.0, 4.0, 4.0) {
        val categories = listOf(GridMaterialCategory.MicroGrid)

        PartFactory {
            GridInterfacePart(
                it,
                Vector3d(2.0 / 16.0, 4.0 / 16.0, 2.0 / 16.0),
                categories,
                MICRO_GRID_INTERFACE_CELL
            )
        }
    }

    val SIGNAL_GRID_INTERFACE_PART = partMemoizeBB("signal_grid_interface", 2.85, 4.0, 2.85) {
        val categories = listOf(GridMaterialCategory.SignalGrid)

        PartFactory {
            GridInterfacePart(
                it,
                Vector3d(2.0 / 16.0, 4.0 / 16.0, 2.0 / 16.0),
                categories,
                SIGNAL_GRID_INTERFACE_CELL
            )
        }
    }

    //#endregion

    //#region Poles (delegate maps and block entities)

    val GRID_POLE_DELEGATE_MAP = defineDelegateMap("grid_pole") {
        val column = registerDelegate(
            0.35, 0.0, 0.35,
            0.65, 1.0, 0.65
        )

        principal(0, 1, 0, column)
        principal(0, 2, 0, column)
    }

    val GRID_PASS_POLE_BLOCK = blockOnly("grid_pass_pole") {
        GridPoleBlock(
            GRID_POLE_DELEGATE_MAP.value,
            Vector3d(0.5, 2.5, 0.5),
            MICRO_GRID_ANCHOR_CELL
        )
    }.withSelfDrop()

    val GRID_PASS_THROUGH_POLE_BLOCK_ENTITY = blockEntityOnly("grid_pass_pole", GRID_PASS_POLE_BLOCK) { pos, state ->
        GridPoleBlockEntity(
            representativeBlock = GRID_PASS_POLE_BLOCK.get(),
            pos,
            state
        )
    }

    val GRID_PASS_POLE_BLOCK_ITEM = blockItemOnly("grid_pass_pole") {
        BigBlockItem(
            GRID_POLE_DELEGATE_MAP.value,
            GRID_PASS_POLE_BLOCK.get()
        )
    }

    //#endregion

    init {
        assignCategory(ItemCategory.Gear, GRID_CABLE_PLIERS)

        assignCategory(
            ItemCategory.Electrical,
            GRID_PASS_POLE_BLOCK_ITEM,
            POWER_GRID_CONNECT_COPPER.item, POWER_GRID_CONNECT_IRON.item, POWER_GRID_CONNECT_ALUMINIUM.item,
            MICRO_GRID_CONNECT_COPPER.item, MICRO_GRID_CONNECT_IRON.item,
            SIGNAL_GRID_CONNECT.item
        )
    }
}
