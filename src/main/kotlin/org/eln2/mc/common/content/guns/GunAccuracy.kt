package org.eln2.mc.common.content.guns

import net.minecraft.world.phys.Vec3
import org.ageseries.libage.mathematics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

data class GunAccuracyOptions(
    val hipSpread: Double,
    val aimedSpread: Double,
    val movementSpread: Double,
    val airborneSpread: Double,
    val turningSpread: Double,
    val shotSpread: Double,
    val heartbeatSpread: Double,
    val crouchingFactor: Double
)

data class ShooterMotion(
    val speed: Double,
    val turnRate: Double,
    val isAirborne: Boolean,
    val isCrouching: Boolean,
    val aim: Double,
    val strain: Double
) {
    val exertion: Double
        get() {
            val running = (speed / RUNNING_SPEED).coerceIn(0.0, 1.0).pow(1.5)

            val jumping = if (isAirborne) {
                JUMPING_EXERTION
            }
            else {
                0.0
            }

            return (running + jumping + strain * STRAIN_EXERTION).coerceIn(0.0, 1.0)
        }

    companion object {
        private const val RUNNING_SPEED = 5.6
        private const val JUMPING_EXERTION = 0.35
        private const val STRAIN_EXERTION = 0.7

        val RESTING = ShooterMotion(0.0, 0.0, false, false, 0.0, 0.0)
    }
}

class GunAccuracyState {
    var heartRate = RESTING_HEART_RATE
        private set

    private var timeSinceBeat = 0.0
    private var unrest = 0.0
    private var recoil = 0.0
    private var motion = ShooterMotion.RESTING

    val pulse: Double
        get() {
            val period = SECONDS_PER_MINUTE / heartRate

            return (beat(timeSinceBeat) + beat(timeSinceBeat + period)).coerceIn(0.0, 1.0)
        }

    fun update(options: GunAccuracyOptions, motion: ShooterMotion, dt: Double) {
        this.motion = motion

        val targetRate = lerp(RESTING_HEART_RATE, MAXIMUM_HEART_RATE, motion.exertion)

        heartRate = approach(
            heartRate, targetRate, dt,
            if (targetRate > heartRate) {
                HEART_RATE_RISE_TIME
            }
            else {
                HEART_RATE_FALL_TIME
            }
        )

        timeSinceBeat += dt

        val period = SECONDS_PER_MINUTE / heartRate

        if (timeSinceBeat >= period) {
            timeSinceBeat %= period
        }

        val targetUnrest = targetUnrest(options, motion)

        unrest = approach(
            unrest, targetUnrest, dt,
            if (targetUnrest > unrest) {
                UNREST_RISE_TIME
            }
            else {
                UNREST_FALL_TIME
            }
        )

        recoil = approach(recoil, 0.0, dt, RECOIL_FALL_TIME)
    }

    private fun targetUnrest(options: GunAccuracyOptions, motion: ShooterMotion): Double {
        val airborne = if (motion.isAirborne) {
            options.airborneSpread
        }
        else {
            0.0
        }

        val turning = min(options.turningSpread * abs(motion.turnRate), MAXIMUM_TURNING_SPREAD)
        val steadiness = lerp(1.0, AIMED_UNREST, motion.aim)

        return (options.movementSpread * motion.speed + airborne + turning) * steadiness
    }

    fun addShot(options: GunAccuracyOptions) {
        recoil += options.shotSpread
    }

    fun spread(options: GunAccuracyOptions, pulse: Double = this.pulse): Double {
        val stance = if (motion.isCrouching && !motion.isAirborne) {
            options.crouchingFactor
        }
        else {
            1.0
        }

        val steady = lerp(options.hipSpread, options.aimedSpread, motion.aim) * stance
        val heartbeat = 1.0 + options.heartbeatSpread * pulse.coerceIn(0.0, 1.0)

        return ((steady + unrest + recoil) * heartbeat).coerceAtMost(MAXIMUM_SPREAD)
    }

    companion object {
        const val RESTING_HEART_RATE = 62.0
        const val MAXIMUM_HEART_RATE = 170.0
        const val MAXIMUM_SPREAD = 12.0
        private const val SECONDS_PER_MINUTE = 60.0
        private const val HEART_RATE_RISE_TIME = 3.0
        private const val HEART_RATE_FALL_TIME = 9.0
        private const val UNREST_RISE_TIME = 0.07
        private const val UNREST_FALL_TIME = 0.3
        private const val RECOIL_FALL_TIME = 0.35
        private const val MAXIMUM_TURNING_SPREAD = 2.5
        private const val AIMED_UNREST = 0.6
        private const val BEAT_PEAK_TIME = 0.09
        private const val EDGE_BIAS = 0.7

        private fun beat(time: Double): Double {
            val x = time / BEAT_PEAK_TIME

            return x * exp(1.0 - x)
        }

        private fun approach(value: Double, target: Double, dt: Double, timeConstant: Double) =
            target + (value - target) * exp(-dt / timeConstant)

        fun scatter(direction: Vec3, spread: Double, random: Random): Vec3 {
            val forward = direction.normalize()

            val reference = if (abs(forward.y) > 0.99) {
                Vec3(1.0, 0.0, 0.0)
            }
            else {
                Vec3(0.0, 1.0, 0.0)
            }

            val right = forward.cross(reference).normalize()
            val up = right.cross(forward)
            val radius = tan(Math.toRadians(spread)) * random.nextDouble().pow(EDGE_BIAS)
            val angle = random.nextDouble() * 2.0 * PI

            return forward
                .add(right.scale(radius * cos(angle)))
                .add(up.scale(radius * sin(angle)))
                .normalize()
        }
    }
}
