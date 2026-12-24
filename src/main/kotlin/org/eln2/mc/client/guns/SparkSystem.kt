package org.eln2.mc.client.guns

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.Direction
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.client.render.foundation.GlowPainter
import org.joml.Vector3f
import kotlin.math.pow
import kotlin.random.Random

@ClientOnly
class SparkSystem {
    private class Spark(
        var position: Vec3,
        var velocity: Vec3,
        val lifetime: Int,
        val width: Float,
        val color: GlowColor
    ) {
        var previousPosition: Vec3 = position
        var age = 0
    }

    private val sparks = ArrayList<Spark>()

    val isEmpty get() = sparks.isEmpty()

    fun clear() = sparks.clear()

    fun burst(position: Vec3, normal: Vec3, count: Int, speed: Double, color: GlowColor, isHeavy: Boolean) {
        val origin = position.add(normal.scale(0.04))

        repeat(count) {
            if (sparks.size >= MAXIMUM_SPARKS) {
                return
            }

            var direction = Vec3(
                Random.nextDouble(-1.0, 1.0), Random.nextDouble(-1.0, 1.0), Random.nextDouble(-1.0, 1.0)
            )

            if (direction.dot(normal) < 0.0) {
                direction = direction.reverse()
            }

            val velocity = direction.normalize()
                .add(normal.scale(0.7))
                .scale(speed * Random.nextDouble().pow(1.4) + 0.5)

            val lifetime = if (isHeavy) {
                Random.nextInt(8, 34)
            }
            else {
                Random.nextInt(4, 14)
            }

            sparks.add(Spark(origin, velocity, lifetime, Random.nextDouble(0.012, 0.028).toFloat(), color))
        }
    }

    fun tick(level: ClientLevel) {
        sparks.removeIf { ++it.age >= it.lifetime }

        for (spark in sparks) {
            spark.previousPosition = spark.position
            spark.velocity = spark.velocity.scale(DRAG).add(0.0, -GRAVITY * TICK, 0.0)

            val target = spark.position.add(spark.velocity.scale(TICK))

            val hit = level.clip(
                ClipContext(
                    spark.position, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    Minecraft.getInstance().player ?: return
                )
            )

            if (hit.type == HitResult.Type.MISS) {
                spark.position = target
                continue
            }

            spark.position = hit.location.add(Vec3.atLowerCornerOf(hit.direction.normal).scale(0.01))

            spark.velocity = when (hit.direction.axis) {
                Direction.Axis.X -> spark.velocity.multiply(-BOUNCE, FRICTION, FRICTION)
                Direction.Axis.Y -> spark.velocity.multiply(FRICTION, -BOUNCE, FRICTION)
                else -> spark.velocity.multiply(FRICTION, FRICTION, -BOUNCE)
            }
        }
    }

    fun draw(painter: GlowPainter, partialTick: Double, view: (Vec3) -> Vector3f) {
        for (spark in sparks) {
            val heat = 1.0f - ((spark.age + partialTick) / spark.lifetime).toFloat().coerceIn(0.0f, 1.0f)
            val head = spark.previousPosition.lerp(spark.position, partialTick)
            val tail = head.subtract(spark.velocity.scale(STREAK_TIME))
            val color = COOLING.mix(spark.color, heat)
            val alpha = heat.pow(0.6f)

            painter.beam(view(tail), view(head), spark.width * 0.4f, spark.width * 1.8f, color, 0.0f, alpha)
            painter.glow(view(head), spark.width * 3.0f, color, 0.5f * alpha)
        }
    }

    companion object {
        private const val MAXIMUM_SPARKS = 900
        private const val TICK = 0.05
        private const val GRAVITY = 14.0
        private const val DRAG = 0.93
        private const val BOUNCE = 0.35
        private const val FRICTION = 0.6
        private const val STREAK_TIME = 0.035
        private val COOLING = GlowColor(0.95f, 0.28f, 0.05f)
    }
}
