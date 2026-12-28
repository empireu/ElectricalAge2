package org.eln2.mc.client.vehicles

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.Sheets
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.guns.ArmorPlatePainter
import org.eln2.mc.client.guns.StrikeMarkPainter
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.VehicleMark
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import kotlin.math.cos
import kotlin.math.sin

@ClientOnly
class CarWheel(val part: String?, val pivot: Vec3, val offset: Double, val knuckle: PartialModel?)

@ClientOnly
class CarModel(
    val body: PartialModel,
    val glass: PartialModel?,
    val brokenGlass: PartialModel?,
    val wheel: PartialModel,
    val tieRod: PartialModel?,
    val steeringArm: Double,
    val wheels: List<CarWheel>,
    val scale: Float,
    val shadow: Float
)

@ClientOnly
class CarRenderer(context: EntityRendererProvider.Context, private val model: CarModel) :
    EntityRenderer<CarEntity>(context)
{
    init {
        shadowRadius = model.shadow
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getTextureLocation(pEntity: CarEntity): ResourceLocation = TextureAtlas.LOCATION_BLOCKS

    override fun render(
        pEntity: CarEntity, pEntityYaw: Float, pPartialTick: Float, pPoseStack: PoseStack,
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
        pPoseStack.pushPose()
        pPoseStack.scale(model.scale, model.scale, model.scale)
        pPoseStack.translate(-0.5, 0.0, -0.5)
        draw(model.body, pPoseStack, pBuffer, RenderType.cutout(), pPackedLight)

        model.tieRod?.let {
            pPoseStack.pushPose()

            pPoseStack.translate(
                -model.steeringArm * sin(steering) * PIXEL, 0.0, model.steeringArm * (1.0 - cos(steering)) * PIXEL
            )

            draw(it, pPoseStack, pBuffer, RenderType.cutout(), pPackedLight)
            pPoseStack.popPose()
        }

        model.wheels.forEach { drawWheel(it, pEntity, steering, spin, pPoseStack, pBuffer, pPackedLight) }

        val glass = if (pEntity.partHealth.isDestroyed(VehiclePartOptions.WINDOWS)) {
            model.brokenGlass
        }
        else {
            model.glass
        }

        glass?.let { draw(it, pPoseStack, pBuffer, Sheets.translucentCullBlockSheet(), pPackedLight) }
        pPoseStack.popPose()

        pEntity.armor.mounted.forEach {
            ArmorPlatePainter.draw(it.kind.material, it.slot, pPoseStack, pBuffer, pPackedLight)
        }

        drawMarks(pEntity.marks.all, pPoseStack, pBuffer, pPackedLight)
        pPoseStack.popPose()

        super.render(pEntity, pEntityYaw, pPartialTick, pPoseStack, pBuffer, pPackedLight)
    }

    private fun drawMarks(marks: List<VehicleMark>, poseStack: PoseStack, buffer: MultiBufferSource, light: Int) {
        if (marks.isEmpty()) {
            return
        }

        val surface = StrikeMarkPainter.Surface(
            poseStack.last(), buffer.getBuffer(StrikeMarkPainter.RENDER_TYPE), light
        )

        marks.forEach { mark ->
            val normal = mark.point.normal
            val size = MARK_SIZE * mark.size

            if (mark.isCracked) {
                val center = mark.point.position.add(normal.scale(CRACK_DISTANCE))

                StrikeMarkPainter.draw(surface, center, normal, StrikeMarkPainter.CRACK, size * CRACK_SIZE)
            }

            val center = mark.point.position.add(normal.scale(MARK_DISTANCE))

            StrikeMarkPainter.draw(surface, center, normal, mark.outcome, size)
        }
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

    private fun draw(
        model: PartialModel, poseStack: PoseStack, buffer: MultiBufferSource, type: RenderType, light: Int
    ) {
        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(), buffer.getBuffer(type), null, model.get(),
            1.0f, 1.0f, 1.0f, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null
        )
    }

    companion object {
        private const val PIXEL = 1.0 / 16.0
        private const val FLAT_TIRE_HEIGHT = 0.8f
        private const val MARK_SIZE = 0.05
        private const val CRACK_SIZE = 2.5
        private const val MARK_DISTANCE = 0.006
        private const val CRACK_DISTANCE = 0.004
    }
}
