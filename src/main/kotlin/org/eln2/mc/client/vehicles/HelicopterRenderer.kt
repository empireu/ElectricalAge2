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
import org.eln2.mc.common.content.vehicles.HelicopterEntity
import org.eln2.mc.common.content.vehicles.VehiclePartOptions

/**
 * @param tailShift The place of the origin of the tail model, in pixels of the cabin model.
 * @param mast The center of the main rotor, in pixels of the cabin model.
 * @param tailRotorHub The center of the tail rotor, in pixels of the cabin model.
 * */
@ClientOnly
class HelicopterModel(
    val cabin: PartialModel,
    val glass: VehicleGlass,
    val tail: PartialModel,
    val mainRotor: PartialModel,
    val tailRotor: PartialModel,
    val tailShift: Vec3,
    val mast: Vec3,
    val tailRotorHub: Vec3,
    val mainRotorScale: Float,
    val scale: Float,
    val shadow: Float
)

@ClientOnly
class HelicopterRenderer(context: EntityRendererProvider.Context, private val model: HelicopterModel) :
    VehicleRenderer<HelicopterEntity>(context, model.glass, model.scale, model.shadow)
{
    override fun drawParts(
        vehicle: HelicopterEntity, partialTick: Float, poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    ) {
        val angle = Mth.lerp(partialTick.toDouble(), vehicle.previousRotorAngle, vehicle.rotorAngle).toFloat()

        draw(model.cabin, poseStack, buffer, RenderType.cutout(), light)

        poseStack.pushPose()
        poseStack.translate(model.tailShift.x * PIXEL, model.tailShift.y * PIXEL, model.tailShift.z * PIXEL)
        draw(model.tail, poseStack, buffer, RenderType.cutout(), light)
        poseStack.popPose()

        if (!vehicle.partHealth.isDestroyed(VehiclePartOptions.ROTOR)) {
            poseStack.pushPose()
            poseStack.translate(model.mast.x * PIXEL, model.mast.y * PIXEL, model.mast.z * PIXEL)
            poseStack.mulPose(Axis.YP.rotation(angle))
            poseStack.scale(model.mainRotorScale, model.mainRotorScale, model.mainRotorScale)
            poseStack.translate(-0.5, -0.5, -0.5)
            draw(model.mainRotor, poseStack, buffer, RenderType.cutout(), light)
            poseStack.popPose()
        }

        if (!vehicle.partHealth.isDestroyed(VehiclePartOptions.TAIL_ROTOR)) {
            poseStack.pushPose()

            poseStack.translate(
                model.tailRotorHub.x * PIXEL, model.tailRotorHub.y * PIXEL, model.tailRotorHub.z * PIXEL
            )

            poseStack.mulPose(Axis.XP.rotation(angle * TAIL_ROTOR_RATIO))
            poseStack.translate(-0.5, -0.5, -0.5)
            draw(model.tailRotor, poseStack, buffer, RenderType.cutout(), light)
            poseStack.popPose()
        }
    }

    companion object {
        /**
         * A whole number, so the tail rotor doesn't jump when the angle of the main rotor starts again.
         * */
        private const val TAIL_ROTOR_RATIO = 2.0f
    }
}
