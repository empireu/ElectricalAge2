package org.eln2.mc.client.guns

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.Sheets
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.content.guns.GunTurretBlockEntity
import org.eln2.mc.common.content.guns.GunnerReference

/**
 * Draws the yoke, which turns around, and the cradle with the gun, which also tilts.
 * The models of both point north and have their place in the block.
 * */
class GunTurretRenderer : BlockEntityRenderer<GunTurretBlockEntity> {
    override fun render(
        pBlockEntity: GunTurretBlockEntity,
        pPartialTick: Float,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        val reference = GunnerReference.Mount(pBlockEntity.blockPos)
        val height = GunTurretBlockEntity.PIVOT_HEIGHT

        pPoseStack.pushPose()
        pPoseStack.translate(0.5, height, 0.5)
        pPoseStack.mulPose(Axis.YP.rotationDegrees(180.0f - pBlockEntity.findYaw(pPartialTick)))
        draw(FlwModels.GUN_TURRET_YOKE, pPoseStack, pBuffer, pPackedLight)
        pPoseStack.mulPose(Axis.XP.rotationDegrees(-pBlockEntity.findPitch(pPartialTick)))
        draw(FlwModels.GUN_TURRET_CRADLE, pPoseStack, pBuffer, pPackedLight)

        val pivot = GunMountView.GUN_PIVOT
        val scale = GunMountView.GUN_SCALE

        pPoseStack.translate(0.0f, 0.0f, GunEffects.recoilOf(reference) * RECOIL)
        pPoseStack.scale(scale, scale, scale)
        pPoseStack.translate(-pivot.x / 16.0f, -pivot.y / 16.0f, -pivot.z / 16.0f)

        GunItemRenderer.INSTANCE.drawGun(
            pBlockEntity.gunStack, reference, false, pPoseStack, pBuffer, pPackedLight, OverlayTexture.NO_OVERLAY
        )

        pPoseStack.popPose()
    }

    override fun shouldRenderOffScreen(pBlockEntity: GunTurretBlockEntity) = true

    private fun draw(model: PartialModel, poseStack: PoseStack, buffer: MultiBufferSource, light: Int) {
        poseStack.pushPose()
        poseStack.translate(-0.5, -GunTurretBlockEntity.PIVOT_HEIGHT, -0.5)

        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(),
            buffer.getBuffer(Sheets.cutoutBlockSheet()),
            null,
            model.get(),
            1.0f, 1.0f, 1.0f,
            light,
            OverlayTexture.NO_OVERLAY,
            ModelData.EMPTY,
            null
        )

        poseStack.popPose()
    }

    companion object {
        private const val RECOIL = 0.07f
    }
}
