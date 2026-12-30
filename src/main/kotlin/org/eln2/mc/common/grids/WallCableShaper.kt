package org.eln2.mc.common.grids

import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.extensions.vector3d
import kotlin.math.max
import kotlin.math.min

class WallObstacle(val box: BoundingBox3d, val passage: Vector3d? = null)

fun interface WallObstacleSource {
    fun find(region: BoundingBox3d): List<WallObstacle>
}

class WallCableShaper(
    private val legs: List<WallLeg>,
    private val radius: Double,
    private val obstacles: WallObstacleSource,
    private val start: Vector3d,
    private val end: Vector3d
) {
    private class Step(val start: Double, val end: Double, val height: Double)

    private class Range(val start: Double, val end: Double, val low: Double, val high: Double, val passage: Double?)

    private val diameter = 2.0 * radius
    private val profiles = arrayOfNulls<List<Step>>(legs.size)

    fun shape(): List<Vector3d>? {
        if (legs.isEmpty() || legs.zipWithNext().any { (first, second) -> !isContinuous(first, second) }) {
            return null
        }

        repeat(MAX_PASSES) {
            var hasChanged = false

            for (index in legs.indices) {
                val profile = findProfile(index) ?: return null

                hasChanged = hasChanged || !isSame(profiles[index], profile)
                profiles[index] = profile
            }

            if (!hasChanged) {
                return createVertices()
            }
        }

        return null
    }

    private fun isContinuous(first: WallLeg, second: WallLeg) = if (first.face == second.face) {
        first.heading.axis != second.heading.axis
    }
    else {
        second.heading == first.face && second.face == first.heading.opposite ||
            second.heading == first.face.opposite && second.face == first.heading
    }

    private fun isSame(first: List<Step>?, second: List<Step>) = first != null && first.size == second.size &&
        first.zip(second).all { (a, b) -> a.start == b.start && a.end == b.end && a.height == b.height }

    private fun heightOf(leg: WallLeg, point: Vector3d) = (point - leg.start) dot leg.face.vector3d

    private fun liftOffSurface(leg: WallLeg, point: Vector3d) =
        point + leg.face.vector3d * max(0.0, radius - heightOf(leg, point))

    private fun heightAtEnd(index: Int) = profiles[index]?.last()?.height?.takeIf { it.isFinite() } ?: 0.0

    private fun heightAtStart(index: Int) = profiles[index]?.first()?.height?.takeIf { it.isFinite() } ?: 0.0

    private fun edgeOffset(first: WallLeg, second: WallLeg, height: Double) = if (first.face == second.face) {
        0.0
    }
    else if (second.heading == first.face) {
        radius + height
    }
    else {
        -radius - height
    }

    private fun findProfile(index: Int): List<Step>? {
        val leg = legs[index]
        val previous = legs.getOrNull(index - 1)
        val next = legs.getOrNull(index + 1)
        val start = previous?.let { edgeOffset(it, leg, heightAtEnd(index - 1)) } ?: 0.0
        val end = leg.length - (next?.let { edgeOffset(leg, it, heightAtStart(index + 1)) } ?: 0.0)

        if (end - start < -TOLERANCE) {
            return null
        }

        val ranges = findRanges(leg, start, end)
        val borders = (ranges.flatMap { listOf(it.start, it.end) } + start + end)
            .filter { it in start..end }
            .distinct()
            .sorted()

        val steps = if (borders.size < 2) {
            mutableListOf(Step(start, end, raise(ranges, start, 0.0)))
        }
        else {
            borders.zipWithNext { from, to -> Step(from, to, raise(ranges, (from + to) / 2.0, 0.0)) }.toMutableList()
        }

        fun raiseStep(stepIndex: Int, height: Double) {
            val step = steps[stepIndex]

            if (step.height < height) {
                steps[stepIndex] = Step(step.start, step.end, raise(ranges, (step.start + step.end) / 2.0, height))
            }
        }

        if (previous?.face == leg.face) {
            raiseStep(0, heightAtEnd(index - 1))
        }

        if (next?.face == leg.face) {
            raiseStep(steps.lastIndex, heightAtStart(index + 1))
        }

        for (stepIndex in 1 until steps.lastIndex) {
            val step = steps[stepIndex]

            if (step.end - step.start < SHORTEST_DIP * diameter) {
                raiseStep(stepIndex, min(steps[stepIndex - 1].height, steps[stepIndex + 1].height))
            }
        }

        return mergeSteps(steps)
    }

    private fun mergeSteps(steps: List<Step>): List<Step> {
        val merged = ArrayList<Step>()

        for (step in steps) {
            val last = merged.lastOrNull()

            if (last != null && last.height == step.height) {
                merged[merged.lastIndex] = Step(last.start, step.end, step.height)
            }
            else {
                merged.add(step)
            }
        }

        return merged
    }

    private fun raise(ranges: List<Range>, position: Double, lowest: Double): Double {
        val active = ranges.filter { position > it.start && position < it.end }
        val passage = active.mapNotNull { it.passage }.maxOrNull() ?: 0.0
        val limit = max(MAX_JUMP, passage) + TOLERANCE
        var height = max(lowest, passage)

        while (true) {
            val hit = active.firstOrNull {
                it.passage == null && it.low < height + diameter - TOLERANCE && it.high > height + TOLERANCE
            } ?: return height

            height = hit.high

            if (height > limit) {
                return Double.POSITIVE_INFINITY
            }
        }
    }

    private fun findRanges(leg: WallLeg, start: Double, end: Double): List<Range> {
        val side = leg.heading.vector3d cross leg.face.vector3d
        val margin = radius + CLEARANCE
        val first = leg.start + leg.heading.vector3d * (start - margin) - side * radius
        val second = leg.start + leg.heading.vector3d * (end + margin) + side * radius +
            leg.face.vector3d * (max(MAX_JUMP, max(heightOf(leg, this.start), heightOf(leg, this.end))) + diameter)

        val isAtTerminal = leg === legs.first() || leg === legs.last()

        return obstacles.find(BoundingBox3d(first, first) including second).mapNotNull { obstacle ->
            val near = obstacle.box.min - leg.start
            val far = obstacle.box.max - leg.start
            val sideNear = near dot side
            val sideFar = far dot side

            if (min(sideNear, sideFar) > radius - TOLERANCE || max(sideNear, sideFar) < -radius + TOLERANCE) {
                return@mapNotNull null
            }

            val alongNear = near dot leg.heading.vector3d
            val alongFar = far dot leg.heading.vector3d
            val beginning = min(alongNear, alongFar)
            val ending = max(alongNear, alongFar)
            val turnsInside = 0.0 in beginning..ending || leg.length in beginning..ending
            val heightNear = near dot leg.face.vector3d
            val heightFar = far dot leg.face.vector3d

            Range(
                beginning - margin, ending + margin,
                min(heightNear, heightFar), max(heightNear, heightFar),
                obstacle.passage?.takeIf { isAtTerminal || turnsInside }?.let { max(0.0, heightOf(leg, it) - radius) }
            ).takeIf {
                it.high > TOLERANCE && it.start < end - CLEARANCE - TOLERANCE && it.end > start + CLEARANCE + TOLERANCE
            }
        }
    }

    private fun createVertices(): List<Vector3d>? {
        val vertices = ArrayList<Vector3d>()

        fun add(vertex: Vector3d) {
            if (vertices.isNotEmpty() && vertices.last() distanceTo vertex < TOLERANCE) {
                return
            }

            if (vertices.size >= 2) {
                val before = vertices.last() - vertices[vertices.lastIndex - 1]
                val after = vertex - vertices.last()

                if ((before cross after).norm < TOLERANCE * TOLERANCE && (before dot after) > 0.0) {
                    vertices.removeLast()
                }
            }

            vertices.add(vertex)
        }

        legs.forEachIndexed { index, leg ->
            fun pointAt(position: Double, height: Double) =
                leg.start + leg.heading.vector3d * position + leg.face.vector3d * height

            if (index == 0) {
                add(liftOffSurface(leg, start))
            }

            for (step in profiles[index]!!) {
                if (!step.height.isFinite()) {
                    return null
                }

                add(pointAt(step.start, step.height + radius))
                add(pointAt(step.end, step.height + radius))
            }

            if (index == legs.lastIndex) {
                add(liftOffSurface(leg, end))
            }
        }

        return vertices
    }

    companion object {
        const val MAX_JUMP = 0.5
        private const val CLEARANCE = 0.25 / 16.0
        private const val SHORTEST_DIP = 2.0
        private const val TOLERANCE = 1e-5
        private const val MAX_PASSES = 16
    }
}
