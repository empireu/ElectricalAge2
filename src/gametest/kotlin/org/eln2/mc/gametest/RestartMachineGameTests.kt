package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.AMPERE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.content.CircuitBreakerCell
import org.eln2.mc.common.content.CircuitBreakerState
import org.eln2.mc.common.content.GridConverterCell
import org.eln2.mc.common.content.GridConverterMode
import org.eln2.mc.common.content.GridSwitchCell
import org.eln2.mc.common.content.HeatValveCell
import org.eln2.mc.common.content.ResistanceHeaterCell
import org.eln2.mc.common.content.ShaftBrakeCell
import org.eln2.mc.common.content.SignalCapacitorCell
import org.eln2.mc.common.content.SignalRelayCell
import org.eln2.mc.common.content.TerminalDcToDcConverterCell
import org.eln2.mc.common.content.ThermostatHeaterCell
import org.eln2.mc.common.content.fluid.LargeTankBlockEntity
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.processing.GasCompressorBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.grids.GridConnection
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridEndpointPair
import org.eln2.mc.common.parts.foundation.PartWithCell

private const val MACHINES_PER_ROW = 10
private const val MACHINE_SPACING = 12
private const val FLOOR_RADIUS = 5
private const val MACHINE_HEIGHT = 8
private const val MACHINES_PER_TICK = 2
private const val STORED_AMOUNT = 500.0

private val MACHINE_ORIGIN = BlockPos(2048, -40, 2048)

private fun machinePosition(index: Int) = MACHINE_ORIGIN.offset(
    index % MACHINES_PER_ROW * MACHINE_SPACING,
    0,
    index / MACHINES_PER_ROW * MACHINE_SPACING
)

private fun machinePosition(name: String) = machinePosition(MachinePorts.MACHINES.indexOfFirst { it.name == name })

private fun ServerLevel.forceMachineChunks(isForced: Boolean) {
    val last = machinePosition(MachinePorts.MACHINES.size - 1)
    val size = MACHINES_PER_ROW * MACHINE_SPACING

    for (x in chunksBetween(MACHINE_ORIGIN.x - FLOOR_RADIUS, MACHINE_ORIGIN.x + size)) {
        for (z in chunksBetween(MACHINE_ORIGIN.z - FLOOR_RADIUS, last.z + MACHINE_SPACING)) {
            setChunkForced(x, z, isForced)
        }
    }
}

private fun chunksBetween(first: Int, last: Int) =
    SectionPos.blockToSectionCoord(first)..SectionPos.blockToSectionCoord(last)

private fun BlockEntity.savedCell(): Cell = when (this) {
    is CellBlockEntity<*> -> cell
    is MultipartBlockEntity -> getPart(Direction.UP)!!.cell()
    else -> gameTestFail("$this has no cell")
}

/**
 * A setting or content of a machine that has to survive a restart.
 * */
private class SavedState(
    val machine: String,
    val expected: Double,
    val change: (BlockEntity) -> Unit,
    val read: (BlockEntity) -> Double
)

private inline fun <reified C : Cell> cellState(
    machine: String,
    expected: Double,
    crossinline change: (C) -> Unit,
    crossinline read: (C) -> Double
) = SavedState(
    machine,
    expected,
    { change(it.savedCell() as C) },
    { read(it.savedCell() as C) }
)

private fun Boolean.toDouble() = if (this) 1.0 else 0.0

private fun connectHeaterToRheostat(rheostat: BlockEntity) {
    val level = rheostat.level as ServerLevel
    val heater = level.getBlockEntity(machinePosition("resistance_heater")) as CellBlockEntity<*>
    val start = (rheostat as CellBlockEntity<*>).portHandle(Direction.EAST)
    val end = heater.portHandle(Direction.WEST)
    val pair = GridEndpointPair.create(start.terminal.gridEndpointInfo, end.terminal.gridEndpointInfo)

    start.connect(level, end, GridConnection.create(pair, Eln2Grid.MICRO_GRID_CONNECT_COPPER.material))
}

