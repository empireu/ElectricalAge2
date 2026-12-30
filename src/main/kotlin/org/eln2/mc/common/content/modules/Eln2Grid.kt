@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.METER2
import org.ageseries.libage.data.MILLI
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.OHM_METER
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT_PER_METER_KELVIN
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.ChemicalElement
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicSpecVisual
import org.eln2.mc.client.render.foundation.ConnectedPartVisual
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setSpecVisualizer
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.client.render.foundation.SimpleBigBlockEntityVisual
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
import org.eln2.mc.common.content.GridPoleChannel
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.grids.GridCablePliersItem
import org.eln2.mc.common.grids.GridMaterial
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridMaterials
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.items.blacklistCreativeTab
import org.eln2.mc.common.parts.PartRegistry.partMemoizeBB
import org.eln2.mc.common.parts.foundation.PartFactory
import org.eln2.mc.common.specs.SpecRegistry.specMemoizeBB
import org.eln2.mc.common.specs.foundation.SpecFactory
import kotlin.math.PI

object Eln2Grid : ContentModule() {
    override fun registerBlockEntityVisualizers() {
        val models = mapOf<Block, PartialModel>(
            GRID_PASS_POLE_BLOCK.get() to FlwModels.GRID_PASS_POLE,
            DOUBLE_GRID_POLE_BLOCK.get() to FlwModels.DOUBLE_GRID_POLE,
            LATTICE_TOWER_BLOCK.get() to FlwModels.LATTICE_TOWER
        )

        VisualizerRegistry.setVisualizer(
            GRID_POLE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer({ context, pole, partialTick ->
                SimpleBigBlockEntityVisual(
                    context, pole, partialTick,
                    models.getValue(pole.blockState.block),
                    facing = pole.representativeFacing
                )
            }) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(GRID_POLE_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
    }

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
            GRID_INSULATED_TEXTURE,
            GRID_COPPER_MATERIAL,
            MICRO_GRID_SHAPE,
            GridMaterialCategory.MicroGrid,
            MICRO_GRID_CONDUCTOR_AREA,
            MICRO_GRID_COOLING,
            MICRO_GRID_BREAKDOWN_POTENTIAL,
            ChemicalElement.Copper.meltingPoint * 0.9,
            10,
            insulationColor = MyColor(158, 82, 48)
        )
    )

    val MICRO_GRID_CONNECT_IRON = GridMaterials.gridConnect(
        "micro_grid_iron_cable",
        GridMaterial(
            GRID_INSULATED_TEXTURE,
            GRID_IRON_MATERIAL,
            MICRO_GRID_SHAPE,
            GridMaterialCategory.MicroGrid,
            MICRO_GRID_CONDUCTOR_AREA,
            MICRO_GRID_COOLING,
            MICRO_GRID_BREAKDOWN_POTENTIAL,
            ChemicalElement.Iron.meltingPoint * 0.9,
            35,
            insulationColor = MyColor(122, 128, 134)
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
            5,
            insulationColor = MyColor(70, 70, 74)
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
    }.blacklistCreativeTab()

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
    }.blacklistCreativeTab()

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

    val MICRO_GRID_INTERFACE_PART = partMemoizeBB("micro_grid_interface", 7.8, 3.0, 7.8) {
        val terminalSize = Vector3d(7.8, 3.0, 7.8) / 16.0
        val categories = listOf(GridMaterialCategory.MicroGrid)

        PartFactory {
            GridInterfacePart(
                it,
                terminalSize,
                categories,
                MICRO_GRID_INTERFACE_CELL
            )
        }
    }

