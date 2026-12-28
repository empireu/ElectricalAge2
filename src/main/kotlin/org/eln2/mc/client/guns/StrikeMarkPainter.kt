package org.eln2.mc.client.guns

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.guns.StrikeOutcome
import org.eln2.mc.resource
import kotlin.math.abs

/**
 * Draws the traces of shots on surfaces.
 * */
@ClientOnly
object StrikeMarkPainter {
    val RENDER_TYPE: RenderType = RenderType.entityCutoutNoCull(resource("textures/block/gun/strike_marks.png"))

    /**
     * The number of pictures in the texture. The first ones belong to the outcomes of a shot.
     * */
    const val PICTURES = 4.0f

    const val CRACK = 3
    private const val STEEP_NORMAL = 0.9

    class Surface(val pose: PoseStack.Pose, val consumer: VertexConsumer, val light: Int)

    fun draw(surface: Surface, center: Vec3, normal: Vec3, outcome: StrikeOutcome, size: Double) =
        draw(surface, center, normal, outcome.ordinal, size)

    fun draw(surface: Surface, center: Vec3, normal: Vec3, picture: Int, size: Double) {
        val reference = if (abs(normal.y) > STEEP_NORMAL) {
            Vec3(0.0, 0.0, 1.0)
        }
        else {
            Vec3(0.0, 1.0, 0.0)
        }

        val right = reference.cross(normal).normalize()
        val up = normal.cross(right)

        fun vertex(x: Float, y: Float) {
            val position = center.add(right.scale((x - 0.5) * size)).add(up.scale((y - 0.5) * size))

            surface.consumer
                .vertex(surface.pose.pose(), position.x.toFloat(), position.y.toFloat(), position.z.toFloat())
                .color(255, 255, 255, 255)
                .uv((picture + x) / PICTURES, 1.0f - y)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(surface.light)
                .normal(surface.pose.normal(), normal.x.toFloat(), normal.y.toFloat(), normal.z.toFloat())
                .endVertex()
        }

        vertex(0.0f, 0.0f)
        vertex(1.0f, 0.0f)
        vertex(1.0f, 1.0f)
        vertex(0.0f, 1.0f)
    }
}
