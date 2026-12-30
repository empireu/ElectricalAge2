package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.material.Fluid
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.content.ConveyorBeltBlockEntity
import org.eln2.mc.common.content.GridInterfacePart
import org.eln2.mc.common.content.PolarLightCell
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Lights
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import org.eln2.mc.common.grids.CellTerminal
import org.eln2.mc.common.grids.GridConnection
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridConnectionDescription
import org.eln2.mc.common.grids.GridEndpointPair
import org.eln2.mc.common.grids.GridMaterial
import org.eln2.mc.common.grids.GridTerminalHandle
import org.eln2.mc.common.grids.RemoteTerminalConnection
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.max

const val VOLTAGE_SOURCE_RESISTANCE = 1e-4
const val GROUND_RESISTANCE = 1e-5
const val ELECTRICAL_WIRE_RESISTANCE = 1.71e-4
const val SIGNAL_SERIES_OHMS = 1e6
const val SIGNAL_INPUT_OHMS = 1e8
const val BULB_RESISTANCE = 240.0 * 240.0 / 100.0

val ELECTRICAL_WIRE_ITEM get() = Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part
val SIGNAL_WIRE_ITEM get() = Eln2Wires.SIGNAL_WIRE.part
val VOLTAGE_SOURCE_ITEM get() = Eln2BasicComponents.VOLTAGE_SOURCE_PART
val GROUND_ITEM get() = Eln2BasicComponents.GROUND_PART
val POWER_INTERFACE get() = Eln2Grid.POWER_GRID_INTERFACE_PART

fun refinedHeatingValue(fluid: Fluid, visited: Set<Fluid> = emptySet()): Double {
    val heatingValue = FluidFuelManager.getFuel(fluid)?.let { !it.liquidHeatingValue } ?: 0.0

    if (fluid in visited) {
        return heatingValue
    }

    fun valueOf(product: Fluid?) = product?.let { refinedHeatingValue(it, visited + fluid) } ?: 0.0

    val transformations = FluidTransformationManager.getTransformations(fluid)
    val boiling = transformations?.boiling
    val condensation = transformations?.condensation
    var products = 0.0

    if (boiling != null) {
        val proportion = boiling.resultGasProportion / 1000.0

        val vapor = FluidTransformationManager.getTransformations(boiling.resultGas)?.condensation?.resultLiquid
            ?: boiling.resultGas

        products = proportion * valueOf(vapor) + (1.0 - proportion) * valueOf(boiling.resultLiquidResidue)
    }
    else if (condensation != null) {
        val proportion = condensation.resultLiquidProportion / 1000.0

        products = proportion * valueOf(condensation.resultLiquid) +
            (1.0 - proportion) * valueOf(condensation.resultGasResidue)
    }

    return max(heatingValue, products)
}

fun signalAtInput(signal: Double) = signal * SIGNAL_INPUT_OHMS / (SIGNAL_INPUT_OHMS + SIGNAL_SERIES_OHMS)

fun Part.setSourcePotential(potential: Double) {
    graph().runSuspended {
        cellAs<VoltageSourceCell>().voltageSource.source.potential = potential
    }
}

fun Part.installBulb() {
    val lightCell = cellAs<PolarLightCell>()
    val bulb = Eln2Lights.LIGHT_BULB_240V_100W.get()

    lightCell.graph.runSuspended {
        lightCell.lightBulb = bulb
        lightCell.life = 1.0
    }
}

fun GameTestHelper.placeBelt(
    position: BlockPos,
    facing: Direction = Direction.NORTH,
    block: Block = Eln2Kinetic.CONVEYOR_BELT_BLOCK.block.get()
): ConveyorBeltBlockEntity {
    val absolute = absolutePos(position)

    setBlock(position, block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing))
    block.setPlacedBy(level, absolute, level.getBlockState(absolute), makeMockPlayer(), ItemStack.EMPTY)

    return getBlockEntity(position) as? ConveyorBeltBlockEntity
        ?: gameTestFail("There is no belt at $position")
}

