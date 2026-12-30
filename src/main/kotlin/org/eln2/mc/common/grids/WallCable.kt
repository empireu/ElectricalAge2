package org.eln2.mc.common.grids

import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.world.level.ChunkPos
import org.ageseries.libage.data.MultiMap
import org.ageseries.libage.data.associateByMulti
import org.ageseries.libage.mathematics.ListSplineSegmentMap
import org.ageseries.libage.mathematics.LinearSplineSegment3d
import org.ageseries.libage.mathematics.Spline3d
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Cylinder3d
import org.ageseries.libage.mathematics.geometry.Line3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.extensions.forEachCompound
import org.eln2.mc.extensions.getListTag
import org.eln2.mc.extensions.getVector3d
import org.eln2.mc.extensions.putVector3d
import org.eln2.mc.mathematics.floorBlockPos
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

class WallCable(
    val vertices: List<Vector3d>,
    val supportBlocks: Set<BlockPos>,
    radius: Double
) : Cable3dA(vertices.first(), vertices.last(), SIDES, radius) {
    private class Run(val start: Vector3d, val end: Vector3d, val distance: Double) {
        val length = start distanceTo end
        val direction = (end - start) / length
    }

    private val runs: List<Run>

    val boxes: List<BoundingBox3d>

    override val arcLength: Double
    override val spline: Spline3d
    override val segments: List<Cylinder3d>
    override val blocks: HashSet<BlockPos>
    override val chunks: MultiMap<ChunkPos, BlockPos>

    init {
        require(vertices.size >= 2) { "A cable needs two ends" }

        var distance = 0.0

        runs = vertices.zipWithNext { start, end ->
            Run(start, end, distance).also { distance += it.length }
        }

        arcLength = distance
        spline = Spline3d(
            ListSplineSegmentMap(
                runs.map {
                    LinearSplineSegment3d(
                        it.distance / arcLength, (it.distance + it.length) / arcLength, it.start, it.end
                    )
                }
            )
        )
        segments = runs.map { Cylinder3d(Line3d.fromStartEnd(it.start, it.end), radius) }
        boxes = runs.map { run ->
            val margin = Vector3d(radius - TOLERANCE)

            (BoundingBox3d(run.start, run.start) including run.end).let {
                BoundingBox3d(it.min - margin, it.max + margin)
            }
        }
        blocks = boxes.flatMapTo(HashSet()) { box ->
            BlockPos.betweenClosed(box.min.floorBlockPos(), box.max.floorBlockPos()).map { it.immutable() }
        }
        chunks = blocks.associateByMulti { ChunkPos(it) }
    }

    private fun isFree(obstacles: WallObstacleSource) = boxes.none { box ->
        obstacles.find(box).any { it.passage == null && it.box intersectsWith box }
    }

    fun saveTo(tag: CompoundTag) {
        val list = ListTag()

        vertices.forEach { vertex ->
            list.add(CompoundTag().also { it.putVector3d(POSITION, vertex) })
        }

        tag.put(VERTICES, list)
        tag.putLongArray(SUPPORT_BLOCKS, supportBlocks.map { it.asLong() })
    }

    override fun mesh(): CableMesh3d {
        val quads = ArrayList<CableQuad3d>()

        runs.forEachIndexed { index, run ->
            meshRun(run, runs.getOrNull(index - 1)?.direction, runs.getOrNull(index + 1)?.direction, quads)
        }

        meshEnd(runs.first(), true, quads)
        meshEnd(runs.last(), false, quads)

        return CableMesh3d(quads)
    }

    private fun findCorners(direction: Vector3d): List<Vector3d> {
        val first = if (abs(direction.y) < 0.5) {
            Vector3d.unitY
        }
        else {
            Vector3d.unitX
        }
        val second = direction cross first
        val size = radius - TOLERANCE

        return listOf(first + second, second - first, -first - second, first - second).map { it * size }
    }

    private fun findBlockBorders(run: Run): List<Double> {
        val start = run.start dot run.direction
        val end = start + run.length
        val borders = (ceil(start).toInt()..floor(end).toInt())
            .map { it - start }
            .filter { it > radius && it < run.length - radius }

        return listOf(0.0) + borders + run.length
    }

    private fun meshRun(run: Run, previous: Vector3d?, next: Vector3d?, quads: MutableList<CableQuad3d>) {
        val corners = findCorners(run.direction)

        for ((from, to) in findBlockBorders(run).zipWithNext()) {
            val center = run.start + run.direction * ((from + to) / 2.0)
            val block = center.floorBlockPos()
            val blockStart = floor(center dot run.direction) - (run.start dot run.direction)

            for (side in corners.indices) {
                val first = corners[side]
                val second = corners[(side + 1) % corners.size]
                val normal = (first + second).normalized()

                fun vertex(corner: Vector3d, isEnd: Boolean, v: Double): CableVertex3d {
                    val along = if (isEnd) {
                        to - if (to == run.length && next != null) corner dot next else 0.0
                    }
                    else {
                        from - if (from == 0.0 && previous != null) corner dot previous else 0.0
                    }

                    return CableVertex3d(
                        run.start + corner + run.direction * along, normal, (along - blockStart).coerceIn(0.0, 1.0), v
                    )
                }

                quads.add(
                    CableQuad3d(
                        block,
                        listOf(
                            vertex(first, false, 0.0), vertex(second, false, diameter),
                            vertex(second, true, diameter), vertex(first, true, 0.0)
                        )
                    )
                )
            }
        }
    }

    private fun meshEnd(run: Run, isStart: Boolean, quads: MutableList<CableQuad3d>) {
        val corners = findCorners(run.direction)
        val position: Vector3d
        val normal: Vector3d
        val ordered: List<Vector3d>

        if (isStart) {
            position = run.start
            normal = -run.direction
            ordered = corners.reversed()
        }
        else {
            position = run.end
            normal = run.direction
            ordered = corners
        }

        quads.add(
            CableQuad3d(
                (position - normal * radius).floorBlockPos(),
                ordered.mapIndexed { index, corner ->
                    val u = if (index == 1 || index == 2) diameter else 0.0
                    val v = if (index >= 2) diameter else 0.0

                    CableVertex3d(position + corner, normal, u, v)
                }
            )
        )
    }

    private val diameter get() = 2.0 * radius

    override fun toString() = "wall cable of $arcLength m with ${vertices.size} vertices from $a to $b, radius=$radius"

    companion object {
        private const val SIDES = 4
        private const val TOLERANCE = 1e-3
        private const val VERTICES = "vertices"
        private const val POSITION = "position"
        private const val SUPPORT_BLOCKS = "supportBlocks"

        fun create(
            surfaces: WallSurfaces,
            obstacles: WallObstacleSource,
            corners: List<WallPoint>,
            radius: Double,
            start: Vector3d,
            end: Vector3d
        ): WallCable? {
            val legs = WallCableRouter.route(surfaces, corners) ?: return null
            val vertices = WallCableShaper(legs, radius, obstacles, start, end).shape() ?: return null

            return WallCable(vertices, legs.flatMapTo(HashSet()) { it.findSupportBlocks() }, radius)
                .takeIf { it.isFree(obstacles) }
        }

        fun load(tag: CompoundTag, radius: Double): WallCable {
            val vertices = ArrayList<Vector3d>()

            tag.getListTag(VERTICES).forEachCompound { vertices.add(it.getVector3d(POSITION)) }

            return WallCable(vertices, tag.getLongArray(SUPPORT_BLOCKS).mapTo(HashSet()) { BlockPos.of(it) }, radius)
        }
    }
}
