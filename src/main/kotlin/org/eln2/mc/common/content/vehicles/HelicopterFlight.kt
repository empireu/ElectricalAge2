package org.eln2.mc.common.content.vehicles

import org.ageseries.libage.data.*
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/**
 * Speeds in meters per second along the vehicle, and angles in radians.
 * @param sideSpeed Positive toward the left side.
 * @param pitch Positive when the nose points up.
 * @param roll Positive when the vehicle leans to the right.
 * @param yawRate Positive when the vehicle turns left.
 * */
data class FlightState(
    val forwardSpeed: Double = 0.0,
    val sideSpeed: Double = 0.0,
    val verticalSpeed: Double = 0.0,
    val pitch: Double = 0.0,
    val roll: Double = 0.0,
    val yawRate: Double = 0.0
)

/**
 * @param rotorSpeed The speed of the main rotor as a share of its full speed.
 * */
data class FlightConditions(
    val rotorSpeed: Double,
    val mass: Quantity<Mass>,
    val isOnGround: Boolean,
    val hasRotor: Boolean = true,
    val hasTailRotor: Boolean = true
)

/**
 * @param hoverPower The power that the rotor needs to carry the empty vehicle.
 * @param thrustFactor The largest thrust of the rotor as a multiple of the weight of the empty vehicle.
 * @param maximumTilt The tilt at full throttle, in radians.
 * @param tiltRate The speed at which the tilt changes, in radians per second.
 * @param turnRate The speed of a turn, in radians per second.
 * @param rotorHeight The height of the blades above the ground.
 * */
