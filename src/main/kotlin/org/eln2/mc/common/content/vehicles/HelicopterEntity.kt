package org.eln2.mc.common.content.vehicles

import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MoverType
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.network.NetworkEvent
import org.ageseries.libage.data.*
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import org.eln2.mc.client.vehicles.VehicleClient
import org.eln2.mc.common.network.Networking
import org.eln2.mc.mathematics.DampedSpring
import java.util.function.Supplier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

open class HelicopterEntity(
    type: EntityType<out HelicopterEntity>,
    level: Level,
    val helicopterOptions: HelicopterOptions,
    private val item: Supplier<out Item>
) : VehicleEntity(type, level, helicopterOptions.vehicle) {
    /**
     * The speed of the main rotor as a share of its full speed. It isn't known before the first tick.
     * A helicopter that was saved in the air has to go on flying, so the rotor starts with its full speed.
     * */
    private var knownRotorSpeed: Double? = null

    val rotorSpeed get() = knownRotorSpeed ?: 0.0

    var flight = FlightState()
        private set

    private var velocity = Vec3.ZERO
    private var observedVelocity = Vec3.ZERO
    private val pitch = DampedSpring(POSE_FREQUENCY, POSE_DAMPING)
    private val roll = DampedSpring(POSE_FREQUENCY, POSE_DAMPING)
    private var pose = VehiclePose.LEVEL
    private var previousPose = VehiclePose.LEVEL
    private var loadedMass = helicopterOptions.mass

    @ClientOnly
    var rotorAngle = 0.0
        private set

    @ClientOnly
    var previousRotorAngle = 0.0
        private set

    init {
        setMaxUpStep(0.5f)
    }

    /**
     * The server would take the flight for cheating otherwise.
     * */
    override fun isNoGravity() = true

    override val engineLoad get() = 0.7 * rotorSpeed + 0.3 * (flight.forwardSpeed / REFERENCE_SPEED).coerceIn(0.0, 1.0)

    private val conditions
        get() = FlightConditions(
            rotorSpeed,
            loadedMass,
            onGround(),
            !partHealth.isDestroyed(VehiclePartOptions.ROTOR),
            !partHealth.isDestroyed(VehiclePartOptions.TAIL_ROTOR)
        )

    override fun onArmorChanged() {
        loadedMass = helicopterOptions.mass + armor.mass
    }

    override fun readControls() = super.readControls()?.let {
        if (level().isClientSide && isControlledByLocalInstance) {
            it.copy(lift = VehicleClient.readLift())
        }
        else {
            it
        }
    }

    private fun turnRotor(verticalSpeed: Double) {
        knownRotorSpeed = when (val current = knownRotorSpeed) {
            null -> if (isIgnitionOn) {
                1.0
            }
            else {
                0.0
            }

            else -> helicopterOptions.nextRotorSpeed(current, isEngineRunning, verticalSpeed, TICK)
        }
    }

    override fun simulate(controls: VehicleControls?) {
        val direction = heading
        val left = Vec3(direction.z, 0.0, -direction.x)

        turnRotor(velocity.y)

        flight = helicopterOptions.next(
            flight.copy(
                forwardSpeed = velocity.dot(direction),
                sideSpeed = velocity.dot(left),
                verticalSpeed = velocity.y
            ),
            controls,
            conditions,
            TICK
        )

        turnedDegrees = -Math.toDegrees(flight.yawRate * TICK).toFloat()
        yRot += turnedDegrees
        speed = flight.forwardSpeed

        fly(direction.scale(flight.forwardSpeed).add(left.scale(flight.sideSpeed)).add(0.0, flight.verticalSpeed, 0.0))
        lean(flight.pitch, flight.roll)
    }

    private fun fly(wanted: Vec3) {
        val resisted = if (isInWater) {
            wanted.scale(WATER_DRAG)
        }
        else {
            wanted
        }

        val start = position()

        deltaMovement = resisted.scale(TICK)
        move(MoverType.SELF, deltaMovement)

        val movement = position().subtract(start).scale(1.0 / TICK)

        velocity = Vec3(
            stopped(resisted.x, movement.x), stopped(resisted.y, movement.y), stopped(resisted.z, movement.z)
        )

        val impact = resisted.subtract(velocity).length()

        if (impact > SAFE_IMPACT_SPEED) {
            reportImpact(impact)
        }
    }

    /**
     * An obstacle takes the speed away, but a step doesn't add any.
     * */
    private fun stopped(wanted: Double, actual: Double) = if (actual * wanted <= 0.0) {
        0.0
    }
    else {
        actual.coerceIn(-abs(wanted), abs(wanted))
    }

    private fun reportImpact(impactSpeed: Double) {
        if (level().isClientSide) {
            Networking.sendToServer(VehicleImpactMessage(impactSpeed))
        }
        else {
            crash(impactSpeed)
        }
    }

    @OnServerThread
    fun crash(impactSpeed: Double) {
        val excess = impactSpeed.coerceAtMost(MAXIMUM_IMPACT_SPEED) - SAFE_IMPACT_SPEED

        if (!excess.isFinite() || excess <= 0.0) {
            return
        }

        damagePart(VehiclePartOptions.BODY, excess * excess * BODY_DAMAGE)
        damagePart(VehiclePartOptions.TAIL_ROTOR, excess * TAIL_DAMAGE)
        playImpact()

        passengers.forEach { it.hurt(damageSources().flyIntoWall(), (excess * PASSENGER_DAMAGE).toFloat()) }
    }

    override fun follow() {
        turnRotor(observedVelocity.y)

        val forwardSpeed = observedVelocity.dot(heading)
        val yawRate = -Math.toRadians(turnedDegrees.toDouble()) / TICK
        val acceleration = (forwardSpeed - flight.forwardSpeed) / TICK
        val drag = helicopterOptions.dragFactor / !loadedMass * forwardSpeed * abs(forwardSpeed)
        val limit = helicopterOptions.maximumTilt

        flight = FlightState(
            forwardSpeed = forwardSpeed,
            verticalSpeed = observedVelocity.y,
            pitch = -atan((acceleration + drag) / GRAVITY).coerceIn(-limit, limit),
            roll = -atan(yawRate * forwardSpeed / GRAVITY).coerceIn(-limit, limit),
            yawRate = yawRate
        )

        velocity = observedVelocity

        if (onGround()) {
            lean(0.0, 0.0)
        }
        else {
            lean(flight.pitch, flight.roll)
        }
    }

    private fun lean(targetPitch: Double, targetRoll: Double) {
        pitch.update(targetPitch, TICK)
        roll.update(targetRoll, TICK)
        previousPose = pose
        pose = VehiclePose(pitch.value, roll.value, 0.0)
    }

    override fun onMoved(movement: Vec3) {
        observedVelocity = observedVelocity.lerp(movement.scale(1.0 / TICK), VELOCITY_SMOOTHING)
    }

    override fun restPose() = pose

    override fun poseAt(partialTick: Float) = previousPose.interpolate(pose, partialTick.toDouble())

    override fun engineWork(controls: VehicleControls?) = !helicopterOptions.requiredPower(flight, conditions)

    @OnServerThread
    override fun onServerTick(controls: VehicleControls?) {
        resetFallDistance()

        if (rotorSpeed > DANGEROUS_ROTOR_SPEED && tickCount % ROTOR_CHECK_INTERVAL == 0 && isRotorBlocked()) {
            damagePart(VehiclePartOptions.ROTOR, ROTOR_DAMAGE * rotorSpeed)
            playImpact()
        }
    }

    private fun isRotorBlocked(): Boolean {
        val radius = !helicopterOptions.rotorRadius
        val height = !helicopterOptions.rotorHeight

        return (0 until ROTOR_CHECKS).any {
            val angle = 2.0 * PI * it / ROTOR_CHECKS
            val tip = toWorld(pose.transform(Vec3(radius * cos(angle), height, radius * sin(angle))))
            val position = BlockPos.containing(tip)
            val inside = tip.subtract(Vec3.atLowerCornerOf(position))

            level().getBlockState(position).getCollisionShape(level(), position).toAabbs().any { box ->
                box.contains(inside)
            }
        }
    }

    override fun causeFallDamage(pFallDistance: Float, pMultiplier: Float, pSource: DamageSource) = false

    @ClientOnly
    override fun animate(movement: Vec3) {
        previousRotorAngle = rotorAngle
        rotorAngle += ROTOR_TURN_RATE * rotorSpeed * TICK

        if (rotorAngle > 2.0 * PI) {
            rotorAngle -= 2.0 * PI
            previousRotorAngle -= 2.0 * PI
        }

        if (rotorSpeed > DOWNWASH_ROTOR_SPEED) {
            blowDust()
        }
    }

    /**
     * The air under the rotor blows dust away from the place below.
     * */
    @ClientOnly
    private fun blowDust() {
        val hit = level().clip(
            ClipContext(
                position().add(0.0, 0.5, 0.0), position().subtract(0.0, DOWNWASH_REACH, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this
            )
        )

        val strength = 1.0 - (y - hit.location.y) / DOWNWASH_REACH

        if (hit.type == HitResult.Type.MISS || random.nextDouble() > strength) {
            return
        }

        repeat(DOWNWASH_PARTICLES) {
            val angle = random.nextDouble() * 2.0 * PI
            val distance = !helicopterOptions.rotorRadius * (0.6 + 0.5 * random.nextDouble())
            val direction = Vec3(cos(angle), 0.0, sin(angle))
            val start = hit.location.add(direction.scale(distance)).add(0.0, 0.1, 0.0)

            Minecraft.getInstance().level?.addParticle(
                ParticleTypes.POOF, start.x, start.y, start.z,
                direction.x * DOWNWASH_SPEED * strength, 0.02, direction.z * DOWNWASH_SPEED * strength
            )
        }
    }

    override fun getBoundingBoxForCulling(): AABB =
        super.getBoundingBoxForCulling().inflate(!helicopterOptions.rotorRadius)

    @ClientOnly
    override fun createDrivingStatus(): Component = when {
        rotorSpeed < 1.0 -> Component.translatable(
            "message.$MODID.helicopter.spinning_up", "%.0f".format(rotorSpeed * 100.0)
        )

        onGround() -> Component.translatable(
            "message.$MODID.helicopter.controls", Component.keybind("key.jump"), Component.keybind("key.sprint")
        )

        else -> Component.translatable(
            "message.$MODID.helicopter.status",
            "%.0f".format(abs(speed) * 3.6),
            "%.1f".format(flight.verticalSpeed),
            "%.0f".format(fuelLevel * 100.0)
        )
    }

    override fun createStack() = ItemStack(item.get())

    companion object {
        private const val GRAVITY = 9.81
        private const val POSE_FREQUENCY = 9.0
        private const val POSE_DAMPING = 0.9
        private const val REFERENCE_SPEED = 45.0
        private const val WATER_DRAG = 0.85
        private const val VELOCITY_SMOOTHING = 0.3
        private const val SAFE_IMPACT_SPEED = 6.5
        private const val MAXIMUM_IMPACT_SPEED = 60.0
        private const val BODY_DAMAGE = 4.0
        private const val TAIL_DAMAGE = 4.0
        private const val PASSENGER_DAMAGE = 0.9
        private const val DANGEROUS_ROTOR_SPEED = 0.3
        private const val ROTOR_CHECK_INTERVAL = 2
        private const val ROTOR_CHECKS = 12
        private const val ROTOR_DAMAGE = 8.0
        private const val ROTOR_TURN_RATE = 21.0
        private const val DOWNWASH_ROTOR_SPEED = 0.5
        private const val DOWNWASH_REACH = 8.0
        private const val DOWNWASH_PARTICLES = 2
        private const val DOWNWASH_SPEED = 0.35
    }
}

/**
 * The computer of the pilot moves the helicopter, so only that computer knows how hard it hits something.
 * */
class VehicleImpactMessage(val impactSpeed: Double) {
    @OnServerThread
    fun apply(player: ServerPlayer) {
        val helicopter = player.vehicle as? HelicopterEntity

        if (helicopter?.controllingPassenger === player) {
            helicopter.crash(impactSpeed)
        }
    }

    companion object {
        fun encode(message: VehicleImpactMessage, buffer: FriendlyByteBuf) {
            buffer.writeDouble(message.impactSpeed)
        }

        fun decode(buffer: FriendlyByteBuf) = VehicleImpactMessage(buffer.readDouble())

        fun handle(message: VehicleImpactMessage, supplier: Supplier<NetworkEvent.Context>) {
            val context = supplier.get()

            context.enqueueWork {
                context.sender?.let { message.apply(it) }
            }

            context.packetHandled = true
        }
    }
}