    val SIGNAL_GRID_INTERFACE_PART = partMemoizeBB("signal_grid_interface", 5.5, 2.0, 5.5) {
        val terminalSize = Vector3d(5.5, 2.0, 5.5) / 16.0
        val categories = listOf(GridMaterialCategory.SignalGrid)

        PartFactory {
            GridInterfacePart(
                it,
                terminalSize,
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
            listOf(
                GridPoleChannel(
                    "pole_channel",
                    attachment = Vector3d(0.0, 2.5, 0.0),
                    selectionBox = BoundingBox3d(Vector3d(-0.5, 0.0, -0.5), Vector3d(0.5, 3.0, 0.5)),
                    color = MyColor(204, 255, 148, 112)
                )
            ),
            listOf(GridMaterialCategory.PowerGrid),
            MICRO_GRID_ANCHOR_CELL
        )
    }.withSelfDrop()

    val GRID_PASS_POLE_BLOCK_ITEM = blockItemOnly("grid_pass_pole") {
        BigBlockItem(
            GRID_POLE_DELEGATE_MAP.value,
            GRID_PASS_POLE_BLOCK.get()
        )
    }

    private val RED_CHANNEL_COLOR = MyColor(230, 255, 70, 60)
    private val BLUE_CHANNEL_COLOR = MyColor(230, 80, 130, 255)
    private val YELLOW_CHANNEL_COLOR = MyColor(230, 255, 210, 70)
    private val GREEN_CHANNEL_COLOR = MyColor(230, 90, 220, 110)

    val DOUBLE_GRID_POLE_DELEGATE_MAP = defineDelegateMap("double_grid_pole") {
        val post = registerDelegate(
            0.32, 0.0, 0.32,
            0.68, 1.0, 0.68
        )

        delegate(
            0, 1, 0,
            AABB(0.32, 0.0, 0.32, 0.68, 1.0, 0.68),
            AABB(0.06, 0.19, 0.27, 0.94, 0.94, 0.73)
        )

        principal(0, 2, 0, post)
        principal(0, 3, 0, post)
        principal(0, 4, 0, post)

        delegate(
            0, 5, 0,
            AABB(0.32, 0.0, 0.32, 0.68, 0.72, 0.68),
            AABB(0.0, 0.0, 0.38, 1.0, 0.25, 0.62)
        )

        delegate(
            -1, 5, 0,
            AABB(0.31, 0.0, 0.38, 1.0, 0.25, 0.62),
            AABB(0.31, 0.25, 0.31, 0.69, 0.83, 0.69)
        )

        delegate(
            1, 5, 0,
            AABB(0.0, 0.0, 0.38, 0.69, 0.25, 0.62),
            AABB(0.31, 0.25, 0.31, 0.69, 0.83, 0.69)
        )
    }

    val DOUBLE_GRID_POLE_BLOCK = blockOnly("double_grid_pole") {
        fun channel(name: String, side: Double, color: MyColor) = GridPoleChannel(
            name,
            attachment = Vector3d(side, 5.72, 0.0),
            selectionBox = BoundingBox3d.fromCenterSize(
                Vector3d(side * 0.209, 1.5625, 0.0),
                Vector3d(0.37, 0.65, 0.47)
            ),
            color
        )

        GridPoleBlock(
            DOUBLE_GRID_POLE_DELEGATE_MAP.value,
            listOf(
                channel("red_channel", -1.0, RED_CHANNEL_COLOR),
                channel("blue_channel", 1.0, BLUE_CHANNEL_COLOR)
            ),
            GridMaterialCategory.entries,
            MICRO_GRID_ANCHOR_CELL
        )
    }.withSelfDrop()

    val DOUBLE_GRID_POLE_BLOCK_ITEM = blockItemOnly("double_grid_pole") {
        BigBlockItem(
            DOUBLE_GRID_POLE_DELEGATE_MAP.value,
            DOUBLE_GRID_POLE_BLOCK.get()
        )
    }

    val LATTICE_TOWER_DELEGATE_MAP = defineDelegateMap("lattice_tower") {
        val lowerMast = registerDelegate(
            0.06, 0.0, 0.06,
            0.94, 1.0, 0.94
        )

        val upperMast = registerDelegate(
            0.16, 0.0, 0.16,
            0.84, 1.0, 0.84
        )

        for (y in 1..7) {
            principal(0, y, 0, lowerMast)
        }

        for (y in 8..11) {
            principal(0, y, 0, upperMast)
        }

        delegate(
            -1, 0, 0,
            AABB(0.0, 0.0, 0.0, 0.43, 0.21, 1.0),
            AABB(0.2, 0.0, 0.06, 0.8, 1.0, 0.94)
        )

        delegate(
            1, 0, 0,
            AABB(0.57, 0.0, 0.0, 1.0, 0.21, 1.0),
            AABB(0.2, 0.0, 0.06, 0.8, 1.0, 0.94)
        )

        delegate(-1, 1, 0, AABB(0.55, 0.0, 0.06, 1.0, 1.0, 0.94))
        delegate(1, 1, 0, AABB(0.0, 0.0, 0.06, 0.45, 1.0, 0.94))

        delegate(
            0, 0, -1,
            AABB(0.0, 0.0, 0.0, 1.0, 0.21, 0.43),
            AABB(0.06, 0.0, 0.2, 0.94, 1.0, 0.8)
        )

        delegate(
            0, 0, 1,
            AABB(0.0, 0.0, 0.57, 1.0, 0.21, 1.0),
            AABB(0.06, 0.0, 0.2, 0.94, 1.0, 0.8)
        )

        delegate(0, 1, -1, AABB(0.06, 0.12, 0.37, 0.94, 1.0, 1.0))
        delegate(0, 1, 1, AABB(0.06, 0.12, 0.0, 0.94, 1.0, 0.63))

        fun arm(height: Int, length: Int, bottom: Double) {
            val top = (bottom + 0.2).coerceAtMost(1.0)
            val beam = registerDelegate(
                0.0, bottom, 0.28,
                1.0, top, 0.72
            )

            for (side in listOf(-1, 1)) {
                for (x in 1 until length) {
                    principal(side * x, height, 0, beam)
                }

                delegate(
                    side * length, height, 0,
                    AABB(0.0, bottom, 0.28, 1.0, top, 0.72),
                    AABB(0.29, 0.0, 0.29, 0.71, bottom, 0.71)
                )
            }
        }

        arm(height = 8, length = 3, bottom = 0.56)
        arm(height = 10, length = 2, bottom = 0.8)

        val lowerInsulator = registerDelegate(
            0.29, 0.4, 0.29,
            0.71, 1.0, 0.71
        )

        val upperInsulator = registerDelegate(
            0.29, 0.65, 0.29,
            0.71, 1.0, 0.71
        )

        principal(-3, 7, 0, lowerInsulator)
        principal(3, 7, 0, lowerInsulator)
        principal(-2, 9, 0, upperInsulator)
        principal(2, 9, 0, upperInsulator)
    }

    val LATTICE_TOWER_BLOCK = blockOnly("lattice_tower") {
        fun channel(name: String, x: Double, y: Double, plateHeight: Double, color: MyColor) = GridPoleChannel(
            name,
            attachment = Vector3d(x, y, 0.0),
            selectionBox = BoundingBox3d.fromCenterSize(
                Vector3d(if (x < 0.0) -0.2125 else 0.2125, plateHeight, 0.0),
                Vector3d(0.375, 0.375, 2.26)
            ),
            color
        )

        GridPoleBlock(
            LATTICE_TOWER_DELEGATE_MAP.value,
            listOf(
                channel("red_channel", -2.0, 9.75, 1.775, RED_CHANNEL_COLOR),
                channel("blue_channel", 2.0, 9.75, 1.775, BLUE_CHANNEL_COLOR),
                channel("yellow_channel", -3.0, 7.5, 1.35, YELLOW_CHANNEL_COLOR),
                channel("green_channel", 3.0, 7.5, 1.35, GREEN_CHANNEL_COLOR)
            ),
            GridMaterialCategory.entries,
            MICRO_GRID_ANCHOR_CELL
        )
    }.withSelfDrop()

    val LATTICE_TOWER_BLOCK_ITEM = blockItemOnly("lattice_tower") {
        BigBlockItem(
            LATTICE_TOWER_DELEGATE_MAP.value,
            LATTICE_TOWER_BLOCK.get()
        )
    }

    val GRID_POLE_BLOCK_ENTITY = blockEntityOnly(
        "grid_pass_pole",
        ::GridPoleBlockEntity,
        { GRID_PASS_POLE_BLOCK.get() },
        { DOUBLE_GRID_POLE_BLOCK.get() },
        { LATTICE_TOWER_BLOCK.get() }
    )

    //#endregion

    init {
        assignCategory(ItemCategory.Gear, GRID_CABLE_PLIERS)

        assignCategory(
            ItemCategory.Electrical,
            GRID_PASS_POLE_BLOCK_ITEM, DOUBLE_GRID_POLE_BLOCK_ITEM, LATTICE_TOWER_BLOCK_ITEM,
            POWER_GRID_CONNECT_COPPER.item, POWER_GRID_CONNECT_IRON.item, POWER_GRID_CONNECT_ALUMINIUM.item,
            MICRO_GRID_CONNECT_COPPER.item, MICRO_GRID_CONNECT_IRON.item,
            SIGNAL_GRID_CONNECT.item
        )
    }
}
