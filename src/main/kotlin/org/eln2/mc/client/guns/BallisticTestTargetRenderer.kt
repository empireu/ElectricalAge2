package org.eln2.mc.client.guns

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.Sheets
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.network.chat.Component
import net.minecraftforge.client.model.data.ModelData
import org.ageseries.libage.data.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.BallisticTestTargetBlockEntity
import org.eln2.mc.common.content.guns.StrikeMark
import org.eln2.mc.common.content.guns.StrikeOutcome
import org.eln2.mc.common.content.guns.SurfaceStrike
import org.eln2.mc.common.content.guns.millimeters
import org.eln2.mc.resource
import kotlin.math.log10
import kotlin.math.max

/**
 * Draws the plates, the marks of the hits and the display.
 * The front is at the north side of the model.
 * */
class BallisticTestTargetRenderer(
    context: BlockEntityRendererProvider.Context
) : BlockEntityRenderer<BallisticTestTargetBlockEntity> {
    private val font = context.font

    override fun render(
        pBlockEntity: BallisticTestTargetBlockEntity,
        pPartialTick: Float,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        pPoseStack.pushPose()
        pPoseStack.translate(0.5, 0.0, 0.5)
        pPoseStack.mulPose(Axis.YP.rotationDegrees(180.0f - pBlockEntity.facing.toYRot()))
        pPoseStack.translate(-0.5, 0.0, -0.5)

        val depth = pBlockEntity.plates.count * PLATE_DEPTH

        if (depth > 0.0f) {
            drawPlates(modelOf(pBlockEntity.material), depth, pPoseStack, pBuffer, pPackedLight)
        }

        val isBrittle = pBlockEntity.material.isBrittle

        pBlockEntity.marks.forEach { mark ->
            val sides = if (mark.outcome == StrikeOutcome.Pierced) {
                BOTH_SIDES
            }
            else {
                listOf(mark.isBehind)
            }

            sides.forEach { isBehind ->
                val surface = MarkedSurface(isBehind, depth, pPoseStack.last(), pBuffer.getBuffer(MARKS), pPackedLight)

                if (isBrittle) {
                    drawMark(mark, CRACK, CRACK_SIZE, CRACK_DISTANCE, surface)
                }

                drawMark(mark, mark.outcome.ordinal, MARK_SIZE, MARK_DISTANCE, surface)
            }
        }

        drawDisplay(pBlockEntity.lastStrike, pPoseStack, pBuffer)
        pPoseStack.popPose()
    }

    private fun modelOf(material: ArmorMaterial) = when (material) {
        ArmorMaterial.Iron -> FlwModels.BALLISTIC_TEST_TARGET_IRON
        ArmorMaterial.BoronCarbide -> FlwModels.BALLISTIC_TEST_TARGET_BORON_CARBIDE
        ArmorMaterial.SiliconCarbide -> FlwModels.BALLISTIC_TEST_TARGET_SILICON_CARBIDE
        ArmorMaterial.Alumina -> FlwModels.BALLISTIC_TEST_TARGET_ALUMINA
        ArmorMaterial.Aluminium -> FlwModels.BALLISTIC_TEST_TARGET_ALUMINIUM
        ArmorMaterial.Titanium -> FlwModels.BALLISTIC_TEST_TARGET_TITANIUM
        else -> FlwModels.BALLISTIC_TEST_TARGET_STEEL
    }

    private fun drawPlates(
        model: PartialModel,
        depth: Float,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        light: Int
    ) {
        poseStack.pushPose()
        poseStack.translate(0.0f, 0.0f, FRONT)
        poseStack.scale(1.0f, 1.0f, depth)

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

    private class MarkedSurface(
        val isBehind: Boolean,
        val depth: Float,
        val pose: PoseStack.Pose,
        val consumer: VertexConsumer,
        val light: Int
    )

    /**
     * Draws one of the pictures, without the part that would hang over the edge of the plates.
     * */
    private fun drawMark(mark: StrikeMark, picture: Int, scale: Float, distance: Float, surface: MarkedSurface) {
        val size = scale * max(1.0f, log10(max(mark.energy, 1.0f)))

        val z = if (surface.isBehind) {
            FRONT + surface.depth + distance
        }
        else {
            FRONT - distance
        }

        val normal = if (surface.isBehind) {
            1.0f
        }
        else {
            -1.0f
        }

        fun vertex(cornerX: Float, cornerY: Float) {
            val x = (mark.x + (cornerX - 0.5f) * size).coerceIn(PLATE_LEFT, PLATE_RIGHT)
            val y = (mark.y + (cornerY - 0.5f) * size).coerceIn(PLATE_BOTTOM, PLATE_TOP)

            surface.consumer
                .vertex(surface.pose.pose(), x, y, z)
                .color(255, 255, 255, 255)
                .uv((picture + (x - mark.x) / size + 0.5f) / PICTURES, (y - mark.y) / size + 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(surface.light)
                .normal(surface.pose.normal(), 0.0f, 0.0f, normal)
                .endVertex()
        }

        vertex(0.0f, 0.0f)
        vertex(0.0f, 1.0f)
        vertex(1.0f, 1.0f)
        vertex(1.0f, 0.0f)
    }

    private fun drawDisplay(strike: SurfaceStrike?, poseStack: PoseStack, buffer: MultiBufferSource) {
        if (strike == null) {
            return
        }

        poseStack.pushPose()
        poseStack.translate(0.5f, DISPLAY_TOP, DISPLAY_FRONT)
        poseStack.scale(-TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE)

        val color = strike.outcome.color.color ?: TEXT_COLOR

        drawLine(Component.translatable(strike.outcome.translationKey).string, 0, color, poseStack, buffer)
        drawLine("${strike.speed.classify()}  ${strike.energy.classify()}", 1, TEXT_COLOR, poseStack, buffer)

        drawLine(
            "${millimeters(strike.penetration)} / ${millimeters(strike.resistance)}  ${strike.angleText}",
            2, TEXT_COLOR, poseStack, buffer
        )

        poseStack.popPose()
    }

    private fun drawLine(text: String, line: Int, color: Int, poseStack: PoseStack, buffer: MultiBufferSource) {
        val width = font.width(text)
        val scale = (DISPLAY_WIDTH / TEXT_SCALE / width).coerceAtMost(1.0f)

        poseStack.pushPose()
        poseStack.translate(0.0f, line * LINE_HEIGHT, 0.0f)
        poseStack.scale(scale, scale, 1.0f)

        font.drawInBatch(
            text, -width / 2.0f, 0.0f, color, false, poseStack.last().pose(), buffer,
            Font.DisplayMode.POLYGON_OFFSET, 0, FULL_BRIGHT
        )

        poseStack.popPose()
    }

    companion object {
        private val MARKS = RenderType.entityCutoutNoCull(resource("textures/block/gun/strike_marks.png"))
        private const val PICTURES = 4.0f
        private const val CRACK = 3
        private const val CRACK_SIZE = 2.3f / 16.0f
        private const val CRACK_DISTANCE = 0.008f
        private val BOTH_SIDES = listOf(false, true)
        private const val PLATE_LEFT = 1.5f / 16.0f
        private const val PLATE_RIGHT = 14.5f / 16.0f
        private const val PLATE_BOTTOM = 2.0f / 16.0f
        private const val PLATE_TOP = 11.0f / 16.0f
        private const val FRONT = 6.0f / 16.0f
        private const val PLATE_DEPTH = 0.25f / 16.0f
        private const val MARK_SIZE = 0.9f / 16.0f
        private const val MARK_DISTANCE = 0.012f
        private const val DISPLAY_TOP = 15.4f / 16.0f
        private const val DISPLAY_FRONT = 4.99f / 16.0f
        private const val DISPLAY_WIDTH = 14.0f / 16.0f
        private const val TEXT_SCALE = 0.0092f
        private const val LINE_HEIGHT = 10.0f
        private const val TEXT_COLOR = 0xE8E2C8
        private const val FULL_BRIGHT = 15728880
    }
}
