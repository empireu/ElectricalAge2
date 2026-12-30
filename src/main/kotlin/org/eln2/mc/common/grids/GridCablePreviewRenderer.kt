package org.eln2.mc.common.grids

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.RenderType
import net.minecraft.world.phys.HitResult
import net.minecraftforge.client.event.RenderLevelStageEvent
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.client.render.foundation.eln2SubmitAABBLines
import org.eln2.mc.getPlayerPOVHitResult

@ClientOnly
object GridCablePreviewRenderer {
    private val POSSIBLE_COLOR = MyColor(0.9f, 0.1f, 1.0f, 0.15f)
    private val BLOCKED_COLOR = MyColor(0.9f, 1.0f, 0.1f, 0.2f)
    private const val REFRESH_TICKS = 5L

    private data class Target(val end: Any, val laying: GridCableLaying, val period: Long)

    private class Preview(val boxes: List<BoundingBox3d>, val isPossible: Boolean)

    private var target: Target? = null
    private var preview: Preview? = null

    fun render(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return
        }

        val minecraft = Minecraft.getInstance()
        val level = minecraft.level ?: return
        val player = minecraft.player ?: return
        val stack = player.mainHandItem
        val item = stack.item as? GridCableItem ?: return
        val laying = GridCableLaying.load(stack) ?: return
        val preview = findPreview(level, player, item.material, laying) ?: return
        val consumer = minecraft.renderBuffers().bufferSource().getBuffer(RenderType.lines())
        val camera = event.camera.position
        val color = if (preview.isPossible) {
            POSSIBLE_COLOR
        }
        else {
            BLOCKED_COLOR
        }

        event.poseStack.pushPose()
        event.poseStack.translate(-camera.x, -camera.y, -camera.z)
        preview.boxes.forEach { consumer.eln2SubmitAABBLines(event.poseStack.last(), it, color) }
        event.poseStack.popPose()
    }

    private fun findPreview(
        level: ClientLevel, player: LocalPlayer, material: GridMaterial, laying: GridCableLaying
    ): Preview? {
        val radius = material.wallRadius ?: return null
        val handle = GridTerminalHandle.pick(level, player)
        val corner = if (handle == null) {
            getPlayerPOVHitResult(level, player).takeIf { it.type == HitResult.Type.BLOCK }?.let {
                WallCablePlacement.findCorner(level, it, radius)
            }
        }
        else {
            null
        }
        val end = handle?.terminal?.gridEndpointInfo ?: corner ?: return null
        val target = Target(end, laying, level.gameTime / REFRESH_TICKS)

        if (target != this.target) {
            this.target = target
            preview = createPreview(
                level, material, radius, laying,
                handle, corner?.let { WallCableEnd(it, radius) } ?: WallCableEnd(handle!!)
            )
        }

        return preview
    }

    private fun createPreview(
        level: ClientLevel, material: GridMaterial, radius: Double, laying: GridCableLaying,
        handle: GridTerminalHandle?, end: WallCableEnd
    ): Preview? {
        val start = GridTerminalHandle.restoreImmediate(level, laying.start) ?: return null

        if (start.hangsCables || handle?.hangsCables == true || start.gameObject === end.gameObject) {
            return null
        }

        val cable = WallCablePlacement(level, radius, WallCableEnd(start), end).create(laying.corners)

        if (cable != null) {
            return Preview(cable.boxes, true)
        }

        val laid = laying.corners.lastOrNull()?.let {
            WallCablePlacement(level, radius, WallCableEnd(start), WallCableEnd(it, radius))
                .create(laying.corners.dropLast(1))
        }
        val margin = Vector3d(radius)

        return Preview(
            laid?.boxes.orEmpty() + BoundingBox3d(end.attachment - margin, end.attachment + margin), false
        )
    }
}
