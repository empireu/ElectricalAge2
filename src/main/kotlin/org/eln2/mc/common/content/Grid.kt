package org.eln2.mc.common.content

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.AMPERE
import org.ageseries.libage.data.Current
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.ageseries.libage.data.abs
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.grids.GridTerminal
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.common.specs.foundation.CellSpec
import org.eln2.mc.common.specs.foundation.SpecCreateInfo
import org.eln2.mc.LinearLazyResettable
import org.eln2.mc.extensions.getViewRay
import org.eln2.mc.extensions.toVector3d
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.offerExternal
import org.eln2.mc.offerInternal
import kotlin.math.abs

/**
 * One of the separate lines that a pole carries. The origin is at the center of the bottom of the pole.
 * @param attachment The point where the cables hang.
 * @param selectionBox The box that the player clicks.
 * */
data class GridPoleChannel(
    val name: String,
    val attachment: Vector3d,
    val selectionBox: BoundingBox3d,
    val color: MyColor
)

class GridPoleBlock(
    val delegateMap: MultiblockDelegateMap,
    val channels: List<GridPoleChannel>,
    val categories: List<GridMaterialCategory>,
    private val cellProvider: RegistryObject<CellProvider<GridAnchorCell>>
) : UprightHorizontalDirectionCellBlock<GridAnchorCell>() {
    @Suppress("OVERRIDE_DEPRECATION")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction): Boolean {
        return true
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getRenderShape(pState: BlockState) = RenderShape.INVISIBLE

    override fun getCellProvider() = cellProvider.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GridPoleBlockEntity(pPos, pState)
}

class GridPoleBlockEntity(pos: BlockPos, state: BlockState) :
    GridCellBlockEntity<GridAnchorCell>(pos, state, Eln2Grid.GRID_POLE_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<GridPoleBlockEntity>,
    ComponentDisplay
{
    private val representativeBlock = state.block as GridPoleBlock

    override val hangsCables get() = true

    override fun createTerminals() {
        val origin = blockPos.toVector3d() + Vector3d(0.5, 0.0, 0.5)

        representativeBlock.channels.forEach { channel ->
            val center = channel.selectionBox.center
            val size = channel.selectionBox.size

            defineCellBoxTerminal(
                boundingBox(center.x, channel.selectionBox.min.y, center.z, size.x, size.y, size.z),
                attachment = origin +
                    positiveX * channel.attachment.x +
                    Vector3d.unitY * channel.attachment.y +
                    positiveZ * channel.attachment.z,
                highlightColor = channel.color,
                categories = representativeBlock.categories
            )
        }
    }

    /**
     * Also accepts a look at the insulator, for players who stand next to it.
     * */
    override fun pickTerminal(player: LivingEntity): GridTerminal? {
        val picked = super.pickTerminal(player)

        if (picked != null) {
            return picked
        }

        val ray = player.getViewRay()

        fun distanceToRay(terminal: GridTerminal): Double {
            val offset = terminal.gridEndpointInfo.attachment - ray.origin
            val distance = (offset dot ray.direction).coerceAtLeast(0.0)

            return ray.evaluate(distance) distanceTo terminal.gridEndpointInfo.attachment
        }

        return gridTerminalSystem.instances.values
            .minByOrNull(::distanceToRay)
            ?.takeIf { distanceToRay(it) < INSULATOR_REACH }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        if (!hasCell) {
            return
        }

        representativeBlock.channels.forEachIndexed { terminal, channel ->
            val current = cell.electricalAnchor.getCurrentThrough(terminal)

            if (current != null) {
                builder.translateQuantityRow(channel.name, current)
            }
        }
    }

    override val delegateMap: MultiblockDelegateMap
        get() = representativeBlock.delegateMap

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val INSULATOR_REACH = 0.6
    }
}

/**
 * Joins all cables that hang on the same terminal. Different terminals don't conduct to each other.
 * */
class GridAnchorElectricalObject(cell: Cell, val anchorResistance: Double) : ElectricalObject<Cell>(cell) {
    private val terminals = HashMap<Int, HashMap<GridConnectionCell, Resistor>>()
    private val anchorResistors get() = terminals.values.flatMap { it.values }

    val totalPowerDisplay get() = anchorResistors.sumOf { !abs(it.readouts.power) }
    val totalCurrentDisplay get() = anchorResistors.sumOf { !abs(it.readouts.current) }

