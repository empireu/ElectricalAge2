package org.eln2.mc.client.handbook

import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.Sheets
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.item.ItemDisplayContext
import net.minecraftforge.client.model.data.ModelData
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.opengl.GL11
import kotlin.math.max
import kotlin.math.min

class ModelViewportState(scene: Handbook3DScene) {
    var yaw: Float = scene.defaultYaw
    var pitch: Float = scene.defaultPitch
    var zoom: Float = 1.0f
    var showCallouts: Boolean = scene.callouts.isNotEmpty()
    var playing: Boolean = true
    var autoRotate: Boolean = scene.autoRotate
    var dragging: Boolean = false
    var elapsedSeconds: Float = 0.0f

    fun reset(scene: Handbook3DScene) {
        yaw = scene.defaultYaw
        pitch = scene.defaultPitch
        zoom = 1.0f
        autoRotate = scene.autoRotate
    }

    fun applyPreset(targetYaw: Float, targetPitch: Float) {
        yaw = targetYaw
        pitch = targetPitch
        autoRotate = false
    }

    fun step(deltaSeconds: Float) {
        if (playing) {
            elapsedSeconds += deltaSeconds

            if (autoRotate && !dragging) {
                yaw = (yaw + deltaSeconds * AUTO_ROTATE_DEGREES_PER_SECOND) % 360.0f
            }
        }
    }

    fun drag(deltaX: Double, deltaY: Double) {
        autoRotate = false
        yaw = (yaw + deltaX.toFloat() * DRAG_SENSITIVITY) % 360.0f
        pitch = (pitch + deltaY.toFloat() * DRAG_SENSITIVITY).coerceIn(-80.0f, 80.0f)
    }

    fun adjustZoom(factor: Float) {
        zoom = (zoom * factor).coerceIn(0.45f, 2.5f)
    }

    companion object {
        private const val AUTO_ROTATE_DEGREES_PER_SECOND = 16.0f
        private const val DRAG_SENSITIVITY = 0.65f
    }
}

data class ViewportControlHit(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val id: String,
    val tooltip: String
) {
    fun contains(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
    }
}

data class ViewportRenderResult(
    val controls: List<ViewportControlHit>,
    val hoveredTooltip: List<String>?
)

object Handbook3DRenderer {
    private const val CONTROL_HEIGHT = 13
    private const val CONTROL_GAP = 2
    private const val HUD_PADDING = 5

    fun render(
        graphics: GuiGraphics,
        font: Font,
        scene: Handbook3DScene,
        state: ModelViewportState,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        clipTop: Int,
        clipBottom: Int,
        mouseX: Int,
        mouseY: Int
    ): ViewportRenderResult {
        val visibleTop = max(y, clipTop)
        val visibleBottom = min(y + height, clipBottom)

        if (visibleBottom <= visibleTop) {
            return ViewportRenderResult(emptyList(), null)
        }

        HandbookGraphics.drawFramedBox(
            graphics,
            x,
            y,
            width,
            height,
            HandbookTheme.VIEWPORT_BG,
            HandbookTheme.VIEWPORT_BORDER
        )

        HandbookGraphics.drawBlueprintGrid(
            graphics,
            x + 1,
            y + 1,
            width - 2,
            height - 2,
            12,
            4,
            HandbookTheme.VIEWPORT_GRID,
            HandbookTheme.VIEWPORT_GRID_MAJOR
        )

        HandbookGraphics.drawCornerBrackets(
            graphics,
            x + 3,
            y + 3,
            width - 6,
            height - 6,
            6,
            0xFF6B8EAE.toInt()
        )

        val projectedCallouts = renderScene3D(
            graphics,
            scene,
            state,
            x + 1,
            y + 1,
            width - 2,
            height - 2,
            max(y + 1, clipTop),
            min(y + height - 1, clipBottom)
        )

        var hoveredTooltip: List<String>? = null

        if (state.showCallouts && projectedCallouts.isNotEmpty()) {
            hoveredTooltip = drawCallouts(
                graphics,
                font,
                projectedCallouts,
                x + 4,
                y + 18,
                x + width - 4,
                y + height - 16,
                mouseX,
                mouseY
            )
        }

        val controls = drawToolbar(graphics, font, scene, state, x, y, width, mouseX, mouseY)

        for (control in controls) {
            if (control.contains(mouseX.toDouble(), mouseY.toDouble())) {
                hoveredTooltip = listOf(control.tooltip)
                break
            }
        }

        val hint = if (scene.callouts.isNotEmpty()) {
            "Drag to orbit | ${scene.callouts.size} ports"
        }
        else {
            "Drag to orbit"
        }

        HandbookGraphics.drawScaledText(
            graphics,
            font,
            hint,
            (x + HUD_PADDING).toFloat(),
            (y + height - 10).toFloat(),
            0.75f,
            0xFF9EB4C8.toInt()
        )

        val angleLabel = "YAW ${state.yaw.toInt()}  PITCH ${state.pitch.toInt()}"
        val angleWidth = (font.width(angleLabel) * 0.75f).toInt()
        HandbookGraphics.drawScaledText(
            graphics,
            font,
            angleLabel,
            (x + width - HUD_PADDING - angleWidth).toFloat(),
            (y + height - 10).toFloat(),
            0.75f,
            0xFF7D95AB.toInt()
        )

        return ViewportRenderResult(controls, hoveredTooltip)
    }