data class HelicopterOptions(
    val vehicle: VehicleOptions,
    val mass: Quantity<Mass>,
    val hoverPower: Quantity<Power>,
    val thrustFactor: Double,
    val dragFactor: Double,
    val maximumTilt: Double,
    val tiltRate: Double,
    val turnRate: Double,
    val climbSpeed: Quantity<Velocity>,
    val descentSpeed: Quantity<Velocity>,
    val rotorRadius: Quantity<Distance>,
    val rotorHeight: Quantity<Distance>,
    val spinUpTime: Quantity<Time>,
    val spinDownTime: Quantity<Time>
) {
    /**
     * The rotor gains speed with the engine. Without it, a fast fall keeps the rotor turning.
     * */
    fun nextRotorSpeed(rotorSpeed: Double, isDriven: Boolean, verticalSpeed: Double, dt: Double) = when {
        isDriven -> min(rotorSpeed + dt / !spinUpTime, 1.0)
        verticalSpeed < -WINDMILL_SPEED && rotorSpeed >= WINDMILL_ROTOR_SPEED ->
            (rotorSpeed - dt / !spinDownTime).coerceAtLeast(WINDMILL_ROTOR_SPEED)
        else -> (rotorSpeed - dt / !spinDownTime).coerceAtLeast(0.0)
    }

    /**
     * Without controls, the helicopter stops and sinks slowly until it stands on the ground.
     * It stays on the ground until the pilot climbs.
     * */
    fun next(state: FlightState, controls: VehicleControls?, conditions: FlightConditions, dt: Double): FlightState {
        val lift = if (conditions.hasRotor) {
            conditions.rotorSpeed * conditions.rotorSpeed
        }
        else {
            0.0
        }

        val authority = if (conditions.isOnGround) {
            0.0
        }
        else {
            lift
        }

        val throttle = controls?.throttle ?: 0.0

        val targetPitch = if (throttle == 0.0) {
            (state.forwardSpeed * STOPPING_TILT).coerceIn(-maximumTilt, maximumTilt) * STOPPING_EFFORT
        }
        else {
            -throttle * maximumTilt
        }

        val pitch = approach(state.pitch, targetPitch * authority, tiltRate * dt)
        val yawRate = nextYawRate(state, controls?.steering ?: 0.0, authority, conditions, dt)
        val bank = -atan(yawRate * state.forwardSpeed / GRAVITY).coerceIn(-maximumTilt, maximumTilt)
        val roll = approach(state.roll, bank * authority, tiltRate * dt)

        val drag = dragFactor / !conditions.mass * state.forwardSpeed * abs(state.forwardSpeed)
        var forwardSpeed = state.forwardSpeed - (GRAVITY * lift * tan(pitch) + drag) * dt
        var sideSpeed = state.sideSpeed * (1.0 - SIDE_DAMPING * dt)

        if (conditions.isOnGround) {
            forwardSpeed = approach(forwardSpeed, 0.0, GROUND_FRICTION * dt)
            sideSpeed = approach(sideSpeed, 0.0, GROUND_FRICTION * dt)
        }

        val upright = cos(pitch) * cos(roll)
        val verticalSpeed = nextVerticalSpeed(state.verticalSpeed, controls, lift * upright, conditions, dt)

        return FlightState(forwardSpeed, sideSpeed, verticalSpeed, pitch, roll, yawRate)
    }

    private fun nextYawRate(
        state: FlightState, steering: Double, authority: Double, conditions: FlightConditions, dt: Double
    ): Double {
        val target = when {
            conditions.isOnGround -> 0.0
            conditions.hasTailRotor -> steering * turnRate * authority
            else -> UNCONTROLLED_TURN_RATE * authority
        }

        return state.yawRate + (target - state.yawRate) * min(TURN_RESPONSE * dt, 1.0)
    }

    private fun nextVerticalSpeed(
        speed: Double, controls: VehicleControls?, lift: Double, conditions: FlightConditions, dt: Double
    ): Double {
        val target = when {
            controls == null -> -LANDING_SPEED
            controls.lift > 0.0 -> controls.lift * !climbSpeed
            conditions.isOnGround -> -LANDING_SPEED
            else -> controls.lift * !descentSpeed
        }

        val wanted = (target - speed) * CLIMB_RESPONSE
        val available = GRAVITY * (thrustFactor * lift * !mass / !conditions.mass - 1.0)

        if (wanted <= available) {
            return speed + wanted * dt
        }

        val windmill = if (speed < 0.0 && conditions.hasRotor) {
            WINDMILL_DRAG * conditions.rotorSpeed * speed * speed
        }
        else {
            0.0
        }

        val fallDrag = FALL_DRAG * speed * speed

        return speed + min(wanted, available + windmill + fallDrag) * dt
    }

    /**
     * The mechanical power that the flight takes from the engine.
     * */
    fun requiredPower(state: FlightState, conditions: FlightConditions): Quantity<Power> {
        val load = if (conditions.isOnGround) {
            GROUND_LOAD
        }
        else {
            (!conditions.mass / !mass).pow(1.5)
        }

        val rotorPower = !hoverPower * load * conditions.rotorSpeed.pow(3)
        val climbPower = !conditions.mass * GRAVITY * state.verticalSpeed.coerceAtLeast(0.0)
        val dragPower = dragFactor * abs(state.forwardSpeed).pow(3)

        return Quantity(rotorPower + climbPower + dragPower, WATT)
    }

    private fun approach(value: Double, target: Double, step: Double) =
        value + (target - value).coerceIn(-step, step)

    companion object {
        private const val GRAVITY = 9.81
        private const val STOPPING_TILT = 0.06
        private const val STOPPING_EFFORT = 0.6
        private const val SIDE_DAMPING = 0.9
        private const val GROUND_FRICTION = 6.0
        private const val TURN_RESPONSE = 3.0
        private const val UNCONTROLLED_TURN_RATE = 5.0
        private const val CLIMB_RESPONSE = 2.5
        private const val LANDING_SPEED = 1.5
        private const val GROUND_LOAD = 0.3
        private const val FALL_DRAG = 0.004
        private const val WINDMILL_SPEED = 5.0
        private const val WINDMILL_ROTOR_SPEED = 0.5
        private const val WINDMILL_DRAG = 0.24
    }
}
