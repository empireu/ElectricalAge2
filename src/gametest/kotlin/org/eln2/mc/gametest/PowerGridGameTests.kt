package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.eln2.mc.MODID
import org.eln2.mc.common.content.GridConverterBlockEntity
import org.eln2.mc.common.content.GridConverterObject
import org.eln2.mc.common.content.HighPowerConverterBlockEntity
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PowerGridGameTests {
    private const val PLANT_POTENTIAL = 800.0
    private const val WORKSHOP_POTENTIAL = 480.0
    private const val MIDDLE_POTENTIAL = 360.0
    private const val LOAD_POTENTIAL = 240.0
    private const val HEAVY_LOAD = 1.28
    private const val CHAIN_LOAD = 1.6
    private const val LIGHT_LOAD = 20.0
    private const val BRANCHES = 6
    private const val SWITCHED_LOADS = 3
    private const val STEADY_TICKS = 10
    private const val MIN_SHARE = 0.94
    private const val MAX_SHARE = 1.005
    private const val MAX_IMBALANCE = 0.1
    private const val MAX_RIPPLE = 0.5

    private const val INPUT_NEGATIVE = 0
    private const val INPUT_POSITIVE = 1
    private const val OUTPUT_NEGATIVE = 2
    private const val OUTPUT_POSITIVE = 3

    private class PowerGrid(
        val stepUp: List<GridConverterBlockEntity>,
        val stepDown: List<GridConverterBlockEntity>,
        val chain: List<HighPowerConverterBlockEntity>,
        val branches: List<HighPowerConverterBlockEntity>,
        val loads: List<ResistanceHeaterBlockEntity>
    ) {
        val graph get() = stepUp.first().cell.graph
        val fullLoads = listOf(CHAIN_LOAD) + List(BRANCHES - 1) { HEAVY_LOAD }

        fun changeLoad(index: Int, resistance: Double) = graph.runSuspended {
            loads[index].cell.changeResistance(Quantity(resistance, OHM))
        }

        fun outputs() = (chain + branches).map { it.cell.converter.outputSource }

        fun describe(): String {
            fun format(value: Double) = "%.1f".format(value)

            fun describe(converter: GridConverterBlockEntity) = with(converter.cell.regulator) {
                "${format(inputPotential)}V ${format(inputPower / 1000.0)}kW -> " +
                    "${format(outputPotential)}V ${format(outputPower / 1000.0)}kW $status"
            }

            return "up ${stepUp.map(::describe)} down ${stepDown.map(::describe)} outputs ${
                outputs().map { "${format(it.potential)}V ${format(it.power / 1000.0)}kW" }
            }"
        }
    }

    private fun GameTestHelper.placeGridConverter(x: Int, z: Int): GridConverterBlockEntity {
        placeBigBlockFacingNorth(arenaPosition(x, z), Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get())

        return getBlockEntity(arenaPosition(x, z)) as? GridConverterBlockEntity
            ?: gameTestFail("Could not place a grid converter at $x $z")
    }

    private fun GameTestHelper.placeHighPowerConverter(x: Int, z: Int): HighPowerConverterBlockEntity {
        placeBigBlockFacingNorth(arenaPosition(x, z), Eln2PowerDevices.HIGH_POWER_CONVERTER_BLOCK_ITEM.get())

        return getBlockEntity(arenaPosition(x, z)) as? HighPowerConverterBlockEntity
            ?: gameTestFail("Could not place a high-power converter at $x $z")
    }

    private fun GameTestHelper.buildGrid(): PowerGrid {
        val source = placePart(0, 15, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val plant = placePart(1, 15, POWER_INTERFACE)
        val ground = placePart(0, 13, GROUND_ITEM)
        val negative = placePart(1, 13, POWER_INTERFACE)

        checkConnected(source, plant)
        checkConnected(ground, negative)

        val stepUp = listOf(placeGridConverter(1, 3), placeGridConverter(1, 7))
        val stepDown = listOf(placeGridConverter(4, 3), placeGridConverter(4, 7))
        val chain = listOf(placeHighPowerConverter(4, 10), placeHighPowerConverter(4, 12))
        val branches = (0 until BRANCHES).map { placeHighPowerConverter(10, 1 + 2 * it) }

        val loads = (0 until BRANCHES).map {
            val z = 1 + 2 * it
            val load = placeCellBlock(arenaPosition(14, z), Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get())
            val positive = placePart(13, z, POWER_INTERFACE)
            val loadGround = placePart(15, z, GROUND_ITEM)

            checkThat(load!!.cell.connections.containsAll(listOf(positive.cell(), loadGround.cell()))) {
                "Load $it is not connected on both sides"
            }

            connectTerminal(branches[it], OUTPUT_POSITIVE, positive)

            load as ResistanceHeaterBlockEntity
        }

        for (converter in stepUp) {
            connectTerminal(converter, GridConverterObject.LOW_POSITIVE, plant)
        }

        for (converter in stepUp + stepDown) {
            connectTerminal(converter, GridConverterObject.LOW_NEGATIVE, negative)
            connectTerminal(converter, GridConverterObject.HIGH_NEGATIVE, negative)
        }

        for (converter in chain + branches) {
            connectTerminal(converter, INPUT_NEGATIVE, negative)
            connectTerminal(converter, OUTPUT_NEGATIVE, negative)
        }

        stepDown.forEach { it.cell.switchMode() }

        for ((first, second) in stepUp.zip(stepDown)) {
            connectTerminals(first, GridConverterObject.HIGH_POSITIVE, second, GridConverterObject.HIGH_POSITIVE)
        }

        connectTerminals(
            stepUp[0], GridConverterObject.HIGH_POSITIVE, stepUp[1], GridConverterObject.HIGH_POSITIVE
        )
        connectTerminals(
            stepDown[0], GridConverterObject.LOW_POSITIVE, stepDown[1], GridConverterObject.LOW_POSITIVE
        )
        connectTerminals(stepDown[1], GridConverterObject.LOW_POSITIVE, chain[0], INPUT_POSITIVE)
        connectTerminals(chain[0], OUTPUT_POSITIVE, chain[1], INPUT_POSITIVE)
        connectTerminals(chain[1], OUTPUT_POSITIVE, branches[0], INPUT_POSITIVE)

        for (index in 1 until BRANCHES) {
            connectTerminals(
                stepDown[index % 2], GridConverterObject.LOW_POSITIVE, branches[index], INPUT_POSITIVE
            )
        }

        val grid = PowerGrid(stepUp, stepDown, chain, branches, loads)

        grid.graph.runSuspended {
            stepUp.forEach { it.cell.regulator.low.setPotential = PLANT_POTENTIAL }
            stepDown.forEach { it.cell.regulator.low.setPotential = WORKSHOP_POTENTIAL }
            chain[0].cell.converter.setpointPotential = Quantity(MIDDLE_POTENTIAL, VOLT)
            chain[1].cell.converter.setpointPotential = Quantity(WORKSHOP_POTENTIAL, VOLT)
            branches.forEach { it.cell.converter.setpointPotential = Quantity(LOAD_POTENTIAL, VOLT) }

            loads.zip(grid.fullLoads).forEach { (load, resistance) ->
                load.cell.changeResistance(Quantity(resistance, OHM))
            }
        }

        source.setSourcePotential(PLANT_POTENTIAL)

        return grid
    }

    private fun checkGrid(grid: PowerGrid, moment: String) = grid.graph.runSuspended {
        for ((index, source) in grid.outputs().withIndex()) {
            checkThat(source.potential in source.maxPotential * MIN_SHARE..source.maxPotential * MAX_SHARE) {
                "Converter $index doesn't hold its voltage $moment, ${grid.describe()}"
            }
        }

        for (pair in listOf(grid.stepUp, grid.stepDown)) {
            val powers = pair.map { it.cell.regulator.outputPower }

            checkThat(powers.max() - powers.min() < powers.max() * MAX_IMBALANCE) {
                "The parallel grid converters don't share the power $moment, ${grid.describe()}"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun fiveConvertersInARowFeedABranchedGrid(helper: GameTestHelper) {
        val grid = helper.buildGrid()
        val steadyPotentials = ArrayList<List<Double>>()
        val sequence = helper.startSequence()

        sequence.thenExecuteAfter(100) {
            checkGrid(grid, "after the start")

            for (index in 0 until SWITCHED_LOADS) {
                grid.changeLoad(index, LIGHT_LOAD)
            }
        }

        sequence.thenExecuteAfter(40) {
            checkGrid(grid, "after the load dropped")

            for (index in 0 until SWITCHED_LOADS) {
                grid.changeLoad(index, grid.fullLoads[index])
            }
        }

        sequence.thenExecuteAfter(40) {
            checkGrid(grid, "after the load came back")
        }

        repeat(STEADY_TICKS) {
            sequence.thenExecuteAfter(1) {
                grid.graph.runSuspended {
                    steadyPotentials.add(grid.outputs().map { it.potential })
                }
            }
        }

        sequence.thenExecute {
            for (index in steadyPotentials.first().indices) {
                val ripple = steadyPotentials.maxOf { it[index] } - steadyPotentials.minOf { it[index] }

                checkThat(ripple < MAX_RIPPLE) {
                    "The output of converter $index swings by $ripple V"
                }
            }
        }

        sequence.thenSucceed()
    }
}
