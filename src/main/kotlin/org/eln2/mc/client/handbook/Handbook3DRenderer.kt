package org.eln2.mc.client.handbook

import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.Sheets
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.resources.model.BakedModel
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.util.RandomSource
import net.minecraftforge.client.model.data.ModelData
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.opengl.GL11
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class SceneBounds(val center: Vector3f, val radius: Float, val halfHeight: Float)

class ModelViewportState(scene: Handbook3DScene) {
    var bounds: SceneBounds? = null
    var yaw: Float = scene.defaultYaw
    var pitch: Float = scene.defaultPitch
    var zoom: Float = 1.0f
    var showCallouts: Boolean = scene.callouts.isNotEmpty()
    var playing: Boolean = true
    var autoRotate: Boolean = scene.autoRotate
    var isDragged: Boolean = false
    var isHovered: Boolean = false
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

            if (autoRotate && !isDragged && !isHovered) {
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

data class ViewportControlHit(val x: Int, val y: Int, val width: Int, val height: Int, val id: String) {
    fun contains(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height
    }
}

object Handbook3DRenderer {
    private const val CONTROL_HEIGHT = 13
    private const val CONTROL_GAP = 2
    private const val HUD_PADDING = 5
    private const val TOOLBAR_HEIGHT = 16
    private const val SCENE_MARGIN = 6.0f
    private const val CALLOUT_MARGIN = 60.0f
    private const val MIN_PIXELS_PER_BLOCK = 6.0f
    private const val MAX_PIXELS_PER_BLOCK = 60.0f
    private const val MEASURED_SECONDS = 4
    private const val QUAD_VERTICES = 4

    private val RANDOM = RandomSource.create()
    private val MODEL_SIDES = Direction.values().toList() + null

    fun render(
        context: HandbookRenderContext,
        scene: Handbook3DScene,
        state: ModelViewportState,
        x: Int,
        y: Int,
        width: Int,
        height: Int
    ): List<ViewportControlHit> {
        val graphics = context.graphics
        val font = context.font
        val mouseX = context.mouseX
        val mouseY = context.mouseY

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

        val projectedCallouts = renderScene3D(
            graphics,
            scene,
            state,
            x + 1,
            y + 1,
            width - 2,
            height - 2,
            max(y + 1, context.clipTop),
            min(y + height - 1, context.clipBottom)
        )

        if (state.showCallouts && projectedCallouts.isNotEmpty()) {
            val hovered = drawCallouts(
                graphics,
                font,
                projectedCallouts,
                x + 4,
                y + 18,
                x + width - 4,
                y + height - 6,
                mouseX,
                mouseY
            )

            if (hovered != null) {
                context.tooltip = listOf(
                    Component.literal(hovered.label),
                    Component.literal(hovered.detail).withStyle(ChatFormatting.GRAY)
                )
            }
        }

        return drawToolbar(context, scene, state, x, y, width)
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

        val bounds = state.bounds ?: measure(scene).also { state.bounds = it }

        graphics.flush()
        graphics.enableScissor(x, scissorTop, x + width, scissorBottom)
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        RenderSystem.enableDepthTest()
        Lighting.setupFor3DItems()

        val pose = graphics.pose()
        pose.pushPose()

        val sideMargin = if (scene.callouts.isEmpty()) {
            SCENE_MARGIN
        }
        else {
            CALLOUT_MARGIN
        }

        val pitch = Math.toRadians(scene.defaultPitch.toDouble()).toFloat()
        val projectedHalfHeight = bounds.halfHeight * cos(pitch) + bounds.radius * sin(pitch)
        val freeHeight = height - TOOLBAR_HEIGHT - SCENE_MARGIN

        val fittingScale = min(
            (width * 0.5f - sideMargin) / bounds.radius,
            freeHeight * 0.5f / projectedHalfHeight
        )

        val pixelsPerBlock = fittingScale.coerceIn(MIN_PIXELS_PER_BLOCK, MAX_PIXELS_PER_BLOCK) * state.zoom
        val centerX = x + width * 0.5f
        val centerY = y + TOOLBAR_HEIGHT + freeHeight * 0.5f

        pose.translate(centerX, centerY, 220.0f)
        pose.mulPoseMatrix(Matrix4f().scaling(1.0f, -1.0f, 1.0f))
        pose.scale(pixelsPerBlock, pixelsPerBlock, pixelsPerBlock)
        pose.mulPose(Axis.XP.rotationDegrees(state.pitch))
        pose.mulPose(Axis.YP.rotationDegrees(state.yaw))
        pose.translate(-bounds.center.x, -bounds.center.y, -bounds.center.z)

        val worldToScreen = Matrix4f(pose.last().pose())
        val buffer = graphics.bufferSource()
        val (translucentParts, opaqueParts) = scene.parts.partition { isTranslucent(it) }

        opaqueParts.forEach { renderPart(it, pose, buffer, state.elapsedSeconds) }
        graphics.flush()
        translucentParts.forEach { renderPart(it, pose, buffer, state.elapsedSeconds) }

        graphics.flush()
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        pose.popPose()

        Lighting.setupForFlatItems()
        graphics.disableScissor()

        val normalRotation = Matrix4f()
            .rotateX(Math.toRadians(state.pitch.toDouble()).toFloat())
            .rotateY(Math.toRadians(state.yaw.toDouble()).toFloat())
        val projected = ArrayList<ProjectedCallout>(scene.callouts.size)

        for (callout in scene.callouts) {
            val normal = callout.normal

            if (normal != null) {
                val rotatedNormal = Vector3f(normal)
                normalRotation.transformDirection(rotatedNormal)

                if (rotatedNormal.z <= 0.08f) {
                    continue
                }
            }

            val point = Vector3f(callout.x, callout.y, callout.z)
            worldToScreen.transformPosition(point)
            projected.add(ProjectedCallout(callout, point.x, point.y, point.z))
        }

        return projected.sortedBy { it.depth }
    }

    private fun measure(scene: Handbook3DScene): SceneBounds {
        val vertices = ArrayList<Vector3f>()
        val pose = PoseStack()

        repeat(MEASURED_SECONDS) { second ->
            for (part in scene.parts) {
                pose.pushPose()
                applyTransform(part, pose, second.toFloat())
                collectVertices(part, pose.last().pose(), vertices)
                pose.popPose()
            }
        }

        if (vertices.isEmpty()) {
            return SceneBounds(Vector3f(0.5f, 0.5f, 0.5f), 0.7f, 0.5f)
        }

        val low = Vector3f(vertices.first())
        val high = Vector3f(vertices.first())

        for (vertex in vertices) {
            low.min(vertex)
            high.max(vertex)
        }

        val center = Vector3f(low).add(high).mul(0.5f)
        val radius = vertices.maxOf { hypot(it.x - center.x, it.z - center.z) }

        return SceneBounds(center, radius, (high.y - low.y) * 0.5f)
    }

    private fun collectVertices(part: Handbook3DPart, transform: Matrix4f, destination: MutableList<Vector3f>) {
        val state = (part as? Handbook3DPart.BlockModelPart)?.stateProvider?.invoke()

        val model = when (part) {
            is Handbook3DPart.BlockModelPart -> Minecraft.getInstance().blockRenderer.getBlockModel(state!!)
            is Handbook3DPart.PartialModelPart -> part.modelProvider().get() ?: return
        }

        for (side in MODEL_SIDES) {
            for (quad in model.getQuads(state, side, RANDOM, ModelData.EMPTY, null)) {
                val data = quad.vertices

                for (offset in data.indices step data.size / QUAD_VERTICES) {
                    val vertex = Vector3f(
                        Float.fromBits(data[offset]),
                        Float.fromBits(data[offset + 1]),
                        Float.fromBits(data[offset + 2])
                    )

                    destination.add(transform.transformPosition(vertex))
                }
            }
        }
    }

    private fun isTranslucent(part: Handbook3DPart) = part is Handbook3DPart.PartialModelPart && part.translucent

    private fun applyTransform(part: Handbook3DPart, pose: PoseStack, elapsedSeconds: Float) {
        when (part) {
            is Handbook3DPart.BlockModelPart -> {
                pose.translate(part.x.toDouble(), part.y.toDouble(), part.z.toDouble())

                if (part.yawDegrees != 0.0f) {
                    pose.translate(0.5, 0.5, 0.5)
                    pose.mulPose(Axis.YP.rotationDegrees(part.yawDegrees))
                    pose.translate(-0.5, -0.5, -0.5)
                }
            }
            is Handbook3DPart.PartialModelPart -> {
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
            }
        }
    }

    private fun renderPart(part: Handbook3DPart, pose: PoseStack, buffer: MultiBufferSource, elapsedSeconds: Float) {
        val renderType = if (isTranslucent(part)) {
            Sheets.translucentCullBlockSheet()
        }
        else {
            Sheets.cutoutBlockSheet()
        }

        pose.pushPose()
        applyTransform(part, pose, elapsedSeconds)

        when (part) {
            is Handbook3DPart.BlockModelPart -> {
                val blockRenderer = Minecraft.getInstance().blockRenderer
                val state = part.stateProvider()

                blockRenderer.modelRenderer.renderModel(
                    pose.last(),
                    buffer.getBuffer(renderType),
                    state,
                    blockRenderer.getBlockModel(state),
                    1.0f,
                    1.0f,
                    1.0f,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    ModelData.EMPTY,
                    null
                )
            }
            is Handbook3DPart.PartialModelPart -> {
                part.modelProvider().get()?.let {
                    renderTintedModel(part, it, pose.last(), buffer.getBuffer(renderType))
                }
            }
        }

        pose.popPose()
    }

    private fun renderTintedModel(
        part: Handbook3DPart.PartialModelPart,
        model: BakedModel,
        pose: PoseStack.Pose,
        consumer: VertexConsumer
    ) {
        for (side in MODEL_SIDES) {
            for (quad in model.getQuads(null, side, RANDOM, ModelData.EMPTY, null)) {
                consumer.putBulkData(
                    pose,
                    quad,
                    part.tintRed,
                    part.tintGreen,
                    part.tintBlue,
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY
                )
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
    ): HandbookPortCallout? {
        val placedLabels = ArrayList<IntArray>()
        var hoveredCallout: HandbookPortCallout? = null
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
                1.1f,
                HandbookGraphics.clampColorAlpha(entry.callout.domain.color, 0.85f)
            )

            HandbookGraphics.drawFilledCircle(graphics, pinX, pinY, 3.2f, HandbookTheme.PAPER_CARD)
            HandbookGraphics.drawFilledCircle(graphics, pinX, pinY, 2.2f, entry.callout.domain.color)

            val insideBadge = mouseX >= badgeX && mouseX < badgeX + badgeWidth &&
                mouseY >= badgeY && mouseY < badgeY + badgeHeight
            val insidePin = (mouseX - pinX) * (mouseX - pinX) + (mouseY - pinY) * (mouseY - pinY) <= 25.0f
            val hovered = insideBadge || insidePin

            val bg = if (hovered) {
                HandbookTheme.VIEWPORT_TAG_HOVER
            }
            else {
                HandbookTheme.VIEWPORT_TAG_BG
            }

            HandbookGraphics.drawFramedBox(
                graphics,
                badgeX,
                badgeY,
                badgeWidth,
                badgeHeight,
                bg,
                if (hovered) entry.callout.domain.color else HandbookTheme.PAPER_RULE_STRONG
            )

            graphics.fill(badgeX + 1, badgeY + 1, badgeX + 3, badgeY + badgeHeight - 1, entry.callout.domain.color)

            HandbookGraphics.drawScaledText(
                graphics,
                font,
                entry.callout.label,
                (badgeX + 5).toFloat(),
                (badgeY + 3).toFloat(),
                0.75f,
                HandbookTheme.INK_PRIMARY
            )

            if (hovered) {
                hoveredCallout = entry.callout
            }
        }

        return hoveredCallout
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
        context: HandbookRenderContext,
        scene: Handbook3DScene,
        state: ModelViewportState,
        x: Int,
        y: Int,
        width: Int
    ): List<ViewportControlHit> {
        class Button(val id: String, val label: String, val tooltip: String, val isActive: Boolean = false)

        val graphics = context.graphics
        val font = context.font
        val buttons = ArrayList<Button>()
        buttons.add(Button("iso", "ISO", "view.reset"))
        buttons.add(Button("front", "F", "view.front"))
        buttons.add(Button("back", "B", "view.back"))
        buttons.add(Button("top", "T", "view.top"))

        if (scene.callouts.isNotEmpty()) {
            buttons.add(Button("ports", "P", "view.labels", state.showCallouts))
        }

        if (state.playing) {
            buttons.add(Button("play", "||", "view.pause"))
        }
        else {
            buttons.add(Button("play", ">", "view.resume"))
        }

        buttons.add(Button("zoom_in", "+", "view.zoom_in"))
        buttons.add(Button("zoom_out", "-", "view.zoom_out"))

        val hits = ArrayList<ViewportControlHit>(buttons.size)
        var cursorX = x + width - HUD_PADDING
        val buttonY = y + 4

        for (button in buttons.reversed()) {
            val buttonWidth = max(13, (font.width(button.label) * 0.75f).toInt() + 6)
            cursorX -= buttonWidth

            val isHovered = context.isMouseIn(cursorX, buttonY, buttonWidth, CONTROL_HEIGHT)

            val fill = when {
                isHovered -> HandbookTheme.BUTTON_HOVER
                button.isActive -> HandbookTheme.ACCENT_SOFT
                else -> HandbookTheme.PAPER_BG
            }

            val border = if (button.isActive || isHovered) {
                HandbookTheme.ACCENT
            }
            else {
                HandbookTheme.PAPER_RULE_STRONG
            }

            val ink = if (button.isActive) {
                HandbookTheme.ACCENT_HOVER
            }
            else {
                HandbookTheme.INK_PRIMARY
            }

            HandbookGraphics.drawFramedBox(graphics, cursorX, buttonY, buttonWidth, CONTROL_HEIGHT, fill, border)
            HandbookGraphics.drawScaledText(
                graphics,
                font,
                button.label,
                cursorX + buttonWidth * 0.5f,
                (buttonY + 3).toFloat(),
                0.75f,
                ink,
                centered = true
            )

            if (isHovered) {
                context.tooltip = listOf(HandbookText.component(button.tooltip))
            }

            hits.add(ViewportControlHit(cursorX - x, buttonY - y, buttonWidth, CONTROL_HEIGHT, button.id))
            cursorX -= CONTROL_GAP
        }

        return hits
    }
}
