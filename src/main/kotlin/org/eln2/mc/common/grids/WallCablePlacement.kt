package org.eln2.mc.common.grids

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntity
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
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class WallCableEnd private constructor(
    val attachment: Vector3d,
    private val surface: WallPoint?,
    private val handle: GridTerminalHandle?
) {
    val gameObject = handle?.gameObject.let { (it as? BlockEntity)?.resolveRepresentative() ?: it }

    val mustExit get() = handle?.isPort == true

    constructor(handle: GridTerminalHandle) : this(
        handle.terminal.gridEndpointInfo.attachment,
        handle.mountingSurface?.project(handle.terminal.gridEndpointInfo.attachment),
        handle
    )

    constructor(point: WallPoint, radius: Double) : this(point.position + point.face.vector3d * radius, point, null)

    fun findExit(surface: WallPoint, radius: Double): WallLeg? {
        val terminal = handle?.terminal ?: return null
        val device = handle.deviceBox
        val side = if (handle.isPort) {
            CablePort.findSide(terminal.gridEndpointInfo.locator, terminal.terminalID)
                ?.takeIf { it.axis != surface.face.axis }
        }
        else {
            findNearestSide(device.center, device.size, surface.face.axis, attachment)
        }

        if (side == null) {
            return null
        }

        val distance = ((device.center - attachment) dot side.vector3d) + abs(device.size dot side.vector3d) / 2.0

        return WallLeg(surface.face, side, surface.position, distance + radius + EXIT_CLEARANCE)
    }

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
        private const val EXIT_CLEARANCE = 0.5 / 16.0
    }
}

class WallCablePlacement(
    private val level: Level,
    private val radius: Double,
    private val start: WallCableEnd,
    private val end: WallCableEnd
) : WallObstacleSource {
    private val ends = listOf(start, end)

    fun create(corners: List<WallPoint>): WallCable? {
        val surfaces = Surfaces(ends)
        val candidates = start.findSurfaces(surfaces).flatMap { first ->
            end.findSurfaces(surfaces).mapNotNull { last -> create(first, corners, last) }
        }

        return candidates.minByOrNull { it.arcLength }
    }

    private fun create(first: WallPoint, corners: List<WallPoint>, last: WallPoint): WallCable? {
        val exit = start.findExit(first, radius)
        val entry = end.findExit(last, radius)?.reversed()

        if (exit == null && start.mustExit || entry == null && end.mustExit) {
            return null
        }

        val points = listOf(first) + corners + last

        return create(points, exit, entry)
            ?: create(points, exit.takeIf { start.mustExit }, entry.takeIf { end.mustExit })
    }

    private fun create(points: List<WallPoint>, exit: WallLeg?, entry: WallLeg?): WallCable? {
        val surfaces = Surfaces(listOfNotNull(start.takeIf { exit == null }, end.takeIf { entry == null }))
        val outside = listOfNotNull(
            exit?.let { WallPoint(it.end, it.face) },
            entry?.let { WallPoint(it.start, it.face) }
        )

        if (!outside.all { isReachable(surfaces, it) }) {
            return null
        }

        val legs = WallCableRouter.route(surfaces, points, exit, entry) ?: return null

        return WallCable.create(this, legs, radius, start.attachment, end.attachment)
    }

    private fun isReachable(surfaces: WallSurfaces, point: WallPoint): Boolean {
        val block = (point.position + point.face.vector3d * TOLERANCE).floorBlockPos()

        return surfaces.isOpen(block) && surfaces.isSupport(block.relative(point.face.opposite), point.face)
    }

    private inner class Surfaces(private val passable: List<WallCableEnd>) : WallSurfaces {
        override fun isSupport(position: BlockPos, face: Direction) = level.isLoaded(position) &&
            MultipartBlockEntity.isValidPartSubstrateBlock(level, position) && findEnd(position) == null

        override fun isOpen(position: BlockPos): Boolean {
            if (!level.isLoaded(position)) {
                return false
            }

            val state = level.getBlockState(position)

            return state.isAir || state.`is`(Blocks.WATER) || state.block is MultipartBlock ||
                findEnd(position)?.let { it in passable } == true
        }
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

    private fun findHeight(end: WallCableEnd) = end.findSurfaces(Surfaces(ends))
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