    fun handleControlClick(controlId: String, scene: Handbook3DScene, state: ModelViewportState): Boolean {
        return when (controlId) {
            "iso" -> {
                state.reset(scene)
                true
            }
            "front" -> {
                state.applyPreset(0.0f, 12.0f)
                true
            }
            "back" -> {
                state.applyPreset(180.0f, 12.0f)
                true
            }
            "top" -> {
                state.applyPreset(0.0f, 75.0f)
                true
            }
            "ports" -> {
                state.showCallouts = !state.showCallouts
                true
            }
            "play" -> {
                state.playing = !state.playing
                true
            }
            "zoom_in" -> {
                state.adjustZoom(1.2f)
                true
            }
            "zoom_out" -> {
                state.adjustZoom(1.0f / 1.2f)
                true
            }
            else -> false
        }
    }

    private data class ProjectedCallout(
        val callout: HandbookPortCallout,
        val screenX: Float,
        val screenY: Float,
        val depth: Float
    )

    private fun renderScene3D(
        graphics: GuiGraphics,
        scene: Handbook3DScene,
        state: ModelViewportState,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        scissorTop: Int,
        scissorBottom: Int
    ): List<ProjectedCallout> {
        if (scissorBottom <= scissorTop) {
            return emptyList()
        }

        val minecraft = Minecraft.getInstance()
        val blockRenderer = minecraft.blockRenderer
        val itemRenderer = minecraft.itemRenderer

        graphics.flush()
        graphics.enableScissor(x, scissorTop, x + width, scissorBottom)
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        RenderSystem.enableDepthTest()
        Lighting.setupFor3DItems()

        val pose = graphics.pose()
        pose.pushPose()

        val scaleFactor = min(width / 220.0f, height / 145.0f).coerceIn(0.65f, 1.35f)
        val pixelsPerBlock = scene.defaultScale * state.zoom * scaleFactor
        val centerX = x + width * 0.5f
        val centerY = y + height * 0.52f

        pose.translate(centerX, centerY, 220.0f)
        pose.mulPoseMatrix(Matrix4f().scaling(1.0f, -1.0f, 1.0f))
        pose.scale(pixelsPerBlock, pixelsPerBlock, pixelsPerBlock)
        pose.mulPose(Axis.XP.rotationDegrees(state.pitch))
        pose.mulPose(Axis.YP.rotationDegrees(state.yaw))
        pose.translate(-scene.center.x, -scene.center.y, -scene.center.z)

        val worldToScreen = Matrix4f(pose.last().pose())
        val buffer = graphics.bufferSource()
        val opaqueParts = scene.parts.filter { !isTranslucent(it) }
        val translucentParts = scene.parts.filter { isTranslucent(it) }

        for (part in opaqueParts) {
            renderPart(part, pose, buffer, blockRenderer, itemRenderer, state.elapsedSeconds, false)
        }

        graphics.flush()

        for (part in translucentParts) {
            renderPart(part, pose, buffer, blockRenderer, itemRenderer, state.elapsedSeconds, true)
        }

        graphics.flush()
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        pose.popPose()

        Lighting.setupForFlatItems()
        graphics.disableScissor()

        val projected = ArrayList<ProjectedCallout>(scene.callouts.size)

        for (callout in scene.callouts) {
            val point = Vector3f(callout.x, callout.y, callout.z)
            worldToScreen.transformPosition(point)
            projected.add(ProjectedCallout(callout, point.x, point.y, point.z))
        }

        return projected.sortedBy { it.depth }
    }

