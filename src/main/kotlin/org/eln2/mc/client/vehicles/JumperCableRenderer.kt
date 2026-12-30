package org.eln2.mc.client.vehicles

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.common.content.vehicles.JumperPedestalBlock
import org.eln2.mc.common.content.vehicles.JumperPedestalBlockEntity
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.extensions.minus
import org.eln2.mc.extensions.plus
import org.eln2.mc.extensions.times
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

@ClientOnly
object JumperCableRenderer {
    private val WHITE = ResourceLocation("textures/misc/white.png")
    private val POSITIVE_COLOR = GlowColor(0.55f, 0.1f, 0.09f)
    private val NEGATIVE_COLOR = GlowColor(0.15f, 0.29f, 0.45f)

    private const val CABLE_LENGTH = 6.0
    private const val CABLE_RADIUS = 0.022
    private const val CABLE_PARTS = 32
    private const val CABLE_SIDES = 6
    private const val ARCH_PARTS = 6
    private const val FLOOR_BEND = 0.15
    private const val CLAMP_LENGTH = 0.25

    /**
     * The box that holds both ends of the cables, so they are drawn while the vehicle itself is out of view.
     * */
    fun bounds(vehicle: VehicleEntity): AABB? = vehicle.jumperPedestal?.let {
        vehicle.boundingBoxForCulling.minmax(AABB(it))
    }

    fun draw(vehicle: VehicleEntity, yaw: Float, partialTick: Float, poseStack: PoseStack, buffer: MultiBufferSource) {
        val generator = vehicle.options.generator
            ?: return

        val pedestal = vehicle.jumperPedestal
            ?: return

        val level = vehicle.level()
        val state = level.getBlockState(pedestal)

        if (state.block !is JumperPedestalBlock) {
            return
        }

        val facing = JumperPedestalBlockEntity.facingOf(state)
        val origin = vehicle.getPosition(partialTick)

        val vehiclePose = PoseStack().also { VehicleRenderer.moveToVehicle(vehicle, yaw, partialTick, it) }.last()
        val direction = vehiclePose.pose().transformDirection(generator.clampDirection.toVector3f()).normalize()

        fun toLevel(position: Vec3) = Vec3(vehiclePose.pose().transformPosition(position.toVector3f()))

        fun drawCable(clamp: Vec3, isPositive: Boolean, color: GlowColor, model: PartialModel) {
            val position = toLevel(clamp)
            val handle = clamp + generator.clampDirection.normalize() * CLAMP_LENGTH
            val overBody = generator.bodyEdge?.let { arch(handle, clamp + it) } ?: listOf(handle)
            val end = JumperPedestalBlockEntity.socketPosition(pedestal, facing, isPositive) - origin
            val floor = min(pedestal.y - origin.y, 0.0) + CABLE_RADIUS
            val points = overBody.dropLast(1).map(::toLevel) + hang(toLevel(overBody.last()), end, floor)
            val consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE))

            points.zipWithNext().forEach { (from, to) ->
                drawRod(consumer, poseStack.last(), level, origin, from, to, color)
            }

            drawClamp(model, position, direction, poseStack, buffer, lightAt(level, origin + position))
        }

        drawCable(generator.positiveClamp, true, POSITIVE_COLOR, FlwModels.JUMPER_CLAMP_POSITIVE)
        drawCable(generator.negativeClamp, false, NEGATIVE_COLOR, FlwModels.JUMPER_CLAMP_NEGATIVE)
    }

    private fun arch(start: Vec3, end: Vec3): List<Vec3> {
        val top = Vec3(end.x, start.y, end.z)

        return (0..ARCH_PARTS).map { part ->
            val progress = part.toDouble() / ARCH_PARTS

            start.lerp(top, progress).lerp(top.lerp(end, progress), progress)
        }
    }

    private fun hang(start: Vec3, end: Vec3, floor: Double): List<Vec3> {
        val distance = start.distanceTo(end)
        val slack = max(CABLE_LENGTH - distance, 0.1)
        val sag = sqrt(0.375 * distance * slack)

        return (0..CABLE_PARTS).map { part ->
            val progress = part.toDouble() / CABLE_PARTS
            val point = start.lerp(end, progress)
            val height = point.y - 4.0 * sag * progress * (1.0 - progress) - floor
            val heightOnFloor = 0.5 * (height + sqrt(height * height + FLOOR_BEND * FLOOR_BEND))

            Vec3(point.x, min(point.y, floor + heightOnFloor), point.z)
        }
    }

    private fun drawClamp(
        model: PartialModel, position: Vec3, direction: Vector3f,
        poseStack: PoseStack, buffer: MultiBufferSource, light: Int
    ) {
        poseStack.pushPose()
        poseStack.translate(position.x, position.y, position.z)
        poseStack.mulPose(Quaternionf().rotationTo(Direction.UP.step(), direction))
        poseStack.translate(-0.5, -0.5, -0.5)

        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(), buffer.getBuffer(RenderType.cutout()), null, model.get(),
            1.0f, 1.0f, 1.0f, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null
        )

        poseStack.popPose()
    }

    private fun lightAt(level: Level, position: Vec3) = LevelRenderer.getLightColor(level, BlockPos.containing(position))

    private fun drawRod(
        consumer: VertexConsumer, pose: PoseStack.Pose, level: Level, origin: Vec3,
        start: Vec3, end: Vec3, color: GlowColor
    ) {
        val axis = end - start

        if (axis.lengthSqr() < 1e-8) {
            return
        }

        val direction = axis.normalize()

        val reference = if (abs(direction.y) > 0.9) {
            Vec3(1.0, 0.0, 0.0)
        }
        else {
            Vec3(0.0, 1.0, 0.0)
        }

        val first = direction.cross(reference).normalize()
        val second = direction.cross(first)
        val startLight = lightAt(level, origin + start)
        val endLight = lightAt(level, origin + end)

        fun vertex(position: Vec3, normal: Vec3, light: Int) {
            consumer
                .vertex(pose.pose(), position.x.toFloat(), position.y.toFloat(), position.z.toFloat())
                .color(color.red, color.green, color.blue, 1.0f)
                .uv(0.5f, 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(pose.normal(), normal.x.toFloat(), normal.y.toFloat(), normal.z.toFloat())
                .endVertex()
        }

        for (index in 0 until CABLE_SIDES) {
            val angle = 2.0 * PI * index / CABLE_SIDES
            val nextAngle = 2.0 * PI * (index + 1) / CABLE_SIDES
            val outward = first * cos(angle) + second * sin(angle)
            val nextOutward = first * cos(nextAngle) + second * sin(nextAngle)

            vertex(start + outward * CABLE_RADIUS, outward, startLight)
            vertex(end + outward * CABLE_RADIUS, outward, endLight)
            vertex(end + nextOutward * CABLE_RADIUS, nextOutward, endLight)
            vertex(start + nextOutward * CABLE_RADIUS, nextOutward, startLight)
        }
    }
}
