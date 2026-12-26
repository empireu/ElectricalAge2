import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.PASCAL
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT_PER_KELVIN
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.common.content.PressureBoilerDrum
import org.eln2.mc.common.content.PressureBoilerOptions
import org.eln2.mc.common.content.PressureBoilerStatus
import org.eln2.mc.common.content.SteamProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PressureBoilerTests {
    private val timeStep = 0.05
    private val expansionFactor = 100.0
    private val boilingPoint = 523.15
    private val glowing = 1000.0
    private val waterHeat = 418.6
    private val steam = SteamProperties(2.5, 4.186, 1714.0, boilingPoint)
    private val exhaust = SteamProperties(2.0, 4.186, 2260.0, 373.15)

    private val options = PressureBoilerOptions(
        tubes = ThermalMassDefinition(ChemicalElement.Iron.asMaterial, mass = Quantity(200.0, KILOGRAM)),
        leakage = ConnectionParameters.DEFAULT,
        boilingConductance = Quantity(2600.0, WATT_PER_KELVIN),
        waterCapacity = 1200.0,
        steamCapacity = 3200.0,
        coveredFill = 0.25,
        dryFill = 0.05,
        superheat = 0.9,
        workingPressure = Quantity(3.98e6, PASCAL),
        burstPressure = Quantity(16.0e6, PASCAL),
        softeningTemperature = Quantity(500.0, CELSIUS),
        meltingTemperature = Quantity(900.0, CELSIUS),
        shockTemperature = Quantity(650.0, CELSIUS),
        crackDuration = 1.5,
        safetyValveTemperature = Quantity(265.0, CELSIUS),
        safetyValveOpenTemperature = Quantity(275.0, CELSIUS),
        safetyValveFlow = 6.0,
        minBlastRadius = 2.0,
        maxBlastRadius = 8.0,
        blastEnergy = Quantity(90.0e6, JOULE)
    )

    private inner class Boiler(water: Double, temperature: Double) {
        val drum = PressureBoilerDrum(options)
        var tubes = temperature

        init {
            drum.addWater(water, temperature, 0.0)
        }

        fun run(
            seconds: Double,
            power: Double,
            feed: Double = 0.0,
            takesSteam: Boolean = false,
            check: () -> Unit = { }
        ) {
            repeat((seconds / timeStep).toInt()) {
                if (feed > 0.0) {
                    drum.addWater(minOf(feed * timeStep, options.waterCapacity - drum.water), 291.15, tubes)
                }

                val step = drum.update(steam, expansionFactor, tubes, timeStep)

                tubes += (power * timeStep - step.tubeHeat) / options.tubeHeatCapacity

                if (takesSteam) {
                    drum.takeSteam(drum.steam)
                }

                check()
            }
        }
    }

    @Test
    fun waterMakesNoSteamBelowTheBoilingPoint() {
        val boiler = Boiler(600.0, 300.0)

        boiler.run(30.0, 500e3) {
            if (boiler.drum.waterTemperature < boilingPoint - 1.0) {
                assertEquals(0.0, boiler.drum.steam, 1e-12)
            }
        }

        boiler.run(600.0, 500e3)

        assertTrue(boiler.drum.steam > 0.0)
        assertTrue(boiler.drum.steamTemperature > boilingPoint)
    }

    @Test
    fun heatOfTheTubesEndsUpInTheWaterAndTheSteam() {
        val drum = PressureBoilerDrum(options)

        drum.addWater(400.0, 520.0, 0.0)

        val tubes = 700.0
        val energyBefore = drum.water * waterHeat * drum.waterTemperature
        var heat = 0.0
        var steamEnergy = 0.0

        repeat(400) {
            val step = drum.update(steam, expansionFactor, tubes, timeStep)

            heat += step.tubeHeat
            steamEnergy += step.steamMade * steam.steamEnthalpy(drum.steamTemperature)
            assertEquals(0.0, step.waterVented, 1e-12)
            drum.takeSteam(drum.steam)
        }

        val energyAfter = drum.water * waterHeat * drum.waterTemperature

        assertTrue(steamEnergy > 0.0)
        assertEquals(heat, energyAfter + steamEnergy - energyBefore, heat * 1e-3)
    }

    @Test
    fun aFullLoadKeepsTheTubesFarFromSofteningTooMuch() {
        val boiler = Boiler(1200.0, 520.0)

        boiler.run(1800.0, 700e3, feed = 20.0, takesSteam = true) {
            assertFalse(boiler.drum.isBursting(steam, boiler.tubes))
        }

        assertTrue(boiler.tubes < 850.0) { "The tubes reach ${boiler.tubes} K at full load" }
        assertEquals(
            PressureBoilerStatus.Boiling, boiler.drum.evaluateStatus(steam, boiler.tubes, isVenting = false)
        )
    }

    @Test
    fun theSafetyValveHoldsAClosedBoilerAsLongAsItHasWater() {
        val boiler = Boiler(1200.0, 520.0)

        boiler.run(3600.0, 1000e3, feed = 20.0) {
            assertFalse(boiler.drum.isBursting(steam, boiler.tubes)) {
                "It bursts at ${boiler.drum.pressure(steam)} with tubes at ${boiler.tubes} K"
            }
        }

        assertTrue(!boiler.drum.pressure(steam) < 6.0e6)
    }

    @Test
    fun pressureFollowsTheTemperatureOfTheWater() {
        val drum = PressureBoilerDrum(options)

        drum.addWater(500.0, boilingPoint, 0.0)
        assertEquals(3.98e6, !drum.pressure(steam), 1.0)

        val hotter = PressureBoilerDrum(options).also { it.addWater(500.0, 548.15, 0.0) }
        assertTrue(!hotter.pressure(steam) in 5.0e6..6.5e6)

        val cold = PressureBoilerDrum(options).also { it.addWater(500.0, 291.15, 0.0) }
        assertTrue(!cold.pressure(steam) < 0.05e6)
    }

    @Test
    fun aDryBoilerBurstsOnlyWhenItsTubesGetSoft() {
        val drum = PressureBoilerDrum(options)

        drum.addWater(5.0, boilingPoint, 0.0)
        assertFalse(drum.isBursting(steam, glowing))
        assertTrue(drum.isBursting(steam, 1100.0))
    }

    @Test
    fun waterOnGlowingDryTubesCracksThem() {
        val boiler = Boiler(5.0, boilingPoint)

        boiler.tubes = glowing
        assertFalse(boiler.drum.isCracked)
        boiler.drum.addWater(100.0, 291.15, boiler.tubes)
        assertTrue(boiler.drum.isCracked)
        boiler.run(1.0, 0.0)
        assertFalse(boiler.drum.isBursting(steam, boiler.tubes))
        boiler.run(1.0, 0.0)
        assertTrue(boiler.drum.isBursting(steam, boiler.tubes))
    }

    @Test
    fun waterIsSafeOnCoveredOrCoolTubes() {
        val covered = Boiler(600.0, boilingPoint)

        covered.drum.addWater(100.0, 291.15, glowing)
        assertFalse(covered.drum.isCracked)

        val cool = Boiler(5.0, boilingPoint)

        cool.drum.addWater(100.0, 291.15, 800.0)
        assertFalse(cool.drum.isCracked)
    }

    @Test
    fun safetyValveDoesNotCoolTheLastWaterBelowTheBoilingPoint() {
        val drum = PressureBoilerDrum(options)

        drum.addWater(0.5, 548.15, 0.0)
        drum.load(drum.save().also { it.putDouble("steam", options.steamCapacity) })

        val step = drum.update(steam, expansionFactor, 548.15, timeStep)

        assertTrue(drum.waterTemperature > boilingPoint - 1.0) {
            "The water is at ${drum.waterTemperature} K after venting ${step.waterVented} mB"
        }
    }

    @Test
    fun crackSurvivesSaving() {
        val drum = PressureBoilerDrum(options)

        drum.addWater(5.0, boilingPoint, 0.0)
        assertFalse(PressureBoilerDrum(options).also { it.load(drum.save()) }.isCracked)
        drum.addWater(100.0, 291.15, glowing)

        val loaded = PressureBoilerDrum(options).also { it.load(drum.save()) }

        assertTrue(loaded.isCracked)
        assertFalse(loaded.isBursting(steam, boilingPoint))
        repeat(40) { loaded.update(steam, expansionFactor, boilingPoint, timeStep) }
        assertTrue(loaded.isBursting(steam, boilingPoint))
    }

    @Test
    fun moreHotWaterMakesALargerExplosion() {
        fun radius(water: Double, temperature: Double, tubes: Double) = PressureBoilerDrum(options)
            .also { it.addWater(water, temperature, 0.0) }
            .blastRadius(exhaust, expansionFactor, tubes)

        assertEquals(8.0, radius(1200.0, boilingPoint, boilingPoint), 0.2)
        assertEquals(2.0, PressureBoilerDrum(options).blastRadius(exhaust, expansionFactor, glowing), 1e-12)
        assertTrue(radius(1200.0, 300.0, 350.0) == 2.0)
        assertTrue(radius(50.0, 300.0, glowing) < radius(300.0, 300.0, glowing))
        assertTrue(radius(300.0, 300.0, glowing) < radius(1200.0, boilingPoint, glowing))
    }
}