    private fun isTranslucent(part: Handbook3DPart): Boolean {
        return when (part) {
            is Handbook3DPart.BlockModelPart -> part.translucent
            is Handbook3DPart.PartialModelPart -> part.translucent
            is Handbook3DPart.ItemModelPart -> false
        }
    }

    private fun renderPart(
        part: Handbook3DPart,
        pose: PoseStack,
        buffer: net.minecraft.client.renderer.MultiBufferSource.BufferSource,
        blockRenderer: net.minecraft.client.renderer.block.BlockRenderDispatcher,
        itemRenderer: net.minecraft.client.renderer.entity.ItemRenderer,
        elapsedSeconds: Float,
        translucent: Boolean
    ) {
        val renderType = if (translucent) {
            Sheets.translucentCullBlockSheet()
        }
        else {
            Sheets.cutoutBlockSheet()
        }

        when (part) {
            is Handbook3DPart.BlockModelPart -> {
                val state = part.stateProvider()
                val bakedModel = blockRenderer.getBlockModel(state)

                pose.pushPose()
                pose.translate(part.x.toDouble(), part.y.toDouble(), part.z.toDouble())

                if (part.yawDegrees != 0.0f || part.pitchDegrees != 0.0f) {
                    pose.translate(0.5, 0.5, 0.5)

                    if (part.yawDegrees != 0.0f) {
                        pose.mulPose(Axis.YP.rotationDegrees(part.yawDegrees))
                    }

                    if (part.pitchDegrees != 0.0f) {
                        pose.mulPose(Axis.XP.rotationDegrees(part.pitchDegrees))
                    }

                    pose.translate(-0.5, -0.5, -0.5)
                }

                if (part.scale != 1.0f) {
                    pose.scale(part.scale, part.scale, part.scale)
                }

                blockRenderer.modelRenderer.renderModel(
                    pose.last(),
                    buffer.getBuffer(renderType),
                    state,
                    bakedModel,
                    1.0f,
                    1.0f,
                    1.0f,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    ModelData.EMPTY,
                    null
                )
                pose.popPose()
            }
            is Handbook3DPart.PartialModelPart -> {
                val bakedModel = part.modelProvider().get()
                    ?: return

                pose.pushPose()

                if (part.worldX != 0.0f || part.worldY != 0.0f || part.worldZ != 0.0f) {
                    pose.translate(part.worldX.toDouble(), part.worldY.toDouble(), part.worldZ.toDouble())
                }

                if (part.yawDegrees != 0.0f) {
                    pose.translate(0.5, 0.0, 0.5)
                    pose.mulPose(Axis.YP.rotationDegrees(part.yawDegrees))
                    pose.translate(-0.5, 0.0, -0.5)
                }

                if (part.animation != null) {
                    part.animation.invoke(pose, elapsedSeconds)
                }

                pose.translate(part.x.toDouble(), part.y.toDouble(), part.z.toDouble())

                if (part.scale != 1.0f) {
                    pose.scale(part.scale, part.scale, part.scale)
                }

                blockRenderer.modelRenderer.renderModel(
                    pose.last(),
                    buffer.getBuffer(renderType),
                    null,
                    bakedModel,
                    part.tintRed,
                    part.tintGreen,
                    part.tintBlue,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    ModelData.EMPTY,
                    null
                )
                pose.popPose()
            }
            is Handbook3DPart.ItemModelPart -> {
                val stack = part.stackProvider()

                if (stack.isEmpty) {
                    return
                }

                val bakedModel = itemRenderer.getModel(stack, null, null, 0)

                pose.pushPose()
                pose.translate(part.x.toDouble(), part.y.toDouble(), part.z.toDouble())

                if (part.yawDegrees != 0.0f) {
                    pose.mulPose(Axis.YP.rotationDegrees(part.yawDegrees))
                }

                if (part.pitchDegrees != 0.0f) {
                    pose.mulPose(Axis.XP.rotationDegrees(part.pitchDegrees))
                }

                if (part.scale != 1.0f) {
                    pose.scale(part.scale, part.scale, part.scale)
                }

                itemRenderer.render(
                    stack,
                    ItemDisplayContext.FIXED,
                    false,
                    pose,
                    buffer,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    bakedModel
                )
                pose.popPose()
            }
        }
    }

