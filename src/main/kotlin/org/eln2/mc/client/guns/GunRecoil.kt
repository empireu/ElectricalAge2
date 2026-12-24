package org.eln2.mc.client.guns

import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.guns.GunRecoilOptions
import org.eln2.mc.mathematics.DampedSpring
import kotlin.math.E
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

@ClientOnly
class GunRecoil {
    class Turn(val pitch: Double, val yaw: Double)

    private val viewPitch = DampedSpring(VIEW_FREQUENCY, 1.0)
    private val viewYaw = DampedSpring(VIEW_FREQUENCY, 0.7)
    private val viewRoll = DampedSpring(17.0, 0.32)
    private val fieldOfView = DampedSpring(24.0, 0.9)
    private val gunKickback = DampedSpring(19.0, 0.5)
    private val gunPitch = DampedSpring(16.0, 0.42)
    private val gunRoll = DampedSpring(15.0, 0.35)
    private val gunLift = DampedSpring(17.0, 0.45)
    private var climb = 0.0
    private var shaking = 0.0
    private var time = 0.0
    private var trembleX = 0.0
    private var trembleY = 0.0

    val roll get() = viewRoll.value + shaking * tremble(2.1)

    val fieldOfViewFactor get() = 1.0 + fieldOfView.value

    val kickback get() = gunKickback.value.toFloat()

    val pitch get() = gunPitch.value.toFloat()

    val gunTilt get() = gunRoll.value.toFloat()

    val lift get() = gunLift.value.toFloat()

    fun shoot(options: GunRecoilOptions, steadiness: Double) {
        val side = Random.nextDouble(-1.0, 1.0)
        val strength = steadiness * Random.nextDouble(0.9, 1.1)

        kick(viewPitch, options.pitch * strength)
        kick(viewYaw, options.yaw * strength * side)
        kick(viewRoll, options.roll * strength * -side.sign(MINIMUM_ROLL))
        kick(fieldOfView, options.pitch * FIELD_OF_VIEW_PER_DEGREE)
        kick(gunKickback, options.kickback * strength)
        kick(gunLift, options.kickback * strength * 0.22)
        kick(gunPitch, options.pitch * strength * GUN_PITCH_FACTOR)
        kick(gunRoll, options.roll * strength * 2.2 * side.sign(MINIMUM_ROLL))
        climb += options.climb * strength
    }

    private fun Double.sign(minimum: Double) = if (this < 0.0) {
        coerceAtMost(-minimum)
    }
    else {
        coerceAtLeast(minimum)
    }

    private fun kick(spring: DampedSpring, peak: Double) {
        spring.velocity += peak * spring.angularFrequency * E * (0.45 + 0.55 * spring.dampingRatio)
    }

    fun shake(strength: Double) {
        shaking = maxOf(shaking, strength)
    }

    private fun tremble(phase: Double) = 0.5 * (sin(time * 67.0 + phase) + sin(time * 103.0 + 2.0 * phase))

    fun update(dt: Double): Turn {
        time += dt

        val previousTrembleX = trembleX
        val previousTrembleY = trembleY

        val previousPitch = viewPitch.value
        val previousYaw = viewYaw.value
        val climbed = climb * (1.0 - exp(-dt / CLIMB_TIME))

        listOf(viewPitch, viewYaw, viewRoll, fieldOfView, gunKickback, gunPitch, gunRoll, gunLift).forEach {
            it.update(0.0, dt)
        }

        climb -= climbed
        shaking *= exp(-dt / SHAKE_TIME)

        trembleX = shaking * SHAKE_VIEW * tremble(0.0)
        trembleY = shaking * SHAKE_VIEW * tremble(1.0)

        return Turn(
            viewPitch.value - previousPitch + climbed + trembleX - previousTrembleX,
            viewYaw.value - previousYaw + trembleY - previousTrembleY
        )
    }

    fun reset() {
        listOf(viewPitch, viewYaw, viewRoll, fieldOfView, gunKickback, gunPitch, gunRoll, gunLift).forEach {
            it.reset()
        }

        climb = 0.0
        shaking = 0.0
        trembleX = 0.0
        trembleY = 0.0
    }

    companion object {
        private const val VIEW_FREQUENCY = 21.0
        private const val FIELD_OF_VIEW_PER_DEGREE = 0.009
        private const val GUN_PITCH_FACTOR = 2.4
        private const val MINIMUM_ROLL = 0.4
        private const val CLIMB_TIME = 0.05
        private const val SHAKE_TIME = 0.25
        private const val SHAKE_VIEW = 0.5
    }
}
