import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMass
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalCircuitForestBuilder
import org.ageseries.libage.sim.electrical.ElectricalSimulation
import org.ageseries.libage.sim.electrical.PotentialSource
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.NumericCsvFile
import org.eln2.mc.common.content.battery.BatteryChemistries
import org.eln2.mc.common.content.battery.BatteryChemistry
import org.eln2.mc.common.content.battery.BatteryMaterials
import org.eln2.mc.common.content.battery.BatteryModel
import org.eln2.mc.common.content.battery.BatterySimulation
import org.eln2.mc.common.content.battery.BatteryState
import org.eln2.mc.common.content.battery.leadAcidOpenCircuitPotential
import org.eln2.mc.createCsvGrid2
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.min

class BatterySimulationTests {
    companion object {
        private val OPEN_CIRCUIT_POTENTIAL = leadAcidOpenCircuitPotential(
            createCsvGrid2(
                NumericCsvFile.parse(
                    BatterySimulationTests::class.java
                        .getResource("/assets/eln2/datasets/lead_acid_12v/ds_wet.csv")!!
                        .readText()
                )
            )
        )

        val TUBULAR = BatteryChemistries.tubularLeadAcid(OPEN_CIRCUIT_POTENTIAL)
        val BLOCK = BatteryChemistries.blockLeadAcid(OPEN_CIRCUIT_POTENTIAL)

        fun celsius(value: Double) = Quantity(value, CELSIUS)
    }

    private class Battery(
        chemistry: BatteryChemistry,
        val capacity: Double,
        val cells: Int,
        charge: Double = 1.0,
        temperature: Double = 20.0,
        mass: Double = 0.077 * capacity * cells,
        val wearMultiplier: Double = 0.0
    ) {
        val model = BatteryModel(
            chemistry, cells, Quantity(capacity, AMPERE_HOUR),
            ThermalMassDefinition(BatteryMaterials.LEAD_ACID_BATTERY, mass = Quantity(mass, KILOGRAM)),
            ConnectionParameters.DEFAULT, 1.0
        )

        val body = ThermalMass(
            BatteryMaterials.LEAD_ACID_BATTERY, mass = Quantity(mass, KILOGRAM)
        ).also { it.temperature = celsius(temperature) }

        val simulation = BatterySimulation(
            model, BatteryState.rested(chemistry, charge, body.temperature), body.temperature
        )

        val heatCapacity = mass * !BatteryMaterials.LEAD_ACID_BATTERY.specificHeat
        val temperature get() = body.temperature .. CELSIUS

        var heat = 0.0
            private set

        fun terminalPotential(chargingCurrent: Double) = simulation.potential + chargingCurrent * simulation.resistance

        fun step(chargingCurrent: Double, dt: Double, isThermostatic: Boolean = true) {
            val resistance = simulation.resistance
            val energy = !simulation.step(chargingCurrent, body.temperature, dt, wearMultiplier) +
                chargingCurrent * chargingCurrent * resistance * dt

            heat += energy

            if (!isThermostatic) {
                body.energy += Quantity(energy, JOULE)
                body.energy -= simulation.boil(body.temperature, heatCapacity)
            }
        }

        fun dischargeUntil(current: Double, endPotentialPerCell: Double, steps: Int = 4000): Double {
            val dt = 1.3 * capacity / current * 3600.0 / steps
            var removed = 0.0

            while (terminalPotential(-current) > endPotentialPerCell * cells) {
                step(-current, dt)
                removed += current * dt / 3600.0
                check(removed < 2.0 * capacity)
            }

            return removed
        }

        fun charge(limitPerCell: Double, ratedCurrent: Double, dt: Double, isThermostatic: Boolean = true): Double {
            val headroom = (limitPerCell * cells - simulation.potential) / simulation.resistance
            val current = min(ratedCurrent, headroom)

            step(current, dt, isThermostatic)

            return current
        }
    }

