package org.eln2.mc.common.content.battery

import org.ageseries.libage.sim.electrical.PotentialSource
import org.ageseries.libage.sim.electrical.Resistor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

//#region Settings

enum class BatterySettingUnit {
    Potential,
    Current,
    Charge,
    Share
}

enum class BatterySetting(val key: String, val unit: BatterySettingUnit) {
    ChargePotential("chargePotential", BatterySettingUnit.Potential),
    FloatPotential("floatPotential", BatterySettingUnit.Potential),
    ReconnectPotential("reconnectPotential", BatterySettingUnit.Potential),
    CutoffPotential("cutoffPotential", BatterySettingUnit.Potential),
    ChargeCurrent("chargeCurrent", BatterySettingUnit.Current),
    DischargeCurrent("dischargeCurrent", BatterySettingUnit.Current),
    Capacity("capacity", BatterySettingUnit.Charge),
    Reserve("reserve", BatterySettingUnit.Share),
    BusChargePotential("busChargePotential", BatterySettingUnit.Potential),
    BusDischargePotential("busDischargePotential", BatterySettingUnit.Potential)
}

data class BatterySettings(private val values: List<Double>, val isEnabled: Boolean = true) {
    init {
        require(values.size == BatterySetting.entries.size)
    }

    operator fun get(setting: BatterySetting) = values[setting.ordinal]

    fun with(setting: BatterySetting, value: Double) = BatterySettings(
        values.mapIndexed { index, previous -> if (index == setting.ordinal) value else previous },
        isEnabled
    )

    fun sanitized(rating: BatteryRegulatorRating): BatterySettings {
        val limits = BatterySetting.entries.map {
            val value = this[it].takeIf(Double::isFinite) ?: 0.0

            when (it.unit) {
                BatterySettingUnit.Potential -> value.coerceIn(0.0, rating.maxPotential)
                BatterySettingUnit.Current -> value.coerceIn(0.0, rating.maxCurrent)
                BatterySettingUnit.Charge -> value.coerceIn(MIN_CAPACITY, MAX_CAPACITY)
                BatterySettingUnit.Share -> value.coerceIn(0.0, MAX_RESERVE)
            }
        }

        val bounded = BatterySettings(limits, isEnabled)
        val charge = bounded[BatterySetting.ChargePotential]
        val float = min(bounded[BatterySetting.FloatPotential], charge)
        val reconnect = min(bounded[BatterySetting.ReconnectPotential], float)
        val cutoff = min(bounded[BatterySetting.CutoffPotential], reconnect)

        val busDischarge = min(
            bounded[BatterySetting.BusDischargePotential], bounded[BatterySetting.BusChargePotential]
        )

        return bounded
            .with(BatterySetting.FloatPotential, float)
            .with(BatterySetting.ReconnectPotential, reconnect)
            .with(BatterySetting.CutoffPotential, cutoff)
            .with(BatterySetting.BusDischargePotential, busDischarge)
    }

    companion object {
        private const val MIN_CAPACITY = 0.1
        private const val MAX_CAPACITY = 100000.0
        private const val MAX_RESERVE = 0.95

        fun forBus(chargePotential: Double, dischargePotential: Double) =
            BatterySettings(BatterySetting.entries.map { 0.0 })
                .with(BatterySetting.BusChargePotential, chargePotential)
                .with(BatterySetting.BusDischargePotential, dischargePotential)
    }
}

enum class BatteryPreset(
    val translationKey: String,
    private val chargePotential: Double,
    private val floatPotential: Double,
    private val reconnectPotential: Double,
    private val cutoffPotential: Double,
    private val chargeRate: Double,
    private val dischargeRate: Double
) {
    TubularLeadAcid("tubular_lead_acid", 2.40, 2.23, 2.03, 1.80, 0.2, 0.9),
    BlockLeadAcid("block_lead_acid", 2.42, 2.275, 2.05, 1.75, 0.25, 2.0);

    fun apply(cells: Int, capacity: Double, previous: BatterySettings) = previous
        .with(BatterySetting.ChargePotential, chargePotential * cells)
        .with(BatterySetting.FloatPotential, floatPotential * cells)
        .with(BatterySetting.ReconnectPotential, reconnectPotential * cells)
        .with(BatterySetting.CutoffPotential, cutoffPotential * cells)
        .with(BatterySetting.ChargeCurrent, chargeRate * capacity)
        .with(BatterySetting.DischargeCurrent, dischargeRate * capacity)
        .with(BatterySetting.Capacity, capacity)
}

//#endregion

//#region Regulator

data class BatteryRegulatorRating(
    val power: Double,
    val efficiency: Double,
    val maxCurrent: Double,
    val maxPotential: Double,
    val portResistance: Double,
    val linkCapacity: Double
)

