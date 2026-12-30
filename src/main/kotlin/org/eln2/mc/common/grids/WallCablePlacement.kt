package org.eln2.mc.common.grids

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.common.blocks.foundation.MultipartBlock
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.blocks.foundation.resolveRepresentative
import org.eln2.mc.common.specs.foundation.SpecContainerPart
import org.eln2.mc.extensions.cast
import org.eln2.mc.extensions.toBoxList
import org.eln2.mc.extensions.toVector3d
import org.eln2.mc.extensions.vector3d
import org.eln2.mc.mathematics.floorBlockPos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class WallCableEnd private constructor(
    val attachment: Vector3d,
    val gameObject: Any?,
    private val surface: WallPoint?
) {
    constructor(handle: GridTerminalHandle) : this(
        handle.terminal.gridEndpointInfo.attachment,
        handle.gameObject,
        handle.mountingSurface?.project(handle.terminal.gridEndpointInfo.attachment)
    )

    constructor(point: WallPoint, radius: Double) : this(point.position + point.face.vector3d * radius, null, point)

    fun findSurfaces(surfaces: WallSurfaces) = if (surface != null) {
        listOf(surface)
    }
    else {
        Direction.entries.mapNotNull { findSurface(surfaces, it) }
    }

    private fun findSurface(surfaces: WallSurfaces, face: Direction): WallPoint? {
        val block = attachment.floorBlockPos()

        for (distance in 1..REACH) {
            val support = block.relative(face, -distance)

            if (surfaces.isSupport(support, face)) {
                val center = support.toVector3d() + Vector3d(0.5)

                return WallPoint(center + face.vector3d * 0.5, face).project(attachment)
            }

            if (!surfaces.isOpen(support)) {
                return null
            }
        }

        return null
    }

    companion object {
        private const val REACH = 2
    }
}

class WallCablePlacement(
    private val level: Level,
    private val radius: Double,
    private val start: WallCableEnd,
    private val end: WallCableEnd
) : WallSurfaces, WallObstacleSource {
    private val ends = listOf(start, end)

    fun create(corners: List<WallPoint>): WallCable? {
        val candidates = start.findSurfaces(this).flatMap { first ->
            end.findSurfaces(this).mapNotNull { last ->
                WallCable.create(this, this, listOf(first) + corners + last, radius, start.attachment, end.attachment)
            }
        }

        return candidates.minByOrNull { it.arcLength }
    }

    override fun isSupport(position: BlockPos, face: Direction) = level.isLoaded(position) &&
        MultipartBlockEntity.isValidPartSubstrateBlock(level, position) && findEnd(position) == null

    override fun isOpen(position: BlockPos): Boolean {
        if (!level.isLoaded(position)) {
            return false
        }

        val state = level.getBlockState(position)

        return state.isAir || state.`is`(Blocks.WATER) || state.block is MultipartBlock || findEnd(position) != null
    }

    private fun findEnd(position: BlockPos) = level.getBlockEntity(position)?.resolveRepresentative()?.let { device ->
        ends.firstOrNull { it.gameObject === device }
    }

    override fun find(region: BoundingBox3d): List<WallObstacle> {
        val obstacles = ArrayList<WallObstacle>()

        BlockPos.betweenClosed(region.min.floorBlockPos(), region.max.floorBlockPos()).forEach { position ->
            val multipart = level.getBlockEntity(position) as? MultipartBlockEntity

            if (multipart == null) {
                val passage = findEnd(position)?.attachment

                level.getBlockState(position).getCollisionShape(level, position).toBoxList().mapTo(obstacles) {
                    WallObstacle(it.move(position).cast(), passage)
                }
            }
            else {
                multipart.parts.values.forEach { part ->
                    if (part is SpecContainerPart) {
                        part.specs.values.mapTo(obstacles) {
                            createObstacle(
                                it, BoundingBox3d.fromOrientedBoundingBox(it.placement.orientedBoundingBoxWorld)
                            )
                        }
                    }
                    else {
                        obstacles.add(createObstacle(part, part.worldBoundingBox.cast()))
                    }
                }
            }
        }

        GridCollisions.findCables(level, region).forEach { connection ->
            if (connection.cable is WallCable) {
                connection.cable.boxes.mapNotNullTo(obstacles) { box -> leaveTerminalsFree(connection.cable, box) }
            }
        }

        return obstacles
    }

    private fun createObstacle(gameObject: Any, box: BoundingBox3d) =
        WallObstacle(box, ends.firstOrNull { it.gameObject === gameObject }?.attachment)

    private fun leaveTerminalsFree(cable: WallCable, box: BoundingBox3d): WallObstacle? {
        var remaining = box

        for (end in ends) {
            val isShared = min(cable.a distanceTo end.attachment, cable.b distanceTo end.attachment) <
                radius + TOLERANCE

            if (isShared) {
                val space = Vector3d(max(SHARED_SPACE * radius, findHeight(end) + radius))

                remaining = cutOff(remaining, BoundingBox3d(end.attachment - space, end.attachment + space))
                    ?: return null
            }
        }

        return WallObstacle(remaining)
    }

    private fun findHeight(end: WallCableEnd) = end.findSurfaces(this)
        .minOfOrNull { it.position distanceTo end.attachment } ?: 0.0

    private fun cutOff(box: BoundingBox3d, space: BoundingBox3d): BoundingBox3d? {
        if (!(box intersectsWith space)) {
            return box
        }

        val size = box.size
        val axis = when (max(size.x, max(size.y, size.z))) {
            size.x -> Vector3d.unitX
            size.y -> Vector3d.unitY
            else -> Vector3d.unitZ
        }
        val width = size - axis * (size dot axis)
        val before = (space.min - box.min) dot axis
        val after = (box.max - space.max) dot axis

        return when {
            before <= 0.0 && after <= 0.0 -> null
            before <= 0.0 -> BoundingBox3d(box.max - width - axis * after, box.max)
            after <= 0.0 -> BoundingBox3d(box.min, box.min + width + axis * before)
            else -> box
        }
    }

    companion object {
        private const val SHARED_SPACE = 4.0
        private const val TOLERANCE = 1e-3
        private const val PIXELS = 16.0

        fun findCorner(level: Level, hit: BlockHitResult, radius: Double): WallPoint? {
            if (!MultipartBlockEntity.isValidPartSubstrateBlock(level, hit.blockPos)) {
                return null
            }

            val face = hit.direction
            val offset = hit.location.cast() - hit.blockPos.toVector3d()

            fun snap(value: Double, axis: Direction.Axis) = if (axis == face.axis) {
                value.roundToInt().toDouble()
            }
            else {
                val halfWidth = radius * PIXELS
                val shift = halfWidth - floor(halfWidth)

                ((value * PIXELS - shift).roundToInt() + shift).coerceIn(halfWidth, PIXELS - halfWidth) / PIXELS
            }

            return WallPoint(
                hit.blockPos.toVector3d() + Vector3d(
                    snap(offset.x, Direction.Axis.X), snap(offset.y, Direction.Axis.Y), snap(offset.z, Direction.Axis.Z)
                ),
                face
            )
        }
    }
}