    private fun assertWithin(expected: Double, actual: Double, tolerance: Double, label: String) {
        assertTrue(abs(expected - actual) <= tolerance) {
            "$label: expected $expected within $tolerance, got $actual"
        }
    }

    @Test
    fun tubularCellsHaveTheCapacityOfTheDatasheet() {
        val capacity = 225.0

        for ((hours, endPotential, expected) in listOf(
            Triple(100.0, 1.85, 250.0), Triple(10.0, 1.80, 225.0), Triple(3.0, 1.75, 180.0), Triple(1.0, 1.65, 124.0)
        )) {
            val removed = Battery(TUBULAR, capacity, 1).dischargeUntil(expected / hours, endPotential)

            assertWithin(expected, removed, capacity * 0.03, "Capacity in $hours hours")
        }
    }

    @Test
    fun blockBatteriesHaveTheCapacityOfTheDatasheet() {
        val capacity = 6.55

        for ((hours, current, endPotential) in listOf(
            Triple(20.0, 0.350, 1.75), Triple(10.0, 0.655, 1.80), Triple(5.0, 1.190, 1.75), Triple(3.0, 1.73, 1.75),
            Triple(1.0, 4.59, 1.60), Triple(0.5, 8.19, 1.60), Triple(1.0 / 6.0, 19.2, 1.60), Triple(1.0 / 12.0, 30.8, 1.60)
        )) {
            val removed = Battery(BLOCK, capacity, 6, temperature = 25.0).dischargeUntil(current, endPotential)

            assertWithin(current * hours, removed, capacity * 0.03, "Capacity in $hours hours")
        }
    }

    @Test
    fun coldLowersAndHeatRaisesTheCapacity() {
        for ((temperature, expected) in listOf(
            -20.0 to 0.55, -10.0 to 0.72, 0.0 to 0.85, 10.0 to 0.945, 30.0 to 1.035, 40.0 to 1.07
        )) {
            val removed = Battery(TUBULAR, 100.0, 1, temperature = temperature).dischargeUntil(10.0, 1.80)

            assertWithin(expected, removed / 100.0, 0.03, "Capacity of tubular cells at $temperature C")
        }

        val reference = Battery(BLOCK, 6.55, 6, temperature = 25.0).dischargeUntil(0.35, 1.75)

        for ((temperature, expected) in listOf(40.0 to 1.03, 0.0 to 0.86, -15.0 to 0.65)) {
            val removed = Battery(BLOCK, 6.55, 6, temperature = temperature).dischargeUntil(0.35, 1.75)

            assertWithin(expected, removed / reference, 0.05, "Capacity of a block battery at $temperature C")
        }
    }

    @Test
    fun restingPotentialFollowsTheDataset() {
        for ((charge, expected) in listOf(1.0 to 12.643, 0.75 to 12.443, 0.5 to 12.233, 0.25 to 12.053, 0.0 to 11.883)) {
            val battery = Battery(BLOCK, 70.0, 6, charge, 21.1)

            repeat(1000) { battery.step(0.0, 1.0) }

            assertWithin(expected, battery.simulation.potential, 0.005, "Potential at a charge of $charge")
            assertWithin(charge, battery.simulation.charge, 1e-9, "Charge at rest")
        }
    }

    private fun shortCircuit(battery: Battery, seconds: Double, externalResistance: Double): Map<Int, Double> {
        val dt = 0.01
        val currents = HashMap<Int, Double>()

        repeat((seconds / dt).toInt()) { index ->
            val current = battery.simulation.potential / (battery.simulation.resistance + externalResistance)

            battery.step(-current, dt, isThermostatic = false)

            if ((index + 1) % 100 == 0) {
                currents[(index + 1) / 100] = current
            }
        }

        return currents
    }

