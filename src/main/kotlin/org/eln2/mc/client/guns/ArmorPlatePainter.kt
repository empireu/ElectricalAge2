package org.eln2.mc.client.guns

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.Sheets
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.vehicles.VehicleArmorSlot

/**
 * Draws armor plates of every material.
 * */
@ClientOnly
object ArmorPlatePainter {
    private const val PIXEL = 1.0f / 16.0f
    private const val MODEL_WIDTH = 13.0f * PIXEL
    private const val MODEL_HEIGHT = 9.0f * PIXEL
    private const val MODEL_CENTER = 6.5f * PIXEL

    private fun modelOf(material: ArmorMaterial) = when (material) {
        ArmorMaterial.Iron -> FlwModels.BALLISTIC_TEST_TARGET_IRON
        ArmorMaterial.BoronCarbide -> FlwModels.BALLISTIC_TEST_TARGET_BORON_CARBIDE
        ArmorMaterial.SiliconCarbide -> FlwModels.BALLISTIC_TEST_TARGET_SILICON_CARBIDE
        ArmorMaterial.Alumina -> FlwModels.BALLISTIC_TEST_TARGET_ALUMINA
        ArmorMaterial.Aluminium -> FlwModels.BALLISTIC_TEST_TARGET_ALUMINIUM
        ArmorMaterial.Titanium -> FlwModels.BALLISTIC_TEST_TARGET_TITANIUM
        else -> FlwModels.BALLISTIC_TEST_TARGET_STEEL
    }

    /**
     * Draws a stack of plates that is one block deep.
     * */
    fun draw(material: ArmorMaterial, poseStack: PoseStack, buffer: MultiBufferSource, light: Int) =
        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(),
            buffer.getBuffer(Sheets.cutoutBlockSheet()),
            null,
            modelOf(material).get(),
            1.0f, 1.0f, 1.0f,
            light,
            OverlayTexture.NO_OVERLAY,
            ModelData.EMPTY,
            null
        )

    /**
     * Fills a slot of a vehicle, in the coordinates of the vehicle.
     * */
    fun draw(
        material: ArmorMaterial, slot: VehicleArmorSlot, poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    ) {
        poseStack.pushPose()
        poseStack.translate(slot.center.x, slot.center.y, slot.center.z)
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - slot.facing.toYRot()))

        poseStack.scale(
            (slot.width / MODEL_WIDTH).toFloat(), (slot.height / MODEL_HEIGHT).toFloat(), slot.depth.toFloat()
        )

        poseStack.translate(-0.5f, -MODEL_CENTER, -0.5f)
        draw(material, poseStack, buffer, light)
        poseStack.popPose()
    }
}
