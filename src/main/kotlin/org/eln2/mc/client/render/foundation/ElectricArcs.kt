package org.eln2.mc.client.render.foundation

import dev.engine_room.flywheel.api.instance.InstancerProvider
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.world.phys.Vec3
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.extensions.minus
import org.eln2.mc.extensions.plus
import org.eln2.mc.extensions.times
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.random.Random

/**
 * @param subdivisions How often every section between two points is halved into jagged pieces.
 * */
class ElectricArc(
    val points: List<Vec3>,
    val thickness: Double,
    val startTime: Long,
    val lifetime: Int,
    val subdivisions: Int = DEFAULT_SUBDIVISIONS
) {
    fun strength(gameTime: Long) = (1.0 - (gameTime - startTime).toDouble() / lifetime).coerceIn(0.0, 1.0)

    companion object {
        private const val DEFAULT_SUBDIVISIONS = 4
    }
}

class ElectricArcs {
    @Volatile
    var active = emptyList<ElectricArc>()
        private set

    fun add(arc: ElectricArc) {
        active = active.takeLast(MAX_ARCS - 1) + arc
    }

    fun removeExpired(gameTime: Long) {
        if (active.any { it.strength(gameTime) <= 0.0 }) {
            active = active.filter { it.strength(gameTime) > 0.0 }
        }
    }

    companion object {
        private const val MAX_ARCS = 32
    }
}

class ElectricArcRenderer(private val instancerProvider: InstancerProvider, private val origin: Vec3) {
    private val instances = ArrayList<TransformedInstance>()
    private var usedCount = 0
    private var poseTime = Long.MIN_VALUE

    fun pose(arcs: List<ElectricArc>, gameTime: Long) {
        if (gameTime == poseTime) {
            return
        }

        poseTime = gameTime

        val previousCount = usedCount

        usedCount = 0

        for (arc in arcs) {
            val strength = arc.strength(gameTime)

            if (strength > 0.0) {
                drawArc(arc, strength, Random(arc.startTime * 31 + gameTime + arc.points.hashCode()))
            }
        }

        for (index in usedCount until previousCount) {
            instances[index].setZeroTransform().setChanged()
        }
    }

    private fun drawArc(arc: ElectricArc, strength: Double, random: Random) {
        val thickness = arc.thickness * (0.3 + 0.7 * strength)

        for ((start, end) in arc.points.zipWithNext()) {
            val length = start.distanceTo(end)
            val path = createPath(start, end, length * ROUGHNESS, arc.subdivisions, random)

            drawPath(path, thickness)

            repeat((length * BRANCHES_PER_BLOCK).toInt().coerceAtMost(MAX_BRANCHES)) {
                val root = path[random.nextInt(1, path.size - 1)]
                val direction = (end - start) * random.nextDouble(0.1, 0.25) + randomOffset(random, length * 0.15)

                val branch = createPath(root, root + direction, length * ROUGHNESS * 0.3, arc.subdivisions, random)

                drawPath(branch, thickness * 0.45)
            }
        }
    }

    private fun createPath(
        start: Vec3,
        end: Vec3,
        roughness: Double,
        subdivisions: Int,
        random: Random
    ): List<Vec3> {
        var path = listOf(start, end)
        var offset = roughness

        repeat(subdivisions) {
            val refined = ArrayList<Vec3>(path.size * 2)

            for ((first, second) in path.zipWithNext()) {
                refined.add(first)
                refined.add((first + second) * 0.5 + randomOffset(random, offset))
            }

            refined.add(path.last())
            path = refined
            offset *= 0.5
        }

        return path
    }

    private fun randomOffset(random: Random, size: Double) = Vec3(
        (random.nextDouble() * 2.0 - 1.0) * size,
        (random.nextDouble() * 2.0 - 1.0) * size,
        (random.nextDouble() * 2.0 - 1.0) * size
    )

    private fun drawPath(path: List<Vec3>, thickness: Double) {
        for ((start, end) in path.zipWithNext()) {
            drawSegment(start, end, thickness * GLOW_THICKNESS, GLOW_COLOR)
            drawSegment(start, end, thickness, CORE_COLOR)
        }
    }

    private fun drawSegment(start: Vec3, end: Vec3, thickness: Double, color: Int) {
        val direction = (end - start).toVector3f()
        val length = direction.length()

        if (length < MIN_SEGMENT_LENGTH) {
            return
        }

        val base = (origin + start).toVector3f()

        nextInstance()
            .setIdentityTransform()
            .translate(base.x, base.y, base.z)
            .rotate(Quaternionf().rotationTo(UP, direction))
            .scale(thickness.toFloat(), length, thickness.toFloat())
            .translate(-0.5f, 0.0f, -0.5f)
            .colorArgb(color)
            .setChanged()
    }

    private fun nextInstance(): TransformedInstance {
        if (usedCount == instances.size) {
            instances.add(
                instancerProvider
                    .instancer(
                        InstanceTypes.TRANSFORMED,
                        PartialModelHelper.applyMaterial(FlwModels.ELECTRIC_ARC_SEGMENT, FlwMaterials.ELECTRIC_ARC)
                    )
                    .createInstance()
            )
        }

        return instances[usedCount++]
    }

    fun delete() {
        instances.forEach { it.delete() }
        instances.clear()
        usedCount = 0
    }

    companion object {
        private const val ROUGHNESS = 0.12
        private const val BRANCHES_PER_BLOCK = 0.5
        private const val MAX_BRANCHES = 4
        private const val GLOW_THICKNESS = 3.2
        private const val GLOW_COLOR = 0x60705CFF
        private const val CORE_COLOR = 0xFFE6E8FF.toInt()
        private const val MIN_SEGMENT_LENGTH = 1e-4f

        private val UP = Vector3f(0.0f, 1.0f, 0.0f)
    }
}
