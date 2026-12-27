import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalCircuitForestBuilder
import org.ageseries.libage.sim.electrical.ElectricalSimulation
import org.ageseries.libage.sim.electrical.PotentialSource
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.common.content.battery.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class BatteryRegulatorTests {
    private val dt = 0.01
    private val temperature = Quantity(20.0, CELSIUS)

    private val rating = BatteryRegulatorRating(
        power = 50000.0,
        efficiency = 0.95,
        maxCurrent = 250.0,
        maxPotential = 400.0,
        portResistance = 0.023,
        linkCapacity = 10000.0
    )

    private val settings = BatteryPreset.TubularLeadAcid.apply(120, 225.0, BatterySettings.forBus(236.0, 232.0))

    private inner class Installation(
        charge: Double = 0.7,
        settings: BatterySettings = this@BatteryRegulatorTests.settings,
        controllers: Int = 1,
        generatorPotential: Double = 240.0,
        generatorResistance: Double = 0.05,
        loadResistance: Double = 1e6,
        hasBattery: Boolean = true,
        isReversed: Boolean = false,
        capacity: Double = 225.0
    ) {
        val generator = PotentialSource().also { it.potential = generatorPotential }
        val generatorResistor = Resistor().also { it.resistance = generatorResistance }
        val load = Resistor().also { it.resistance = loadResistance }
        val regulators = List(controllers) { BatteryRegulator(rating, settings) }
        val regulator get() = regulators.first()
        val batteries = regulators.map { createBattery(charge, capacity) }
        private val batterySources = regulators.map { PotentialSource() }
        private val batteryResistors = regulators.map { Resistor() }
        private val simulations: List<ElectricalSimulation>

        var heat = 0.0
        var command = 1.0
        var thermalLimit = 1.0
        var highestBatteryPotential = 0.0
        var highestCurrent = 0.0

        init {
            val builder = ElectricalCircuitForestBuilder()

            builder.add(generator, generatorResistor, load)
            builder.join(generator.positive, generatorResistor.positive)
            builder.join(generatorResistor.negative, load.positive)
            builder.join(generator.negative, load.negative)
            builder.ground(generator.negative)

            regulators.forEachIndexed { index, regulator ->
                for (port in listOf(regulator.bus, regulator.battery)) {
                    builder.add(port.source, port.resistor)
                    builder.join(port.source.positive, port.resistor.negative)
                }

                builder.join(regulator.bus.resistor.positive, load.positive)
                builder.join(regulator.bus.source.negative, load.negative)

                val source = batterySources[index]
                val resistor = batteryResistors[index]

                source.potential = batteries[index].potential
                resistor.resistance = batteries[index].resistance
                builder.add(source, resistor)
                builder.join(source.positive, resistor.positive)
                builder.ground(source.negative)
                builder.ground(regulator.battery.source.negative)

                if (hasBattery) {
                    builder.join(resistor.negative, regulator.battery.resistor.positive)
                }

                if (isReversed) {
                    source.potential = -source.potential
                }
            }

            simulations = builder.build(dt, true, ElectricalSimulation.ConstructionOptions(1e15)).solvers.toList()
        }

        private val isReversed = isReversed

        fun run(seconds: Double, check: () -> Unit = { }) {
            repeat((seconds / dt).toInt()) {
                simulations.forEach { it.step() }

                regulators.forEachIndexed { index, regulator ->
                    heat += regulator.step(command, thermalLimit, dt)

                    if (!isReversed) {
                        val battery = batteries[index]

                        battery.step(-batterySources[index].current, temperature, dt)
                        batterySources[index].potential = battery.potential
                    }

                    highestBatteryPotential = maxOf(highestBatteryPotential, regulator.battery.potential)
                    highestCurrent = maxOf(highestCurrent, abs(regulator.bus.absorbedCurrent))
                }

                check()
            }
        }
    }

    private fun createBattery(charge: Double, capacity: Double): BatterySimulation {
        val model = BatteryModel(
            BatterySimulationTests.TUBULAR, 120, Quantity(capacity, AMPERE_HOUR),
            ThermalMassDefinition(BatteryMaterials.LEAD_ACID_BATTERY), ConnectionParameters.DEFAULT, 1.0
        )

        return BatterySimulation(model, BatteryState.rested(model.chemistry, charge, temperature), temperature)
    }

    private fun assertWithin(expected: Double, actual: Double, tolerance: Double, label: String) {
        assertTrue(abs(expected - actual) <= tolerance) {
            "$label: expected $expected within $tolerance, got $actual"
        }
    }

    @Test
    fun chargesFromAStrongBusAtTheChosenCurrent() {
        val installation = Installation()

        installation.run(20.0)

        assertEquals(BatteryRegulatorStatus.Charging, installation.regulator.status)
        assertWithin(45.0, installation.regulator.chargingCurrent, 0.5, "Charging current")

        val input = installation.regulator.bus.absorbedPower
        val output = -installation.regulator.battery.absorbedPower

        assertWithin(0.95, output / input, 0.005, "Efficiency")
        assertWithin(rating.linkCapacity * 0.5, installation.regulator.state.linkEnergy, 5000.0, "Link")
    }

    @Test
    fun leavesAWeakGeneratorAtTheThreshold() {
        val installation = Installation(generatorResistance = 2.0)

        installation.run(20.0)

        assertWithin(236.0, installation.load.potential, 1.0, "Bus")
        assertTrue(installation.regulator.chargingCurrent > 1.0)
    }

    @Test
    fun carriesTheLoadWhenTheGeneratorStops() {
        val installation = Installation(generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 2.0)

        installation.run(10.0)

        assertEquals(BatteryRegulatorStatus.Discharging, installation.regulator.status)
        assertWithin(230.0, installation.load.potential, 2.5, "Bus started from nothing")

        val output = -installation.regulator.bus.absorbedPower
        val input = installation.regulator.battery.absorbedPower

        assertWithin(0.95, output / input, 0.005, "Efficiency")
    }

    @Test
    fun restsBetweenTheThresholds() {
        val installation = Installation(generatorPotential = 234.0)

        installation.run(10.0)

        assertEquals(BatteryRegulatorStatus.Idle, installation.regulator.status)
        assertWithin(0.0, installation.regulator.bus.absorbedCurrent, 0.01, "Bus current")
        assertWithin(0.0, installation.regulator.chargingCurrent, 0.01, "Battery current")
        assertTrue(!installation.regulator.bus.isClosed) { "The bus port is closed" }

        assertTrue(!installation.regulator.battery.isClosed) {
            "The battery port is closed, link at ${installation.regulator.state.linkEnergy} J"
        }
    }

    @Test
    fun shortCircuitedBusGetsOnlyTheRatedCurrent() {
        val installation = Installation(generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 1e-3)

        installation.run(10.0)

        assertWithin(250.0, installation.highestCurrent, 5.0, "Highest current")
    }

    @Test
    fun overloadedBusGetsTheRatedPower() {
        val installation = Installation(
            generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 0.9, capacity = 2250.0,
            settings = settings.with(BatterySetting.DischargeCurrent, 250.0)
        )

        installation.run(20.0)

        assertTrue(-installation.regulator.bus.absorbedPower in 42000.0..51000.0) {
            "Power ${-installation.regulator.bus.absorbedPower}"
        }
    }

    @Test
    fun fillsTheBatteryThenFloatsAndCalibratesTheMeter() {
        val installation = Installation(
            charge = 0.9, capacity = 5.0,
            settings = BatteryPreset.TubularLeadAcid.apply(120, 5.0, settings)
        )

        installation.run(3600.0 * 6.0)

        assertTrue(installation.regulator.state.isFull && installation.regulator.state.isCalibrated)
        assertEquals(BatteryRegulatorStatus.Floating, installation.regulator.status)
        assertTrue(installation.highestBatteryPotential < 289.0) { "Peak ${installation.highestBatteryPotential} V" }
        assertWithin(267.6, installation.regulator.battery.potential, 1.0, "Float potential")
        assertTrue(installation.batteries.first().charge > 0.95)
        assertWithin(1.0, installation.regulator.state.charge, 0.01, "Meter")
    }

    @Test
    fun stopsAtTheCutoffAndWaitsForTheReconnectPotential() {
        val installation = Installation(
            charge = 0.3, capacity = 5.0, generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 60.0,
            settings = BatteryPreset.TubularLeadAcid.apply(120, 5.0, settings)
        )
        var lowest = 1000.0

        installation.run(3600.0) {
            if (installation.regulator.battery.isClosed) {
                lowest = minOf(lowest, installation.regulator.battery.potential)
            }
        }

        assertEquals(BatteryRegulatorStatus.Empty, installation.regulator.status)
        assertTrue(lowest > 215.0) { "Lowest potential $lowest" }
        assertWithin(0.0, installation.load.potential, 1.0, "Bus after the cutoff")
        assertTrue(installation.regulator.battery.potential in 230.0..246.0)
    }

    @Test
    fun keepsTheReserve() {
        val installation = Installation(
            charge = 0.52, capacity = 5.0, generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 100.0,
            settings = BatteryPreset.TubularLeadAcid.apply(120, 5.0, settings).with(BatterySetting.Reserve, 0.4)
        )

        installation.run(3600.0)

        assertEquals(BatteryRegulatorStatus.Empty, installation.regulator.status)
        assertWithin(0.4, installation.regulator.state.charge, 0.01, "Meter")
        assertWithin(0.43, installation.batteries.first().charge, 0.04, "Charge")
    }

    @Test
    fun controllersInParallelShareTheLoad() {
        val installation = Installation(
            generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 1.0, controllers = 2
        )

        installation.run(20.0)

        val currents = installation.regulators.map { -it.bus.absorbedCurrent }

        assertWithin(230.0, installation.load.potential, 2.5, "Bus")
        assertWithin(currents[0], currents[1], currents[0] * 0.02, "Currents")
    }

    @Test
    fun energyIsConserved() {
        val installation = Installation(loadResistance = 5.0)
        var absorbed = 0.0

        installation.run(5.0) {
            absorbed += (installation.regulator.bus.absorbedPower + installation.regulator.battery.absorbedPower) * dt
        }

        installation.generator.potential = 180.0

        installation.run(5.0) {
            absorbed += (installation.regulator.bus.absorbedPower + installation.regulator.battery.absorbedPower) * dt
        }

        assertTrue(installation.heat > 1000.0)
        assertWithin(installation.heat + installation.regulator.state.linkEnergy, absorbed, 50.0, "Energy")
    }

    @Test
    fun faultsAndStandbyDisconnectBothSides() {
        fun check(expected: BatteryRegulatorStatus, installation: Installation) {
            installation.run(5.0)

            assertEquals(expected, installation.regulator.status)
            assertTrue(!installation.regulator.bus.isClosed && !installation.regulator.battery.isClosed)
            assertTrue(installation.highestCurrent < 0.01) { "Current ${installation.highestCurrent}" }
        }

        check(BatteryRegulatorStatus.NoBattery, Installation(hasBattery = false))
        check(BatteryRegulatorStatus.ReversedBattery, Installation(isReversed = true))
        check(BatteryRegulatorStatus.ReversedBus, Installation(generatorPotential = -240.0))
        check(BatteryRegulatorStatus.Overvoltage, Installation(generatorPotential = 500.0))
        check(BatteryRegulatorStatus.Standby, Installation().also { it.command = 0.0 })
    }

    @Test
    fun commandAndHeatLimitThePower() {
        val installation = Installation(generatorPotential = 0.0, generatorResistance = 1e6, loadResistance = 3.0)

        installation.command = 0.25
        installation.run(20.0)

        assertWithin(12000.0, -installation.regulator.bus.absorbedPower, 1000.0, "Power at a quarter of the command")

        installation.command = 1.0
        installation.thermalLimit = 0.0
        installation.run(5.0)

        assertEquals(BatteryRegulatorStatus.Hot, installation.regulator.status)
        assertWithin(0.0, installation.load.potential, 1.0, "Bus")
    }

    @Test
    fun settingsKeepTheirOrder() {
        val sanitized = settings
            .with(BatterySetting.CutoffPotential, 390.0)
            .with(BatterySetting.ChargeCurrent, 9000.0)
            .with(BatterySetting.Reserve, Double.NaN)
            .with(BatterySetting.BusDischargePotential, 300.0)
            .sanitized(rating)

        assertTrue(sanitized[BatterySetting.CutoffPotential] <= sanitized[BatterySetting.ReconnectPotential])
        assertTrue(sanitized[BatterySetting.ReconnectPotential] <= sanitized[BatterySetting.FloatPotential])
        assertTrue(sanitized[BatterySetting.FloatPotential] <= sanitized[BatterySetting.ChargePotential])
        assertEquals(236.0, sanitized[BatterySetting.BusDischargePotential])
        assertEquals(250.0, sanitized[BatterySetting.ChargeCurrent])
        assertEquals(0.0, sanitized[BatterySetting.Reserve])
    }
}
