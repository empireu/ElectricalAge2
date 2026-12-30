package org.eln2.mc.client.guns

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.Component
import net.minecraftforge.client.gui.overlay.ForgeGui
import net.minecraftforge.client.gui.overlay.IGuiOverlay
import org.ageseries.libage.mathematics.lerp
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.common.content.guns.BallisticOptions
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.joml.Matrix4f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

@ClientOnly
object GunOverlay : IGuiOverlay {
    private const val SEGMENTS = 96
    private const val SCOPE_RADIUS = 0.46
    private const val SCOPE_EDGE = 0.035
    private const val MINIMUM_CIRCLE = 1.6
    private const val CIRCLE_WIDTH = 0.65
    private const val CIRCLE_FEATHER = 0.6
    private const val DOT_RADIUS = 0.5
    private const val SIDE_MARKS = 5
    private const val MARK_SPACING = 2.5
    private const val LABEL_SPACING = 5.5
    private const val LABEL_SCALE = 0.5f
    private const val RANGE_COLOR = 0x9CFFA8
    private const val TEXT_COLOR = 0xE0F0E8
    private const val LOW_COLOR = 0xE05040
    private val CIRCLE_COLOR = GlowColor(0.55f, 1.0f, 0.62f)
    private val SHADOW_COLOR = GlowColor(0.0f, 0.0f, 0.0f)
    private val RETICLE_COLOR = GlowColor(0.02f, 0.03f, 0.03f)

    override fun render(
        gui: ForgeGui,
        guiGraphics: GuiGraphics,
        partialTick: Float,
        screenWidth: Int,
        screenHeight: Int
    ) {
        val minecraft = Minecraft.getInstance()
        val gun = GunClient.heldGun ?: return
        val player = minecraft.player ?: return

        if (player.isSpectator || !minecraft.options.cameraType.isFirstPerson) {
            return
        }

        val centerX = screenWidth / 2.0
        val centerY = screenHeight / 2.0
        val visibility = GunClient.scopeVisibility(partialTick.toDouble())
        val halfAngle = Math.toRadians(GunClient.fieldOfView) / 2.0
        val matrix = guiGraphics.pose().last().pose()

        guiGraphics.flush()
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableDepthTest()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)

        val marks = if (visibility > 0.0) {
            placeMarks(gun.createFreeShot(player.mainHandItem).ballistics, centerY, halfAngle)
        }
        else {
            emptyList()
        }

        if (visibility > 0.0) {
            drawScope(matrix, centerX, centerY, screenWidth, screenHeight, visibility, marks)
        }

        val spread = Math.toRadians(GunClient.spreadOf(partialTick.toDouble()))
        val radius = max(centerY * tan(spread) / tan(halfAngle), MINIMUM_CIRCLE)

        drawRing(matrix, centerX, centerY, radius, CIRCLE_WIDTH + 0.5, SHADOW_COLOR, 0.35f)
        drawRing(matrix, centerX, centerY, radius, CIRCLE_WIDTH, CIRCLE_COLOR, 0.9f)
        drawDisc(matrix, centerX, centerY, DOT_RADIUS, CIRCLE_COLOR, 0.9f)

        if (visibility >= 1.0) {
            drawMarkLabels(gui, guiGraphics, centerX, centerY, marks)
        }

        RenderSystem.disableBlend()
        RenderSystem.enableDepthTest()

        if (Rangefinder.isActive) {
            drawRange(gui, guiGraphics, centerX, centerY, screenHeight, visibility)
        }