    /**
     * Gets the current that goes through the [terminal], or null if no cable hangs there.
     * */
    fun getCurrentThrough(terminal: Int): Quantity<Current>? {
        val resistors = terminals[terminal]?.values
            ?: return null

        return Quantity(resistors.sumOf { !abs(it.readouts.current) } / 2.0, AMPERE)
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) =
        terminals.computeIfAbsent(m0.terminal) { HashMap() }.computeIfAbsent(gc) {
            val resistor = Resistor()
            resistor.resistance = anchorResistance
            resistor
        }.offerExternal()

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)

        terminals.values.forEach { resistors ->
            resistors.values.forEach { a ->
                resistors.values.forEach { b ->
                    if(a != b) {
                        map.join(a.offerInternal(), b.offerInternal())
                    }
                }
            }
        }
    }

    override fun clearComponents() {
        terminals.clear()
    }
}

class GridAnchorCell(ci: CellCreateInfo, crossResistance: Double) : Cell(ci) {
    override val isExclusivelyGridConnected: Boolean
        get() = true

    @Node
    val grid = GridNode(this)

    @SimObject
    val electricalAnchor = GridAnchorElectricalObject(this, crossResistance)
}

class GridAnchorSpec(ci: SpecCreateInfo, terminalSize: Vector3d, categories: List<GridMaterialCategory>) : CellSpec<GridAnchorCell>(ci, Eln2Grid.MICRO_GRID_ANCHOR_CELL.get()),
    ComponentDisplay {
    val terminal = defineCellBoxTerminal(
        0.0, 0.0, 0.0,
        terminalSize.x, terminalSize.y, terminalSize.z,
        highlightColor = MyColor(0.8f, 1.0f, 0.75f, 0.78f),
        categories = categories
    )

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(Quantity(cell.electricalAnchor.totalCurrentDisplay, AMPERE))
        builder.quantity(Quantity(cell.electricalAnchor.totalPowerDisplay, WATT))
    }
}

class GridInterfaceObject(cell: GridInterfaceCell, val tapResistance: Double, val anchorResistance: Double) : ElectricalObject<GridInterfaceCell>(cell) {
    private val tapResistor = LinearLazyResettable {
        val resistor = Resistor()
        resistor.resistance = tapResistance
        resistor
    }

    private val anchorResistors = HashMap<GridConnectionCell, Resistor>()

    // Is this useful?
    val totalCurrent get() = anchorResistors.values.sumOf { abs(it.current) } + if(tapResistor.isInitialized()) abs(!tapResistor.value.readouts.current) else 0.0
    val totalPower get() = anchorResistors.values.sumOf { abs(it.power) } + if(tapResistor.isInitialized()) abs(!tapResistor.value.readouts.power) else 0.0

    override fun offerPort(neighbor: Locator) = tapResistor.value.offerExternal()

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) =
        anchorResistors.computeIfAbsent(gc) {
            val resistor = Resistor()
            resistor.resistance = anchorResistance
            resistor
        }.offerExternal()

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)

        anchorResistors.values.forEach { a ->
            anchorResistors.values.forEach { b ->
                if(a !== b) {
                    map.join(a.offerInternal(), b.offerInternal())
                }
            }
        }

        if(tapResistor.isInitialized()) {
            anchorResistors.values.forEach {
                map.join(it.offerInternal(), tapResistor.value.offerInternal())
            }
        }
    }

    override fun clearComponents() {
        tapResistor.reset()
        anchorResistors.clear()
    }
}

class GridInterfaceCell(
    ci: CellCreateInfo,
    tapResistance: Double,
    anchorResistance: Double,
    override val electricalSize: ElectricalSize
) : Cell(ci), SidedElectricalFLBR<GridInterfaceCell> {
    @Node
    val grid = GridNode(this)

    @SimObject
    val electricalInterface = GridInterfaceObject(this, tapResistance, anchorResistance)
}

class GridInterfacePart(
    ci: PartCreateInfo,
    terminalSize: Vector3d,
    categories: List<GridMaterialCategory>,
    cell: RegistryObject<CellProvider<GridInterfaceCell>>
) : GridCellPart<GridInterfaceCell>(ci, cell.get()), ComponentDisplay, ConnectedPart {
    val terminal = defineCellBoxTerminal(
        0.0, 0.0, 0.0,
        terminalSize.x, terminalSize.y, terminalSize.z,
        highlightColor = MyColor(0.8f, 0.0f, 0.7f, 0.8f),
        categories = categories
    )

    @ClientOnly
    private var renderStateImpl = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState get() = renderStateImpl!!

    override fun getSyncTag() = ConnectedPart.pack(this)

    override fun handleSyncTag(tag: CompoundTag) = renderStateImpl!!.set(getConnectedPartsFromTag(tag))

    override fun onConnectivityChanged() = this.setSyncDirty()

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(Quantity(cell.electricalInterface.totalCurrent, AMPERE))
        builder.quantity(Quantity(cell.electricalInterface.totalPower, WATT))
    }
}

