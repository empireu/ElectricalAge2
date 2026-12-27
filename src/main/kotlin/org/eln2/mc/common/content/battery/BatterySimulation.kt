package org.eln2.mc.common.content.battery

import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.MappedGridInterpolator
import org.ageseries.libage.mathematics.evaluate
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private const val GAS_CONSTANT = 8.314462618
private const val SECONDS_PER_HOUR = 3600.0
private const val WATER_VAPORIZATION_HEAT = 2.257e6

private val REFERENCE_TEMPERATURE = Quantity(20.0, CELSIUS)

private fun arrhenius(activationEnergy: Double, temperature: Quantity<Temperature>) =
    exp(activationEnergy / GAS_CONSTANT * (1.0 / !REFERENCE_TEMPERATURE - 1.0 / !temperature))

private fun doublings(temperature: Quantity<Temperature>, step: Double) =
    2.0.pow((!temperature - !REFERENCE_TEMPERATURE) / step)

//#region Chemistry

fun interface OpenCircuitPotential {
    fun evaluate(charge: Double, temperature: Quantity<Temperature>): Double
}

fun leadAcidOpenCircuitPotential(blockPotential: MappedGridInterpolator): OpenCircuitPotential {
    val cellsPerBlock = 6.0
    val coldest = -17.8
    val hottest = 48.9

    return OpenCircuitPotential { charge, temperature ->
        val celsius = (temperature .. CELSIUS).coerceIn(coldest, hottest)

        blockPotential.evaluate(charge.coerceIn(0.0, 1.0), celsius) / cellsPerBlock
    }
}

data class BatteryReaction(val resistance: Double, val shape: Double) {
    fun conductance(reactantShare: Double) =
        reactantShare / (resistance * (reactantShare + shape * (1.0 - reactantShare)))
}

data class BatteryGassing(
    val floatCurrent: Double,
    val floatPotential: Double,
    val potentialSlope: Double,
    val temperatureSlope: Double,
    val thermoneutralPotential: Double
) {
    fun baseCurrent(temperature: Quantity<Temperature>) =
        floatCurrent * exp(temperatureSlope * (!temperature - !REFERENCE_TEMPERATURE))

    fun growth(potential: Double) = exp(min(potentialSlope * (potential - floatPotential), MAX_EXPONENT))

    companion object {
        private const val MAX_EXPONENT = 60.0
    }
}

data class BatteryAgeing(
    val cyclingRate: Double,
    val depthFactor: Double,
    val cyclingDoublingStep: Double,
    val designLife: Quantity<Time>,
    val corrosionDoublingStep: Double
) {
    fun cyclingWear(dischargedShare: Double, depth: Double, temperature: Quantity<Temperature>) =
        dischargedShare * cyclingRate * (1.0 + depthFactor * depth * depth) *
            max(doublings(temperature, cyclingDoublingStep), 1.0)

    fun corrosionWear(dt: Double, temperature: Quantity<Temperature>) =
        dt / !designLife * doublings(temperature, corrosionDoublingStep)

    fun remainingCapacity(cyclingWear: Double, corrosionWear: Double) =
        1.0 - END_OF_LIFE_LOSS * (corrosionWear + (exp(CLIFF * cyclingWear) - 1.0) / (exp(CLIFF) - 1.0))

    companion object {
        private const val END_OF_LIFE_LOSS = 0.2
        private const val CLIFF = 5.0
    }
}

data class BatteryElectrolyte(
    val waterMass: Double,
    val boilingTemperature: Quantity<Temperature>,
    val dryLoss: Double,
    val capacityLoss: Double
) {
    fun coolingShare(water: Double) = ((water - (1.0 - dryLoss)) / dryLoss).coerceIn(0.0, 1.0)

    fun remainingCapacity(water: Double) = 1.0 - capacityLoss * (1.0 - water) / dryLoss
}

data class BatteryChemistry(
    val openCircuitPotential: OpenCircuitPotential,
    val totalCharge: Double,
    val availableShare: Double,
    val exchangeRate: Double,
    val exchangeActivationEnergy: Double,
    val ohmicResistance: Double,
    val resistanceActivationEnergy: Double,
    val discharging: BatteryReaction,
    val charging: BatteryReaction,
    val layerTime: Double,
    val gassing: BatteryGassing,
    val ageing: BatteryAgeing,
    val electrolyte: BatteryElectrolyte
)

object BatteryChemistries {
    private val LEAD_ACID_GASSING = BatteryGassing(
        floatCurrent = 0.00366,
        floatPotential = 2.23,
        potentialSlope = 6.94,
        temperatureSlope = 0.06,
        thermoneutralPotential = 1.48
    )

    private const val LEAD_ACID_DEPTH_FACTOR = 1.72
    private const val LEAD_ACID_CYCLING_DOUBLING_STEP = 22.0
    private const val LEAD_ACID_CORROSION_DOUBLING_STEP = 10.0
    private const val LEAD_ACID_LAYER_TIME = 4.0
    private const val LEAD_ACID_RESISTANCE_ACTIVATION_ENERGY = 12000.0
    private const val LEAD_ACID_CHARGING_SHAPE = 0.0285