        if (!player.abilities.instabuild) {
            val shots = gun.countReadyShots(player.mainHandItem)
            val ammunition = gun.countAmmunition(player, player.mainHandItem)

            val text = if (GunClient.isReloading) {
                Component.translatable("gun.$MODID.reloading")
            }
            else {
                Component.translatable("gun.$MODID.status", shots, ammunition)
            }

            val color = if (shots == 0 || (gun is ElectricGunItem && ammunition == 0)) {
                LOW_COLOR
            }
            else {
                TEXT_COLOR
            }

            guiGraphics.drawString(gui.font, text, screenWidth / 2 + 98, screenHeight - 15, color, true)
        }
    }

    private fun placeMarks(
        ballistics: BallisticOptions, halfHeight: Double, halfAngle: Double
    ): List<Pair<ScopeMark, Double>> {
        val placed = ArrayList<Pair<ScopeMark, Double>>()
        var previous = 0.0

        for (mark in ScopeMarks.of(ballistics)) {
            val offset = halfHeight * tan(mark.elevation) / tan(halfAngle)

            if (offset - previous >= MARK_SPACING && offset < 2.0 * halfHeight * SCOPE_RADIUS) {
                placed.add(Pair(mark, offset))
                previous = offset
            }
        }

        return placed
    }

    private fun drawMarkLabels(
        gui: ForgeGui, guiGraphics: GuiGraphics, x: Double, y: Double, marks: List<Pair<ScopeMark, Double>>
    ) {
        var previous = 0.0

        for ((mark, offset) in marks) {
            if (!mark.isLabeled || offset - previous < LABEL_SPACING) {
                continue
            }

            previous = offset

            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(x + 5.0, y + offset - 0.5 * LABEL_SCALE * gui.font.lineHeight + 0.5, 0.0)
            guiGraphics.pose().scale(LABEL_SCALE, LABEL_SCALE, 1.0f)
            guiGraphics.drawString(gui.font, mark.distance.toString(), 0, 0, 0x101414, false)
            guiGraphics.pose().popPose()
        }
    }

    private fun drawRange(
        gui: ForgeGui, guiGraphics: GuiGraphics, x: Double, y: Double, height: Int, visibility: Double
    ) {
        val distance = Rangefinder.distance

        val text = if (distance == null) {
            Component.translatable("gun.$MODID.range.unknown")
        }
        else {
            Component.translatable("gun.$MODID.range", distance.roundToInt())
        }

        val offset = lerp(0.05, 0.14, visibility) * height

        guiGraphics.drawString(
            gui.font, text, (x + offset).roundToInt(), (y - offset).roundToInt(), RANGE_COLOR, true
        )
    }

    private fun begin(mode: VertexFormat.Mode): BufferBuilder {
        val builder = Tesselator.getInstance().builder

        builder.begin(mode, DefaultVertexFormat.POSITION_COLOR)

        return builder
    }

    private fun BufferBuilder.point(matrix: Matrix4f, x: Double, y: Double, color: GlowColor, alpha: Float) {
        vertex(matrix, x.toFloat(), y.toFloat(), 0.0f).color(color.red, color.green, color.blue, alpha).endVertex()
    }

    private fun drawBand(
        matrix: Matrix4f, x: Double, y: Double,
        innerRadius: Double, outerRadius: Double,
        color: GlowColor, innerAlpha: Float, outerAlpha: Float
    ) {
        val builder = begin(VertexFormat.Mode.TRIANGLE_STRIP)

        for (index in 0..SEGMENTS) {
            val angle = 2.0 * PI * index / SEGMENTS

            builder.point(matrix, x + cos(angle) * outerRadius, y + sin(angle) * outerRadius, color, outerAlpha)
            builder.point(matrix, x + cos(angle) * innerRadius, y + sin(angle) * innerRadius, color, innerAlpha)
        }

        BufferUploader.drawWithShader(builder.end())
    }

    private fun drawRing(
        matrix: Matrix4f, x: Double, y: Double, radius: Double, width: Double, color: GlowColor, alpha: Float
    ) {
        val inner = max(radius - width / 2.0, 0.0)
        val outer = radius + width / 2.0

        drawBand(matrix, x, y, max(inner - CIRCLE_FEATHER, 0.0), inner, color, 0.0f, alpha)
        drawBand(matrix, x, y, inner, outer, color, alpha, alpha)
        drawBand(matrix, x, y, outer, outer + CIRCLE_FEATHER, color, alpha, 0.0f)
    }

    private fun drawDisc(matrix: Matrix4f, x: Double, y: Double, radius: Double, color: GlowColor, alpha: Float) {
        drawBand(matrix, x, y, 0.0, radius, color, alpha, alpha)
        drawBand(matrix, x, y, radius, radius + CIRCLE_FEATHER, color, alpha, 0.0f)
    }

    private fun drawBar(
        matrix: Matrix4f, x0: Double, y0: Double, x1: Double, y1: Double, color: GlowColor, alpha: Float
    ) {
        val builder = begin(VertexFormat.Mode.TRIANGLE_STRIP)

        builder.point(matrix, x0, y0, color, alpha)
        builder.point(matrix, x0, y1, color, alpha)
        builder.point(matrix, x1, y0, color, alpha)
        builder.point(matrix, x1, y1, color, alpha)

        BufferUploader.drawWithShader(builder.end())
    }

    private fun drawScope(
        matrix: Matrix4f, x: Double, y: Double, width: Int, height: Int, visibility: Double,
        marks: List<Pair<ScopeMark, Double>>
    ) {
        val alpha = visibility.toFloat()
        val radius = height * SCOPE_RADIUS
        val edge = height * SCOPE_EDGE

        drawBand(matrix, x, y, radius - 3.0 * edge, radius, SHADOW_COLOR, 0.0f, 0.55f * alpha)
        drawBand(matrix, x, y, radius, hypot(width.toDouble(), height.toDouble()), SHADOW_COLOR, alpha, alpha)

        val thin = 0.25
        val thick = 1.1
        val post = radius * 0.42

        drawBar(matrix, x - radius, y - thin, x + radius, y + thin, RETICLE_COLOR, 0.8f * alpha)
        drawBar(matrix, x - thin, y - radius, x + thin, y + radius, RETICLE_COLOR, 0.8f * alpha)
        drawBar(matrix, x - radius, y - thick, x - post, y + thick, RETICLE_COLOR, 0.95f * alpha)
        drawBar(matrix, x + post, y - thick, x + radius, y + thick, RETICLE_COLOR, 0.95f * alpha)
        drawBar(matrix, x - thick, y + post, x + thick, y + radius, RETICLE_COLOR, 0.95f * alpha)

        val size = 2.0

        for ((_, offset) in marks) {
            drawBar(matrix, x - size, y + offset - thin, x + size, y + offset + thin, RETICLE_COLOR, 0.8f * alpha)
        }

        for (mark in 1..SIDE_MARKS) {
            val offset = post * mark / (SIDE_MARKS + 1)

            for (side in listOf(-1.0, 1.0)) {
                val markX = x + side * offset

                drawBar(matrix, markX - thin, y - size, markX + thin, y + size, RETICLE_COLOR, 0.8f * alpha)
            }
        }
    }
}
