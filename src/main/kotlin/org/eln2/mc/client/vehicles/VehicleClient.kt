package org.eln2.mc.client.vehicles

import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.event.InputEvent
import net.minecraftforge.client.event.RenderLevelStageEvent
import net.minecraftforge.client.event.ViewportEvent
import org.ageseries.libage.data.*
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.foundation.GlassRenderTypes
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.VehicleEntity
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * The vehicle of the local player is heard without a direction.
 * */
@ClientOnly
class VehicleEngineSound(private val vehicle: VehicleEntity) : AbstractTickableSoundInstance(
    vehicle.options.engineSound.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom()
) {
    private val isInside = isLocalPlayerInside()

    init {
        looping = true
        delay = 0

        if (isInside) {
            relative = true
            attenuation = SoundInstance.Attenuation.NONE
        }

        update()
    }

    private fun isLocalPlayerInside() = Minecraft.getInstance().player?.vehicle === vehicle

    override fun tick() {
        if (vehicle.isRemoved || !vehicle.isEngineRunning || isInside != isLocalPlayerInside()) {
            stop()
            return
        }

        update()
    }

    private fun update() {
        if (!isInside) {
            x = vehicle.x
            y = vehicle.y
            z = vehicle.z
        }

        val options = vehicle.options

        pitch = ((0.8 + options.enginePitchRange * vehicle.engineLoad) * options.enginePitch).toFloat()
        volume = (0.35 + 0.25 * vehicle.engineLoad).toFloat()
    }
}

@ClientOnly
object VehicleClient {
    private const val CHASE_CLEARANCE = 0.5
    private const val CHASE_MARGIN = 0.2
    private const val CHASE_APPROACH_RATE = 4.0
    private const val CHASE_RETURN_RATE = 1.5
    private const val SECONDS_PER_NANOSECOND = 1e-9

    private var chaseDistance = 0.0
    private var chaseTime = 0L

    /**
     * The largest distance of the camera behind the player, which is more than usual for a long vehicle.
     * */
    fun cameraDistance(distance: Double): Double {
        val vehicle = Minecraft.getInstance().cameraEntity?.vehicle as? VehicleEntity
            ?: return distance

        return max(distance, !vehicle.options.cameraDistance)
    }

    fun chasePoint(passenger: Entity, partialTick: Float): Vec3? {
        val car = passenger.vehicle as? CarEntity
            ?: return null

        val start = car.getPosition(partialTick).add(0.0, CHASE_CLEARANCE, 0.0)
        val target = car.chasePoint(passenger, partialTick)

        val hit = car.level().clip(
            ClipContext(start, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, passenger)
        )

        if (hit.type == HitResult.Type.MISS || hit.isInside) {
            return target
        }

        return hit.location.add(start.subtract(target).normalize().scale(CHASE_MARGIN))
    }

    fun chaseDistance(camera: Camera, distance: Double): Double {
        val time = ClientClock.asLong
        val elapsed = (time - chaseTime) * SECONDS_PER_NANOSECOND

        chaseTime = time

        if (camera.entity.vehicle !is CarEntity) {
            chaseDistance = distance
            return distance
        }

        val target = min(distance, distanceToLeaves(camera, distance))

        val rate = if (target < chaseDistance) {
            CHASE_APPROACH_RATE
        }
        else {
            CHASE_RETURN_RATE
        }

        val change = (target - chaseDistance) * (1.0 - exp(-rate * elapsed))

        chaseDistance = min(distance, chaseDistance + change)

        return chaseDistance
    }

    private fun distanceToLeaves(camera: Camera, distance: Double): Double {
        val start = camera.position
        val end = start.subtract(Vec3(camera.lookVector).scale(distance))

        val hit = camera.entity.level().clip(
            ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, camera.entity)
        )

        if (hit.type == HitResult.Type.MISS) {
            return distance
        }

        return max(hit.location.distanceTo(start) - CHASE_MARGIN, 0.0)
    }

    /**
     * How the local player moves a helicopter up or down, from -1 to 1.
     * */
    fun readLift(): Double {
        val options = Minecraft.getInstance().options

        return options.keyJump.isDown.compareTo(false).toDouble() - options.keySprint.isDown.compareTo(false)
    }

    fun leanCamera(event: ViewportEvent.ComputeCameraAngles) {
        val vehicle = event.camera.entity.vehicle as? VehicleEntity
            ?: return

        if (event.camera.isDetached || !Minecraft.getInstance().options.bobView().get()) {
            return
        }

        val partialTick = event.partialTick.toFloat()
        val relativeYaw = Math.toRadians((event.yaw - vehicle.getViewYRot(partialTick)).toDouble())

        event.roll += Math.toDegrees(vehicle.viewPoseAt(partialTick).viewRoll(relativeYaw)).toFloat()
    }

    @Suppress("UNCHECKED_CAST")
    fun drawGlass(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return
        }

        val minecraft = Minecraft.getInstance()
        val level = minecraft.level ?: return
        val dispatcher = minecraft.entityRenderDispatcher
        val camera = event.camera.position
        val buffers = minecraft.renderBuffers().bufferSource()

        for (vehicle in level.entitiesForRendering()) {
            if (vehicle !is VehicleEntity) {
                continue
            }

            val isVisible = dispatcher.shouldRender(vehicle, event.frustum, camera.x, camera.y, camera.z) ||
                vehicle.hasIndirectPassenger(event.camera.entity)

            if (isVisible) {
                val renderer = dispatcher.getRenderer(vehicle) as VehicleRenderer<VehicleEntity>

                renderer.drawGlassAfterWater(vehicle, event.partialTick, camera, event.poseStack, buffers)
            }
        }

        buffers.endBatch(GlassRenderTypes.BEFORE_WATER)
    }

    fun onClick(event: InputEvent.InteractionKeyMappingTriggered) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val vehicle = player.vehicle as? VehicleEntity ?: return

        if (!event.isUseItem || vehicle.controllingPassenger !== player) {
            return
        }

        val stack = player.getItemInHand(InteractionHand.MAIN_HAND)

        if (stack.useDuration > 0 && stack.item !is GunItem) {
            return
        }

        event.isCanceled = true
        event.setSwingHand(false)
        minecraft.setScreen(DashboardScreen(vehicle))
    }
}