private fun connectWithPowerCable(
    level: ServerLevel,
    firstTerminal: CellTerminal,
    firstHandle: GridTerminalHandle,
    secondTerminal: CellTerminal,
    secondHandle: GridTerminalHandle,
    material: GridMaterial = Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get().material
) {
    val pair = GridEndpointPair.create(firstTerminal.gridEndpointInfo, secondTerminal.gridEndpointInfo)
    val connection = GridConnection.create(pair, material)
    val description = GridConnectionDescription(connection.material, connection.resistance)

    firstTerminal.beginConnectStaging(RemoteTerminalConnection(secondHandle, description))
    secondTerminal.beginConnectStaging(RemoteTerminalConnection(firstHandle, description))
    GridConnectionCell.beginStaging(firstTerminal, secondTerminal, level, connection)
    firstTerminal.addConnection()
    secondTerminal.addConnection()
    GridConnectionCell.endStaging(firstTerminal, secondTerminal)
    firstTerminal.endConnectStaging()
    secondTerminal.endConnectStaging()
}

private fun GridCellBlockEntity<*>.cellTerminal(index: Int) =
    gridTerminalSystem.instances[index] as? CellTerminal
        ?: gameTestFail("Terminal $index of $this is missing")

fun connectTerminal(level: ServerLevel, blockEntity: GridCellBlockEntity<*>, terminalIndex: Int, part: Part) {
    val interfacePart = part as GridInterfacePart
    val terminal = blockEntity.cellTerminal(terminalIndex)
    val partTerminal = interfacePart.terminal.get() as CellTerminal

    connectWithPowerCable(
        level,
        terminal,
        GridTerminalHandle.BlockEntityHandle(terminal, blockEntity),
        partTerminal,
        GridTerminalHandle.PartHandle(partTerminal, interfacePart)
    )
}

fun connectSignalTerminals(
    level: ServerLevel, first: GridCellPart<*>, firstIndex: Int, second: GridCellPart<*>, secondIndex: Int
) {
    val firstTerminal = first.gridTerminalSystem.instances[firstIndex] as CellTerminal
    val secondTerminal = second.gridTerminalSystem.instances[secondIndex] as CellTerminal

    connectWithPowerCable(
        level,
        firstTerminal,
        GridTerminalHandle.PartHandle(firstTerminal, first),
        secondTerminal,
        GridTerminalHandle.PartHandle(secondTerminal, second),
        Eln2Grid.SIGNAL_GRID_CONNECT.item.get().material
    )
}

fun connectTerminals(
    level: ServerLevel,
    first: GridCellBlockEntity<*>,
    firstIndex: Int,
    second: GridCellBlockEntity<*>,
    secondIndex: Int
) {
    val firstTerminal = first.cellTerminal(firstIndex)
    val secondTerminal = second.cellTerminal(secondIndex)

    connectWithPowerCable(
        level,
        firstTerminal,
        GridTerminalHandle.BlockEntityHandle(firstTerminal, first),
        secondTerminal,
        GridTerminalHandle.BlockEntityHandle(secondTerminal, second)
    )
}

fun GameTestHelper.connectTerminal(blockEntity: GridCellBlockEntity<*>, terminalIndex: Int, part: Part) =
    connectTerminal(level, blockEntity, terminalIndex, part)

fun GameTestHelper.connectTerminals(
    first: GridCellBlockEntity<*>,
    firstIndex: Int,
    second: GridCellBlockEntity<*>,
    secondIndex: Int
) = connectTerminals(level, first, firstIndex, second, secondIndex)

class LoadCircuit(val load: Part, val loadCell: PolarLightCell)

fun GameTestHelper.placeBulbLoad(x: Int, z: Int, withBulb: Boolean = true): LoadCircuit {
    val load = placePart(x, z, Eln2Lights.LIGHT_PART, FacingDirection.EAST)
    val wire = placePart(x, z + 1, ELECTRICAL_WIRE_ITEM)
    val ground = placePart(x, z - 1, GROUND_ITEM)

    checkConnected(wire, load)
    checkConnected(load, ground)

    if (withBulb) {
        load.installBulb()
    }

    return LoadCircuit(load, load.cellAs())
}
