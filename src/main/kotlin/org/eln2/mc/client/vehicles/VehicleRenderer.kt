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
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.guns.ArmorPlatePainter
import org.eln2.mc.client.guns.StrikeMarkPainter
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.content.vehicles.VehicleMark
import org.eln2.mc.common.content.vehicles.VehiclePartOptions

@ClientOnly
class VehicleGlass(val intact: PartialModel, val broken: PartialModel)

/**
 * Draws a vehicle with its glass, its added plates and the traces of shots.
 * The models look toward positive z and stand in the middle of their block.
 * */
@ClientOnly
abstract class VehicleRenderer<T : VehicleEntity>(
    context: EntityRendererProvider.Context,
    private val glass: VehicleGlass?,
    private val scale: Float,
    shadow: Float
) : EntityRenderer<T>(context) {
    init {
        shadowRadius = shadow
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getTextureLocation(pEntity: T): ResourceLocation = TextureAtlas.LOCATION_BLOCKS

    /**
     * Draws everything except the glass, in the coordinates of the models.
     * */
    protected abstract fun drawParts(
        vehicle: T, partialTick: Float, poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    )

    override fun render(
        pEntity: T, pEntityYaw: Float, pPartialTick: Float, pPoseStack: PoseStack,
        pBuffer: MultiBufferSource, pPackedLight: Int
    ) {
        val pose = pEntity.poseAt(pPartialTick)

        pPoseStack.pushPose()
        pPoseStack.mulPose(Axis.YP.rotationDegrees(-pEntityYaw))
        pPoseStack.translate(0.0, pose.heave, 0.0)
        pPoseStack.mulPose(Axis.XP.rotation(-pose.pitch.toFloat()))
        pPoseStack.mulPose(Axis.ZP.rotation(pose.roll.toFloat()))
        pPoseStack.pushPose()
        pPoseStack.scale(scale, scale, scale)
        pPoseStack.translate(-0.5, 0.0, -0.5)
        drawParts(pEntity, pPartialTick, pPoseStack, pBuffer, pPackedLight)
        drawGlass(pEntity, pPoseStack, pBuffer, pPackedLight)
        pPoseStack.popPose()

        pEntity.armor.mounted.forEach {
            ArmorPlatePainter.draw(it.kind.material, it.slot, pPoseStack, pBuffer, pPackedLight)
        }

        drawMarks(pEntity.marks.all, pPoseStack, pBuffer, pPackedLight)
        pPoseStack.popPose()

        super.render(pEntity, pEntityYaw, pPartialTick, pPoseStack, pBuffer, pPackedLight)
    }

    private fun drawGlass(vehicle: T, poseStack: PoseStack, buffer: MultiBufferSource, light: Int) {
        if (glass == null) {
            return
        }

        val model = if (vehicle.partHealth.isDestroyed(VehiclePartOptions.WINDOWS)) {
            glass.broken
        }
        else {
            glass.intact
        }

        draw(model, poseStack, buffer, Sheets.translucentCullBlockSheet(), light)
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

    protected fun draw(
        model: PartialModel,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        type: RenderType,
        light: Int
    ) {
        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(), buffer.getBuffer(type), null, model.get(),
            1.0f, 1.0f, 1.0f, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null
        )
    }

    companion object {
        const val PIXEL = 1.0 / 16.0
        private const val MARK_SIZE = 0.05
        private const val CRACK_SIZE = 2.5
        private const val MARK_DISTANCE = 0.006
        private const val CRACK_DISTANCE = 0.004
    }
}
