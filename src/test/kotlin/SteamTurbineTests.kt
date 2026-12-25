import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.NEWTON_METER
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.RADIAN_PER_SECOND
import org.ageseries.libage.data.WATT_PER_KELVIN
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.eln2.mc.common.content.SteamExpansion
import org.eln2.mc.common.content.SteamProperties
import org.eln2.mc.common.content.SteamTurbineGeneratorModel
import org.eln2.mc.common.content.SteamTurbineStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.min

class SteamTurbineTests {
    private val deltaTime = 0.01
    private val maxFlowRate = 220.0
    private val inletCapacity = 640.0
    private val relativeEfficiency = 0.85
    private val maxTorque = 4200.0
    private val ratedSpeed = 104.72
    private val governorOpenSpeed = 125.66
    private val governorClosedSpeed = 157.08
    private val breakdownSpeed = 500.0
    private val regulatorClosedTemperature = 433.15
    private val lowestBreakdownTemperature = 473.15 * 0.95
    private val band = 30.0
    private val hotSteam = 773.15
    private val ambient = 291.15
    private val condenserHeatCapacity = 385000.0

    private val steam = SteamProperties(2.0, 4.186, 2260.0, 373.15)
    private val pressureSteam = SteamProperties(2.5, 4.186, 1714.0, 523.15)

    private val model = SteamTurbineGeneratorModel(
        relativeEfficiency = relativeEfficiency,
        maxFlowRate = maxFlowRate,
        maxTorque = Quantity(maxTorque, NEWTON_METER),
        condenserMass = Quantity(1000.0, KILOGRAM),
        condenserMaterial = ChemicalElement.Copper.asMaterial,
        condenserLeakage = ConnectionParameters.DEFAULT,
        sprayConductance = Quantity(12000.0, WATT_PER_KELVIN),
        ratedAngularVelocity = Quantity(ratedSpeed, RADIAN_PER_SECOND),
        governorOpenAngularVelocity = Quantity(governorOpenSpeed, RADIAN_PER_SECOND),
        governorClosedAngularVelocity = Quantity(governorClosedSpeed, RADIAN_PER_SECOND),
        regulatorOpenTemperature = Quantity(120.0, CELSIUS),
        regulatorClosedTemperature = Quantity(160.0, CELSIUS),
        condensationBand = Quantity(band, KELVIN),
        breakdownAngularVelocity = Quantity(breakdownSpeed, RADIAN_PER_SECOND),
        breakdownTemperature = Quantity(200.0, CELSIUS),
        breakdownExplosionRadius = 3.0f
    )

    private fun expand(inlet: SteamProperties, hot: Double, cold: Double) =
        SteamExpansion.calculate(inlet, steam, hot, cold, band)

    private fun limits(
        hot: Double = hotSteam,
        cold: Double = 320.0,
        speed: Double = 0.0,
        waterFill: Double = 0.0,
        steamFill: Double = 0.0
    ) = model.limits(pressureSteam, hot, cold, speed, waterFill, steamFill)

    private fun valve(cold: Double, speed: Double) =
        limits(cold = cold, speed = speed).values.fold(1.0) { product, limit -> product * limit }

    private fun torque(flow: Double, cold: Double, speed: Double) = min(
        flow * expand(pressureSteam, hotSteam, cold).work * relativeEfficiency * model.torqueShare(speed) / ratedSpeed,
        maxTorque
    )

    @Test
    fun heatIsTheDropFromSteamToWater() {
        val expansion = expand(steam, 500.0, 300.0)
        val drop = 4.186 * 373.15 + 2260.0 + 2.0 * (500.0 - 373.15) - 4.186 * 300.0

        assertEquals(drop, expansion.heat, 1e-9)
        assertEquals(1.0, expansion.condensedFraction, 1e-12)
    }

