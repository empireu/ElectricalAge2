package org.eln2.mc

import org.ageseries.libage.data.*
import org.eln2.mc.common.content.BraytonCycleOptions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GasTurbineTests {
    private val options = BraytonCycleOptions(
        massFlow = 1.2,
        pressureRatio = 10.0,
        compressorEfficiency = 0.84,
        turbineEfficiency = 0.88,
        partSpeedLoss = 0.4,
        ambientTemperature = Quantity(15.0, CELSIUS),
        maxInletTemperature = Quantity(1350.0, KELVIN),
        maxExhaustTemperature = Quantity(850.0, KELVIN)
    )

    private val speeds = (0..110).map { it / 100.0 }

    @Test
    fun ratedCycleMatchesASmallIndustrialTurbine() {
        val cycle = options.evaluate(1.0, 1.0)

        assertEquals(306.0e3, cycle.netPower, 3.0e3, "Net power")
        assertEquals(0.341, cycle.netPower / cycle.combustorPower, 0.005, "Efficiency")
        assertEquals(607.0, cycle.compressorOutlet, 3.0, "Air after the compressor")
        assertEquals(777.0, cycle.exhaust, 3.0, "Exhaust")
    }

    @Test
    fun energyIsConserved() {
        for (speed in speeds) {
            val cycle = options.evaluate(speed, 1.0)
            val exhaustPower = cycle.airHeatFlow * (cycle.exhaust - !options.ambientTemperature)

            assertEquals(cycle.combustorPower, cycle.netPower + exhaustPower, 1.0, "Power at the speed $speed")
        }
    }

    @Test
    fun temperaturesStayWithinTheLimits() {
        for (speed in speeds) {
            val cycle = options.evaluate(speed, 1.0)

            assertTrue(cycle.turbineInlet <= !options.maxInletTemperature + 1e-6) {
                "The blades are at ${cycle.turbineInlet} K at the speed $speed"
            }

            assertTrue(cycle.exhaust <= !options.maxExhaustTemperature + 1e-6) {
                "The exhaust is at ${cycle.exhaust} K at the speed $speed"
            }
        }
    }

    @Test
    fun compressorBrakesWithoutFuel() {
        for (speed in speeds.drop(1)) {
            val cycle = options.evaluate(speed, 0.0)

            assertEquals(0.0, cycle.combustorPower, 1e-9, "Fuel at the speed $speed")
            assertTrue(cycle.netPower < 0.0) { "It gives ${cycle.netPower} W without fuel at the speed $speed" }
        }
    }

    @Test
    fun standingRotorGivesNothing() {
        val cycle = options.evaluate(0.0, 1.0)

        assertEquals(0.0, cycle.netPower, 1e-9, "Power")
        assertEquals(0.0, cycle.powerPerRelativeSpeed, 1e-6, "Torque")
    }

    @Test
    fun moreFuelGivesMorePower() {
        val powers = (0..10).map { options.evaluate(0.9, it / 10.0).netPower }

        powers.zipWithNext().forEach { (less, more) ->
            assertTrue(more > less) { "The powers are $powers" }
        }
    }
}