    private fun drawCallouts(
        graphics: GuiGraphics,
        font: Font,
        projected: List<ProjectedCallout>,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        mouseX: Int,
        mouseY: Int
    ): List<String>? {
        val placedLabels = ArrayList<IntArray>()
        var tooltip: List<String>? = null
        val midX = (minX + maxX) * 0.5f

        for (entry in projected) {
            val pinX = entry.screenX.coerceIn((minX + 4).toFloat(), (maxX - 4).toFloat())
            val pinY = entry.screenY.coerceIn((minY + 4).toFloat(), (maxY - 4).toFloat())
            val textWidth = (font.width(entry.callout.label) * 0.75f).toInt()
            val badgeWidth = textWidth + 8
            val badgeHeight = 11

            val pushRight = pinX >= midX
            var badgeX = if (pushRight) {
                max((pinX + 16.0f).toInt(), (maxX - badgeWidth - 4))
            }
            else {
                min((pinX - 16.0f - badgeWidth).toInt(), minX + 4)
            }

            badgeX = badgeX.coerceIn(minX + 2, max(minX + 2, maxX - badgeWidth - 2))
            var badgeY = (pinY - badgeHeight / 2.0f).toInt().coerceIn(minY, max(minY, maxY - badgeHeight))

            var attempts = 0

            while (attempts < 8 && overlapsAny(badgeX, badgeY, badgeWidth, badgeHeight, placedLabels)) {
                badgeY += if (attempts % 2 == 0) {
                    badgeHeight + 2
                }
                else {
                    -(badgeHeight + 2) * (attempts + 1) / 2
                }

                badgeY = badgeY.coerceIn(minY, max(minY, maxY - badgeHeight))
                attempts++
            }

            placedLabels.add(intArrayOf(badgeX, badgeY, badgeX + badgeWidth, badgeY + badgeHeight))

            val anchorX = if (badgeX + badgeWidth / 2 >= pinX) {
                badgeX.toFloat()
            }
            else {
                (badgeX + badgeWidth).toFloat()
            }

            val anchorY = badgeY + badgeHeight * 0.5f

            HandbookGraphics.drawLine(
                graphics,
                pinX,
                pinY,
                anchorX,
                anchorY,
                1.2f,
                HandbookGraphics.clampColorAlpha(entry.callout.domain.color, 0.9f)
            )

            HandbookGraphics.drawFilledCircle(graphics, pinX, pinY, 3.2f, 0xFF10161D.toInt())
            HandbookGraphics.drawFilledCircle(graphics, pinX, pinY, 2.2f, entry.callout.domain.color)

            val hovered = mouseX >= badgeX && mouseX < badgeX + badgeWidth &&
                mouseY >= badgeY && mouseY < badgeY + badgeHeight ||
                (mouseX - pinX) * (mouseX - pinX) + (mouseY - pinY) * (mouseY - pinY) <= 25.0f

            val bg = if (hovered) {
                0xF025374A.toInt()
            }
            else {
                0xD9121B24.toInt()
            }

            HandbookGraphics.drawFramedBox(
                graphics,
                badgeX,
                badgeY,
                badgeWidth,
                badgeHeight,
                bg,
                entry.callout.domain.color
            )

            graphics.fill(badgeX + 1, badgeY + 1, badgeX + 3, badgeY + badgeHeight - 1, entry.callout.domain.color)

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                entry.callout.label,
                (badgeX + 5).toFloat(),
                (badgeY + 3).toFloat(),
                0.75f,
                HandbookTheme.VIEWPORT_HUD_TEXT
            )

            if (hovered) {
                tooltip = listOf(
                    "${entry.callout.label} (${entry.callout.domain.label})",
                    entry.callout.detail
                )
            }
        }

