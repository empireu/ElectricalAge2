package org.eln2.mc.common.content

import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.electrical.Capacitor
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.PowerConsumer
import org.ageseries.libage.sim.electrical.PowerSource
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.common.cells.foundation.restartIfReversed
import kotlin.math.max
import kotlin.math.min

enum class GridConverterMode(val translationKey: String) {
    StepUp("step_up"),
    StepDown("step_down");

    val opposite get() = if (this == StepUp) StepDown else StepUp
}

enum class GridConverterStatus(val translationKey: String) {
    SwitchedOff("switched_off"),
    ReversedInput("reversed_input"),
    LowInput("low_input"),
    Hot("hot"),
    Overloaded("overloaded"),
    Working("working")
}

data class GridConverterPortRating(
    val minPotential: Double,
    val maxPotential: Double,
    val defaultPotential: Double,
    val seriesResistance: Double,
    val capacitance: Double,
    val minEquivalentResistance: Double,
    val characteristicResistance: Double
)

data class GridConverterRating(
    val power: Double,
    val efficiency: Double,
    val low: GridConverterPortRating,
    val high: GridConverterPortRating
)

private const val OUTPUT_BLEND_REGION = 0.98

class GridConverterPort(val rating: GridConverterPortRating) {
    val resistor = Resistor().also { it.resistance = rating.seriesResistance }
    val capacitor = Capacitor().also { it.capacitance = rating.capacitance }

    val consumer = PowerConsumer().also {
        it.minEquivalentResistance = rating.minEquivalentResistance
        it.characteristicResistance = rating.characteristicResistance
    }

    val source = PowerSource().also {
        it.characteristicResistance = rating.characteristicResistance
        it.maxPotential = rating.defaultPotential
        it.blendRegion = OUTPUT_BLEND_REGION
    }

    @Volatile
    var setPotential = rating.defaultPotential
        set(value) {
            field = if (value.isFinite()) {
                value.coerceIn(rating.minPotential, rating.maxPotential)
            }
            else {
                rating.defaultPotential
            }
        }

    fun discharge(): Double {
        val energy = 0.5 * capacitor.capacitance * capacitor.lastPotential * capacitor.lastPotential

        capacitor.charge = 0.0
        capacitor.lastPotential = 0.0
        capacitor.lastDv = 0.0

        return energy
    }
}

class GridConverterRegulator(val rating: GridConverterRating) {
    val low = GridConverterPort(rating.low)
    val high = GridConverterPort(rating.high)

    var mode = GridConverterMode.StepUp
        private set

    var energyBuffer = 0.0
        private set

    @Volatile
    var status = GridConverterStatus.LowInput
        private set

    private var inputShare = 0.0

    val input get() = if (mode == GridConverterMode.StepUp) low else high
    val output get() = if (mode == GridConverterMode.StepUp) high else low

    val inputPotential get() = input.capacitor.potential
    val inputPower get() = input.consumer.power
    val outputPotential get() = output.source.potential
    val outputPower get() = output.source.power

    fun positivePin(port: GridConverterPort) = port.resistor.positive

    fun negativePin(port: GridConverterPort) = if (port === input) port.capacitor.negative else port.source.negative

    fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(input.resistor, input.capacitor, input.consumer, output.source, output.resistor)
    }

    fun connectComponents(map: ElectricalConnectivityMap) {
        map.join(input.resistor.negative, input.capacitor.positive, input.consumer.positive)
        map.join(input.capacitor.negative, input.consumer.negative)
        map.join(output.source.positive, output.resistor.negative)
    }

    fun switchMode(): Double {
        val dischargedEnergy = input.discharge()

        mode = mode.opposite
        inputShare = 0.0

        return dischargedEnergy
    }

    fun restore(mode: GridConverterMode, energyBuffer: Double) {
        this.mode = mode
        this.energyBuffer = energyBuffer
    }

    fun prepare(command: Double, thermalLimit: Double, dt: Double) {
        val ratedInputPower = rating.power / rating.efficiency
        val missingEnergy = max(0.0, bufferCapacity(dt) - energyBuffer)

        val allowedShare = map(
            inputPotential, input.setPotential * EMPTY_INPUT, input.setPotential * FULL_INPUT, 0.0, 1.0
        ).coerceIn(0.0, 1.0)

        inputShare += (allowedShare - inputShare) * INPUT_SMOOTHING
        input.consumer.targetPower = min(missingEnergy / dt, ratedInputPower * INPUT_MARGIN * inputShare)

        val isOn = command > MIN_COMMAND
        val targetPotential = max(output.setPotential * command, MIN_OUTPUT_POTENTIAL)
        val isBlocked = outputPotential > targetPotential * (1.0 + BLOCKING_TOLERANCE)
        val availablePower = min(energyBuffer / dt * rating.efficiency, rating.power * thermalLimit)

        output.source.maxPotential = targetPotential
        output.source.targetPower = if (isOn && !isBlocked) availablePower else 0.0
        output.source.restartIfReversed()
        status = evaluateStatus(isOn, targetPotential, thermalLimit)
    }

    private fun evaluateStatus(isOn: Boolean, targetPotential: Double, thermalLimit: Double): GridConverterStatus {
        val isSagging = outputPotential < targetPotential * SAGGING_OUTPUT

        return when {
            !isOn -> GridConverterStatus.SwitchedOff
            inputPotential < -input.setPotential * REVERSED_INPUT -> GridConverterStatus.ReversedInput
            isSagging && thermalLimit < 1.0 -> GridConverterStatus.Hot
            isSagging && inputShare < 1.0 - INPUT_SMOOTHING -> GridConverterStatus.LowInput
            isSagging && outputPower > rating.power * OVERLOAD -> GridConverterStatus.Overloaded
            inputPotential < input.setPotential * EMPTY_INPUT -> GridConverterStatus.LowInput
            else -> GridConverterStatus.Working
        }
    }

    fun settle(dt: Double): Double {
        var heat = (input.resistor.power + output.resistor.power) * dt
        val deliveredEnergy = outputPower * dt

        energyBuffer = min(bufferCapacity(dt), energyBuffer + max(0.0, inputPower) * dt)

        if (deliveredEnergy < 0.0) {
            heat -= deliveredEnergy
        }
        else {
            val consumedEnergy = deliveredEnergy / rating.efficiency

            energyBuffer = max(0.0, energyBuffer - consumedEnergy)
            heat += consumedEnergy - deliveredEnergy
        }

        return heat
    }

    private fun bufferCapacity(dt: Double) = rating.power / rating.efficiency * dt * BUFFER_STEPS

    companion object {
        const val EMPTY_INPUT = 0.7
        const val FULL_INPUT = 0.9

        private const val BUFFER_STEPS = 2.5
        private const val INPUT_SMOOTHING = 0.2
        private const val INPUT_MARGIN = 1.05
        private const val MIN_COMMAND = 0.01
        private const val MIN_OUTPUT_POTENTIAL = 5.0
        private const val BLOCKING_TOLERANCE = 0.005
        private const val REVERSED_INPUT = 0.1
        private const val SAGGING_OUTPUT = 0.9
        private const val OVERLOAD = 0.9
    }
}
