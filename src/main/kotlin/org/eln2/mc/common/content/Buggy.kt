package org.eln2.mc.common.content

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.NonNullList
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.BlockTags
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.ContainerHelper
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.MoverType
import net.minecraft.world.entity.TamableAnimal
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.vehicle.DismountHelper
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.GameRules
import net.minecraft.world.level.Level
import net.minecraft.world.level.LightLayer
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.event.ViewportEvent
import net.minecraftforge.fluids.FluidUtil
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.fluids.capability.templates.FluidTank
import org.ageseries.libage.data.*
import org.eln2.mc.ClientOnly
import org.eln2.mc.OnServerThread
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.dynamicLight.DynamicLightSource
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private const val GRAVITY = 9.81
private const val TICK = 0.05

/**
 * What the wheels run on.
 * @param rollingResistance The fraction of the weight that resists rolling.
 * @param grip The fraction of the weight that the wheels can push, brake and steer with.
 * */
enum class BuggySurface(val rollingResistance: Double, val grip: Double) {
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

/**
 * @param dragFactor The air resistance in newtons at one meter per second. It grows with the square of the speed.
 * @param idlePower The heat of the fuel that the engine burns when it does no work.
 * */
data class BuggyOptions(
    val mass: Quantity<Mass>,
    val enginePower: Quantity<Power>,
    val efficiency: Double,
    val idlePower: Quantity<Power>,
    val tankCapacity: Int,
    val dragFactor: Double,
    val reverseSpeed: Quantity<Velocity>,
    val wheelbase: Quantity<Distance>,
    val maxSteeringAngle: Double
) {
    val weight get() = !mass * GRAVITY

    /**
     * Gets the force of the engine on the road, for a [throttle] from -1 to 1. It is zero when the driver is braking.
     * */
    fun engineForce(surface: BuggySurface, speed: Double, throttle: Double): Double {
        if (isBraking(speed, throttle) || speed < -!reverseSpeed) {
            return 0.0
        }

        return throttle * min(!enginePower / max(abs(speed), 1.0), weight * surface.grip)
    }

    fun isBraking(speed: Double, throttle: Double) = throttle * speed < 0.0 && abs(speed) > STANDSTILL_SPEED

    /**
     * Gets the speed after [dt] seconds on the ground.
     * */
    fun nextSpeed(surface: BuggySurface, speed: Double, throttle: Double, isRunning: Boolean, dt: Double): Double {
        var resistance = weight * surface.rollingResistance + dragFactor * speed * speed
        var driven = speed

        if (isBraking(speed, throttle)) {
            resistance += weight * surface.grip * abs(throttle) * BRAKE_BALANCE
        }
        else if (isRunning && throttle != 0.0) {
            driven += engineForce(surface, speed, throttle) / !mass * dt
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

    /**
     * Gets how fast the buggy turns, in radians per second. It slides outwards instead of turning faster than its grip allows.
     * */
    fun turnRate(surface: BuggySurface, speed: Double, steeringAngle: Double): Double {
        val limit = surface.grip * GRAVITY / max(abs(speed), 1.0)

        return (speed * tan(steeringAngle) / !wheelbase).coerceIn(-limit, limit)
    }

    companion object {
        const val STANDSTILL_SPEED = 0.3
        private const val BRAKE_BALANCE = 0.8
        private const val COASTING_RESISTANCE = 0.05
    }
}

/**
 * What the driver does. Both values range from -1 to 1. Positive values of [steering] turn left.
 * */
data class BuggyControls(val throttle: Double, val steering: Double)

/**
 * How the body leans, in radians. Positive pitch raises the nose and positive roll lowers the right side.
 * */
data class BuggyPose(val pitch: Double, val roll: Double, val heave: Double) {
    fun interpolate(target: BuggyPose, fraction: Double) = BuggyPose(
        Mth.lerp(fraction, pitch, target.pitch),
        Mth.lerp(fraction, roll, target.roll),
        Mth.lerp(fraction, heave, target.heave)
    )

    /**
     * Moves a point with the body. Its axes point to the left, up and forwards.
     * */
    fun transform(point: Vec3): Vec3 {
        val left = point.x * cos(roll) - point.y * sin(roll)
        val up = point.y * cos(roll) + point.x * sin(roll)

        return Vec3(
            left,
            up * cos(pitch) + point.z * sin(pitch) + heave,
            point.z * cos(pitch) - up * sin(pitch)
        )
    }

    /**
     * Gets how far the view of a rider tilts down. The rider looks [relativeYaw] to the right of the nose.
     * */
    fun viewPitch(relativeYaw: Double) = roll * sin(relativeYaw) - pitch * cos(relativeYaw)

    fun viewRoll(relativeYaw: Double) = roll * cos(relativeYaw) + pitch * sin(relativeYaw)

    companion object {
        val LEVEL = BuggyPose(0.0, 0.0, 0.0)
    }
}

class BuggySuspension {
    private class DampedSpring {
        var value = 0.0
            private set

        var velocity = 0.0

        fun update(target: Double, dt: Double) {
            val step = dt / SUBSTEPS

            repeat(SUBSTEPS) {
                val restoring = ANGULAR_FREQUENCY * ANGULAR_FREQUENCY * (target - value)
                val damping = 2.0 * DAMPING_RATIO * ANGULAR_FREQUENCY * velocity

                velocity += (restoring - damping) * step
                value += velocity * step
            }
        }
    }

    private val pitch = DampedSpring()
    private val roll = DampedSpring()
    private val heave = DampedSpring()

    var pose = BuggyPose.LEVEL
        private set

    var previousPose = BuggyPose.LEVEL
        private set

    fun update(target: BuggyPose, dt: Double) {
        pitch.update(target.pitch, dt)
        roll.update(target.roll, dt)
        heave.update(target.heave, dt)
        previousPose = pose
        pose = BuggyPose(pitch.value, roll.value, heave.value)
    }

    fun jolt(pitchVelocity: Double, rollVelocity: Double) {
        pitch.velocity += pitchVelocity
        roll.velocity += rollVelocity
    }

    companion object {
        private const val ANGULAR_FREQUENCY = 9.0
        private const val DAMPING_RATIO = 0.4
        private const val SUBSTEPS = 2
    }
}

/**
 * A car for two. Like a boat, it is simulated by the client of the driver, and by the server when it has no driver.
 * The server burns the fuel, based on the inputs of the driver and the distance covered.
 * */
open class BuggyEntity(type: EntityType<out BuggyEntity>, level: Level) : Entity(type, level) {
    private val options get() = Eln2Petroleum.BUGGY_OPTIONS

    val tank = FluidTank(options.tankCapacity) {
        FluidFuelManager.getFuel(it.fluid)?.isCompressionIgnited == true
    }

    val trunk = object : SimpleContainer(TRUNK_SIZE) {
        override fun stillValid(pPlayer: Player) = !this@BuggyEntity.isRemoved &&
            pPlayer.distanceToSqr(this@BuggyEntity) < TRUNK_REACH * TRUNK_REACH
    }

    /**
     * The speed along the direction the buggy is facing, in meters per second.
     * */
    var speed = 0.0

    /**
     * The angle of the front wheels in radians. Positive angles turn left.
     * */
    var steeringAngle = 0.0
        private set

    var fuelEnergy = Quantity<Energy>(0.0)
        private set

    private var damage = 0.0f
    private var turnedDegrees = 0.0f
    private var lastPosition: Vec3? = null
    private var interpolationSteps = 0
    private var interpolationTarget = Vec3.ZERO
    private var interpolationYaw = 0.0
    private var drivenTicks = 0

    @ClientOnly
    var wheelAngle = 0.0
        private set

    @ClientOnly
    var previousWheelAngle = 0.0
        private set

    @ClientOnly
    var previousSteeringAngle = 0.0
        private set

    private val suspension = BuggySuspension()
    private var previousSpeed = 0.0
    private var viewTilt = 0.0f

    @ClientOnly
    private var sound: BuggyEngineSound? = null

    @ClientOnly
    private var headlight: DynamicLightSource? = null

    init {
        blocksBuilding = true
        setMaxUpStep(1.0f)
    }

    val isEngineRunning: Boolean get() = entityData.get(ENGINE_RUNNING)
    val fuelLevel: Double get() = entityData.get(FUEL_AMOUNT) / options.tankCapacity.toDouble()

    val isFlooded get() = getFluidHeight(FluidTags.WATER) > FLOODING_DEPTH

    val heading: Vec3
        get() {
            val yaw = Math.toRadians(yRot.toDouble())

            return Vec3(-sin(yaw), 0.0, cos(yaw))
        }

    val surface get() = BuggySurface.of(level().getBlockState(getOnPos(GROUND_PROBE)))

    /**
     * Gets what the driver does, or null if nobody is driving.
     * */
    open fun readControls(): BuggyControls? = controllingPassenger?.let {
        BuggyControls(it.zza.toDouble().coerceIn(-1.0, 1.0), it.xxa.toDouble().coerceIn(-1.0, 1.0))
    }

    override fun defineSynchedData() {
        entityData.define(ENGINE_RUNNING, false)
        entityData.define(FUEL_AMOUNT, 0)
        entityData.define(STEERING, 0.0f)
    }

    override fun tick() {
        super.tick()

        val controls = readControls()

        damage = max(damage - 1.0f, 0.0f)
        turnedDegrees = 0.0f
        previousSteeringAngle = steeringAngle

        interpolate()

        if (isControlledByLocalInstance) {
            steer(controls?.steering ?: 0.0)
            drive(controls?.throttle ?: 0.0)
        }
        else {
            deltaMovement = Vec3.ZERO
            steer(entityData.get(STEERING).toDouble())
        }

        val movement = position().subtract(lastPosition ?: position())

        lastPosition = position()

        if (!isControlledByLocalInstance) {
            speed += (movement.dot(heading) / TICK - speed) * SPEED_SMOOTHING
        }

        if (level().isClientSide) {
            animate(movement)
            clientEffects(controls)
        }
        else {
            runEngine(controls)
            runOver()
        }

        checkInsideBlocks()
    }

    private fun steer(steering: Double) {
        val target = steering * options.maxSteeringAngle
        val step = STEERING_RATE * TICK

        steeringAngle += (target - steeringAngle).coerceIn(-step, step)
    }

    private fun drive(throttle: Double) {
        var verticalVelocity = deltaMovement.y - FALL_ACCELERATION

        if (onGround()) {
            val surface = surface

            speed = options.nextSpeed(surface, speed, throttle, isEngineRunning && !isFlooded, TICK)
            turnedDegrees = -Math.toDegrees(options.turnRate(surface, speed, steeringAngle) * TICK).toFloat()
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

    private fun interpolate() {
        if (isControlledByLocalInstance) {
            interpolationSteps = 0
            syncPacketPositionCodec(x, y, z)
        }

        if (interpolationSteps > 0) {
            val fraction = 1.0 / interpolationSteps
            val yawChange = Mth.wrapDegrees(interpolationYaw - yRot) * fraction

            turnedDegrees = yawChange.toFloat()
            yRot += turnedDegrees
            setPos(position().lerp(interpolationTarget, fraction))
            interpolationSteps--
        }
    }

    override fun lerpTo(
        pX: Double, pY: Double, pZ: Double, pYaw: Float, pPitch: Float, pPosRotationIncrements: Int, pTeleport: Boolean
    ) {
        interpolationTarget = Vec3(pX, pY, pZ)
        interpolationYaw = pYaw.toDouble()
        interpolationSteps = INTERPOLATION_STEPS
    }

    @OnServerThread
    private fun runEngine(controls: BuggyControls?) {
        if (controls == null || isFlooded) {
            entityData.set(ENGINE_RUNNING, false)
            entityData.set(STEERING, 0.0f)
            updateFuelAmount()
            return
        }

        val work = if (onGround()) {
            max(options.engineForce(surface, speed, controls.throttle) * speed, 0.0)
        }
        else {
            0.0
        }

        val heat = (work / options.efficiency + !options.idlePower) * TICK

        if (!fuelEnergy < heat && !tank.isEmpty) {
            val fuel = FluidFuelManager.getFuel(tank.fluid.fluid)

            if (fuel != null) {
                fuelEnergy += Quantity(!fuel.heatingValue * tank.drain(1, FluidAction.EXECUTE).amount, JOULE)
            }
        }

        val isRunning = !fuelEnergy >= heat

        if (isRunning) {
            fuelEnergy -= Quantity(heat, JOULE)
        }

        entityData.set(ENGINE_RUNNING, isRunning)
        entityData.set(STEERING, controls.steering.toFloat())
        updateFuelAmount()
    }

    private fun updateFuelAmount() {
        entityData.set(FUEL_AMOUNT, tank.fluidAmount)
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
            it is LivingEntity && it.isAlive && it !is Player && !hasPassenger(it) && !(it is TamableAnimal && it.isTame)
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
    private fun animate(movement: Vec3) {
        previousWheelAngle = wheelAngle
        wheelAngle += speed * TICK / WHEEL_RADIUS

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

        val rest = ground ?: BuggyPose.LEVEL

        suspension.update(
            BuggyPose(
                rest.pitch + LEAN_PER_ACCELERATION * acceleration,
                rest.roll - LEAN_PER_ACCELERATION * corneringAcceleration,
                rest.heave
            ),
            TICK
        )
    }

    fun poseAt(partialTick: Float) = suspension.previousPose.interpolate(suspension.pose, partialTick.toDouble())

    private fun heightUnderWheel(side: Double, depth: Double): Double? {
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

    /**
     * Gets how the body rests on the blocks under its wheels, or null if no wheel touches the ground.
     * */
    fun groundPose(): BuggyPose? {
        val heights = listOf(
            heightUnderWheel(WHEEL_SIDE, WHEEL_DEPTH),
            heightUnderWheel(-WHEEL_SIDE, WHEEL_DEPTH),
            heightUnderWheel(WHEEL_SIDE, -WHEEL_DEPTH),
            heightUnderWheel(-WHEEL_SIDE, -WHEEL_DEPTH)
        )

        if (heights.all { it == null }) {
            return null
        }

        val (frontLeft, frontRight, rearLeft, rearRight) = heights.map { it ?: -WHEEL_REACH }
        val heave = HEAVE_FACTOR * (frontLeft + frontRight + rearLeft + rearRight) / 4.0

        return BuggyPose(
            atan2(frontLeft + frontRight - rearLeft - rearRight, 4.0 * WHEEL_DEPTH),
            atan2(frontLeft + rearLeft - frontRight - rearRight, 4.0 * WHEEL_SIDE),
            min(heave, 0.0)
        )
    }

    @ClientOnly
    private fun updateHeadlight() {
        val level = level() as ClientLevel
        val position = BlockPos.containing(x, y + 1.0, z)

        val brightness = max(
            level.getBrightness(LightLayer.BLOCK, position).toFloat(),
            level.getBrightness(LightLayer.SKY, position) * level.getSkyDarken(1.0f)
        )

        val threshold = if (headlight == null) {
            HEADLIGHT_ON_BRIGHTNESS
        }
        else {
            HEADLIGHT_OFF_BRIGHTNESS
        }

        val isNeeded = isEngineRunning && brightness < threshold

        if (isNeeded && headlight == null) {
            headlight = DynamicLightManager.createLightSource(
                poseUpdater = ::headlightPose,
                intensity = HEADLIGHT_INTENSITY,
                range = HEADLIGHT_RANGE,
                halfAngleDeg = HEADLIGHT_ANGLE,
                ownerEntity = this
            )
        }

        if (!isNeeded) {
            removeHeadlight()
        }
    }

    @ClientOnly
    private fun headlightPose(partialTick: Float): Pair<Vec3, Vec3> {
        val yaw = Math.toRadians(getViewYRot(partialTick).toDouble())
        val slope = poseAt(partialTick).pitch
        val direction = Vec3(-sin(yaw), 0.0, cos(yaw))

        return Pair(
            getPosition(partialTick).add(direction.scale(HEADLIGHT_DEPTH)).add(0.0, HEADLIGHT_HEIGHT, 0.0),
            direction.add(0.0, tan(slope) - HEADLIGHT_DROP, 0.0).normalize()
        )
    }

    @ClientOnly
    private fun removeHeadlight() {
        headlight?.let { DynamicLightManager.removeLightSource(it) }
        headlight = null
    }

    override fun onClientRemoval() {
        super.onClientRemoval()
        removeHeadlight()
    }

    @ClientOnly
    private fun clientEffects(controls: BuggyControls?) {
        updateHeadlight()

        if (isEngineRunning) {
            if (sound?.isStopped != false) {
                sound = BuggyEngineSound(this).also { Minecraft.getInstance().soundManager.queueTickingSound(it) }
            }

            val throttle = controls?.throttle ?: 0.0

            if (random.nextDouble() < 0.1 + 0.4 * abs(throttle)) {
                val exhaust = toWorld(EXHAUST_POSITION)
                val velocity = heading.scale(-0.05)

                level().addParticle(
                    ParticleTypes.SMOKE, exhaust.x, exhaust.y, exhaust.z, velocity.x, 0.02, velocity.z
                )
            }
        }

        val player = Minecraft.getInstance().player

        if (player == null || controllingPassenger != player) {
            drivenTicks = 0
            return
        }

        if (drivenTicks++ > HINT_TICKS && drivenTicks % 4 == 0) {
            player.displayClientMessage(createStatus(), true)
        }
    }

    private fun createStatus() = when {
        isFlooded -> Component.translatable("message.eln2.buggy.flooded").withStyle(ChatFormatting.RED)
        !isEngineRunning -> Component.translatable("message.eln2.buggy.no_fuel").withStyle(ChatFormatting.RED)
        else -> Component.translatable(
            "message.eln2.buggy.status", "%.0f".format(abs(speed) * 3.6), "%.0f".format(fuelLevel * 100.0)
        )
    }

    /**
     * Gets the world position of a point in front of, above and to the left of the center of the buggy.
     * */
    private fun toWorld(point: Vec3): Vec3 {
        val direction = heading

        return Vec3(
            x + direction.x * point.z + direction.z * point.x,
            y + point.y,
            z + direction.z * point.z - direction.x * point.x
        )
    }

    override fun getControllingPassenger(): LivingEntity? = firstPassenger as? Player

    override fun canAddPassenger(pPassenger: Entity) = passengers.size < SEAT_COUNT

    override fun positionRider(pPassenger: Entity, pCallback: MoveFunction) {
        if (!hasPassenger(pPassenger)) {
            return
        }

        val side = if (passengers.indexOf(pPassenger) == 0) {
            SEAT_OFFSET
        }
        else {
            -SEAT_OFFSET
        }

        val eyeHeight = pPassenger.eyeHeight.toDouble()
        val eyes = Vec3(side, SEAT_HEIGHT + pPassenger.myRidingOffset + eyeHeight, SEAT_DEPTH)
        val seat = toWorld(suspension.pose.transform(eyes).subtract(0.0, eyeHeight, 0.0))

        pCallback.accept(pPassenger, seat.x, seat.y, seat.z)
        pPassenger.yRot += turnedDegrees
        pPassenger.yHeadRot += turnedDegrees
        clampRotation(pPassenger)

        if (pPassenger is Player && pPassenger.isLocalPlayer) {
            tiltView(pPassenger)
        }
    }

    @ClientOnly
    private fun tiltView(player: Player) {
        val relativeYaw = Math.toRadians((player.yRot - yRot).toDouble())
        val tilt = Math.toDegrees(suspension.pose.viewPitch(relativeYaw)).toFloat()

        player.xRot = Mth.clamp(player.xRot + tilt - viewTilt, -90.0f, 90.0f)
        viewTilt = tilt
    }

    override fun removePassenger(pPassenger: Entity) {
        super.removePassenger(pPassenger)

        if (pPassenger is Player && pPassenger.isLocalPlayer) {
            viewTilt = 0.0f
        }
    }

    private fun clampRotation(passenger: Entity) {
        passenger.setYBodyRot(yRot)

        val angle = Mth.wrapDegrees(passenger.yRot - yRot)
        val excess = Mth.clamp(angle, -MAX_HEAD_ANGLE, MAX_HEAD_ANGLE) - angle

        passenger.yRotO += excess
        passenger.yRot += excess
        passenger.yHeadRot = passenger.yRot
    }

    override fun onPassengerTurned(pEntityToUpdate: Entity) {
        clampRotation(pEntityToUpdate)
    }

    override fun getDismountLocationForPassenger(pPassenger: LivingEntity): Vec3 {
        val sides = listOf(DISMOUNT_DISTANCE, -DISMOUNT_DISTANCE)

        for (side in sides) {
            val target = toWorld(Vec3(side, 0.0, 0.0))

            for (height in 1 downTo -1) {
                val position = BlockPos.containing(target.x, y + height, target.z)
                val floorHeight = level().getBlockFloorHeight(position)

                if (!DismountHelper.isBlockFloorValid(floorHeight)) {
                    continue
                }

                val location = Vec3(target.x, position.y + floorHeight, target.z)

                for (pose in pPassenger.dismountPoses) {
                    if (DismountHelper.canDismountTo(level(), location, pPassenger, pose)) {
                        pPassenger.pose = pose
                        return location
                    }
                }
            }
        }

        return super.getDismountLocationForPassenger(pPassenger)
    }

    override fun interact(pPlayer: Player, pHand: InteractionHand): InteractionResult {
        val stack = pPlayer.getItemInHand(pHand)

        if (!stack.isEmpty && FluidUtil.getFluidHandler(stack.copyWithCount(1)).isPresent) {
            if (!level().isClientSide) {
                FluidUtil.interactWithFluidHandler(pPlayer, pHand, tank)
            }

            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        if (level().isClientSide) {
            return InteractionResult.SUCCESS
        }

        if (pPlayer.isSecondaryUseActive) {
            pPlayer.openMenu(
                SimpleMenuProvider({ id, inventory, _ -> ChestMenu.threeRows(id, inventory, trunk) }, displayName)
            )

            return InteractionResult.CONSUME
        }

        return if (pPlayer.startRiding(this)) {
            InteractionResult.CONSUME
        }
        else {
            InteractionResult.PASS
        }
    }

    override fun hurt(pSource: DamageSource, pAmount: Float): Boolean {
        if (isInvulnerableTo(pSource) || isRemoved) {
            return false
        }

        val attacker = pSource.entity

        if (level().isClientSide || (attacker != null && hasPassenger(attacker))) {
            return false
        }

        damage += pAmount * DAMAGE_FACTOR
        markHurt()
        gameEvent(GameEvent.ENTITY_DAMAGE, attacker)
        playSound(SoundEvents.ANVIL_LAND, 0.3f, 1.6f)

        val isCreative = attacker is Player && attacker.abilities.instabuild

        if (isCreative || damage > DURABILITY) {
            if (!isCreative && level().gameRules.getBoolean(GameRules.RULE_DOENTITYDROPS)) {
                spawnAtLocation(createItem())
            }

            kill()
        }

        return true
    }

    override fun remove(pReason: RemovalReason) {
        if (!level().isClientSide && pReason.shouldDestroy()) {
            Containers.dropContents(level(), this, trunk)
        }

        super.remove(pReason)
    }

    fun createItem() = ItemStack(Eln2Petroleum.BUGGY_ITEM.get()).also {
        if (!tank.isEmpty || !fuelEnergy > 0.0) {
            it.orCreateTag.put(BuggyItem.FUEL, saveFuel())
        }

        if (hasCustomName()) {
            it.hoverName = customName
        }
    }

    override fun getPickResult() = createItem()

    override fun causeFallDamage(pFallDistance: Float, pMultiplier: Float, pSource: DamageSource) =
        super.causeFallDamage(pFallDistance * SUSPENSION_FACTOR, pMultiplier, pSource)

    override fun getMovementEmission() = MovementEmission.NONE

    override fun isPickable() = !isRemoved

    override fun isPushable() = true

    override fun canBeCollidedWith() = true

    override fun getBoundingBoxForCulling(): AABB = boundingBox.inflate(1.0)

    fun saveFuel() = CompoundTag().also {
        tank.writeToNBT(it)
        it.putDouble(FUEL_ENERGY, !fuelEnergy)
    }

    fun loadFuel(tag: CompoundTag) {
        tank.readFromNBT(tag)
        fuelEnergy = Quantity(tag.getDouble(FUEL_ENERGY), JOULE)
        updateFuelAmount()
    }

    override fun addAdditionalSaveData(pCompound: CompoundTag) {
        val items = NonNullList.withSize(TRUNK_SIZE, ItemStack.EMPTY)

        for (slot in 0 until TRUNK_SIZE) {
            items[slot] = trunk.getItem(slot)
        }

        pCompound.put(TRUNK, ContainerHelper.saveAllItems(CompoundTag(), items))
        pCompound.put(BuggyItem.FUEL, saveFuel())
    }

    override fun readAdditionalSaveData(pCompound: CompoundTag) {
        val items = NonNullList.withSize(TRUNK_SIZE, ItemStack.EMPTY)

        ContainerHelper.loadAllItems(pCompound.getCompound(TRUNK), items)

        for (slot in 0 until TRUNK_SIZE) {
            trunk.setItem(slot, items[slot])
        }

        loadFuel(pCompound.getCompound(BuggyItem.FUEL))
    }

    companion object {
        private val ENGINE_RUNNING: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(BuggyEntity::class.java, EntityDataSerializers.BOOLEAN)

        private val FUEL_AMOUNT: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(BuggyEntity::class.java, EntityDataSerializers.INT)

        private val STEERING: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(BuggyEntity::class.java, EntityDataSerializers.FLOAT)

        const val WIDTH = 1.7f
        const val HEIGHT = 1.95f
        const val WHEEL_RADIUS = 0.41
        private const val TRUNK_SIZE = 27
        private const val TRUNK_REACH = 8.0
        private const val SEAT_COUNT = 2
        private const val SPEED_SMOOTHING = 0.35
        private const val SEAT_OFFSET = 0.3
        private const val SEAT_HEIGHT = 0.34
        private const val SEAT_DEPTH = -0.2
        private const val DISMOUNT_DISTANCE = 1.7
        private const val MAX_HEAD_ANGLE = 120.0f
        private const val GROUND_PROBE = 0.2f
        private const val STEERING_RATE = 2.5
        private const val FALL_ACCELERATION = 0.05
        private const val SINKING_SPEED = 0.1
        private const val WATER_DRAG = 0.85
        private const val FLOODING_DEPTH = 0.8
        private const val CLIMBING_EFFORT = 0.4
        private const val HARMFUL_SPEED = 4.0
        private const val DAMAGE_PER_SPEED = 0.8
        private const val DAMAGE_FACTOR = 10.0f
        private const val DURABILITY = 60.0f
        private const val SUSPENSION_FACTOR = 0.5f
        private const val INTERPOLATION_STEPS = 5
        private const val WHEEL_SIDE = 0.75
        private const val WHEEL_DEPTH = 1.0
        private const val WHEEL_REACH = 1.1
        private const val HEAVE_FACTOR = 0.5
        private const val MAX_FELT_ACCELERATION = 12.0
        private const val LEAN_PER_ACCELERATION = 0.008
        private const val JOLT = 0.25
        private const val JOLT_SPEED = 15.0
        private const val HINT_TICKS = 60
        private const val HEADLIGHT_ON_BRIGHTNESS = 7.0f
        private const val HEADLIGHT_OFF_BRIGHTNESS = 9.0f
        private const val HEADLIGHT_INTENSITY = 1.0f
        private const val HEADLIGHT_RANGE = 40.0f
        private const val HEADLIGHT_ANGLE = 32.0f
        private const val HEADLIGHT_DEPTH = 1.4
        private const val HEADLIGHT_HEIGHT = 0.6
        private const val HEADLIGHT_DROP = 0.06
        private const val TRUNK = "trunk"
        private const val FUEL_ENERGY = "fuelEnergy"
        private val EXHAUST_POSITION = Vec3(0.45, 0.5, -1.6)
    }
}

class BuggyItem : Item(Properties().stacksTo(1)) {
    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)
        val hit: BlockHitResult = getPlayerPOVHitResult(pLevel, pPlayer, ClipContext.Fluid.NONE)

        if (hit.type != HitResult.Type.BLOCK) {
            return InteractionResultHolder.pass(stack)
        }

        val buggy = BuggyEntity(Eln2Petroleum.BUGGY_ENTITY.get(), pLevel)

        buggy.moveTo(hit.location.x, hit.location.y, hit.location.z, pPlayer.yRot, 0.0f)

        if (!pLevel.noCollision(buggy, buggy.boundingBox.deflate(1e-3))) {
            return InteractionResultHolder.fail(stack)
        }

        if (!pLevel.isClientSide) {
            stack.getTagElement(FUEL)?.let { buggy.loadFuel(it) }

            if (stack.hasCustomHoverName()) {
                buggy.customName = stack.hoverName
            }

            pLevel.addFreshEntity(buggy)
            pLevel.gameEvent(pPlayer, GameEvent.ENTITY_PLACE, hit.location)

            if (!pPlayer.abilities.instabuild) {
                stack.shrink(1)
            }
        }

        return InteractionResultHolder.sidedSuccess(stack, pLevel.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack, pLevel: Level?, pTooltipComponents: MutableList<Component>, pIsAdvanced: TooltipFlag
    ) {
        listOf("purpose", "use", "fuel").forEach {
            pTooltipComponents.add(
                Component.translatable("tooltip.eln2.buggy.$it").withStyle(ChatFormatting.GRAY)
            )
        }
    }

    companion object {
        const val FUEL = "fuel"
    }
}

@ClientOnly
class BuggyEngineSound(private val buggy: BuggyEntity) : AbstractTickableSoundInstance(
    Eln2Petroleum.DIESEL_ENGINE_SOUND.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom()
) {
    init {
        looping = true
        delay = 0
        update()
    }

    override fun tick() {
        if (buggy.isRemoved || !buggy.isEngineRunning) {
            stop()
            return
        }

        update()
    }

    private fun update() {
        val load = (abs(buggy.speed) / REFERENCE_SPEED).coerceIn(0.0, 1.0)

        x = buggy.x
        y = buggy.y
        z = buggy.z
        pitch = (0.8 + 0.7 * load).toFloat()
        volume = (0.35 + 0.25 * load).toFloat()
    }

    companion object {
        private const val REFERENCE_SPEED = 20.0
    }
}

@ClientOnly
object BuggyCamera {
    fun lean(event: ViewportEvent.ComputeCameraAngles) {
        val buggy = event.camera.entity.vehicle as? BuggyEntity
            ?: return

        if (event.camera.isDetached || !Minecraft.getInstance().options.bobView().get()) {
            return
        }

        val partialTick = event.partialTick.toFloat()
        val relativeYaw = Math.toRadians((event.yaw - buggy.getViewYRot(partialTick)).toDouble())

        event.roll += Math.toDegrees(buggy.poseAt(partialTick).viewRoll(relativeYaw)).toFloat()
    }
}

@ClientOnly
class BuggyRenderer(context: EntityRendererProvider.Context) : EntityRenderer<BuggyEntity>(context) {
    init {
        shadowRadius = 1.1f
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getTextureLocation(pEntity: BuggyEntity): ResourceLocation = TextureAtlas.LOCATION_BLOCKS

    override fun render(
        pEntity: BuggyEntity, pEntityYaw: Float, pPartialTick: Float, pPoseStack: PoseStack,
        pBuffer: MultiBufferSource, pPackedLight: Int
    ) {
        val pose = pEntity.poseAt(pPartialTick)
        val spin = Mth.lerp(pPartialTick.toDouble(), pEntity.previousWheelAngle, pEntity.wheelAngle)
        val steering = Mth.lerp(pPartialTick.toDouble(), pEntity.previousSteeringAngle, pEntity.steeringAngle)

        pPoseStack.pushPose()
        pPoseStack.mulPose(Axis.YP.rotationDegrees(-pEntityYaw))
        pPoseStack.translate(0.0, pose.heave, 0.0)
        pPoseStack.mulPose(Axis.XP.rotation(-pose.pitch.toFloat()))
        pPoseStack.mulPose(Axis.ZP.rotation(pose.roll.toFloat()))
        pPoseStack.scale(SCALE, SCALE, SCALE)
        pPoseStack.translate(-0.5, 0.0, -0.5)
        draw(FlwModels.BUGGY_BODY, pPoseStack, pBuffer, pPackedLight)

        for ((position, isSteered) in WHEELS) {
            pPoseStack.pushPose()
            pPoseStack.translate(position.x, position.y, position.z)

            if (isSteered) {
                pPoseStack.mulPose(Axis.YP.rotation(steering.toFloat()))
            }

            pPoseStack.mulPose(Axis.XP.rotation(spin.toFloat()))
            pPoseStack.translate(-0.5, -0.5, -0.5)
            draw(FlwModels.BUGGY_WHEEL, pPoseStack, pBuffer, pPackedLight)
            pPoseStack.popPose()
        }

        pPoseStack.popPose()

        super.render(pEntity, pEntityYaw, pPartialTick, pPoseStack, pBuffer, pPackedLight)
    }

    private fun draw(model: PartialModel, poseStack: PoseStack, buffer: MultiBufferSource, light: Int) {
        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(), buffer.getBuffer(RenderType.cutout()), null, model.get(),
            1.0f, 1.0f, 1.0f, light, OverlayTexture.NO_OVERLAY
        )
    }

    companion object {
        private const val SCALE = 1.2f

        private val WHEELS = listOf(
            Pair(Vec3(-5.0 / 16.0, 5.5 / 16.0, 22.0 / 16.0), true),
            Pair(Vec3(21.0 / 16.0, 5.5 / 16.0, 22.0 / 16.0), true),
            Pair(Vec3(-5.0 / 16.0, 5.5 / 16.0, -5.0 / 16.0), false),
            Pair(Vec3(21.0 / 16.0, 5.5 / 16.0, -5.0 / 16.0), false)
        )
    }
}