    @Test
    fun condensedSteamNeverBeatsTheIdealHeatEngine() {
        for (inlet in listOf(steam, pressureSteam)) {
            for (hot in inlet.boilingPoint.toInt() + 1..1200 step 20) {
                for (cold in 280..343 step 3) {
                    val expansion = expand(inlet, hot.toDouble(), cold.toDouble())
                    val bestShare = 1.0 - cold.toDouble() / hot

                    assertTrue(expansion.work > 0.0 && expansion.work <= expansion.heat * bestShare) {
                        "Steam at $hot K does ${expansion.work} J of ${expansion.heat} J above $cold K"
                    }
                }
            }
        }
    }

    @Test
    fun noExpansionLowersTheEntropy() {
        for (inlet in listOf(steam, pressureSteam)) {
            for (hot in inlet.boilingPoint.toInt() + 1..1200 step 20) {
                for (cold in 280 until hot step 5) {
                    val expansion = expand(inlet, hot.toDouble(), cold.toDouble())
                    val lost = inlet.steamEntropy(hot.toDouble()) - steam.exhaustEntropy(cold.toDouble(), band)
                    val gained = (expansion.heat - expansion.work) / cold

                    assertTrue(expansion.work in 0.0..expansion.heat)
                    assertTrue(expansion.work == 0.0 || gained >= lost - 1e-9) {
                        "Steam at $hot K loses $lost J/K and the condenser at $cold K gains $gained J/K"
                    }
                }
            }
        }
    }

    @Test
    fun superheatNeverPaysForItself() {
        for (inlet in listOf(steam, pressureSteam)) {
            for (hot in inlet.boilingPoint.toInt() + 1..1100 step 25) {
                for (cold in listOf(290.0, 320.0, 340.0, 360.0, 380.0)) {
                    val cooler = expand(inlet, hot.toDouble(), cold)
                    val hotter = expand(inlet, hot + 25.0, cold)
                    val gain = relativeEfficiency * (hotter.work - cooler.work) / (hotter.heat - cooler.heat)

                    assertTrue(gain in 0.0..0.86) {
                        "A joule of superheat at $hot K returns $gain J above $cold K"
                    }
                }
            }
        }
    }

    @Test
    fun pressureSteamDoesFarMoreWorkThanPlainSteam() {
        fun share(inlet: SteamProperties) = expand(inlet, hotSteam, 325.0).let {
            it.work * relativeEfficiency / it.heat
        }

        assertTrue(share(steam) in 0.13..0.18) { "Plain steam turns ${share(steam)} into work" }
        assertTrue(share(pressureSteam) in 0.28..0.33) { "Pressure steam turns ${share(pressureSteam)} into work" }
    }

    @Test
    fun fullFlowOfPressureSteamMakesTwoHundredKilowatts() {
        val power = torque(maxFlowRate, 330.0, ratedSpeed) * ratedSpeed

        assertTrue(power in 190e3..215e3) { "The turbine makes $power W" }
    }

    @Test
    fun powerPeaksAtTheRatedSpeedAndEndsAtTwiceOfIt() {
        fun power(speed: Double) = torque(100.0, 330.0, speed) * speed

        val best = (0..250).maxBy { power(it.toDouble()) }

        assertEquals(ratedSpeed, best.toDouble(), 1.0)
        assertEquals(0.0, power(2.0 * ratedSpeed), 1e-9)
        assertEquals(0.0, power(300.0), 1e-9)
        assertEquals(2.0, model.torqueShare(-50.0), 1e-12)
    }

    @Test
    fun condensedFractionFallsSmoothlyAcrossTheBand() {
        assertEquals(1.0, steam.condensedFraction(343.15, band), 1e-12)
        assertEquals(0.5, steam.condensedFraction(358.15, band), 1e-12)
        assertEquals(0.0, steam.condensedFraction(373.15, band), 1e-12)
    }

    @Test
    fun exhaustStaysSteamAboveTheBoilingPoint() {
        val expansion = expand(steam, 800.0, 400.0)

        assertEquals(0.0, expansion.condensedFraction, 1e-12)
        assertEquals(2.0 * 400.0, expansion.heat, 1e-9)
    }

