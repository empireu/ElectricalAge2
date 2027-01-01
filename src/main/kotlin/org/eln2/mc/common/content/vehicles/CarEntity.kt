package org.eln2.mc.common.content.vehicles

import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.MoverType
import net.minecraft.world.entity.TamableAnimal
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.lerp
import org.eln2.mc.ClientOnly
import org.eln2.mc.OnServerThread
import org.eln2.mc.common.content.AsphaltBlock
import org.eln2.mc.mathematics.DampedSpring
import java.util.function.Supplier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private const val GRAVITY = 9.81

enum class RoadSurface(val rollingResistance: Double, val grip: Double) {
    Road(0.02, 1.0),
    Hard(0.1, 0.9),
    Soft(0.25, 0.8),
    Loose(0.5, 0.7),
    Ice(0.02, 0.15);

    companion object {
        private const val ICE_FRICTION = 0.9f

        fun of(state: BlockState) = when {
            state.block is AsphaltBlock -> Road
            state.block.friction > ICE_FRICTION -> Ice
            state.`is`(Blocks.DIRT_PATH) -> Hard
            state.`is`(BlockTags.SAND) || state.`is`(BlockTags.SNOW) || state.`is`(Blocks.GRAVEL) -> Loose
            state.`is`(BlockTags.MINEABLE_WITH_SHOVEL) -> Soft
            else -> Hard
        }
    }
}

data class CarOptions(
    val vehicle: VehicleOptions,
    val mass: Quantity<Mass>,
    val enginePower: Quantity<Power>,
    val dragFactor: Double,
    val rollingFactor: Double,
    val reverseSpeed: Quantity<Velocity>,
    val wheelbase: Quantity<Distance>,
    val track: Quantity<Distance>,
    val wheelRadius: Quantity<Distance>,
    val maxSteeringAngle: Double,
    val steeringRate: Double,
    val rollDampingRatio: Double = 0.4
) {
    val weight get() = !mass * GRAVITY

    fun engineForce(surface: RoadSurface, speed: Double, throttle: Double, engineCondition: Double = 1.0): Double {
        if (isBraking(speed, throttle) || speed < -!reverseSpeed) {
            return 0.0
        }

        val power = !enginePower * engineStrength(engineCondition)

        return throttle * min(power / max(abs(speed), 1.0), weight * surface.grip)
    }

    fun engineStrength(engineCondition: Double) = lerp(FAILING_ENGINE_POWER, 1.0, engineCondition)

    fun isBraking(speed: Double, throttle: Double) = throttle * speed < 0.0 && abs(speed) > STANDSTILL_SPEED

    fun nextSpeed(
        surface: RoadSurface,
        speed: Double,
        throttle: Double,
        isRunning: Boolean,
        dt: Double,
        flatTires: Int = 0,
        engineCondition: Double = 1.0
    ): Double {
        val rolling = surface.rollingResistance * rollingFactor + flatTires * FLAT_TIRE_RESISTANCE
        var resistance = weight * rolling + dragFactor * speed * speed
        var driven = speed

        if (isBraking(speed, throttle)) {
            resistance += weight * surface.grip * abs(throttle) * BRAKE_BALANCE
        }
        else if (isRunning && throttle != 0.0) {
            driven += engineForce(surface, speed, throttle, engineCondition) / !mass * dt
        }
        else {
            resistance += weight * COASTING_RESISTANCE
        }

        val loss = resistance / !mass * dt

        return if (abs(driven) <= loss) {
            0.0
        }
        else {
            driven - sign(driven) * loss
        }
    }

    fun turnRate(surface: RoadSurface, speed: Double, steeringAngle: Double): Double {
        val limit = surface.grip * GRAVITY / max(abs(speed), 1.0)

        return (speed * tan(steeringAngle) / !wheelbase).coerceIn(-limit, limit)
    }

    companion object {
        const val STANDSTILL_SPEED = 0.3

        /**
         * The share of its power that an engine keeps right before it breaks.
         * */
        private const val FAILING_ENGINE_POWER = 0.35
        private const val BRAKE_BALANCE = 0.8
        private const val COASTING_RESISTANCE = 0.05
        private const val FLAT_TIRE_RESISTANCE = 0.12
    }
}