    @Test
    fun shortCircuitCurrentMatchesTheDatasheetAndCollapses() {
        val battery = Battery(TUBULAR, 225.0, 24)
        val currents = shortCircuit(battery, 900.0, 0.0)

        assertWithin(2150.0, currents.getValue(10), 500.0, "Current after 10 seconds")
        assertTrue(currents.getValue(300) < 0.25 * currents.getValue(10)) { "Current after 5 minutes: ${currents[300]}" }
        assertTrue(battery.temperature in 45.0..107.5) { "Temperature after 15 minutes: ${battery.temperature}" }
        assertTrue(battery.simulation.charge in 0.0..0.5) { "Charge after 15 minutes: ${battery.simulation.charge}" }
    }

    @Test
    fun coldBatteryGivesLessShortCircuitCurrent() {
        val warm = shortCircuit(Battery(TUBULAR, 225.0, 24, temperature = 20.0), 10.0, 0.0).getValue(10)
        val cold = shortCircuit(Battery(TUBULAR, 225.0, 24, temperature = -18.0), 10.0, 0.0).getValue(10)

        assertTrue(cold / warm in 0.4..0.65) { "Cold $cold A, warm $warm A" }
    }

    @Test
    fun batteryRecoversAtRestAfterAHighCurrent() {
        val battery = Battery(TUBULAR, 100.0, 1)
        val first = battery.dischargeUntil(100.0, 1.60, 8000)
        val chargeAfterDischarge = battery.simulation.charge

        assertTrue(first < 60.0 && chargeAfterDischarge > 0.4)

        repeat(3600) { battery.step(0.0, 1.0) }

        assertWithin(chargeAfterDischarge, battery.simulation.charge, 0.02, "Charge after the rest")
        assertTrue(battery.simulation.potential > 2.0)
        assertTrue(battery.dischargeUntil(100.0, 1.60, 8000) > 0.25 * first)
    }

    @Test
    fun chargingFollowsTheCurveOfTheManual() {
        val battery = Battery(TUBULAR, 100.0, 1, charge = 1.0 - 0.5 / TUBULAR.totalCharge)
        val potentials = HashMap<Int, Double>()
        var lastCurrent = 0.0
        val dt = 1.0

        repeat((12.0 * 3600.0 / dt).toInt()) { index ->
            lastCurrent = battery.charge(2.4, 10.0, dt)

            if ((index + 1) % 1800 == 0) {
                potentials[(index + 1) / 1800] = battery.terminalPotential(lastCurrent)
            }
        }

        for ((hours, expected) in listOf(0.5 to 2.18, 1.0 to 2.20, 2.0 to 2.24, 3.0 to 2.27, 5.0 to 2.40)) {
            assertWithin(expected, potentials.getValue((hours * 2.0).toInt()), 0.03, "Potential after $hours hours")
        }

        assertWithin(1.5, lastCurrent, 0.8, "Current after 12 hours")
        assertTrue(battery.simulation.charge > 0.99) { "Charge ${battery.simulation.charge}" }
    }

    @Test
    fun floatingBatteryStaysCoolAndOverchargedBatteryRunsAway() {
        fun settle(potential: Double, hours: Double): Battery {
            val battery = Battery(TUBULAR, 225.0, 24)
            val dt = 2.0
            val leakage = 40.0

            repeat((hours * 3600.0 / dt).toInt()) {
                battery.charge(potential, 200.0, dt, isThermostatic = false)
                battery.body.energy -= Quantity(leakage * (battery.temperature - 20.0) * dt, JOULE)
            }

            return battery
        }

        val floating = settle(2.23, 48.0)
        val overcharged = settle(2.8, 48.0)

        assertTrue(floating.temperature < 22.0) { "Floating battery at ${floating.temperature} C" }
        assertEquals(1.0, floating.simulation.state.water)
        assertTrue(floating.simulation.charge > 0.995)
        assertTrue(overcharged.temperature > 100.0) { "Overcharged battery at ${overcharged.temperature} C" }
        assertTrue(overcharged.simulation.state.water < 1.0)
    }

