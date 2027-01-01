package org.eln2.mc.common.content.vehicles

import net.minecraft.util.Mth
import org.eln2.mc.mathematics.DampedSpring

class ChaseView {
    private val pitch = DampedSpring(POSE_FREQUENCY, DAMPING_RATIO)
    private val roll = DampedSpring(POSE_FREQUENCY, DAMPING_RATIO)
    private val height = DampedSpring(HEIGHT_FREQUENCY, DAMPING_RATIO)
    private var previousHeight = 0.0
    private var previousPose = VehiclePose.LEVEL

    var pose = VehiclePose.LEVEL
        private set

    fun update(targetPose: VehiclePose, targetHeight: Double, dt: Double) {
        previousPose = pose
        previousHeight = height.value

        pitch.update(targetPose.pitch, dt)
        roll.update(targetPose.roll, dt)
        height.update(targetHeight, dt)

        pose = VehiclePose(pitch.value, roll.value, 0.0)
        height.value = height.value.coerceIn(targetHeight - MAXIMUM_LAG, targetHeight + MAXIMUM_LAG)
    }

    fun poseAt(partialTick: Float) = previousPose.interpolate(pose, partialTick.toDouble())

    fun heightAt(partialTick: Float) = Mth.lerp(partialTick.toDouble(), previousHeight, height.value)

    companion object {
        private const val POSE_FREQUENCY = 1.5
        private const val HEIGHT_FREQUENCY = 6.0
        private const val DAMPING_RATIO = 1.0
        private const val MAXIMUM_LAG = 2.0
    }
}