private fun countPortCables(device: BlockEntity): Double {
    val port = (device as CellBlockEntity<*>).portHandle(Direction.EAST).terminal

    return device.cell.connections.filterIsInstance<GridConnectionCell>().count {
        it.getFullMetadata(device.cell).endpointInfo == port.gridEndpointInfo
    }.toDouble()
}

private val SAVED_STATES = listOf(
    SavedState("rheostat", 1.0, ::connectHeaterToRheostat, ::countPortCables),
    cellState<GridSwitchCell>("grid_switch", 1.0, { it.toggle() }, { it.isClosed.toDouble() }),
    cellState<GridConverterCell>(
        "grid_converter",
        4000.0,
        {
            it.switchMode()
            it.regulator.high.setPotential = 4000.0
        },
        {
            if (it.regulator.mode == GridConverterMode.StepDown) {
                it.regulator.high.setPotential
            }
            else {
                0.0
            }
        }
    ),
    cellState<TerminalDcToDcConverterCell>(
        "high_power_converter",
        120.0,
        { it.converter.setpointPotential = Quantity(120.0, VOLT) },
        { !it.converter.setpointPotential }
    ),
    cellState<CircuitBreakerCell>(
        "circuit_breaker",
        100.0,
        {
            it.changeTripCurrent(Quantity(100.0, AMPERE))
            it.requestState(CircuitBreakerState.On)
        },
        {
            if (it.state == CircuitBreakerState.On) {
                !it.tripCurrent
            }
            else {
                0.0
            }
        }
    ),
    cellState<ResistanceHeaterCell>(
        "rheostat", 47.0, { it.changeResistance(Quantity(47.0, OHM)) }, { !it.resistance }
    ),
    cellState<ThermostatHeaterCell>(
        "electric_heater", 612.0, { it.changeSetpoint(Quantity(612.0, KELVIN)) }, { !it.setpoint }
    ),
    cellState<HeatValveCell>("heat_valve", 1.0, { it.isNormallyOpen = true }, { it.isNormallyOpen.toDouble() }),
    cellState<ShaftBrakeCell>(
        "shaft_brake",
        0.5,
        {
            it.isApplied = true
            it.changeForce(0.5)
        },
        {
            if (it.isApplied) {
                it.force
            }
            else {
                0.0
            }
        }
    ),
    cellState<SignalCapacitorCell>(
        "signal_capacitor", 1.5, { it.changeDialPosition(1.5) }, { it.dialPosition }
    ),
    cellState<SignalRelayCell>("signal_relay", 30.0, { it.threshold = 30.0 }, { it.threshold }),
    SavedState(
        "large_steel_tank",
        STORED_AMOUNT,
        {
            (it as LargeTankBlockEntity).content.fillFractional(
                FractionalFluidStack(Fluids.WATER, STORED_AMOUNT), IFluidHandler.FluidAction.EXECUTE
            )
        },
        { (it as LargeTankBlockEntity).content.parent.amount }
    ),
    SavedState(
        "steel_pressure_tank",
        STORED_AMOUNT,
        {
            (it as PressureTankBlockEntity).compress(
                Eln2ForgeFluids.HYDROGEN.source.get(), STORED_AMOUNT, Quantity(300.0, KELVIN)
            )
        },
        { (it as PressureTankBlockEntity).content.parent.amount }
    ),
    SavedState(
        "gas_compressor",
        STORED_AMOUNT,
        {
            (it as GasCompressorBlockEntity<*>).intake.fillFractional(
                FractionalFluidStack(Eln2ForgeFluids.HYDROGEN.source.get(), STORED_AMOUNT),
                IFluidHandler.FluidAction.EXECUTE
            )
        },
        { (it as GasCompressorBlockEntity<*>).intake.amount }
    )
)

