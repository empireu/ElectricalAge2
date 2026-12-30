package org.eln2.mc.common.content

import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.ShaderInstance
import net.minecraftforge.client.event.RegisterShadersEvent
import org.eln2.mc.ClientOnly
import org.eln2.mc.LOG
import org.eln2.mc.resource
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL14
import org.lwjgl.opengl.GL30
import java.nio.FloatBuffer
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

@ClientOnly
object ScopeBeamRenderer {
    private const val VALUES_PER_POINT = 4
    private const val VERTICES_PER_PIECE = 6
    private const val TIME_PERIOD = 1024.0
    private const val HALF_WIDTH_IN_WORLD = 0.06f
    private const val HALF_WIDTH_IN_MENU = 0.04f
    private const val HALO_FACTOR = 3.0f
    private const val MIN_HALF_WIDTH_PIXELS = 0.6f
    private const val MIN_HALO_PIXELS = 1.5f
    private const val NEAREST_DEPTH = 0.05f
    private const val UNUSED_LIFETIME = 5_000_000_000L

    private class Canvas(
        val left: Float,
        val bottom: Float,
        val divisionX: Float,
        val divisionY: Float,
        val halfWidth: Float
    )

    private class BeamTexture {
        val id = GlStateManager._genTexture()
        var lastUse = 0L

        private val uploaded = LongArray(ScopeBeam.CHANNEL_COUNT)

