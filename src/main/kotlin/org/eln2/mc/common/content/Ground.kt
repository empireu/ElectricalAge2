package org.eln2.mc.common.content

import net.minecraft.nbt.CompoundTag
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.eln2.mc.ClientOnly
import org.eln2.mc.OnServerThread
import org.eln2.mc.client.render.foundation.ConnectedPart
import org.eln2.mc.client.render.foundation.ConnectedPartRenderState
import org.eln2.mc.client.render.foundation.ConnectedPartRenderStateImpl
import org.eln2.mc.client.render.foundation.getConnectedPartsFromTag
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.common.specs.foundation.CellSpec
import org.eln2.mc.common.specs.foundation.SpecCreateInfo
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

class GroundCell(ci: CellCreateInfo) : Cell(ci), SidedElectricalFLBR<GroundCell> {
    override val electricalSize: ElectricalSize
        get() = ElectricalSize.Standard

    @SimObject
    val ground = GroundObject(self())

    @Node
    val grid = GridNode(self())

    @OnServerThread
    fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(Quantity(ground.resistors.resistance, OHM))
        builder.quantity(ground.resistors.totalCurrentDisplay)
        builder.quantity(ground.resistors.totalPowerDisplay)
    }
}

class GroundPart(ci: PartCreateInfo) :
    GridCellPart<GroundCell>(ci, Eln2BasicComponents.GROUND_CELL.get()),
    ComponentDisplay,
    ConnectedPart
{
    val terminal = defineCellBoxTerminal(
        0.0, 0.0, 0.0,
        placement.provider.placementCollisionSize.x,
        placement.provider.placementCollisionSize.y,
        placement.provider.placementCollisionSize.z
    )

    @ClientOnly
    private val connectedRenderStateImplementation = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState
        get() = connectedRenderStateImplementation!!

    override fun getSyncTag() = ConnectedPart.pack(this)

    override fun handleSyncTag(tag: CompoundTag) {
        connectedRenderStateImplementation!!.set(getConnectedPartsFromTag(tag))
    }

    override fun onConnectivityChanged() {
        this.setSyncDirty()
    }

    override fun submitDisplay(builder: ComponentDisplayList) = cell.submitDisplay(builder)
}

class GroundSpec(ci: SpecCreateInfo) : CellSpec<GroundCell>(ci, Eln2BasicComponents.GROUND_CELL.get()), ComponentDisplay {
    val terminal = defineCellBoxTerminal(
        0.0, 0.0, 0.0,
        placement.provider.placementCollisionSize.x,
        placement.provider.placementCollisionSize.y,
        placement.provider.placementCollisionSize.z
    )

    override fun submitDisplay(builder: ComponentDisplayList) = cell.submitDisplay(builder)
}
