package org.eln2.mc.client.vehicles

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.culling.Frustum
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.guns.ArmorPlatePainter
import org.eln2.mc.client.guns.StrikeMarkPainter
import org.eln2.mc.client.render.foundation.GlassRenderTypes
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
        pPoseStack.pushPose()
        moveToVehicle(pEntity, pEntityYaw, pPartialTick, pPoseStack)
        pPoseStack.pushPose()
        moveToModel(pPoseStack)
        drawParts(pEntity, pPartialTick, pPoseStack, pBuffer, pPackedLight)

        if (isWaterBetween(pEntity)) {
            drawGlass(pEntity, pPoseStack, pBuffer, GlassRenderTypes.BEHIND_WATER, pPackedLight)
        }

        pPoseStack.popPose()

        pEntity.armor.mounted.forEach {
            ArmorPlatePainter.draw(it.kind.material, it.slot, pPoseStack, pBuffer, pPackedLight)
        }

        drawMarks(pEntity.marks.all, pPoseStack, pBuffer, pPackedLight)
        pPoseStack.popPose()

        JumperCableRenderer.draw(pEntity, pEntityYaw, pPartialTick, pPoseStack, pBuffer)

        super.render(pEntity, pEntityYaw, pPartialTick, pPoseStack, pBuffer, pPackedLight)
    }

    override fun shouldRender(pLivingEntity: T, pCamera: Frustum, pCamX: Double, pCamY: Double, pCamZ: Double) =
        super.shouldRender(pLivingEntity, pCamera, pCamX, pCamY, pCamZ) ||
            JumperCableRenderer.bounds(pLivingEntity)?.let { pCamera.isVisible(it) } == true

    private fun moveToModel(poseStack: PoseStack) {
        poseStack.scale(scale, scale, scale)
        poseStack.translate(-0.5, 0.0, -0.5)
    }

    /**
     * Draws the glass on top of the water, which was drawn before.
     * */
    fun drawGlassAfterWater(
        vehicle: T, partialTick: Float, camera: Vec3, poseStack: PoseStack, buffer: MultiBufferSource
    ) {
        if (isWaterBetween(vehicle)) {
            return
        }

        val yaw = Mth.lerp(partialTick, vehicle.yRotO, vehicle.yRot)

        poseStack.pushPose()
        poseStack.translate(
            Mth.lerp(partialTick.toDouble(), vehicle.xOld, vehicle.x) - camera.x,
            Mth.lerp(partialTick.toDouble(), vehicle.yOld, vehicle.y) - camera.y,
            Mth.lerp(partialTick.toDouble(), vehicle.zOld, vehicle.z) - camera.z
        )
        moveToVehicle(vehicle, yaw, partialTick, poseStack)
        moveToModel(poseStack)
        drawGlass(
            vehicle, poseStack, buffer, GlassRenderTypes.BEFORE_WATER, getPackedLightCoords(vehicle, partialTick)
        )
        poseStack.popPose()
    }

    private fun drawGlass(
        vehicle: T, poseStack: PoseStack, buffer: MultiBufferSource, type: RenderType, light: Int
    ) {
        if (glass == null) {
            return
        }

        val model = if (vehicle.partHealth.isDestroyed(VehiclePartOptions.WINDOWS)) {
            glass.broken
        }
        else {
            glass.intact
        }

        draw(model, poseStack, buffer, type, light)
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

        fun moveToVehicle(vehicle: VehicleEntity, yaw: Float, partialTick: Float, poseStack: PoseStack) {
            val pose = vehicle.poseAt(partialTick)

            poseStack.mulPose(Axis.YP.rotationDegrees(-yaw))
            poseStack.translate(0.0, pose.heave, 0.0)
            poseStack.mulPose(Axis.XP.rotation(-pose.pitch.toFloat()))
            poseStack.mulPose(Axis.ZP.rotation(pose.roll.toFloat()))
        }

        private fun isInFluid(level: Level, position: Vec3): Boolean {
            val block = BlockPos.containing(position)

            return position.y < block.y + level.getFluidState(block).getHeight(level, block)
        }

        private fun isWaterBetween(vehicle: VehicleEntity): Boolean {
            val level = vehicle.level()
            val camera = Minecraft.getInstance().gameRenderer.mainCamera

            return isInFluid(level, camera.position) != isInFluid(level, vehicle.boundingBox.center)
        }
    }
}