        return tooltip
    }

    private fun overlapsAny(x: Int, y: Int, w: Int, h: Int, others: List<IntArray>): Boolean {
        for (rect in others) {
            if (x < rect[2] + 2 && x + w + 2 > rect[0] && y < rect[3] + 2 && y + h + 2 > rect[1]) {
                return true
            }
        }

        return false
    }

    private fun drawToolbar(
        graphics: GuiGraphics,
        font: Font,
        scene: Handbook3DScene,
        state: ModelViewportState,
        x: Int,
        y: Int,
        width: Int,
        mouseX: Int,
        mouseY: Int
    ): List<ViewportControlHit> {
        data class Spec(val id: String, val label: String, val tooltip: String, val active: Boolean = false)

        val buttons = ArrayList<Spec>()
        buttons.add(Spec("iso", "ISO", "Reset isometric view"))
        buttons.add(Spec("front", "F", "Front view"))
        buttons.add(Spec("back", "B", "Back view"))
        buttons.add(Spec("top", "T", "Top view"))

        if (scene.callouts.isNotEmpty()) {
            buttons.add(Spec("ports", "P", "Toggle port callouts", state.showCallouts))
        }

        buttons.add(Spec("play", if (state.playing) "||" else ">", if (state.playing) "Pause motion" else "Resume motion"))
        buttons.add(Spec("zoom_in", "+", "Zoom in"))
        buttons.add(Spec("zoom_out", "-", "Zoom out"))

        val hits = ArrayList<ViewportControlHit>(buttons.size)
        var cursorX = x + width - HUD_PADDING
        val buttonY = y + 4

        for (spec in buttons.reversed()) {
            val buttonWidth = max(13, (font.width(spec.label) * 0.75f).toInt() + 6)
            cursorX -= buttonWidth

            val hovered = mouseX >= cursorX && mouseX < cursorX + buttonWidth &&
                mouseY >= buttonY && mouseY < buttonY + CONTROL_HEIGHT

            val fill = when {
                hovered -> HandbookTheme.VIEWPORT_HUD_HOVER
                spec.active -> 0xDD1F4C7A.toInt()
                else -> HandbookTheme.VIEWPORT_HUD_BG
            }

            val border = if (spec.active || hovered) {
                0xFF6DA6D9.toInt()
            }
            else {
                HandbookTheme.VIEWPORT_BORDER
            }

            HandbookGraphics.drawFramedBox(graphics, cursorX, buttonY, buttonWidth, CONTROL_HEIGHT, fill, border)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                spec.label,
                cursorX + buttonWidth * 0.5f,
                (buttonY + 3).toFloat(),
                0.75f,
                HandbookTheme.VIEWPORT_HUD_TEXT,
                centered = true
            )

            hits.add(ViewportControlHit(cursorX, buttonY, buttonWidth, CONTROL_HEIGHT, spec.id, spec.tooltip))
            cursorX -= CONTROL_GAP
        }

        return hits
    }
}