class CarSuspension(rollDampingRatio: Double = DAMPING_RATIO) {
    private val pitch = DampedSpring(ANGULAR_FREQUENCY, DAMPING_RATIO)
    private val roll = DampedSpring(ANGULAR_FREQUENCY, rollDampingRatio)
    private val heave = DampedSpring(ANGULAR_FREQUENCY, DAMPING_RATIO)

    var pose = VehiclePose.LEVEL
        private set

    var previousPose = VehiclePose.LEVEL
        private set

    fun update(target: VehiclePose, dt: Double) {
        pitch.update(target.pitch, dt)
        roll.update(target.roll, dt)
        heave.update(target.heave, dt)
        previousPose = pose
        pose = VehiclePose(pitch.value, roll.value, heave.value)
    }

    fun jolt(pitchVelocity: Double, rollVelocity: Double, heaveVelocity: Double = 0.0) {
        pitch.velocity += pitchVelocity
        roll.velocity += rollVelocity
        heave.velocity += heaveVelocity
    }

    companion object {
        private const val ANGULAR_FREQUENCY = 9.0
        private const val DAMPING_RATIO = 0.4
    }
}

open class CarEntity(
    type: EntityType<out CarEntity>, level: Level, val carOptions: CarOptions, private val item: Supplier<out Item>
) : VehicleEntity(type, level, carOptions.vehicle) {
    var steeringAngle = 0.0
        private set

    @ClientOnly
    var wheelAngle = 0.0
        private set

    @ClientOnly
    var previousWheelAngle = 0.0
        private set

    @ClientOnly
    var previousSteeringAngle = 0.0
        private set

    private var loadedOptions = carOptions

    protected val suspension = CarSuspension(carOptions.rollDampingRatio)

    @ClientOnly
    private val chaseView = ChaseView()

    private var previousSpeed = 0.0

    init {
        setMaxUpStep(1.0f)
    }

    val surface get() = RoadSurface.of(level().getBlockState(getOnPos(GROUND_PROBE)))

    open val flatTires get() = VehiclePartOptions.WHEELS.count { partHealth.isDestroyed(it) }

    protected open val steeringLimit get() = carOptions.maxSteeringAngle

    private val engineCondition get() = partHealth.fraction(VehiclePartOptions.ENGINE)

    override val engineLoad get() = max(abs(speed) / REFERENCE_SPEED, generatorLoad).coerceIn(0.0, 1.0)

    override val engineStrength get() = carOptions.engineStrength(engineCondition)

    override fun defineSynchedData() {
        super.defineSynchedData()
        entityData.define(STEERING, 0.0f)
    }

    override fun simulate(controls: VehicleControls?) {
        steer(controls?.steering ?: 0.0)
        drive(controls?.throttle ?: 0.0)
    }

    override fun follow() = steer(entityData.get(STEERING).toDouble())

    override fun engineWork(controls: VehicleControls?) = if (onGround() && controls != null) {
        loadedOptions.engineForce(surface, speed, controls.throttle, engineCondition) * speed
    }
    else {
        0.0
    }

    override fun onArmorChanged() {
        loadedOptions = carOptions.copy(mass = carOptions.mass + armor.mass)
    }

    @OnServerThread
    override fun onServerTick(controls: VehicleControls?) {
        entityData.set(STEERING, controls?.steering?.toFloat() ?: 0.0f)
        runOver()
    }

    override fun move(pType: MoverType, pPos: Vec3) {
        val isReportedClimb = pType == MoverType.PLAYER && pPos.y > 0.0

        super.move(
            pType,
            if (isReportedClimb) {
                pPos.add(0.0, CLIMBING_TOLERANCE, 0.0)
            }
            else {
                pPos
            }
        )
    }

    private fun steer(steering: Double) {
        previousSteeringAngle = steeringAngle

        val target = steering * steeringLimit
        val step = carOptions.steeringRate * (steeringLimit / carOptions.maxSteeringAngle) * TICK

        steeringAngle += (target - steeringAngle).coerceIn(-step, step)
    }

    private fun drive(throttle: Double) {
        var verticalVelocity = deltaMovement.y - FALL_ACCELERATION

        if (onGround()) {
            val surface = surface

            val isDriven = isEngineRunning && !isFlooded

            speed = loadedOptions.nextSpeed(surface, speed, throttle, isDriven, TICK, flatTires, engineCondition)
            turnedDegrees = -Math.toDegrees(carOptions.turnRate(surface, speed, steeringAngle) * TICK).toFloat()
            yRot += turnedDegrees
        }

        if (isInWater) {
            speed *= WATER_DRAG
            verticalVelocity = max(verticalVelocity, -SINKING_SPEED)
        }

        val start = position()
        val direction = heading

        deltaMovement = Vec3(direction.x * speed * TICK, verticalVelocity, direction.z * speed * TICK)
        move(MoverType.SELF, deltaMovement)

        val movement = position().subtract(start)

        if (horizontalCollision) {
            val remainingSpeed = movement.dot(direction) / TICK

            if (abs(remainingSpeed) < abs(speed)) {
                speed = remainingSpeed
            }
        }

        if (movement.y > 0.0) {
            val energyLoss = 2.0 * GRAVITY * movement.y * CLIMBING_EFFORT

            speed = sign(speed) * min(abs(speed), sqrt(max(speed * speed - energyLoss, 1.0)))
        }
    }

    @OnServerThread
    private fun runOver() {
        if (abs(speed) < HARMFUL_SPEED) {
            return
        }

        val driver = controllingPassenger
        val direction = heading.scale(sign(speed))
        val reach = boundingBox.inflate(0.2, 0.0, 0.2).expandTowards(direction.scale(abs(speed) * TICK))

        val victims = level().getEntities(this, reach) {
            val isPet = it is TamableAnimal && it.isTame

            it is LivingEntity && it.isAlive && it !is Player && !hasPassenger(it) && !isPet
        }

        victims.forEach {
            val source = if (driver is Player) {
                damageSources().playerAttack(driver)
            }
            else {
                damageSources().generic()
            }

            it.hurt(source, ((abs(speed) - HARMFUL_SPEED) * DAMAGE_PER_SPEED + 1.0).toFloat())
            it.push(direction.x * 0.6, 0.3, direction.z * 0.6)
        }
    }

    @ClientOnly
    override fun animate(movement: Vec3) {
        previousWheelAngle = wheelAngle
        wheelAngle += speed * TICK / !carOptions.wheelRadius

        if (abs(wheelAngle) > 2.0 * PI) {
            val turn = sign(wheelAngle) * 2.0 * PI

            wheelAngle -= turn
            previousWheelAngle -= turn
        }

        val ground = groundPose()
        val turnRate = Math.toRadians(turnedDegrees.toDouble()) / TICK
        val acceleration = ((speed - previousSpeed) / TICK).coerceIn(-MAX_FELT_ACCELERATION, MAX_FELT_ACCELERATION)
        val corneringAcceleration = (speed * turnRate).coerceIn(-MAX_FELT_ACCELERATION, MAX_FELT_ACCELERATION)

        previousSpeed = speed

        if (ground != null) {
            val roughness = JOLT * surface.rollingResistance * min(abs(speed) / JOLT_SPEED, 1.0)

            suspension.jolt(roughness * random.nextGaussian(), roughness * random.nextGaussian())
        }

        val rest = lower(ground ?: VehiclePose.LEVEL)

        suspension.update(leanPose(rest, acceleration, corneringAcceleration), TICK)
        chaseView.update(viewPoseAt(1.0f), y, TICK)
    }

    @ClientOnly
    override fun chasePose() = chaseView.pose

    @ClientOnly
    fun chasePoint(passenger: Entity, partialTick: Float): Vec3 {
        val yaw = Math.toRadians(getViewYRot(partialTick).toDouble())
        val eyes = chaseView.poseAt(partialTick).transform(eyesOf(passenger))
        val offset = rotateToWorld(eyes, Vec3(-sin(yaw), 0.0, cos(yaw)))
        val position = getPosition(partialTick)

        return Vec3(position.x + offset.x, chaseView.heightAt(partialTick) + offset.y, position.z + offset.z)
    }

    @ClientOnly
    protected open fun leanPose(rest: VehiclePose, acceleration: Double, corneringAcceleration: Double) = VehiclePose(
        rest.pitch + LEAN_PER_ACCELERATION * acceleration,
        rest.roll - LEAN_PER_ACCELERATION * corneringAcceleration,
        rest.heave
    )

    protected open fun lower(pose: VehiclePose): VehiclePose {
        fun drop(wheel: String) = if (partHealth.isDestroyed(wheel)) {
            FLAT_TIRE_DROP
        }
        else {
            0.0
        }

        val frontLeft = drop(VehiclePartOptions.WHEEL_FRONT_LEFT)
        val frontRight = drop(VehiclePartOptions.WHEEL_FRONT_RIGHT)
        val rearLeft = drop(VehiclePartOptions.WHEEL_REAR_LEFT)
        val rearRight = drop(VehiclePartOptions.WHEEL_REAR_RIGHT)

        return VehiclePose(
            pose.pitch - (frontLeft + frontRight - rearLeft - rearRight) / (2.0 * !carOptions.wheelbase),
            pose.roll - (frontLeft + rearLeft - frontRight - rearRight) / (2.0 * !carOptions.track),
            pose.heave - (frontLeft + frontRight + rearLeft + rearRight) / 4.0
        )
    }

    override fun poseAt(partialTick: Float) =
        suspension.previousPose.interpolate(suspension.pose, partialTick.toDouble())

    override fun restPose() = lower(groundPose() ?: VehiclePose.LEVEL)

    protected fun heightUnderWheel(side: Double, depth: Double): Double? {
        val wheel = toWorld(Vec3(side, 0.0, depth))

        val hit = level().clip(
            ClipContext(
                wheel.add(0.0, WHEEL_REACH, 0.0),
                wheel.add(0.0, -WHEEL_REACH, 0.0),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                this
            )
        )

        return when {
            hit.type == HitResult.Type.MISS -> null
            hit.isInside -> 0.0
            else -> hit.location.y - y
        }
    }

    open fun groundPose(): VehiclePose? {
        val side = !carOptions.track / 2.0
        val depth = !carOptions.wheelbase / 2.0

        val heights = listOf(
            heightUnderWheel(side, depth),
            heightUnderWheel(-side, depth),
            heightUnderWheel(side, -depth),
            heightUnderWheel(-side, -depth)
        )

        if (heights.all { it == null }) {
            return null
        }

        val (frontLeft, frontRight, rearLeft, rearRight) = heights.map { it ?: -WHEEL_REACH }
        val heave = HEAVE_FACTOR * (frontLeft + frontRight + rearLeft + rearRight) / 4.0

        return VehiclePose(
            atan2(frontLeft + frontRight - rearLeft - rearRight, 4.0 * depth),
            atan2(frontLeft + rearLeft - frontRight - rearRight, 4.0 * side),
            min(heave, 0.0)
        )
    }

    override fun createStack() = ItemStack(item.get())

    companion object {
        private val STEERING: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(CarEntity::class.java, EntityDataSerializers.FLOAT)

        private const val GROUND_PROBE = 0.2f
        private const val FALL_ACCELERATION = 0.05
        private const val SINKING_SPEED = 0.1
        private const val WATER_DRAG = 0.85
        private const val CLIMBING_EFFORT = 0.4
        private const val CLIMBING_TOLERANCE = 1e-5
        private const val HARMFUL_SPEED = 4.0
        private const val DAMAGE_PER_SPEED = 0.8
        const val WHEEL_REACH = 1.1
        const val HEAVE_FACTOR = 0.5
        private const val MAX_FELT_ACCELERATION = 12.0
        private const val LEAN_PER_ACCELERATION = 0.008
        private const val JOLT = 0.25
        private const val JOLT_SPEED = 15.0
        private const val REFERENCE_SPEED = 20.0
        private const val FLAT_TIRE_DROP = 0.12
    }
}