enum class BatteryRegulatorStatus(val translationKey: String, val isFault: Boolean = false) {
    Standby("standby"),
    Idle("idle"),
    Charging("charging"),
    Floating("floating"),
    Discharging("discharging"),
    Empty("empty"),
    Hot("hot"),
    NoBattery("no_battery", true),
    ReversedBattery("reversed_battery", true),
    ReversedBus("reversed_bus", true),
    Overvoltage("overvoltage", true);
}

class RegulatedPort(private val closedResistance: Double) {
    val source = PotentialSource()
    val resistor = Resistor().also { it.resistance = OPEN_RESISTANCE }

    var potential = 0.0
        private set

    var absorbedCurrent = 0.0
        private set

    val absorbedPower get() = potential * absorbedCurrent

    var isClosed = false
        private set

    val isDriving get() = isClosed && idleTime == 0.0

    private var idleTime = 0.0

    fun measure() {
        absorbedCurrent = -source.current
        potential = source.potential + absorbedCurrent * resistor.resistance
    }

    fun open() {
        idleTime = 0.0
        source.potential = 0.0

        if (isClosed) {
            isClosed = false
            resistor.resistance = OPEN_RESISTANCE
        }
    }

    fun rest(dt: Double) {
        idleTime += dt

        if (!isClosed || idleTime > MAX_IDLE_TIME) {
            open()
        }
        else {
            source.potential = potential
        }
    }

    fun drive(sourcePotential: Double) {
        idleTime = 0.0
        source.potential = sourcePotential

        if (!isClosed) {
            isClosed = true
            resistor.resistance = closedResistance
        }
    }

    companion object {
        private const val OPEN_RESISTANCE = 1e6
        private const val MAX_IDLE_TIME = 2.0
    }
}

data class BatteryRegulatorState(
    val linkEnergy: Double,
    val charge: Double,
    val isCalibrated: Boolean,
    val isFull: Boolean,
    val isEmpty: Boolean
)

class BatteryRegulator(val rating: BatteryRegulatorRating, initialSettings: BatterySettings) {
    val bus = RegulatedPort(rating.portResistance)
    val battery = RegulatedPort(rating.portResistance)

    var settings = initialSettings.sanitized(rating)
        set(value) {
            field = value.sanitized(rating)
        }

    var state = BatteryRegulatorState(
        linkEnergy = 0.0,
        charge = INITIAL_CHARGE,
        isCalibrated = false,
        isFull = false,
        isEmpty = false
    )

    var status = BatteryRegulatorStatus.Standby
        private set

    val outputPower get() = max(-bus.absorbedPower, 0.0) + max(-battery.absorbedPower, 0.0)

    private var tailTime = 0.0
    private var cutoffTime = 0.0

    val chargingCurrent get() = -battery.absorbedCurrent

    fun step(command: Double, thermalLimit: Double, dt: Double): Double {
        bus.measure()
        battery.measure()

        val heat = transferEnergy(dt)
        val fault = findFault()

        if (fault != null || !settings.isEnabled || command < MIN_COMMAND) {
            status = fault ?: BatteryRegulatorStatus.Standby
            bus.open()
            battery.open()
            tailTime = 0.0
            cutoffTime = 0.0

            return heat
        }

        updateCharge(dt)

        val scale = command.coerceAtMost(1.0) * thermalLimit
        val busCurrent = regulateBus(scale, dt)
        val batteryCurrent = regulateBattery(scale, busCurrent, dt)

        status = when {
            thermalLimit <= 0.0 -> BatteryRegulatorStatus.Hot
            busCurrent < 0.0 -> BatteryRegulatorStatus.Discharging
            batteryCurrent < 0.0 && state.isFull -> BatteryRegulatorStatus.Floating
            batteryCurrent < 0.0 -> BatteryRegulatorStatus.Charging
            state.isEmpty -> BatteryRegulatorStatus.Empty
            else -> BatteryRegulatorStatus.Idle
        }

        return heat
    }

    private fun findFault() = when {
        battery.potential > rating.maxPotential || bus.potential > rating.maxPotential ->
            BatteryRegulatorStatus.Overvoltage
        battery.potential < -MIN_POTENTIAL -> BatteryRegulatorStatus.ReversedBattery
        bus.potential < -MIN_POTENTIAL -> BatteryRegulatorStatus.ReversedBus
        battery.potential < MIN_POTENTIAL -> BatteryRegulatorStatus.NoBattery
        else -> null
    }

    private fun transferEnergy(dt: Double): Double {
        val absorbed = (max(bus.absorbedPower, 0.0) + max(battery.absorbedPower, 0.0)) * dt
        val delivered = (max(-bus.absorbedPower, 0.0) + max(-battery.absorbedPower, 0.0)) * dt
        val linkEnergy = state.linkEnergy + absorbed * rating.efficiency - delivered
        val excess = max(linkEnergy - rating.linkCapacity, 0.0)

        state = state.copy(linkEnergy = linkEnergy.coerceIn(0.0, rating.linkCapacity))

        return absorbed * (1.0 - rating.efficiency) + excess
    }

