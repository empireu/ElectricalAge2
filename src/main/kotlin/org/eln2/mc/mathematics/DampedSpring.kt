package org.eln2.mc.mathematics

import kotlin.math.ceil

class DampedSpring(val angularFrequency: Double, val dampingRatio: Double) {
    var value = 0.0

    var velocity = 0.0

    fun update(target: Double, dt: Double) {
        if (dt <= 0.0) {
            return
        }

        val steps = ceil(dt / MAXIMUM_STEP).toInt().coerceAtMost(MAXIMUM_STEPS)
        val step = dt / steps

        repeat(steps) {
            val restoring = angularFrequency * angularFrequency * (target - value)
            val damping = 2.0 * dampingRatio * angularFrequency * velocity

            velocity += (restoring - damping) * step
            value += velocity * step
        }
    }

    fun reset() {
        value = 0.0
        velocity = 0.0
    }

    companion object {
        private const val MAXIMUM_STEP = 1.0 / 200.0
        private const val MAXIMUM_STEPS = 40
    }
}
