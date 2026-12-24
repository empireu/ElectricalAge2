package org.eln2.mc.client.render.foundation

import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType
import org.eln2.mc.ClientOnly
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@ClientOnly
object GlowRenderTypes : RenderStateShard("eln2_glow", { }, { }) {
    private val ADDITIVE = TransparencyStateShard(
        "eln2_additive",
        {
            RenderSystem.enableBlend()
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
        },
        {
            RenderSystem.disableBlend()
            RenderSystem.defaultBlendFunc()
        }
    )

    val GLOW: RenderType = RenderType.create(
        "eln2_glow",
        DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,
        8192,
        false,
        false,
        RenderType.CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(ADDITIVE)
            .setCullState(NO_CULL)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .createCompositeState(false)
    )
}

data class GlowColor(val red: Float, val green: Float, val blue: Float) {
    fun mix(other: GlowColor, fraction: Float) = GlowColor(
        red + (other.red - red) * fraction,
        green + (other.green - green) * fraction,
        blue + (other.blue - blue) * fraction
    )

    companion object {
        val WHITE = GlowColor(1.0f, 1.0f, 1.0f)
    }
}

@ClientOnly
class GlowPainter(private val consumer: VertexConsumer) {
    private fun vertex(position: Vector3f, color: GlowColor, alpha: Float) {
        consumer
            .vertex(position.x.toDouble(), position.y.toDouble(), position.z.toDouble())
            .color(color.red, color.green, color.blue, alpha.coerceIn(0.0f, 1.0f))
            .endVertex()
    }

    fun beam(
        start: Vector3f,
        end: Vector3f,
        startWidth: Float,
        endWidth: Float,
        color: GlowColor,
        startAlpha: Float,
        endAlpha: Float
    ) {
        val direction = Vector3f(end).sub(start)

        if (direction.lengthSquared() < MINIMUM_LENGTH) {
            return
        }

        val startSide = sideways(direction, start).mul(startWidth)
        val endSide = sideways(direction, end).mul(endWidth)

        for (sign in SIGNS) {
            vertex(start, color, startAlpha)
            vertex(end, color, endAlpha)
            vertex(Vector3f(endSide).mul(sign).add(end), color, 0.0f)
            vertex(Vector3f(startSide).mul(sign).add(start), color, 0.0f)
        }
    }

    private fun sideways(direction: Vector3f, position: Vector3f): Vector3f {
        val side = Vector3f(direction).cross(position)

        if (side.lengthSquared() < MINIMUM_LENGTH) {
            side.set(direction.y, -direction.x, 0.0f)
        }

        if (side.lengthSquared() < MINIMUM_LENGTH) {
            side.set(1.0f, 0.0f, 0.0f)
        }

        return side.normalize()
    }

    fun glow(center: Vector3f, radius: Float, color: GlowColor, alpha: Float) =
        ellipse(center, radius, radius, color, alpha)

    fun ellipse(center: Vector3f, width: Float, height: Float, color: GlowColor, alpha: Float) {
        val toViewer = Vector3f(center).negate()

        if (toViewer.lengthSquared() < MINIMUM_LENGTH) {
            return
        }

        toViewer.normalize()

        val right = Vector3f(0.0f, 1.0f, 0.0f).cross(toViewer)

        if (right.lengthSquared() < MINIMUM_LENGTH) {
            right.set(1.0f, 0.0f, 0.0f)
        }

        right.normalize()

        val up = Vector3f(toViewer).cross(right)

        fun edge(index: Int, scale: Float): Vector3f {
            val angle = 2.0 * PI * index / SEGMENTS

            return Vector3f(center)
                .add(Vector3f(right).mul((cos(angle) * width * scale).toFloat()))
                .add(Vector3f(up).mul((sin(angle) * height * scale).toFloat()))
        }

        for (index in 0 until SEGMENTS) {
            val innerStart = edge(index, INNER_RADIUS)
            val innerEnd = edge(index + 1, INNER_RADIUS)

            vertex(center, color, alpha)
            vertex(center, color, alpha)
            vertex(innerEnd, color, alpha * INNER_ALPHA)
            vertex(innerStart, color, alpha * INNER_ALPHA)

            vertex(innerStart, color, alpha * INNER_ALPHA)
            vertex(innerEnd, color, alpha * INNER_ALPHA)
            vertex(edge(index + 1, 1.0f), color, 0.0f)
            vertex(edge(index, 1.0f), color, 0.0f)
        }
    }

    companion object {
        private const val MINIMUM_LENGTH = 1e-10f
        private const val SEGMENTS = 18
        private const val INNER_RADIUS = 0.4f
        private const val INNER_ALPHA = 0.3f
        private val SIGNS = floatArrayOf(-1.0f, 1.0f)
    }
}
