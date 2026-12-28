package org.eln2.mc

import org.ageseries.libage.data.*
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.common.content.processing.MoltenBath
import org.eln2.mc.common.content.processing.MoltenBathOptions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MoltenBathTests {
    private val options = MoltenBathOptions(
        holdingPower = Quantity(5.0, KILO * WATT),
        heatCapacity = Quantity(3.0, KILO * JOULE_PER_KELVIN),
        meltingHeat = Quantity(1.0, MEGA * JOULE)
    )

    private fun bath() = MoltenBath(options).also { it.meltingTemperature = MELTING_TEMPERATURE }

    private fun MoltenBath.run(heating: Quantity<Power>, seconds: Double) {
        repeat((seconds / TIME_STEP).toInt()) {
            step(heating, TIME_STEP)
        }
    }

    @Test
    fun meltingKeepsTheTemperature() {
        val bath = bath()

        while (bath.moltenFraction == 0.0) {
            bath.step(HEATING, TIME_STEP)
            assertTrue(bath.temperature <= MELTING_TEMPERATURE) { "The solid bath is at ${bath.temperature}" }
        }

        while (bath.moltenFraction < 1.0) {
            assertEquals(!MELTING_TEMPERATURE, !bath.temperature, 0.01, "Temperature while it melts")
            bath.step(HEATING, TIME_STEP)
        }

        bath.run(HEATING, 10.0)
        assertTrue(bath.temperature > MELTING_TEMPERATURE) { "The liquid bath stays at ${bath.temperature}" }
    }

    @Test
    fun bathSettlesWhereItLosesWhatItGets() {
        val bath = bath()

        bath.run(HEATING, 7200.0)

        assertEquals(!HEATING, !bath.loss, 0.01 * !HEATING, "Lost heat")
        assertEquals(1.125, bath.temperature / MELTING_TEMPERATURE, 0.01, "Temperature against the melting point")
    }

    @Test
    fun bathFreezesWithoutPower() {
        val bath = bath()

        bath.run(HEATING, 7200.0)
        bath.run(Quantity(0.0), 60.0)
        assertTrue(bath.moltenFraction == 1.0) { "The bath freezes within a minute" }

        bath.run(Quantity(0.0), 240.0)
        assertTrue(bath.moltenFraction == 0.0) { "${bath.moltenFraction} of the bath is still molten" }

        bath.run(Quantity(0.0), 200000.0)
        assertEquals(!STANDARD_TEMPERATURE, !bath.temperature, 5.0, "Temperature of a cold bath")
    }

    @Test
    fun holdingPowerKeepsTheBathMolten() {
        val bath = bath()

        bath.meltCompletely()
        bath.run(options.holdingPower * 1.01, 3600.0)
        assertEquals(1.0, bath.moltenFraction, 1e-6, "Molten part with enough power")

        bath.run(options.holdingPower * 0.9, 3600.0)
        assertEquals(0.0, bath.moltenFraction, 1e-6, "Molten part with too little power")
    }

    @Test
    fun bathWithoutSaltDoesNotMelt() {
        val bath = MoltenBath(options)

        bath.run(HEATING, 3600.0)
        assertEquals(0.0, bath.moltenFraction, "Molten part")
        assertTrue((!bath.temperature).isFinite()) { "The temperature is ${bath.temperature}" }
    }

    companion object {
        private const val TIME_STEP = 0.05
        private val MELTING_TEMPERATURE = Quantity(1233.0, KELVIN)
        private val HEATING = Quantity(8.0, KILO * WATT)
    }
}
