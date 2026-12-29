package org.eln2.mc.common.content.vehicles

import net.minecraft.util.Mth
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.mathematics.DampedSpring
import java.util.function.Supplier
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class WheelTravel(val part: String, val depth: Double) {
    private val spring = DampedSpring(ANGULAR_FREQUENCY, DAMPING_RATIO)
    private var value = 0.0
    private var previousValue = 0.0

    fun update(target: Double, dt: Double) {
        previousValue = value
        spring.update(target.coerceIn(-REBOUND, COMPRESSION), dt)
        value = spring.value.coerceIn(-REBOUND, COMPRESSION)
    }

    fun at(partialTick: Float) = Mth.lerp(partialTick.toDouble(), previousValue, value)

    companion object {
        const val REBOUND = 0.05
        const val COMPRESSION = 0.14
        private const val ANGULAR_FREQUENCY = 25.0
        private const val DAMPING_RATIO = 0.7
    }
}

open class MotorbikeEntity(
    type: EntityType<out MotorbikeEntity>, level: Level, carOptions: CarOptions, item: Supplier<out Item>
) : CarEntity(type, level, carOptions, item) {
    @ClientOnly
    val frontTravel = WheelTravel(VehiclePartOptions.WHEEL_FRONT, !carOptions.wheelbase / 2.0)

    @ClientOnly
    val rearTravel = WheelTravel(VehiclePartOptions.WHEEL_REAR, -!carOptions.wheelbase / 2.0)

    @ClientOnly
    private var stand = 1.0

    @ClientOnly
    private var previousStand = 1.0

    @ClientOnly
    private var gear = 0

    @ClientOnly
    private var engineSpeed = 0.0

    @ClientOnly
    private var previousVerticalMovement = 0.0

    private val isParked get() = passengers.isEmpty() && abs(speed) < CarOptions.STANDSTILL_SPEED

    override val flatTires get() = WHEELS.count { partHealth.isDestroyed(it) }

    override val steeringLimit: Double
        get() {
            val grip = surface.grip * GRAVITY * !carOptions.wheelbase / max(speed * speed, 1.0)

            return min(carOptions.maxSteeringAngle, atan(grip))
        }

    override val engineLoad get() = engineSpeed

    @ClientOnly
    fun standAt(partialTick: Float) = Mth.lerp(partialTick.toDouble(), previousStand, stand)

    override fun viewPoseAt(partialTick: Float): VehiclePose {
        val pose = poseAt(partialTick)

        return pose.copy(roll = pose.roll * VIEW_LEAN)
    }

    override fun restPose(): VehiclePose {
        val pose = super.restPose()

        return if (isParked) {
            pose.copy(roll = -PARKED_LEAN)
        }
        else {
            pose
        }
    }

    override fun groundPose(): VehiclePose? {
        val depth = !carOptions.wheelbase / 2.0
        val front = heightUnderWheel(0.0, depth)
        val rear = heightUnderWheel(0.0, -depth)

        if (front == null && rear == null) {
            return null
        }

        val frontHeight = front ?: -WHEEL_REACH
        val rearHeight = rear ?: -WHEEL_REACH

        return VehiclePose(
            atan2(frontHeight - rearHeight, 2.0 * depth),
            0.0,
            min(HEAVE_FACTOR * (frontHeight + rearHeight) / 2.0, 0.0)
        )
    }

    private fun flatTireDrop(wheel: String) = if (partHealth.isDestroyed(wheel)) {
        FLAT_TIRE_DROP
    }
    else {
        0.0
    }

    override fun lower(pose: VehiclePose): VehiclePose {
        val front = flatTireDrop(VehiclePartOptions.WHEEL_FRONT)
        val rear = flatTireDrop(VehiclePartOptions.WHEEL_REAR)

        return VehiclePose(
            pose.pitch - (front - rear) / !carOptions.wheelbase,
            pose.roll,
            pose.heave - (front + rear) / 2.0
        )
    }

    @ClientOnly
    override fun leanPose(rest: VehiclePose, acceleration: Double, corneringAcceleration: Double): VehiclePose {
        val lean = (LEAN_SHARE * atan(corneringAcceleration / GRAVITY)).coerceIn(-MAX_LEAN, MAX_LEAN)

        return VehiclePose(
            rest.pitch + PITCH_PER_ACCELERATION * acceleration,
            Mth.lerp(stand, rest.roll + lean, -PARKED_LEAN),
            rest.heave
        )
    }

    @ClientOnly
    override fun animate(movement: Vec3) {
        moveStand()
        absorbLanding(movement.y)
        super.animate(movement)
        followGround(frontTravel)
        followGround(rearTravel)
        shiftGears()
    }

    private fun moveStand() {
        val step = if (isParked) {
            STAND_STEP
        }
        else {
            -STAND_STEP
        }

        previousStand = stand
        stand = (stand + step).coerceIn(0.0, 1.0)
    }

    private fun absorbLanding(verticalMovement: Double) {
        val impact = min(verticalMovement, 0.0) - previousVerticalMovement

        if (previousVerticalMovement < -LANDING_MOVEMENT && impact > LANDING_MOVEMENT) {
            suspension.jolt(0.0, 0.0, -LANDING_SHARE * impact / TICK)
        }

        previousVerticalMovement = verticalMovement
    }

    private fun followGround(wheel: WheelTravel) {
        val pose = poseAt(1.0f)
        val ground = heightUnderWheel(0.0, wheel.depth) ?: -WHEEL_REACH
        val height = pose.heave + wheel.depth * sin(pose.pitch) + flatTireDrop(wheel.part)

        wheel.update(ground - height, TICK)
    }

    private fun shiftGears() {
        val speed = abs(speed)

        while (gear < GEAR_SPEEDS.lastIndex && speed > GEAR_SPEEDS[gear]) {
            gear++
        }

        while (gear > 0 && speed < DOWNSHIFT_SHARE * GEAR_SPEEDS[gear - 1]) {
            gear--
        }

        engineSpeed += (min(speed / GEAR_SPEEDS[gear], 1.0) - engineSpeed) * ENGINE_SPEED_SMOOTHING
    }

    companion object {
        val WHEELS = listOf(VehiclePartOptions.WHEEL_FRONT, VehiclePartOptions.WHEEL_REAR)

        const val PARKED_LEAN = 0.157
        private val GEAR_SPEEDS = doubleArrayOf(5.0, 9.0, 13.5, 19.0)
        private const val DOWNSHIFT_SHARE = 0.8
        private const val ENGINE_SPEED_SMOOTHING = 0.35
        private const val GRAVITY = 9.81
        private const val MAX_LEAN = 0.56
        private const val LEAN_SHARE = 0.85
        private const val VIEW_LEAN = 0.4
        private const val PITCH_PER_ACCELERATION = 0.012
        private const val FLAT_TIRE_DROP = 0.07
        private const val STAND_STEP = 0.125
        private const val LANDING_MOVEMENT = 0.15
        private const val LANDING_SHARE = 0.15
    }
}