    private fun leadAcidElectrolyte(waterMass: Double) = BatteryElectrolyte(
        waterMass = waterMass,
        boilingTemperature = Quantity(107.0, CELSIUS),
        dryLoss = 0.1,
        capacityLoss = 0.4
    )

    fun tubularLeadAcid(openCircuitPotential: OpenCircuitPotential) = BatteryChemistry(
        openCircuitPotential = openCircuitPotential,
        totalCharge = 1.114,
        availableShare = 0.347,
        exchangeRate = 1.8014 / SECONDS_PER_HOUR,
        exchangeActivationEnergy = 27167.0,
        ohmicResistance = 0.12,
        resistanceActivationEnergy = LEAD_ACID_RESISTANCE_ACTIVATION_ENERGY,
        discharging = BatteryReaction(resistance = 0.08, shape = 0.5097),
        charging = BatteryReaction(resistance = 1.2105, shape = LEAD_ACID_CHARGING_SHAPE),
        layerTime = LEAD_ACID_LAYER_TIME,
        gassing = LEAD_ACID_GASSING,
        ageing = BatteryAgeing(
            cyclingRate = 6.1e-4,
            depthFactor = LEAD_ACID_DEPTH_FACTOR,
            cyclingDoublingStep = LEAD_ACID_CYCLING_DOUBLING_STEP,
            designLife = Quantity(15.0 * 365.0, DAY),
            corrosionDoublingStep = LEAD_ACID_CORROSION_DOUBLING_STEP
        ),
        electrolyte = leadAcidElectrolyte(waterMass = 0.0145)
    )

    fun blockLeadAcid(openCircuitPotential: OpenCircuitPotential) = BatteryChemistry(
        openCircuitPotential = openCircuitPotential,
        totalCharge = 1.1108,
        availableShare = 0.537,
        exchangeRate = 0.5227 / SECONDS_PER_HOUR,
        exchangeActivationEnergy = 34973.0,
        ohmicResistance = 0.03267,
        resistanceActivationEnergy = LEAD_ACID_RESISTANCE_ACTIVATION_ENERGY,
        discharging = BatteryReaction(resistance = 0.02132, shape = 1.571),
        charging = BatteryReaction(resistance = 0.5, shape = LEAD_ACID_CHARGING_SHAPE),
        layerTime = LEAD_ACID_LAYER_TIME,
        gassing = LEAD_ACID_GASSING,
        ageing = BatteryAgeing(
            cyclingRate = 2.54e-3,
            depthFactor = LEAD_ACID_DEPTH_FACTOR,
            cyclingDoublingStep = LEAD_ACID_CYCLING_DOUBLING_STEP,
            designLife = Quantity(5.0 * 365.0, DAY),
            corrosionDoublingStep = LEAD_ACID_CORROSION_DOUBLING_STEP
        ),
        electrolyte = leadAcidElectrolyte(waterMass = 0.0073)
    )
}

//#endregion

//#region Simulation

data class BatteryModel(
    val chemistry: BatteryChemistry,
    val cellCount: Int,
    val capacity: Quantity<ElectricalCharge>,
    val thermal: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val blastRadius: Double
) {
    val waterMass = chemistry.electrolyte.waterMass * (capacity .. AMPERE_HOUR) * cellCount

    val nominalEnergy = Quantity(!capacity * cellCount * NOMINAL_CELL_POTENTIAL, JOULE)

    companion object {
        private const val NOMINAL_CELL_POTENTIAL = 2.0
    }
}

data class BatteryState(
    val available: Double,
    val bound: Double,
    val layerPotential: Double,
    val cyclingWear: Double = 0.0,
    val corrosionWear: Double = 0.0,
    val water: Double = 1.0
) {
    fun charge(chemistry: BatteryChemistry) =
        available * chemistry.availableShare + bound * (1.0 - chemistry.availableShare)

    fun remainingCapacity(chemistry: BatteryChemistry): Double {
        val aged = chemistry.ageing.remainingCapacity(cyclingWear, corrosionWear)
        val dried = chemistry.electrolyte.remainingCapacity(water)

        return max(aged, 0.0) * max(dried, 0.0) * (1.0 - MIN_CAPACITY) + MIN_CAPACITY
    }

    companion object {
        private const val MIN_CAPACITY = 0.02

        fun rested(chemistry: BatteryChemistry, charge: Double, temperature: Quantity<Temperature>) = BatteryState(
            available = charge,
            bound = charge,
            layerPotential = chemistry.openCircuitPotential.evaluate(charge, temperature)
        )
    }
}

class BatterySimulation(val model: BatteryModel, initialState: BatteryState, temperature: Quantity<Temperature>) {
    private val chemistry = model.chemistry

    var state = initialState
        set(value) {
            field = value
            remainingCapacity = value.remainingCapacity(chemistry)
        }