    @Test
    fun eachLimitClosesTheValve() {
        val open = limits()

        assertTrue(open.values.all { it == 1.0 }) { "The valve is not open: $open" }
        assertEquals(1.0, limits(speed = governorOpenSpeed).getValue(SteamTurbineStatus.SpeedLimited), 1e-12)
        assertEquals(0.0, limits(speed = governorClosedSpeed).getValue(SteamTurbineStatus.SpeedLimited), 1e-12)
        assertEquals(1.0, limits(speed = -200.0).getValue(SteamTurbineStatus.SpeedLimited), 1e-12)
        assertEquals(0.0, limits(waterFill = 1.0).getValue(SteamTurbineStatus.OutputFull), 1e-12)
        assertEquals(0.0, limits(steamFill = 1.0).getValue(SteamTurbineStatus.OutputFull), 1e-12)
        assertEquals(1.0, limits(waterFill = 0.5, steamFill = 0.5).getValue(SteamTurbineStatus.OutputFull), 1e-12)
        assertEquals(0.0, limits(hot = 523.15 - band).getValue(SteamTurbineStatus.SteamTooCold), 1e-12)
        assertEquals(
            0.0, limits(cold = regulatorClosedTemperature).getValue(SteamTurbineStatus.CondenserTooHot), 1e-12
        )

        assertTrue(regulatorClosedTemperature < lowestBreakdownTemperature)
        assertTrue(governorClosedSpeed < breakdownSpeed * 0.5)
    }

    @Test
    fun aSmallSupplyRunsTheTurbineSmoothly() {
        val supply = 10.0
        var stored = 0.0
        var flow = 0.0

        repeat(20 * 60 * 5) {
            stored += supply * 0.05

            repeat(5) {
                val before = flow

                flow = maxFlowRate * stored / inletCapacity
                stored -= flow * deltaTime

                assertTrue(flow - before < 0.2) { "The flow jumps from $before to $flow" }
            }
        }

        assertEquals(supply, flow, 0.1)
    }

    @Test
    fun condenserSettlesWithoutOscillatingForAnyCooling() {
        val timeStep = 0.05

        for (conductance in listOf(100.0, 400.0, 1000.0, 3000.0, 6000.0, 12000.0)) {
            var temperature = ambient
            var rate = 0.0

            repeat(72000) {
                val flow = maxFlowRate * valve(temperature, ratedSpeed)
                val expansion = expand(pressureSteam, hotSteam, temperature)
                val rejected = flow * (expansion.heat - expansion.work * relativeEfficiency)

                rate = (rejected - conductance * (temperature - ambient)) / condenserHeatCapacity

                assertTrue(rate >= -1e-9) {
                    "The condenser started cooling at $temperature K with $conductance W/K, which is an overshoot"
                }

                temperature += rate * timeStep
            }

            assertTrue(rate < 1e-3) {
                "The condenser has not settled at $temperature K with $conductance W/K"
            }

            assertTrue(temperature < lowestBreakdownTemperature) {
                "The condenser reached $temperature K with $conductance W/K"
            }
        }
    }

    @Test
    fun unloadedShaftSettlesBelowTheGovernorLimitWithoutOscillating() {
        val inertia = 10.0
        val viscousDamping = 0.05
        val coulombFriction = 0.5
        var speed = 0.0

        repeat(120000) {
            val torque = torque(maxFlowRate * valve(ambient, speed), ambient, speed)
            val acceleration = (torque - viscousDamping * speed - coulombFriction) / inertia

            assertTrue(acceleration >= -1e-9) {
                "The shaft started slowing down at $speed rad/s, which is an overshoot"
            }

            speed += acceleration * deltaTime
        }

        assertTrue(speed in governorOpenSpeed..governorClosedSpeed) {
            "The unloaded shaft settled at $speed rad/s"
        }
    }
}
