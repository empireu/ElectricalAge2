package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.requireLocator
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.eln2.mc.Locators
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.content.AlternatorCell
import org.eln2.mc.common.content.GridConverterCell
import org.eln2.mc.common.content.GridSwitchCell
import org.eln2.mc.common.content.RemoteControlledLoadCell
import org.eln2.mc.common.content.battery.BatteryControllerCell
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.grids.CablePort
import org.eln2.mc.common.grids.CellTerminal
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridTerminal
import org.eln2.mc.common.grids.GridTerminalHandle
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.CellPart
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.extensions.vector3d

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CablePortGameTests {
    private const val TICKS_PER_MACHINE = 2
    private const val FIRST_EDGE = 0
    private const val LAST_EDGE = 15

    private val POSITION = arenaPosition(7, 8)

    private val ITEMS get() = mapOf(
        GridMaterialCategory.MicroGrid to Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(),
        GridMaterialCategory.SignalGrid to Eln2Grid.SIGNAL_GRID_CONNECT.item.get()
    )

    private data class Port(val outside: BlockPos, val category: GridMaterialCategory)

    private class Terminal(val cell: Cell, val handle: GridTerminalHandle, val category: GridMaterialCategory) {
        val port = CablePort.findNeighbor(cell.locator, handle.terminal.terminalID)?.let {
            Port(it.requireLocator(Locators.BLOCK), category)
        }
    }

    private val CATEGORIES_BY_WIRE = mapOf(
        "electrical" to GridMaterialCategory.MicroGrid,
        "signal" to GridMaterialCategory.SignalGrid
    )

    private fun GameTestHelper.placeAnchors(item: PartRegistry.PartRegistryItem, offset: Int) = listOf(
        placePart(FIRST_EDGE, offset, item), placePart(LAST_EDGE, offset, item),
        placePart(offset, FIRST_EDGE, item), placePart(offset, LAST_EDGE, item)
    ).map { (it as GridCellPart<*>).terminalHandle() }

    private fun Cell.offeredPin(remote: Cell): ElectricalPin? =
        objects.electricalObject.offerComponent(remote.objects.electricalObject)

    private fun Cell.noticesSignal() = when (this) {
        is AlternatorCell -> electrical.isRemoteControlled
        is BatteryControllerCell -> controller.isRemoteControlled
        is GridConverterCell -> electrical.isRemoteControlled
        is GridSwitchCell -> electrical.isRemoteControlled
        is RemoteControlledLoadCell -> electrical.isRemoteControlled
        else -> true
    }

    private fun createTerminals(cell: Cell, handles: List<GridTerminalHandle>) = handles.flatMap { handle ->
        (handle.terminal as CellTerminal).categories
            .filter { it in CATEGORIES_BY_WIRE.values }
            .map { Terminal(cell, handle, it) }
    }

    private fun CellBlockEntity<*>.terminals(): List<GridTerminal> {
        val explicit = (this as? GridCellBlockEntity<*>)?.gridTerminalSystem?.instances?.values.orEmpty()

        return explicit + cablePorts.instances.values
    }

    private fun CellPart<*>.terminals(): List<GridTerminal> {
        val explicit = (this as? GridCellPart<*>)?.gridTerminalSystem?.instances?.values.orEmpty()

        return explicit + cablePorts.instances.values
    }

    private fun findTerminals(level: ServerLevel, center: BlockPos) = MachinePorts.occupiedPositions(level, center)
        .mapNotNull(level::getBlockEntity)
        .flatMap { blockEntity ->
            when (val device = (blockEntity as? MultipartBlockEntity)?.getPart(Direction.UP) ?: blockEntity) {
                is CellBlockEntity<*> -> createTerminals(
                    device.cell, device.terminals().map { GridTerminalHandle.BlockEntityHandle(it, device) }
                )

                is CellPart<*> -> createTerminals(
                    device.cell, device.terminals().map { GridTerminalHandle.PartHandle(it, device) }
                )

                else -> emptyList()
            }
        }
        .filter { it.port == null || level.getBlockState(it.port.outside).isAir }

    private fun findWirePins(level: ServerLevel, center: BlockPos, cells: Set<Cell>): Map<Port, ElectricalPin?> {
        val probes = MachinePorts.survey(level, center)
        val pins = HashMap<Port, ElectricalPin?>()

        probes.forEach { probe ->
            val category = CATEGORIES_BY_WIRE[probe.kind] ?: return@forEach
            val wire = probe.part!!.cell()

            pins[Port(probe.position, category)] = wire.connections
                .filter { it in cells }
                .firstNotNullOfOrNull { it.offeredPin(wire) }
        }

        probes.forEach { MachinePorts.remove(level, it.position) }

        return pins
    }

    private fun Terminal.findAnchor(anchors: List<GridTerminalHandle>): GridTerminalHandle {
        val attachment = handle.terminal.gridEndpointInfo.attachment
        val side = CablePort.findSide(cell.locator, handle.terminal.terminalID)

        return anchors.maxBy {
            val offset = it.terminal.gridEndpointInfo.attachment - attachment

            if (side == null) {
                -offset.norm
            }
            else {
                offset.normalized() dot side.vector3d
            }
        }
    }

    private fun connectCable(
        level: ServerLevel, terminal: Terminal, anchors: List<GridTerminalHandle>
    ): ElectricalPin? {
        val item = ITEMS.getValue(terminal.category)
        val anchor = terminal.findAnchor(anchors)
        val connection = item.createConnection(level, terminal.handle, emptyList(), anchor) ?: return null

        terminal.handle.connect(level, anchor, connection)

        val cable = terminal.cell.connections.filterIsInstance<GridConnectionCell>().single {
            it.getFullMetadata(terminal.cell).terminal == terminal.handle.terminal.terminalID
        }

        return terminal.cell.offeredPin(cable)
    }

    private fun GameTestHelper.checkMachine(
        machine: Machine, anchors: Map<GridMaterialCategory, List<GridTerminalHandle>>
    ): List<String> {
        val center = absolutePos(POSITION)
        val failures = ArrayList<String>()

        fun fail(port: Port, reason: String) {
            val position = port.outside.subtract(center).toShortString()

            failures.add("${machine.name}, ${port.category} at $position: $reason")
        }

        machine.place(level, center)

        val terminals = findTerminals(level, center)
        val wirePins = findWirePins(level, center, terminals.map { it.cell }.toSet())
        val cablePins = terminals.associateWith { connectCable(level, it, anchors.getValue(it.category)) }

        cablePins.forEach { (terminal, pin) ->
            if (terminal.port != null && (pin == null || pin !== wirePins[terminal.port])) {
                fail(terminal.port, "a cable gets $pin and a wire gets ${wirePins[terminal.port]}")
            }
        }

        wirePins.forEach { (port, pin) ->
            if (cablePins.none { (terminal, cablePin) -> terminal.category == port.category && cablePin === pin }) {
                fail(port, "no terminal for cables has the pin of the wire")
            }
        }

        terminals.filter { it.category == GridMaterialCategory.SignalGrid && !it.cell.noticesSignal() }.forEach {
            failures.add("${machine.name} ignores its signal cable")
        }

        MachinePorts.remove(level, center)

        return failures
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun everyPortForWiresHasATerminalForCables(helper: GameTestHelper) {
        helper.placeFloor()

        val anchors = mapOf(
            GridMaterialCategory.MicroGrid to helper.placeAnchors(Eln2Grid.MICRO_GRID_INTERFACE_PART, 6),
            GridMaterialCategory.SignalGrid to helper.placeAnchors(Eln2Grid.SIGNAL_GRID_INTERFACE_PART, 9)
        )
        val failures = ArrayList<String>()

        MachinePorts.MACHINES.forEachIndexed { index, machine ->
            helper.runAtTickTime((index + 1L) * TICKS_PER_MACHINE) {
                failures.addAll(helper.checkMachine(machine, anchors))
            }
        }

        helper.runAtTickTime((MachinePorts.MACHINES.size + 1L) * TICKS_PER_MACHINE) {
            checkThat(failures.isEmpty()) {
                "Ports that differ for wires and cables: ${failures.joinToString("; ")}"
            }

            helper.succeed()
        }
    }
}
