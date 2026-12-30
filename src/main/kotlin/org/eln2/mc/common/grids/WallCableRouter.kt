package org.eln2.mc.common.grids

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.extensions.vector3d
import org.eln2.mc.mathematics.floorBlockPos
import kotlin.math.abs
import kotlin.math.min

interface WallSurfaces {
    fun isSupport(position: BlockPos, face: Direction): Boolean
    fun isOpen(position: BlockPos): Boolean
}

data class WallPoint(val position: Vector3d, val face: Direction) {
    fun project(point: Vector3d) = WallPoint(
        point - face.vector3d * ((point - position) dot face.vector3d),
        face
    )
}

class WallLeg(val face: Direction, val heading: Direction, val start: Vector3d, val length: Double) {
    val end get() = start + heading.vector3d * length

    fun reversed() = WallLeg(face, heading.opposite, end, length)

    fun findSupportBlocks(): List<BlockPos> {
        val depth = face.vector3d * -INSET
        val margin = heading.vector3d * min(INSET, length / 2.0)

        return BlockPos.betweenClosed(
            (start + depth + margin).floorBlockPos(),
            (end + depth - margin).floorBlockPos()
        ).map { it.immutable() }
    }

    companion object {
        private const val INSET = 1e-3
    }
}

object WallCableRouter {
    const val MAX_LENGTH = 64.0
    const val MAX_DETOUR = 4.0
    private const val LEG_COST = 0.01
    private const val TERMINAL_LEG_COST = LEG_COST / (2.0 * MAX_LENGTH)
    private const val EPSILON = 1e-6
    private const val CELL_OFFSET = 1e-4

    fun route(
        surfaces: WallSurfaces, corners: List<WallPoint>, exit: WallLeg? = null, entry: WallLeg? = null
    ): List<WallLeg>? {
        val legs = ArrayList<WallLeg>()
        val points = listOfNotNull(exit?.let { WallPoint(it.end, it.face) }) +
            corners.drop(if (exit == null) 0 else 1).dropLast(if (entry == null) 0 else 1) +
            listOfNotNull(entry?.let { WallPoint(it.start, it.face) })

        exit?.let(legs::add)

        points.zipWithNext().forEachIndexed { index, (start, end) ->
            val next = entry.takeIf { index == points.lastIndex - 1 }
            val isLast = index > 0 && index == points.lastIndex - 1
            val connection = connect(surfaces, start, end, legs.lastOrNull(), next, index == 0, isLast) ?: return null

            if (!connection.all { append(legs, it) }) {
                return null
            }
        }

        if (entry != null && !append(legs, entry)) {
            return null
        }

        return legs.takeIf { it.sumOf(WallLeg::length) <= MAX_LENGTH }
    }

    private fun append(legs: MutableList<WallLeg>, leg: WallLeg): Boolean {
        val previous = legs.lastOrNull()

        if (previous == null || previous.face != leg.face || previous.heading.axis != leg.heading.axis) {
            return legs.add(leg)
        }

        if (previous.heading != leg.heading) {
            return false
        }

        legs[legs.lastIndex] = WallLeg(previous.face, previous.heading, previous.start, previous.length + leg.length)

        return true
    }