    var remainingCapacity = initialState.remainingCapacity(chemistry)
        private set

    var resistance = evaluateResistance(temperature)
        private set

    var gassingCurrent = 0.0
        private set

    var isVenting = false
        private set

    val potential get() = state.layerPotential * model.cellCount

    val charge get() = state.charge(chemistry)

    private val effectiveAmpereHours get() = (model.capacity .. AMPERE_HOUR) * remainingCapacity

    private fun resistanceFactor(temperature: Quantity<Temperature>) =
        1.0 / arrhenius(chemistry.resistanceActivationEnergy, temperature)

    private fun evaluateResistance(temperature: Quantity<Temperature>) =
        model.cellCount * chemistry.ohmicResistance * resistanceFactor(temperature) / effectiveAmpereHours

    fun step(
        chargingCurrent: Double,
        temperature: Quantity<Temperature>,
        dt: Double,
        wearMultiplier: Double = 1.0
    ): Quantity<Energy> {
        val ampereHours = effectiveAmpereHours
        val current = chargingCurrent / ampereHours
        val previousPotential = state.layerPotential
        val equilibrium = chemistry.openCircuitPotential.evaluate(state.available, temperature)
        val resistanceFactor = resistanceFactor(temperature)
        val isCharging = previousPotential > equilibrium

        val reactionConductance = if (isCharging) {
            chemistry.charging.conductance(1.0 - state.available) / resistanceFactor
        }
        else {
            chemistry.discharging.conductance(state.available) / resistanceFactor
        }

        val capacitance = chemistry.layerTime / (chemistry.discharging.resistance * resistanceFactor)

        var sideCurrent = 0.0
        var sideConductance = 0.0

        if (isCharging) {
            val baseCurrent = chemistry.gassing.baseCurrent(temperature)
            val growth = chemistry.gassing.growth(previousPotential)

            sideCurrent = baseCurrent * (growth - chemistry.gassing.growth(equilibrium))
            sideConductance = baseCurrent * growth * chemistry.gassing.potentialSlope
        }
        else if (previousPotential < 0.0) {
            val baseCurrent = chemistry.gassing.baseCurrent(temperature)
            val growth = exp(-chemistry.gassing.potentialSlope * previousPotential)

            sideCurrent = -baseCurrent * (growth - 1.0)
            sideConductance = baseCurrent * growth * chemistry.gassing.potentialSlope
        }

        val imbalance = current - reactionConductance * (previousPotential - equilibrium) - sideCurrent
        val potentialChange = imbalance / (capacitance / dt + reactionConductance + sideConductance)
        val potential = previousPotential + potentialChange
        val reactionCurrent = reactionConductance * (potential - equilibrium)

        sideCurrent += sideConductance * potentialChange
        gassingCurrent = max(sideCurrent, 0.0) * ampereHours

        val hours = dt / SECONDS_PER_HOUR
        val availableShare = chemistry.availableShare
        val reacted = reactionCurrent * hours / (availableShare * chemistry.totalCharge)
        val available = (state.available + reacted).coerceIn(0.0, 1.0)
        val exchangeRate = chemistry.exchangeRate * arrhenius(chemistry.exchangeActivationEnergy, temperature)
        val exchanged = (state.bound - available) * (1.0 - exp(-exchangeRate * dt))
        val depth = ((1.0 - charge) * chemistry.totalCharge).coerceIn(0.0, 1.0)

        val cyclingWear = chemistry.ageing.cyclingWear(max(-reactionCurrent, 0.0) * hours, depth, temperature)
        val corrosionWear = chemistry.ageing.corrosionWear(dt, temperature)

        state = BatteryState(
            available = available + (1.0 - availableShare) * exchanged,
            bound = state.bound - availableShare * exchanged,
            layerPotential = potential,
            cyclingWear = state.cyclingWear + cyclingWear * wearMultiplier,
            corrosionWear = state.corrosionWear + corrosionWear * wearMultiplier,
            water = state.water
        )

        resistance = evaluateResistance(temperature)

        val sideOverpotential = if (sideCurrent > 0.0) {
            potential - chemistry.gassing.thermoneutralPotential
        }
        else {
            potential
        }

        val power = reactionCurrent * (potential - equilibrium) + sideCurrent * sideOverpotential

        return Quantity(power * ampereHours * model.cellCount * dt, JOULE)
    }

    fun boil(temperature: Quantity<Temperature>, heatCapacity: Double): Quantity<Energy> {
        val excess = heatCapacity * (!temperature - !chemistry.electrolyte.boilingTemperature)

        if (excess <= 0.0) {
            isVenting = false

            return Quantity(0.0, JOULE)
        }

        val removed = excess * chemistry.electrolyte.coolingShare(state.water)

        state = state.copy(water = max(state.water - removed / (WATER_VAPORIZATION_HEAT * model.waterMass), 0.0))
        isVenting = true

        return Quantity(removed, JOULE)
    }
}

//#endregion