    @Test
    fun boilingHoldsTheTemperatureUntilTheBatteryIsDry() {
        val battery = Battery(TUBULAR, 225.0, 24, temperature = 105.0)
        val power = 45000.0
        val dt = 0.1
        var elapsed = 0.0
        var boilingTemperature = 0.0
        var capacityWhileBoiling = 0.0

        while (battery.temperature < 140.0) {
            battery.body.energy += Quantity(power * dt, JOULE)
            battery.body.energy -= battery.simulation.boil(battery.body.temperature, battery.heatCapacity)
            elapsed += dt

            if (boilingTemperature == 0.0 && elapsed > 120.0) {
                boilingTemperature = battery.temperature
                capacityWhileBoiling = battery.simulation.remainingCapacity
                assertTrue(battery.simulation.isVenting)
            }

            check(elapsed < 7200.0)
        }

        assertWithin(107.0, boilingTemperature, 0.5, "Temperature after two minutes of boiling")
        assertTrue(capacityWhileBoiling in 0.7..0.99) { "Capacity $capacityWhileBoiling" }
        assertTrue(elapsed in 300.0..2400.0) { "Dry after $elapsed seconds" }
        assertTrue(battery.simulation.remainingCapacity < 0.65)
    }

    private fun cyclesToEndOfLife(chemistry: BatteryChemistry, depth: Double, temperature: Double): Double {
        val wearMultiplier = 25.0
        val battery = Battery(chemistry, 100.0, 1, temperature = temperature, wearMultiplier = wearMultiplier)
        val dt = 10.0
        var cycles = 0

        while (battery.simulation.remainingCapacity > 0.8) {
            val capacity = 100.0 * battery.simulation.remainingCapacity
            val steps = (depth * capacity / 20.0 * 3600.0 / dt).toInt()

            repeat(steps) { battery.step(-20.0, dt) }

            while (battery.simulation.charge < 0.985) {
                battery.charge(2.4, 20.0, 2.0)
            }

            cycles++
        }

        return cycles * wearMultiplier
    }

    @Test
    fun cycleLifeFollowsDepthAndTemperature() {
        for ((depth, expected) in listOf(0.3 to 5300.0, 0.5 to 2900.0, 0.8 to 1500.0)) {
            assertWithin(expected, cyclesToEndOfLife(TUBULAR, depth, 20.0), expected * 0.25, "Cycles at a depth of $depth")
        }

        assertWithin(800.0, cyclesToEndOfLife(TUBULAR, 0.8, 40.0), 200.0, "Cycles at 40 C")
        assertWithin(250.0, cyclesToEndOfLife(BLOCK, 0.95, 20.0), 75.0, "Full cycles of a block battery")
    }

    @Test
    fun agedBatteryStillFillsUpAndHasMoreResistance() {
        val new = Battery(TUBULAR, 100.0, 1, charge = 0.5)
        val aged = Battery(TUBULAR, 100.0, 1, charge = 0.5)

        aged.simulation.state = aged.simulation.state.copy(cyclingWear = 1.15)

        for (battery in listOf(new, aged)) {
            repeat(40 * 3600 / 2) { battery.charge(2.4, 10.0, 2.0) }
        }

        val remaining = aged.simulation.remainingCapacity

        assertTrue(remaining in 0.4..0.7) { "Remaining capacity $remaining" }
        assertTrue(aged.simulation.charge > 0.995)
        assertWithin(1.0 / remaining, aged.simulation.resistance / new.simulation.resistance, 0.05, "Resistance")

        assertWithin(
            remaining, aged.dischargeUntil(10.0 * remaining, 1.8) / new.dischargeUntil(10.0, 1.8), 0.03, "Capacity"
        )
    }