    private fun connect(
        surfaces: WallSurfaces, start: WallPoint, end: WallPoint, previous: WallLeg?, next: WallLeg?,
        startsAtTerminal: Boolean, endsAtTerminal: Boolean
    ): List<WallLeg>? {
        val offset = end.position - start.position
        val limit = min(MAX_LENGTH, abs(offset.x) + abs(offset.y) + abs(offset.z) + MAX_DETOUR)

        fun traceAll(point: WallPoint, forbidden: Direction?) = Direction.entries
            .filter { it.axis != point.face.axis && it != forbidden }
            .map { trace(surfaces, point, it, limit) }

        val forward = traceAll(start, previous?.takeIf { it.face == start.face }?.heading?.opposite)
        val backward = traceAll(end, next?.takeIf { it.face == end.face }?.heading)
        var bestCost = Double.POSITIVE_INFINITY
        var best: List<WallLeg>? = null

        for (first in forward) {
            var firstLength = 0.0

            for ((firstIndex, firstLeg) in first.withIndex()) {
                for (second in backward) {
                    var secondLength = 0.0

                    for ((secondIndex, secondLeg) in second.withIndex()) {
                        val crossing = findCrossing(firstLeg, secondLeg)

                        if (crossing != null) {
                            val firstPart = (crossing - firstLeg.start) dot firstLeg.heading.vector3d
                            val secondPart = (crossing - secondLeg.start) dot secondLeg.heading.vector3d
                            val length = firstLength + firstPart + secondLength + secondPart
                            val terminalLength = when {
                                startsAtTerminal -> if (firstIndex == 0) firstPart else first.first().length
                                endsAtTerminal -> if (secondIndex == 0) secondPart else second.first().length
                                else -> 0.0
                            }
                            val cost = length + LEG_COST * (firstIndex + secondIndex) +
                                TERMINAL_LEG_COST * terminalLength

                            if (length < limit + EPSILON && cost < bestCost - EPSILON) {
                                bestCost = cost
                                best = join(first, firstIndex, firstPart, second, secondIndex, secondPart)
                            }
                        }

                        secondLength += secondLeg.length
                    }
                }

                firstLength += firstLeg.length
            }
        }

        return best
    }

    private fun join(
        first: List<WallLeg>, firstIndex: Int, firstPart: Double,
        second: List<WallLeg>, secondIndex: Int, secondPart: Double
    ): List<WallLeg> {
        fun WallLeg.cut(length: Double) = WallLeg(face, heading, start, length)

        val legs = first.take(firstIndex) + first[firstIndex].cut(firstPart) +
            second[secondIndex].cut(secondPart).reversed() + second.take(secondIndex).reversed().map { it.reversed() }

        return legs.filter { it.length > EPSILON }
    }

    private fun findCrossing(first: WallLeg, second: WallLeg): Vector3d? {
        if (first.face != second.face || abs((first.start - second.start) dot first.face.vector3d) > EPSILON) {
            return null
        }

        fun WallLeg.contains(point: Vector3d): Boolean {
            val offset = point - start
            val progress = offset dot heading.vector3d

            return progress >= -EPSILON && progress <= length + EPSILON &&
                (offset - heading.vector3d * progress).norm < EPSILON
        }

        if (first.heading.axis == second.heading.axis) {
            if (first.heading == second.heading) {
                return null
            }

            return listOf(second.start, first.start, first.end).firstOrNull {
                first.contains(it) && second.contains(it)
            }
        }

        val crossing = first.start + first.heading.vector3d * ((second.start - first.start) dot first.heading.vector3d)

        return crossing.takeIf { first.contains(it) && second.contains(it) }
    }

    private fun trace(
        surfaces: WallSurfaces, point: WallPoint, heading: Direction, limit: Double
    ): List<WallLeg> {
        val legs = ArrayList<WallLeg>()
        var face = point.face
        var direction = heading
        var position = point.position
        var legStart = position
        var distance = 0.0
        var cell = (position + (face.vector3d + direction.vector3d) * CELL_OFFSET).floorBlockPos()

        fun finishLeg() {
            legs.add(WallLeg(face, direction, legStart, (position - legStart) dot direction.vector3d))
            legStart = position
        }

        while (distance < limit) {
            if (!surfaces.isOpen(cell) || !surfaces.isSupport(cell.relative(face.opposite), face)) {
                break
            }

            val step = distanceToBorder(cell, position, direction)

            position += direction.vector3d * step
            distance += step

            val next = cell.relative(direction)

            if (!surfaces.isOpen(next)) {
                finishLeg()

                val previousFace = face

                face = direction.opposite
                direction = previousFace
            }
            else if (surfaces.isSupport(next.relative(face.opposite), face)) {
                cell = next
            }
            else {
                finishLeg()
                cell = next.relative(face.opposite)

                val previousFace = face

                face = direction
                direction = previousFace.opposite
            }
        }

        if ((position - legStart) dot direction.vector3d > EPSILON) {
            finishLeg()
        }

        return legs
    }

    private fun distanceToBorder(cell: BlockPos, position: Vector3d, direction: Direction): Double {
        val center = Vector3d(cell.x + 0.5, cell.y + 0.5, cell.z + 0.5)

        return ((center - position) dot direction.vector3d) + 0.5
    }
}