    private fun updateCharge(dt: Double) {
        val capacity = settings[BatterySetting.Capacity]
        val current = chargingCurrent
        val potential = battery.potential
        var charge = (state.charge + current * dt / SECONDS_PER_HOUR / capacity).coerceIn(0.0, 1.0)
        var isCalibrated = state.isCalibrated
        var isFull = state.isFull
        var isEmpty = state.isEmpty

        val isTailing = !isFull &&
            potential > settings[BatterySetting.ChargePotential] * (1.0 - POTENTIAL_TOLERANCE) &&
            current > MIN_CURRENT && current < TAIL_CURRENT * capacity

        tailTime = if (isTailing) tailTime + dt else 0.0

        if (tailTime > LATCH_TIME) {
            isFull = true
            isCalibrated = true
            charge = 1.0
        }
        else if (isFull && charge < RECHARGE_CHARGE) {
            isFull = false
        }

        val isAtCutoff = current < -MIN_CURRENT &&
            potential < settings[BatterySetting.CutoffPotential] * (1.0 + POTENTIAL_TOLERANCE)

        cutoffTime = if (isAtCutoff) cutoffTime + dt else 0.0

        val reserve = settings[BatterySetting.Reserve]

        if (cutoffTime > LATCH_TIME || (reserve > 0.0 && charge <= reserve)) {
            isEmpty = true
        }
        else if (
            isEmpty && potential >= settings[BatterySetting.ReconnectPotential] &&
            (reserve <= 0.0 || charge > reserve + RESERVE_HYSTERESIS)
        ) {
            isEmpty = false
        }

        state = state.copy(charge = charge, isCalibrated = isCalibrated, isFull = isFull, isEmpty = isEmpty)
    }

    private fun regulateBus(scale: Double, dt: Double): Double {
        val potential = bus.potential
        val fill = state.linkEnergy / rating.linkCapacity
        val limit = min(rating.maxCurrent, rating.power / max(potential, MIN_POTENTIAL)) * scale
        val chargePotential = settings[BatterySetting.BusChargePotential]
        val dischargePotential = settings[BatterySetting.BusDischargePotential]

        val current = when {
            potential > chargePotential -> min(
                (potential - chargePotential) / rating.portResistance,
                limit * (2.0 * (1.0 - fill)).coerceIn(0.0, 1.0)
            )

            potential < dischargePotential && !state.isEmpty -> max(
                (potential - dischargePotential) / rating.portResistance,
                -limit * (2.0 * fill).coerceIn(0.0, 1.0)
            )

            else -> 0.0
        }

        if (abs(current) < MIN_CURRENT) {
            bus.rest(dt)

            return 0.0
        }

        bus.drive(potential - current * rating.portResistance)

        return current
    }

    private fun regulateBattery(scale: Double, busCurrent: Double, dt: Double): Double {
        val potential = battery.potential
        val busPower = busCurrent * bus.potential
        val correction = (state.linkEnergy - rating.linkCapacity / 2.0) / LINK_TIME
        val power = correction + if (busPower > 0.0) busPower * rating.efficiency else busPower
        val threshold = rating.power * if (battery.isDriving) MIN_POWER else START_POWER

        if (power > threshold) {
            val target = settings[if (state.isFull) BatterySetting.FloatPotential else BatterySetting.ChargePotential]
            val limit = min(settings[BatterySetting.ChargeCurrent], rating.maxCurrent) * scale
            val sourcePotential = min(potential + min(power / potential, limit) * rating.portResistance, target)

            if (sourcePotential > potential) {
                battery.drive(sourcePotential)

                return (potential - sourcePotential) / rating.portResistance
            }
        }
        else if (power < -threshold && !state.isEmpty) {
            val limit = min(settings[BatterySetting.DischargeCurrent], rating.maxCurrent) * scale
            val current = min(-power / rating.efficiency / potential, limit)
            val sourcePotential = max(
                potential - current * rating.portResistance, settings[BatterySetting.CutoffPotential]
            )

            if (sourcePotential < potential) {
                battery.drive(sourcePotential)

                return (potential - sourcePotential) / rating.portResistance
            }
        }

        battery.rest(dt)

        return 0.0
    }

    companion object {
        private const val SECONDS_PER_HOUR = 3600.0
        private const val INITIAL_CHARGE = 0.5
        private const val MIN_COMMAND = 0.01
        private const val MIN_POTENTIAL = 1.0
        private const val MIN_CURRENT = 0.05
        private const val MIN_POWER = 1e-3
        private const val START_POWER = 1e-2
        private const val LINK_TIME = 0.1
        private const val POTENTIAL_TOLERANCE = 0.01
        private const val TAIL_CURRENT = 0.02
        private const val LATCH_TIME = 5.0
        private const val RECHARGE_CHARGE = 0.95
        private const val RESERVE_HYSTERESIS = 0.02
    }
}

//#endregion