        init {
            GlStateManager._bindTexture(id)
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0)
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST)
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST)
            GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F,
                ScopeTrace.CAPACITY, ScopeBeam.CHANNEL_COUNT, 0,
                GL11.GL_RGBA, GL11.GL_FLOAT, null as FloatBuffer?
            )
        }

        fun upload(traces: List<ScopeTrace>) {
            if (traces.indices.all { uploaded[it] >= traces[it].endIndex }) {
                return
            }

            GlStateManager._bindTexture(id)
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0)
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0)
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0)
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4)

            traces.forEachIndexed { row, trace ->
                var index = max(uploaded[row], trace.firstIndex)

                while (index < trace.endIndex) {
                    val column = (index % ScopeTrace.CAPACITY).toInt()
                    val count = min(trace.endIndex - index, (ScopeTrace.CAPACITY - column).toLong()).toInt()

                    uploadBuffer.clear()

                    for (offset in 0 until count) {
                        val point = trace[index + offset]

                        uploadBuffer
                            .put(point.x.toFloat())
                            .put(point.y.toFloat())
                            .put((point.time % TIME_PERIOD).toFloat())
                            .put(
                                if (point.isConnected) {
                                    1.0f
                                }
                                else {
                                    0.0f
                                }
                            )
                    }

                    uploadBuffer.flip()

                    GL11.glTexSubImage2D(
                        GL11.GL_TEXTURE_2D, 0, column, row, count, 1, GL11.GL_RGBA, GL11.GL_FLOAT, uploadBuffer
                    )

                    index += count
                }

                uploaded[row] = trace.endIndex
            }
        }
    }

    private val uploadBuffer: FloatBuffer by lazy {
        BufferUtils.createFloatBuffer(ScopeTrace.CAPACITY * VALUES_PER_POINT)
    }

    private val vertexArray by lazy { GlStateManager._glGenVertexArrays() }
    private val textures = IdentityHashMap<ScopeBeam, BeamTexture>()
    private var shader: ShaderInstance? = null

    fun register(event: RegisterShadersEvent) {
        val source = ShaderInstance(event.resourceProvider, resource("scope_beam"), DefaultVertexFormat.POSITION)

        event.registerShader(source) {
            shader = it
            LOG.info("Loaded scope beam shader.")
        }
    }

    fun drawInWorld(beam: ScopeBeam, time: Double, pose: Matrix4f, division: Float) {
        val modelView = Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose)
        val width = ScopeSettings.HORIZONTAL_DIVISIONS * division
        val height = ScopeSettings.VERTICAL_DIVISIONS * division
        val center = modelView.transformPosition(Vector3f(width / 2.0f, height / 2.0f, 0.0f))
        val normal = modelView.transformDirection(Vector3f(0.0f, 0.0f, 1.0f))

        if (center.z > width || normal.dot(center) >= 0.0f) {
            return
        }

        draw(
            beam, time, modelView, max(-center.z, NEAREST_DEPTH),
            Canvas(0.0f, 0.0f, division, division, HALF_WIDTH_IN_WORLD)
        )
    }

    fun drawInMenu(beam: ScopeBeam, time: Double, graphics: GuiGraphics, left: Int, bottom: Int, division: Float) {
        graphics.flush()

        draw(
            beam, time, Matrix4f(RenderSystem.getModelViewMatrix()).mul(graphics.pose().last().pose()), 1.0f,
            Canvas(left.toFloat(), bottom.toFloat(), division, -division, HALF_WIDTH_IN_MENU)
        )
    }

    private fun draw(beam: ScopeBeam, time: Double, modelView: Matrix4f, depth: Float, canvas: Canvas) {
        val shader = this.shader ?: return
        val traceUniform = shader.getUniform("u_trace") ?: return

        if (beam.traces.all { it.size < 2 }) {
            return
        }

        val texture = prepareTexture(beam)
        val settings = beam.settings
        val projection = RenderSystem.getProjectionMatrix()
        val windowHeight = Minecraft.getInstance().window.height
        val pixel = 2.0f * depth / (abs(projection.m11()) * windowHeight * abs(canvas.divisionY))

        shader.MODEL_VIEW_MATRIX?.set(modelView)
        shader.PROJECTION_MATRIX?.set(projection)
        shader.setSampler("Sampler0", texture.id)
        shader.safeGetUniform("u_canvas").set(canvas.left, canvas.bottom, canvas.divisionX, canvas.divisionY)
        shader.safeGetUniform("u_clock").set(
            (time % TIME_PERIOD).toFloat(), settings.persistence.toFloat(), TIME_PERIOD.toFloat()
        )
        shader.safeGetUniform("u_screen").set(
            ScopeSettings.HORIZONTAL_DIVISIONS.toFloat(), ScopeSettings.VERTICAL_DIVISIONS.toFloat()
        )
        shader.safeGetUniform("u_strength").set(sqrt(settings.brightness / ScopeSettings.MAX_BRIGHTNESS.toFloat()))
        shader.safeGetUniform("u_width").set(
            max(canvas.halfWidth, MIN_HALF_WIDTH_PIXELS * pixel),
            max(canvas.halfWidth * HALO_FACTOR, MIN_HALO_PIXELS * pixel)
        )
        shader.apply()

        RenderSystem.enableBlend()
        RenderSystem.blendEquation(GL14.GL_MAX)
        RenderSystem.enableDepthTest()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        BufferUploader.invalidate()
        GlStateManager._glBindVertexArray(vertexArray)

        beam.traces.forEachIndexed { row, trace ->
            if (trace.size >= 2) {
                traceUniform.set(
                    (trace.firstIndex % ScopeTrace.CAPACITY).toInt(), trace.size, row, settings.curveSteps
                )
                traceUniform.upload()
                GL11.glDrawArrays(
                    GL11.GL_TRIANGLES, 0, (trace.size - 1) * settings.curveSteps * VERTICES_PER_PIECE
                )
            }
        }

        GlStateManager._glBindVertexArray(0)
        RenderSystem.enableCull()
        RenderSystem.depthMask(true)
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD)
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableBlend()
        shader.clear()
    }

    private fun prepareTexture(beam: ScopeBeam): BeamTexture {
        val now = System.nanoTime()
        val existing = textures[beam]

        val texture = existing ?: BeamTexture().also {
            releaseUnused(now)
            textures[beam] = it
        }

        texture.lastUse = now
        texture.upload(beam.traces)

        return texture
    }

    private fun releaseUnused(now: Long) {
        textures.values.removeIf {
            val isUnused = now - it.lastUse > UNUSED_LIFETIME

            if (isUnused) {
                GlStateManager._deleteTexture(it.id)
            }

            isUnused
        }
    }
}
