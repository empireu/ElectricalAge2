package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Block
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.ResistanceHeaterCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.ThermalJointBlockEntity
import org.eln2.mc.common.content.ThermostatHeaterBlockEntity
import org.eln2.mc.common.content.ThermostatHeaterCell
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ElectricHeaterGameTests {
    private const val POTENTIAL = 240.0
    private const val RESISTANCE = 10.0
    private const val POWER = POTENTIAL * POTENTIAL / RESISTANCE

    private val POSITION = arenaPosition(8, 8)
    private val RHEOSTAT get() = Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get()
    private val RESISTANCE_HEATER get() = Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.block.get()
    private val ELECTRIC_HEATER get() = Eln2HeatGenerators.ELECTRIC_HEATER_BLOCK.block.get()

    private fun GameTestHelper.placePower() {
        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        placePart(10, 8, GROUND_ITEM)
        source.setSourcePotential(POTENTIAL)
    }

    private fun GameTestHelper.placeResistor(block: Block) =
        placeCellBlock(POSITION, block) as ResistanceHeaterBlockEntity

    private fun GameTestHelper.placeThermostatHeater() =
        placeCellBlock(POSITION, ELECTRIC_HEATER) as ThermostatHeaterBlockEntity

    private fun GameTestHelper.placeConduit(side: Direction) =
        placeCellBlock(POSITION.relative(side), Eln2Wires.THERMAL_CONDUIT_BLOCK.block.get()) as ThermalJointBlockEntity

    private fun <T> ResistanceHeaterBlockEntity.read(action: (ResistanceHeaterCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    private fun <T> ThermostatHeaterBlockEntity.read(action: (ThermostatHeaterCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    private fun CellBlockEntity<*>.isConnectedTo(other: CellBlockEntity<*>) = cell.connections.contains(other.cell)

    @GameTest(template = ARENA)
    @JvmStatic
    fun rheostatTurnsItsPowerIntoHeat(helper: GameTestHelper) {
        val rheostat = helper.placeResistor(RHEOSTAT)
        var previousTemperature = 0.0

        helper.placePower()
        rheostat.read { it.changeResistance(Quantity(RESISTANCE, OHM)) }

        helper.startSequence()
            .thenExecuteAfter(10) {
                previousTemperature = rheostat.read { !it.thermal.thermalBody.temperature }
            }
            .thenExecuteAfter(40) {
                val (power, temperature) = rheostat.read {
                    it.electrical.component.power to !it.thermal.thermalBody.temperature
                }

                val body = rheostat.cell.thermal.thermalBody
                val expectedRise = POWER * 40 * SECONDS_PER_TICK / (!body.mass * !body.material.specificHeat)

                checkClose(POWER, power, 0.01 * POWER, "Power of the rheostat")
                checkClose(expectedRise, temperature - previousTemperature, 0.1 * expectedRise, "Rise in temperature")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun rheostatHeatsConduitsAtItsFrontAndBack(helper: GameTestHelper) {
        val rheostat = helper.placeResistor(RHEOSTAT)
        val conduits = listOf(Direction.NORTH, Direction.SOUTH).map { helper.placeConduit(it) }

        conduits.forEach {
            checkThat(rheostat.isConnectedTo(it)) {
                "The rheostat does not take the conduit at ${it.blockPos}"
            }
        }

        fun temperatureOf(conduit: ThermalJointBlockEntity) = conduit.cell.graph.runSuspended {
            !conduit.cell.thermalWire.thermalBody.temperature
        }

        val initial = conduits.map { temperatureOf(it) }

        rheostat.read { it.thermal.thermalBody.temperature = Quantity(600.0, KELVIN) }

        helper.startSequence()
            .thenExecuteAfter(40) {
                conduits.zip(initial).forEach { (conduit, before) ->
                    val after = temperatureOf(conduit)

                    checkThat(after > before + 5.0) {
                        "The conduit only went from $before K to $after K"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun resistanceHeaterHeatsOnlyItsFront(helper: GameTestHelper) {
        val heater = helper.placeResistor(RESISTANCE_HEATER)
        val front = helper.placeConduit(Direction.NORTH)
        val back = helper.placeConduit(Direction.SOUTH)

        checkThat(heater.isConnectedTo(front)) {
            "The heater does not heat its front"
        }

        checkThat(!heater.isConnectedTo(back)) {
            "The heater heats its back"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun resistanceStaysInItsRange(helper: GameTestHelper) {
        val heater = helper.placeResistor(RESISTANCE_HEATER)
        val options = Eln2HeatGenerators.RESISTANCE_HEATER_OPTIONS

        heater.read {
            it.changeResistance(Quantity(1e9, OHM))
            checkClose(!options.maxResistance, !it.resistance, 1e-6, "Highest resistance")

            it.changeResistance(Quantity(0.0, OHM))
            checkClose(!options.minResistance, !it.resistance, 1e-6, "Lowest resistance")
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun settingsOfHeatersAreSaved(helper: GameTestHelper) {
        val rheostat = helper.placeCellBlock(arenaPosition(4, 4), RHEOSTAT) as ResistanceHeaterBlockEntity
        val heater = helper.placeThermostatHeater()

        val rheostatTag = rheostat.read {
            it.changeResistance(Quantity(25.0, OHM))
            it.graph.toNbt()
        }

        val heaterTag = heater.read {
            it.changeSetpoint(Quantity(555.0, KELVIN))
            it.graph.toNbt()
        }

        val restoredRheostat = CellGraph.fromNbt(rheostatTag, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(rheostat.cell.locator) as ResistanceHeaterCell

        val restoredHeater = CellGraph.fromNbt(heaterTag, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(heater.cell.locator) as ThermostatHeaterCell

        checkClose(25.0, !restoredRheostat.resistance, 1e-6, "Restored resistance")
        checkClose(25.0, restoredRheostat.electrical.component.resistance, 1e-6, "Restored resistor")
        checkClose(555.0, !restoredHeater.setpoint, 1e-6, "Restored temperature setting")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun signalLimitsTheElectricHeater(helper: GameTestHelper) {
        val heater = helper.placeThermostatHeater()
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()
        val ratedPower = !Eln2HeatGenerators.ELECTRIC_HEATER_OPTIONS.load.ratedPower

        helper.placePower()

        checkThat(heater.cell.connections.contains(reference.cell())) {
            "The signal did not connect to the front of the heater"
        }

        fun apply(signal: Double): () -> Unit = {
            heater.read {
                referenceCell.value = signal
                it.changeSetpoint(Quantity(1000.0, KELVIN))
            }
        }

        helper.startSequence()
            .thenExecute(apply(0.0))
            .thenExecuteAfter(5) {
                val (fault, power) = heater.read { it.fault to !it.inputPower }

                checkThat(fault == LoadFault.SwitchedOff) { "With a signal of 0 V the fault is $fault" }
                checkClose(0.0, power, 10.0, "Power at 0 V")
            }
            .thenExecute(apply(40.0))
            .thenExecuteAfter(5) {
                checkClose(0.4 * ratedPower, heater.read { !it.inputPower }, 0.02 * ratedPower, "Power at 40 V")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun electricHeaterHoldsItsTemperature(helper: GameTestHelper) {
        val heater = helper.placeThermostatHeater()

        helper.placePower()

        heater.read {
            it.changeSetpoint(Quantity(400.0, KELVIN))
            it.thermal.thermalBody.temperature = Quantity(380.0, KELVIN)
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                val power = heater.read { !it.inputPower }

                checkThat(power > 45e3) {
                    "The cold heater only takes $power W"
                }
            }
            .thenExecuteAfter(145) {
                val (temperature, power) = heater.read { !it.thermal.thermalBody.temperature to !it.inputPower }

                checkThat(temperature > 390.0 && temperature < 400.1) {
                    "The heater is at $temperature K instead of just below 400 K"
                }

                checkThat(power < 20e3) {
                    "The hot heater still takes $power W"
                }
            }
            .thenSucceed()
    }
}
