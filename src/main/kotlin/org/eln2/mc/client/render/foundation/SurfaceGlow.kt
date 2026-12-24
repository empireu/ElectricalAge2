package org.eln2.mc.client.render.foundation

import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.shaders.BlendMode
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.ShaderInstance
import net.minecraftforge.client.event.RegisterShadersEvent
import org.eln2.mc.ClientOnly
import org.eln2.mc.LOG
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.resource
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL30

class SurfaceGlow(
    val center: Vector3f,
    val color: GlowColor,
    val coreRadius: Float,
    val coreStrength: Float,
    val haloRadius: Float,
    val haloStrength: Float
)

@ClientOnly
object SurfaceGlowRenderer {
    private var shader: ShaderInstance? = null
    private var depthTarget: TextureTarget? = null

    fun register(event: RegisterShadersEvent) {
        val resourceManager = Minecraft.getInstance().resourceManager

        event.registerShader(
            ShaderInstance(resourceManager, resource("surface_glow"), DefaultVertexFormat.POSITION)
        ) {
            shader = it
            LOG.info("Loaded surface glow shader.")
        }
    }

    fun draw(glows: List<SurfaceGlow>) {
        val shader = shader

        if (glows.isEmpty() || shader == null) {
            return
        }

        val isDepthTested = GL11.glGetBoolean(GL11.GL_DEPTH_TEST)
        val isDepthWritten = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)

        shader.setSampler("DepthSampler", copySceneDepth())

        RenderSystem.disableDepthTest()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        RenderSystem.setShader { shader }
        BlendMode.lastApplied = null

        shader.safeGetUniform("InverseViewProjectionMatrix").set(
            Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).invert()
        )

        glows.forEach { drawGlow(shader, it) }

        BlendMode.lastApplied = null
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableBlend()
        RenderSystem.enableCull()
        RenderSystem.depthMask(isDepthWritten)

        if (isDepthTested) {
            RenderSystem.enableDepthTest()
        }
    }

    private fun copySceneDepth(): Int {
        val mainTarget = Minecraft.getInstance().mainRenderTarget
        val boundFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING)
        val target = DynamicLightManager.ensureScreenTarget(depthTarget, mainTarget, true)

        depthTarget = target
        target.copyDepthFrom(mainTarget)
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, boundFramebuffer)

        return target.depthTextureId
    }

    private fun drawGlow(shader: ShaderInstance, glow: SurfaceGlow) {
        shader.safeGetUniform("Center").set(glow.center.x, glow.center.y, glow.center.z)
        shader.safeGetUniform("GlowColor").set(glow.color.red, glow.color.green, glow.color.blue)
        shader.safeGetUniform("CoreRadius").set(glow.coreRadius)
        shader.safeGetUniform("CoreStrength").set(glow.coreStrength)
        shader.safeGetUniform("HaloRadius").set(glow.haloRadius)
        shader.safeGetUniform("HaloStrength").set(glow.haloStrength)

        val buffer = Tesselator.getInstance().builder

        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION)
        buffer.vertex(-1.0, -1.0, 0.0).endVertex()
        buffer.vertex(1.0, -1.0, 0.0).endVertex()
        buffer.vertex(1.0, 1.0, 0.0).endVertex()
        buffer.vertex(-1.0, 1.0, 0.0).endVertex()
        BufferUploader.drawWithShader(buffer.end())
    }
}
