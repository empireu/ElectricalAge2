import org.ageseries.libage.sim.electrical.ElectricalCircuitForestBuilder
import org.ageseries.libage.sim.electrical.ElectricalSimulation
import org.ageseries.libage.sim.electrical.PotentialSource
import org.ageseries.libage.sim.electrical.PowerSource
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.common.content.GridConverterMode
import org.eln2.mc.common.content.GridConverterPortRating
import org.eln2.mc.common.content.GridConverterRating
import org.eln2.mc.common.content.GridConverterRegulator
import org.eln2.mc.common.content.GridConverterStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class GridConverterRegulatorTests {
    private val dt = 0.01

    private val rating = GridConverterRating(
        power = 500e3,
        efficiency = 0.97,
        low = GridConverterPortRating(
            minPotential = 100.0,
            maxPotential = 800.0,
            defaultPotential = 240.0,
            seriesResistance = 0.3e-3,
            capacitance = 0.6,
            minEquivalentResistance = 0.1,
            characteristicResistance = 1.0
        ),
        high = GridConverterPortRating(
            minPotential = 1000.0,
            maxPotential = 10000.0,
            defaultPotential = 10000.0,
            seriesResistance = 0.2,
            capacitance = 1e-3,
            minEquivalentResistance = 1.0,
            characteristicResistance = 10.0
        )
    )

    private inner class Network(
        alternators: Int = 0,
        lineResistance: Double = 0.44,
        loadResistance: Double,
        gridPotential: Double = 10000.0,
        deliveredPotential: Double = 240.0,
        plantPotential: Double = 400.0
    ) {
        private val plant = PotentialSource().also { it.potential = plantPotential }

        private val weakPlant = PowerSource().also {
            it.maxPotential = plantPotential
            it.targetPower = alternators * ALTERNATOR_POWER
        }

        private val plantResistor = Resistor().also { it.resistance = 1e-3 }
        private val line = Resistor().also { it.resistance = lineResistance }
        private val simulations: List<ElectricalSimulation>

        val load = Resistor().also { it.resistance = loadResistance }
        val stepUp = GridConverterRegulator(rating)
        val stepDown = GridConverterRegulator(rating)
        val stations = listOf(stepUp, stepDown)

        var command = 1.0
        var thermalLimit = 1.0
        var heat = 0.0
        var highestIterationCount = 0

        val deliveredPower get() = load.power
        val linePower get() = line.power

        init {
            val builder = ElectricalCircuitForestBuilder()
            val source = if (alternators > 0) weakPlant else plant

            stepUp.low.setPotential = plantPotential
            stepUp.high.setPotential = gridPotential
            stepDown.high.setPotential = gridPotential
            stepDown.low.setPotential = deliveredPotential
            stepDown.switchMode()

            builder.add(source, plantResistor, line, load)

            stations.forEach {
                it.addComponents(builder)
                it.connectComponents(builder)
            }

            builder.join(source.positive, plantResistor.positive)
            builder.join(plantResistor.negative, stepUp.positivePin(stepUp.low))
            builder.join(stepUp.positivePin(stepUp.high), line.positive)
            builder.join(line.negative, stepDown.positivePin(stepDown.high))
            builder.join(stepDown.positivePin(stepDown.low), load.positive)

            builder.ground(source.negative)
            builder.ground(load.negative)

            stations.forEach {
                builder.ground(it.negativePin(it.low))
                builder.ground(it.negativePin(it.high))
            }

            simulations = builder.build(dt, true, ElectricalSimulation.ConstructionOptions(1e12)).solvers.toList()
        }

        fun run(seconds: Double, check: () -> Unit = { }) {
            repeat((seconds / dt).toInt()) {
                stations.forEach { it.prepare(command, thermalLimit, dt) }

                simulations.forEach {
                    it.step()
                    highestIterationCount = maxOf(highestIterationCount, it.lastPowerSourceIterationCount)
                }

                stations.forEach { heat += it.settle(dt) }
                check()
            }
        }
    }

    private fun assertWithin(expected: Double, actual: Double, tolerance: Double, label: String) {
        assertTrue(abs(expected - actual) <= tolerance) {
            "$label: expected $expected within $tolerance, got $actual"
        }
    }

    private fun resistanceFor(power: Double, potential: Double = 240.0) = potential * potential / power

    @Test
    fun deliversTheSetPotentialOverALongLine() {
        val network = Network(loadResistance = resistanceFor(300e3))

        network.run(10.0)

        assertWithin(240.0, network.load.potential, 5.0, "Delivered potential")
        assertWithin(10000.0, network.stepUp.outputPotential, 200.0, "Potential of the line")
        assertEquals(GridConverterStatus.Working, network.stepUp.status)
        assertEquals(GridConverterStatus.Working, network.stepDown.status)

        val efficiency = network.deliveredPower / network.stepUp.inputPower

        assertWithin(0.94, efficiency, 0.01, "Efficiency of both stations and the line")
    }

    @Test
    fun reachesTheRatedPower() {
        val network = Network(loadResistance = resistanceFor(470e3))

        network.run(10.0)

        assertWithin(240.0, network.load.potential, 8.0, "Delivered potential")
    }

    @Test
    fun recoversFromLoadSteps() {
        for (gridPotential in listOf(1000.0, 4000.0, 10000.0)) {
            val network = Network(loadResistance = resistanceFor(1e3), gridPotential = gridPotential)

            repeat(3) {
                network.load.resistance = resistanceFor(1e3)
                network.run(3.0)
                assertWithin(240.0, network.load.potential, 5.0, "Potential at 1 kW over $gridPotential V")

                network.load.resistance = resistanceFor(100e3)
                network.run(5.0)
                assertWithin(240.0, network.load.potential, 5.0, "Potential at 100 kW over $gridPotential V")
            }
        }
    }

    @Test
    fun staysSteadyAtTheLowestPotentials() {
        val network = Network(
            loadResistance = resistanceFor(60e3, 100.0), deliveredPotential = 100.0, plantPotential = 100.0
        )

        network.run(5.0)

        network.run(5.0) {
            assertWithin(100.0, network.load.potential, 3.0, "Delivered potential")
        }
    }

    @Test
    fun overloadedPlantDoesNotCollapse() {
        val network = Network(alternators = 3, loadResistance = resistanceFor(450e3))
        var lowest = Double.MAX_VALUE

        network.run(20.0)
        network.run(10.0) { lowest = minOf(lowest, network.deliveredPower) }

        assertTrue(lowest > 220e3) { "Three alternators only deliver $lowest W under an overload" }

        network.load.resistance = resistanceFor(200e3)
        network.run(5.0)

        assertWithin(240.0, network.load.potential, 5.0, "Potential after the overload")
    }

    @Test
    fun longThinLineDoesNotCollapse() {
        val network = Network(
            lineResistance = 40.0, loadResistance = resistanceFor(450e3), gridPotential = 4000.0
        )

        network.run(20.0)

        assertTrue(network.deliveredPower > 50e3) {
            "The line only delivers ${network.deliveredPower} W"
        }

        assertEquals(GridConverterStatus.LowInput, network.stepDown.status)
        assertTrue(network.stepDown.inputPotential > 4000.0 * GridConverterRegulator.EMPTY_INPUT)
    }

    @Test
    fun shortCircuitStaysWithinTheRatedPower() {
        val network = Network(loadResistance = 1e-4)
        var highest = 0.0

        network.run(5.0) { highest = maxOf(highest, network.stepDown.outputPower) }

        assertTrue(highest < rating.power * 1.02) { "The short circuit takes $highest W" }
        assertEquals(GridConverterStatus.Overloaded, network.stepDown.status)
    }

    @Test
    fun heatLowersThePower() {
        val network = Network(loadResistance = 1e-4)

        network.thermalLimit = 0.1
        network.run(5.0)

        assertTrue(network.stepDown.outputPower < rating.power * 0.102)
        assertEquals(GridConverterStatus.Hot, network.stepDown.status)
    }

    @Test
    fun commandScalesTheOutputAndSwitchesItOff() {
        val network = Network(loadResistance = resistanceFor(100e3))

        network.run(5.0)
        network.command = 0.95
        network.run(5.0)
        assertWithin(9500.0, network.stepUp.outputPotential, 100.0, "Scaled potential")

        network.command = 0.0
        network.run(5.0)
        assertWithin(0.0, network.deliveredPower, 1.0, "Power while switched off")
        assertEquals(GridConverterStatus.SwitchedOff, network.stepUp.status)
    }

    @Test
    fun energyIsConserved() {
        val network = Network(loadResistance = resistanceFor(300e3))

        network.run(5.0)

        val stored = network.stations.sumOf { it.energyBuffer }
        val heatBefore = network.heat
        var absorbed = 0.0
        var spent = 0.0

        network.run(5.0) {
            absorbed += (network.stepUp.inputPower + network.stepUp.input.resistor.power) * dt
            spent += (network.deliveredPower + network.linePower) * dt
        }

        spent += network.heat - heatBefore + network.stations.sumOf { it.energyBuffer } - stored

        assertWithin(absorbed, spent, absorbed * 1e-3, "Energy")
    }

    @Test
    fun switchingTheModeReturnsTheEnergyOfTheCapacitor() {
        val regulator = GridConverterRegulator(rating)

        regulator.low.capacitor.lastPotential = 400.0

        assertWithin(0.5 * 0.6 * 400.0 * 400.0, regulator.switchMode(), 1e-6, "Energy")
        assertEquals(GridConverterMode.StepDown, regulator.mode)
        assertTrue(regulator.input === regulator.high && regulator.output === regulator.low)
        assertEquals(0.0, regulator.low.capacitor.lastPotential)
    }

    @Test
    fun potentialsStayInTheirRange() {
        val port = GridConverterRegulator(rating).high

        port.setPotential = 1e6
        assertEquals(10000.0, port.setPotential)

        port.setPotential = 1.0
        assertEquals(1000.0, port.setPotential)

        port.setPotential = Double.NaN
        assertEquals(10000.0, port.setPotential)
    }

    @Test
    fun solverStaysBelowItsIterationLimit() {
        val network = Network(loadResistance = resistanceFor(1e3))

        network.run(3.0)
        network.highestIterationCount = 0

        for (power in listOf(300e3, 2e3, 450e3)) {
            network.load.resistance = resistanceFor(power)
            network.run(3.0)
        }

        assertTrue(network.highestIterationCount < 40) {
            "The solver needed ${network.highestIterationCount} iterations"
        }
    }

    private companion object {
        const val ALTERNATOR_POWER = 100e3
    }
}