    @Test
    fun chargeAndEnergyAreConserved() {
        val battery = Battery(TUBULAR, 100.0, 1, charge = 0.9)
        val initialCharge = battery.simulation.charge
        var delivered = 0.0
        var deliveredEnergy = 0.0
        val dt = 1.0

        repeat(3 * 3600) {
            val current = 20.0
            deliveredEnergy += battery.terminalPotential(-current) * current * dt
            battery.step(-current, dt)
            delivered += current * dt / 3600.0
        }

        repeat(6 * 3600) { battery.step(0.0, dt) }

        val removed = (initialCharge - battery.simulation.charge) * TUBULAR.totalCharge * 100.0

        assertWithin(delivered, removed, delivered * 0.005, "Charge removed")

        var storedEnergy = 0.0
        val steps = 1000

        repeat(steps) {
            val charge = battery.simulation.charge + (initialCharge - battery.simulation.charge) * (it + 0.5) / steps
            storedEnergy += TUBULAR.openCircuitPotential.evaluate(charge, battery.body.temperature) * removed * 3600.0 / steps
        }

        assertTrue(battery.heat > 0.0)
        assertWithin(storedEnergy, deliveredEnergy + battery.heat, storedEnergy * 0.01, "Energy")
    }

    @Test
    fun resultsDoNotDependOnTheTimeStep() {
        fun run(dt: Double): Battery {
            val battery = Battery(BLOCK, 70.0, 6, charge = 0.8)

            repeat((600.0 / dt).toInt()) { battery.step(-70.0, dt) }
            repeat((600.0 / dt).toInt()) { battery.step(35.0, dt) }

            return battery
        }

        val fine = run(0.01)
        val coarse = run(1.0)

        assertWithin(fine.simulation.charge, coarse.simulation.charge, 1e-3, "Charge")
        assertWithin(fine.simulation.potential, coarse.simulation.potential, 0.01, "Potential")
        assertWithin(fine.heat, coarse.heat, fine.heat * 0.02, "Heat")
    }

    @Test
    fun emptyBatteryInAStringIsReversedOnlyALittle() {
        val dt = 0.01
        val batteries = listOf(0.05, 0.9, 0.9, 0.9, 0.9).map { Battery(TUBULAR, 225.0, 24, charge = it) }
        val sources = batteries.map { PotentialSource() }
        val resistors = batteries.map { Resistor() }
        val load = Resistor().also { it.resistance = 1.0 }
        val builder = ElectricalCircuitForestBuilder()

        sources.forEach { builder.add(it) }
        resistors.forEach { builder.add(it) }
        builder.add(load)
        builder.ground(sources.first().negative)

        for (index in batteries.indices) {
            sources[index].potential = batteries[index].simulation.potential
            resistors[index].resistance = batteries[index].simulation.resistance
            builder.join(sources[index].positive, resistors[index].positive)
            val next = if (index + 1 < batteries.size) sources[index + 1].negative else load.positive
            builder.join(resistors[index].negative, next)
        }

        builder.join(load.negative, sources.first().negative)

        val circuit = builder.build(dt, true, ElectricalSimulation.ConstructionOptions(1e15)).solvers.single()

        repeat((900.0 / dt).toInt()) {
            circuit.step()

            batteries.forEachIndexed { index, battery ->
                battery.step(-sources[index].current, dt, isThermostatic = false)
                sources[index].potential = battery.simulation.potential
            }
        }

        val weak = batteries.first()

        assertTrue(load.potential > 150.0) { "Load at ${load.potential} V" }
        assertTrue(weak.simulation.charge in 0.0..0.03) { "Charge ${weak.simulation.charge}" }
        assertTrue(weak.simulation.potential / 24.0 in -1.5..0.0) { "Weak cell at ${weak.simulation.potential / 24.0} V" }
        assertTrue(weak.temperature > batteries.last().temperature + 2.0) {
            "Weak battery at ${weak.temperature} C, others at ${batteries.last().temperature} C"
        }
    }
}
