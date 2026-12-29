package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.AMPERE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.CircuitBreakerCell
import org.eln2.mc.common.content.CircuitBreakerState
import org.eln2.mc.common.content.HeatValveCell
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object LineDeviceGameTests {
    private const val POTENTIAL = 240.0

    private val CONDUIT get() = Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part

    private class BreakerCircuit(val breaker: Part, val rheostat: ResistanceHeaterBlockEntity) {
        val cell = breaker.cellAs<CircuitBreakerCell>()

        val current get() = breaker.graph().runSuspended { abs(cell.electrical.component.current) }

        fun setResistance(ohms: Double) = rheostat.cell.graph.runSuspended {
            rheostat.cell.changeResistance(Quantity(ohms, OHM))
        }
    }

    private fun GameTestHelper.placeBreakerCircuit(ohms: Double): BreakerCircuit {
        val source = placePart(4, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val breaker = placePart(5, 8, Eln2BasicComponents.CIRCUIT_BREAKER_PART, FacingDirection.EAST)

        placePart(6, 8, ELECTRICAL_WIRE_ITEM)

        val rheostat = placeCellBlock(
            arenaPosition(7, 8),
            Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get()
        ) as ResistanceHeaterBlockEntity

        placePart(8, 8, ELECTRICAL_WIRE_ITEM)
        placePart(9, 8, GROUND_ITEM)
        checkConnected(source, breaker)
        source.setSourcePotential(POTENTIAL)

        return BreakerCircuit(breaker, rheostat).also { it.setResistance(ohms) }
    }

    private fun GameTestHelper.use(part: Part) =
        part.onUsedBy(PartUseInfo(makeMockPlayer(), InteractionHand.MAIN_HAND))

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun breakerTripsAndCanBeSwitchedOnAgain(helper: GameTestHelper) {
        val circuit = helper.placeBreakerCircuit(ohms = 10.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(0.0, circuit.current, 1e-3, "Current of the breaker before it is switched on")
                circuit.cell.changeTripCurrent(Quantity(30.0, AMPERE))
                helper.use(circuit.breaker)
            }
            .thenExecuteAfter(40) {
                checkClose(24.0, circuit.current, 0.1, "Current below the limit")
                circuit.setResistance(4.0)
            }
            .thenExecuteAfter(20) {
                checkThat(circuit.cell.state == CircuitBreakerState.Tripped) {
                    "The breaker is ${circuit.cell.state} at ${circuit.current} A"
                }

                checkClose(0.0, circuit.current, 1e-3, "Current after the breaker tripped")
                circuit.setResistance(10.0)
                helper.use(circuit.breaker)
            }
            .thenExecuteAfter(20) {
                checkThat(circuit.cell.state == CircuitBreakerState.On) {
                    "The breaker did not switch on again, it is ${circuit.cell.state}"
                }

                checkClose(24.0, circuit.current, 0.1, "Current after switching it on again")
                helper.use(circuit.breaker)
            }
            .thenExecuteAfter(5) {
                checkThat(circuit.cell.state == CircuitBreakerState.Off) {
                    "The breaker did not switch off, it is ${circuit.cell.state}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakerIgnoresAShortRushOfCurrent(helper: GameTestHelper) {
        val options = Eln2BasicComponents.CIRCUIT_BREAKER_OPTIONS

        fun timeToTrip(ratio: Double) = 1.0 / options.tripRate(100.0 * ratio, 100.0)

        checkThat(options.tripRate(99.0, 100.0) < 0.0) { "The breaker trips below its limit" }
        checkClose(0.05, timeToTrip(100.0), 1e-9, "Time to trip in a short circuit")
        checkClose(0.5 / 3.0, timeToTrip(2.0), 1e-9, "Time to trip at twice the limit")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakerStateIsSaved(helper: GameTestHelper) {
        val circuit = helper.placeBreakerCircuit(ohms = 100.0)

        helper.use(circuit.breaker)

        helper.startSequence()
            .thenExecuteAfter(5) {
                val tag = circuit.breaker.graph().runSuspended {
                    circuit.cell.changeTripCurrent(Quantity(42.0, AMPERE))
                    circuit.cell.graph.toNbt()
                }

                val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
                    .getCellByLocator(circuit.cell.locator) as CircuitBreakerCell

                checkThat(restored.state == CircuitBreakerState.On) { "The restored breaker is ${restored.state}" }
                checkClose(42.0, !restored.tripCurrent, 1e-9, "Restored limit")

                checkClose(
                    !Eln2BasicComponents.CIRCUIT_BREAKER_OPTIONS.closedResistance,
                    restored.electrical.component.resistance,
                    1e-9,
                    "Restored resistance"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun heatValveOnlyLetsHeatThroughWithASignal(helper: GameTestHelper) {
        val hot = helper.placePart(7, 10, CONDUIT)
        val valve = helper.placePart(7, 9, Eln2Wires.HEAT_VALVE_PART)
        val cold = helper.placePart(7, 8, CONDUIT)
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val cell = valve.cellAs<HeatValveCell>()

        fun Part.body() = cellAs<ThermalWireCell>().thermalWire.thermalBody
        fun temperatureOf(part: Part) = part.graph().runSuspended { !part.body().temperature }

        fun setSignal(value: Double) = reference.graph().runSuspended {
            reference.cellAs<SignalReferenceCell>().value = value
        }

        checkConnected(hot, valve)
        checkConnected(valve, cold)
        checkConnected(reference, valve)
        setSignal(0.0)

        val initial = temperatureOf(cold)

        valve.graph().runSuspended {
            cell.thermal.b1.temperature = Quantity(800.0, KELVIN)
            hot.body().temperature = Quantity(800.0, KELVIN)
        }

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkClose(initial, temperatureOf(cold), 1.0, "Temperature behind the closed valve")
                checkThat(temperatureOf(hot) > 700.0) { "The hot side lost its heat, it is at ${temperatureOf(hot)} K" }
                setSignal(100.0)
            }
            .thenExecuteAfter(60) {
                val difference = temperatureOf(hot) - temperatureOf(cold)

                checkThat(temperatureOf(cold) > initial + 100.0) {
                    "The conduit behind the open valve is at ${temperatureOf(cold)} K"
                }

                checkThat(difference < 20.0) { "The two sides still differ by $difference K" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun usingTheHeatValveInvertsIt(helper: GameTestHelper) {
        val valve = helper.placePart(7, 9, Eln2Wires.HEAT_VALVE_PART)
        val cell = valve.cellAs<HeatValveCell>()

        helper.use(valve)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(1.0, valve.graph().runSuspended { cell.opening }, 1e-6, "Opening without a signal")

                val tag = valve.graph().runSuspended { cell.graph.toNbt() }
                val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
                    .getCellByLocator(cell.locator) as HeatValveCell

                checkThat(restored.isNormallyOpen) { "The valve forgot that it is open without a signal" }
            }
            .thenSucceed()
    }
}
