package org.eln2.mc.client.vehicles

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.model.HumanoidModel
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.content.vehicles.MotorbikeEntity
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

@ClientOnly
class MotorbikeRenderer(context: EntityRendererProvider.Context) :
    VehicleRenderer<MotorbikeEntity>(context, null, 1.0f, 0.5f)
{
    override fun drawParts(
        vehicle: MotorbikeEntity, partialTick: Float, poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    ) {
        val spin = Mth.lerp(partialTick.toDouble(), vehicle.previousWheelAngle, vehicle.wheelAngle)
        val stand = vehicle.standAt(partialTick)

        fun draw(model: PartialModel) =
            draw(model, poseStack, buffer, RenderType.cutout(), light)

        fun drawWheel(model: PartialModel, part: String) {
            if (vehicle.partHealth.isDestroyed(part)) {
                poseStack.scale(1.0f, FLAT_TIRE_HEIGHT, 1.0f)
            }

            poseStack.mulPose(Axis.XP.rotation(spin.toFloat()))
            poseStack.translate(-0.5, -0.5, -0.5)
            draw(model)
        }

        draw(FlwModels.MOTORBIKE_BODY)

        poseStack.pushPose()
        poseStack.rotateAroundPixels(steeringRotation(vehicle, partialTick), STEERING_HEAD)
        draw(FlwModels.MOTORBIKE_FORK)
        poseStack.translatePixels(FORK_UP.scale(vehicle.frontTravel.at(partialTick) / PIXEL))
        draw(FlwModels.MOTORBIKE_SLIDERS)
        poseStack.translatePixels(FRONT_AXLE)
        drawWheel(FlwModels.MOTORBIKE_FRONT_WHEEL, VehiclePartOptions.WHEEL_FRONT)
        poseStack.popPose()

        val drop = asin(
            (SWINGARM_PIVOT.y - REAR_AXLE_HEIGHT - vehicle.rearTravel.at(partialTick) / PIXEL) / SWINGARM_LENGTH
        )

        poseStack.pushPose()
        poseStack.rotateAroundPixels(Axis.XP.rotation(-drop.toFloat()), SWINGARM_PIVOT)
        draw(FlwModels.MOTORBIKE_SWINGARM)
        poseStack.popPose()

        poseStack.pushPose()
        poseStack.translatePixels(
            SWINGARM_PIVOT.subtract(0.0, SWINGARM_LENGTH * sin(drop), SWINGARM_LENGTH * cos(drop))
        )
        drawWheel(FlwModels.MOTORBIKE_REAR_WHEEL, VehiclePartOptions.WHEEL_REAR)
        poseStack.popPose()

        poseStack.pushPose()
        poseStack.rotateAroundPixels(
            Axis.ZP.rotationDegrees(STAND_SPREAD * stand.toFloat())
                .mul(Axis.XP.rotationDegrees(-STAND_SWING * stand.toFloat())),
            KICKSTAND_PIVOT
        )
        draw(FlwModels.MOTORBIKE_KICKSTAND)
        poseStack.popPose()
    }

    companion object {
        private const val RAKE = 0.3926991f
        private const val FLAT_TIRE_HEIGHT = 0.8f
        private const val SWINGARM_LENGTH = 9.62
        private const val REAR_AXLE_HEIGHT = 5.4
        private const val STAND_SWING = 100.0f
        private const val STAND_SPREAD = 24.0f
        private const val PARKED_STEERING = 0.42
        private val FORK_AXIS = Vector3f(0.0f, cos(RAKE), -sin(RAKE))
        private val FORK_UP = Vec3(FORK_AXIS)
        private val FRONT_AXLE = Vec3(8.0, 5.6, 19.5)
        private val STEERING_HEAD = FRONT_AXLE.add(0.0, -1.1 * sin(RAKE), -1.1 * cos(RAKE))
        private val SWINGARM_PIVOT = Vec3(8.0, 6.9, 5.0)
        private val KICKSTAND_PIVOT = Vec3(11.0, 5.5, 4.4)

        fun steeringAt(vehicle: MotorbikeEntity, partialTick: Float): Double {
            val steering = Mth.lerp(partialTick.toDouble(), vehicle.previousSteeringAngle, vehicle.steeringAngle)

            return Mth.lerp(vehicle.standAt(partialTick), steering, PARKED_STEERING)
        }

        private fun steeringRotation(vehicle: MotorbikeEntity, partialTick: Float) =
            Quaternionf().rotationAxis(steeringAt(vehicle, partialTick).toFloat(), FORK_AXIS)

        private fun PoseStack.translatePixels(offset: Vec3) =
            translate(offset.x * PIXEL, offset.y * PIXEL, offset.z * PIXEL)

        private fun PoseStack.rotateAroundPixels(rotation: Quaternionf, pivot: Vec3) = rotateAround(
            rotation, (pivot.x * PIXEL).toFloat(), (pivot.y * PIXEL).toFloat(), (pivot.z * PIXEL).toFloat()
        )
    }
}

@ClientOnly
object MotorbikeRider {
    private const val TORSO_PITCH = 0.24f
    private const val HIP_HEIGHT = 11.65f
    private const val HIP_DEPTH = 2.9f
    private const val LEG_PITCH = -0.28f
    private const val LEG_SPREAD = 0.227f
    private const val ARM_PITCH = -0.93f
    private const val ARM_PITCH_PER_STEERING = 0.35f

    fun place(rider: LivingEntity, poseStack: PoseStack, partialTick: Float) {
        val motorbike = rider.vehicle as? MotorbikeEntity
            ?: return

        val yaw = motorbike.getViewYRot(partialTick)
        val offset = motorbike.getPosition(partialTick).subtract(rider.getPosition(partialTick))
        val seat = motorbike.options.seats[motorbike.seatOf(rider)].position

        poseStack.translate(offset.x, offset.y, offset.z)
        VehicleRenderer.moveToVehicle(motorbike, yaw, partialTick, poseStack)
        poseStack.translate(seat.x, seat.y + rider.myRidingOffset, seat.z)
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw))
    }

    fun pose(model: HumanoidModel<*>, rider: LivingEntity) {
        val motorbike = rider.vehicle as? MotorbikeEntity
            ?: return

        model.body.xRot = TORSO_PITCH

        listOf(model.rightLeg, model.leftLeg).forEach {
            it.y = HIP_HEIGHT
            it.z = HIP_DEPTH
            it.xRot = LEG_PITCH
            it.yRot = 0.0f
        }

        model.rightLeg.zRot = LEG_SPREAD
        model.leftLeg.zRot = -LEG_SPREAD

        if (rider.isUsingItem || model.attackTime > 0.0f) {
            return
        }

        val steering = MotorbikeRenderer.steeringAt(motorbike, Minecraft.getInstance().partialTick).toFloat()

        listOf(model.rightArm, model.leftArm).forEach {
            it.yRot = 0.0f
            it.zRot = 0.0f
        }

        model.rightArm.xRot = ARM_PITCH - ARM_PITCH_PER_STEERING * steering
        model.leftArm.xRot = ARM_PITCH + ARM_PITCH_PER_STEERING * steering
    }
}