private fun ServerLevel.blockEntitiesOf(index: Int): List<BlockEntity> {
    val position = machinePosition(index)

    return BlockPos.betweenClosed(
        position.offset(-FLOOR_RADIUS, 0, -FLOOR_RADIUS),
        position.offset(FLOOR_RADIUS, MACHINE_HEIGHT, FLOOR_RADIUS)
    ).mapNotNull { getBlockEntity(it.immutable()) }
}

private fun BlockEntity.isMissingCell() = when (this) {
    is CellBlockEntity<*> -> !hasCell
    is MultipartBlockEntity -> parts.values.any { it is PartWithCell<*> && !it.hasCell }
    else -> false
}

/**
 * Places every machine of [MachinePorts] and changes the settings that [RestartMachineLoadGameTests] checks.
 * */
@GameTestHolder("eln2_save")
@PrefixGameTestTemplate(false)
object RestartMachineSaveGameTests {
    @GameTest(template = ARENA, batch = "machines", timeoutTicks = 600)
    @JvmStatic
    fun placeMachinesToBeSaved(helper: GameTestHelper) {
        val level = helper.level
        val machines = MachinePorts.MACHINES

        level.forceMachineChunks(true)

        machines.indices.forEach { index ->
            helper.runAfterDelay(1L + index / MACHINES_PER_TICK) {
                val position = machinePosition(index)

                BlockPos.betweenClosed(
                    position.offset(-FLOOR_RADIUS, -1, -FLOOR_RADIUS),
                    position.offset(FLOOR_RADIUS, -1, FLOOR_RADIUS)
                ).forEach {
                    level.setBlockAndUpdate(it, Blocks.STONE.defaultBlockState())
                }

                machines[index].place(level, position)

                checkThat(level.blockEntitiesOf(index).isNotEmpty()) {
                    "${machines[index].name} was not placed"
                }
            }
        }

        val placedAfter = 5L + machines.size / MACHINES_PER_TICK

        helper.runAfterDelay(placedAfter) {
            SAVED_STATES.forEach {
                it.change(level.getBlockEntity(machinePosition(it.machine))!!)
            }
        }

        helper.runAfterDelay(placedAfter + 20) {
            SAVED_STATES.forEach {
                val value = it.read(level.getBlockEntity(machinePosition(it.machine))!!)

                checkClose(it.expected, value, 1e-3, "State of ${it.machine} before saving")
            }

            level.forceMachineChunks(false)
            helper.succeed()
        }
    }
}

/**
 * Checks the machines placed by [RestartMachineSaveGameTests] after the server restarted.
 * */
@GameTestHolder("eln2_load")
@PrefixGameTestTemplate(false)
object RestartMachineLoadGameTests {
    @GameTest(template = ARENA, batch = "machines", timeoutTicks = 600)
    @JvmStatic
    fun machinesKeepTheirCellsAndSettings(helper: GameTestHelper) {
        val level = helper.level

        level.forceMachineChunks(true)

        helper.runAfterDelay(100) {
            val failures = ArrayList<String>()

            MachinePorts.MACHINES.forEachIndexed { index, machine ->
                val blockEntities = level.blockEntitiesOf(index)

                if (blockEntities.isEmpty()) {
                    failures.add("${machine.name} is gone")
                }

                blockEntities.filter { it.isMissingCell() }.forEach {
                    failures.add("${machine.name} has no cell in ${it.blockState.block}")
                }
            }

            SAVED_STATES.forEach {
                val value = level.getBlockEntity(machinePosition(it.machine))
                    ?.let { blockEntity -> runCatching { it.read(blockEntity) }.getOrNull() }

                if (value == null || kotlin.math.abs(value - it.expected) > 1e-3) {
                    failures.add("${it.machine} has $value instead of ${it.expected}")
                }
            }

            level.forceMachineChunks(false)

            checkThat(failures.isEmpty()) {
                failures.joinToString("; ")
            }

            helper.succeed()
        }
    }
}
