package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.AlternatorCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object AlternatorGameTests {
    private const val RATED_SPEED = 104.72
    private val OPTIONS get() = Eln2Kinetic.ALTERNATOR_OPTIONS

    private fun GameTestHelper.placeAlternator() = placePart(8, 8, Eln2Kinetic.ALTERNATOR_PART, FacingDirection.NORTH)

    private fun Part.alternator() = cellAs<AlternatorCell>()

    private fun <T> Part.read(action: (AlternatorCell) -> T) = graph().runSuspended {
        action(alternator())
    }

    private fun Part.spin(angularVelocity: Double) = read {
        it.kinetic.node.angularVelocity = angularVelocity
    }

    private fun GameTestHelper.connectSource(alternator: Part, potential: Double): Part {
        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val positiveWire = placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        val negativeWire = placePart(9, 8, ELECTRICAL_WIRE_ITEM)

        placePart(10, 8, GROUND_ITEM)
        checkConnected(source, positiveWire)
        checkConnected(positiveWire, alternator)
        checkConnected(alternator, negativeWire)
        source.setSourcePotential(potential)

        return source
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun alternatorHoldsItsVoltage(helper: GameTestHelper) {
        val alternator = helper.placeAlternator()
        val load = helper.placeBulbLoad(7, 7)

        helper.placePart(9, 8, GROUND_ITEM)
        checkConnected(alternator, helper.partAt(7, 8))

        val sequence = helper.startSequence()

        listOf(
            90.0 to 240.0,
            RATED_SPEED to 240.0,
            -160.0 to 240.0,
            42.5 to 120.0
        ).forEach { (speed, expected) ->
            sequence
                .thenExecuteFor(40) {
                    alternator.spin(speed)
                }
                .thenExecute {
                    val potential = alternator.read { load.loadCell.resistor.potential }.let(::abs)

                    checkClose(expected, potential, 0.02 * expected, "Lamp potential at $speed rad/s")
                }
        }

        sequence.thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun batteryDoesNotTurnTheAlternator(helper: GameTestHelper) {
        val alternator = helper.placeAlternator()

        helper.connectSource(alternator, 260.0)

        helper.startSequence()
            .thenExecuteAfter(40) {
                val (current, speed) = alternator.read {
                    Pair(it.electrical.current, it.kinetic.node.angularVelocity)
                }

                checkThat(abs(current) < 0.01 && speed == 0.0) {
                    "At a standstill the current is $current A and the speed is $speed rad/s"
                }
            }
            .thenExecuteFor(40) {
                alternator.spin(RATED_SPEED)
            }
            .thenExecute {
                val current = alternator.read { it.electrical.current }

                checkThat(abs(current) < 0.01) {
                    "Below the voltage of the battery the current is $current A"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun shortCircuitIsLimited(helper: GameTestHelper) {
        val alternator = helper.placeAlternator()

        helper.connectSource(alternator, 0.0)

        helper.startSequence()
            .thenExecuteFor(200) {
                alternator.spin(RATED_SPEED)
            }
            .thenExecute {
                val current = alternator.read { it.electrical.current }

                checkClose(!OPTIONS.maxCurrent, current, 0.05 * !OPTIONS.maxCurrent, "Short circuit current")

                checkThat(alternator.alternator().status == AlternatorCell.Status.Overloaded) {
                    "The status is ${alternator.alternator().status}"
                }

                alternator.read { it.thermal.thermalBody.temperature = Quantity(400.0) }
            }
            .thenExecuteFor(40) {
                alternator.spin(RATED_SPEED)
            }
            .thenExecute {
                val temperature = alternator.read { !it.thermal.thermalBody.temperature }

                checkThat(temperature < 400.0) {
                    "At the current limit the alternator heats up past 400 K, to $temperature K"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun alternatorConservesEnergy(helper: GameTestHelper) {
        val alternator = helper.placeAlternator()
        val source = helper.connectSource(alternator, 300.0)
        val gridSource = source.cellAs<VoltageSourceCell>().voltageSource.source

        var initialKineticEnergy = 0.0
        var initialHeat = 0.0
        var delivered = 0.0

        helper.startSequence()
            .thenExecuteFor(40) {
                alternator.spin(150.0)
            }
            .thenExecute {
                alternator.read {
                    it.thermal.thermalBody.temperature = it.environmentData.ambientTemperature
                    initialKineticEnergy = !it.kinetic.node.kineticEnergyQuantity
                    initialHeat = !it.thermal.thermalBody.energy
                    gridSource.potential = 234.0
                }
            }
            .thenExecuteFor(40) {
                delivered -= alternator.read { gridSource.potential * gridSource.current } * SECONDS_PER_TICK
            }
            .thenExecute {
                val spent = initialKineticEnergy - alternator.read { !it.kinetic.node.kineticEnergyQuantity }
                val heat = alternator.read { !it.thermal.thermalBody.energy } - initialHeat

                checkThat(spent > 20000.0) {
                    "The rotor only gave $spent J"
                }

                checkClose(spent, delivered + heat, 0.05 * spent, "Energy, $delivered J to the grid and $heat J of heat")

                checkThat(delivered > 0.85 * spent) {
                    "Only $delivered J of $spent J reached the grid"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun signalSetsTheVoltage(helper: GameTestHelper) {
        val alternator = helper.placeAlternator()
        val load = helper.placeBulbLoad(7, 7)
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        helper.placePart(9, 8, GROUND_ITEM)
        checkConnected(reference, alternator)

        val sequence = helper.startSequence()

        listOf(100.0 to 240.0, 50.0 to 120.0, 0.0 to 0.0).forEach { (signal, expected) ->
            sequence
                .thenExecuteFor(50) {
                    alternator.spin(RATED_SPEED)
                    alternator.read { referenceCell.value = signal }
                }
                .thenExecute {
                    val potential = alternator.read { load.loadCell.resistor.potential }.let(::abs)

                    checkClose(expected, potential, 5.0, "Lamp potential at a signal of $signal V")
                }
        }

        sequence
            .thenExecute {
                checkThat(alternator.alternator().status == AlternatorCell.Status.SwitchedOff) {
                    "The status is ${alternator.alternator().status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun alternatorStateIsRestored(helper: GameTestHelper) {
        val alternator = helper.placeAlternator()
        val cell = alternator.alternator()

        cell.changeSetpoint(Quantity(5000.0))
        checkClose(!OPTIONS.maxPotential, !cell.setpoint, 1e-9, "Highest setpoint")
        cell.changeSetpoint(Quantity(123.0))

        val tag = alternator.read {
            it.kinetic.node.angularVelocity = 45.0
            it.graph.toNbt()
        }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
        val restoredCell = restored.getCellByLocator(cell.locator) as AlternatorCell

        checkClose(123.0, !restoredCell.setpoint, 1e-9, "Setpoint")
        checkClose(45.0, restoredCell.kinetic.node.angularVelocity, 1e-9, "Speed")
        helper.succeed()
    }
}
