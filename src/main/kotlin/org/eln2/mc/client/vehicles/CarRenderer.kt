package org.eln2.mc.client.vehicles

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.vehicles.CarEntity
import kotlin.math.cos
import kotlin.math.sin

@ClientOnly
class CarWheel(val part: String?, val pivot: Vec3, val offset: Double, val knuckle: PartialModel?)

@ClientOnly
class CarModel(
    val body: PartialModel,
    val glass: VehicleGlass?,
    val wheel: PartialModel,
    val tieRod: PartialModel?,
    val steeringArm: Double,
    val wheels: List<CarWheel>,
    val scale: Float,
    val shadow: Float
)

@ClientOnly
class CarRenderer(context: EntityRendererProvider.Context, private val model: CarModel) :
    VehicleRenderer<CarEntity>(context, model.glass, model.scale, model.shadow)
{
    override fun drawParts(
        vehicle: CarEntity, partialTick: Float, poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    ) {
        val spin = Mth.lerp(partialTick.toDouble(), vehicle.previousWheelAngle, vehicle.wheelAngle)
        val steering = Mth.lerp(partialTick.toDouble(), vehicle.previousSteeringAngle, vehicle.steeringAngle)

        draw(model.body, poseStack, buffer, RenderType.cutout(), light)

        model.tieRod?.let {
            poseStack.pushPose()

            poseStack.translate(
                -model.steeringArm * sin(steering) * PIXEL, 0.0, model.steeringArm * (1.0 - cos(steering)) * PIXEL
            )

            draw(it, poseStack, buffer, RenderType.cutout(), light)
            poseStack.popPose()
        }

        model.wheels.forEach { drawWheel(it, vehicle, steering, spin, poseStack, buffer, light) }
    }

    private fun drawWheel(
        wheel: CarWheel, car: CarEntity, steering: Double, spin: Double,
        poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    ) {
        poseStack.pushPose()
        poseStack.translate(wheel.pivot.x * PIXEL, wheel.pivot.y * PIXEL, wheel.pivot.z * PIXEL)

        if (wheel.knuckle != null) {
            poseStack.mulPose(Axis.YP.rotation(steering.toFloat()))
            poseStack.pushPose()
            poseStack.translate(-0.5, -0.5, -0.5)
            draw(wheel.knuckle, poseStack, buffer, RenderType.cutout(), light)
            poseStack.popPose()
        }

        poseStack.translate(wheel.offset * PIXEL, 0.0, 0.0)

        if (wheel.part != null && car.partHealth.isDestroyed(wheel.part)) {
            poseStack.scale(1.0f, FLAT_TIRE_HEIGHT, 1.0f)
        }

        poseStack.mulPose(Axis.XP.rotation(spin.toFloat()))
        poseStack.translate(-0.5, -0.5, -0.5)
        draw(model.wheel, poseStack, buffer, RenderType.cutout(), light)
        poseStack.popPose()
    }

    companion object {
        private const val FLAT_TIRE_HEIGHT = 0.8f
    }
}
