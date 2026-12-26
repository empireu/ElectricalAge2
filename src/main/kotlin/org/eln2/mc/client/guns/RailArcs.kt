package org.eln2.mc.client.guns

import org.eln2.mc.ClientOnly
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.client.render.foundation.GlowPainter
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

@ClientOnly
object RailArcs {
    private const val FLICKER_TIME = 45L
    private const val RAIL_GAP = 2.1f
    private const val PATH_POINTS = 9
    private const val MAXIMUM_ARC_HEIGHT = 5.0
    private val VIOLET = GlowColor(0.62f, 0.3f, 1.0f)
    private val PALE = GlowColor(0.88f, 0.78f, 1.0f)

    fun draw(
        painter: GlowPainter,
        model: GunModel,
        progress: Float,
        scale: Float,
        view: (Float, Float, Float) -> Vector3f
    ) {
        val (breech, front) = model.rails ?: return
        val random = Random(ClientClock.milliseconds / FLICKER_TIME)
        val strength = 0.35f + 0.65f * progress
        val count = 3 + (9 * progress).toInt()

        repeat(count) {
            val reach = random.nextDouble().pow(1.0 + 2.5 * progress).toFloat()
            val start = breech.z + (front.z - breech.z) * reach
            val length = random.nextDouble(2.0, 7.0).toFloat() * (1.0f - 0.5f * progress)

            drawArc(painter, model, random, start, (start - length).coerceAtLeast(front.z), strength, scale, view)
        }

        val glow = progress.pow(2.5f)

        for (index in 0..6) {
            val z = breech.z + (front.z - breech.z) * index / 6.0f

            painter.glow(
                view(breech.x, breech.y, z), scale * (0.2f + 0.16f * progress), VIOLET,
                (0.1f + 0.3f * glow) * (0.8f + 0.2f * random.nextFloat())
            )
        }

        painter.glow(view(breech.x, breech.y, breech.z), scale * (0.1f + 0.45f * glow), VIOLET, 0.8f * glow)
        painter.glow(view(breech.x, breech.y, breech.z), scale * (0.04f + 0.2f * glow), PALE, glow)
    }

    private fun drawArc(
        painter: GlowPainter,
        model: GunModel,
        random: Random,
        startZ: Float,
        endZ: Float,
        strength: Float,
        scale: Float,
        view: (Float, Float, Float) -> Vector3f
    ) {
        val (breech, _) = model.rails ?: return

        val crossing = if (random.nextBoolean()) {
            1.0f
        }
        else {
            -1.0f
        }

        val height = random.nextDouble(0.4, MAXIMUM_ARC_HEIGHT).toFloat() * (0.5f + 0.5f * strength)
        var previous: Vector3f? = null

        for (index in 0..PATH_POINTS) {
            val fraction = index.toFloat() / PATH_POINTS
            val side = crossing * RAIL_GAP * (1.0f - 2.0f * fraction)
            val jitter = 0.7f

            val point = view(
                breech.x + side * 0.5f + jitter * (random.nextFloat() - 0.5f),
                breech.y + height * sin(PI.toFloat() * fraction) + jitter * 1.6f * (random.nextFloat() - 0.3f),
                startZ + (endZ - startZ) * fraction + jitter * (random.nextFloat() - 0.5f)
            )

            previous?.let {
                painter.beam(it, point, scale * 0.075f, scale * 0.075f, VIOLET, 0.7f * strength, 0.7f * strength)
                painter.beam(it, point, scale * 0.018f, scale * 0.018f, PALE, strength, strength)
            }

            previous = point
        }
    }

    fun drawAfterglow(
        painter: GlowPainter,
        model: GunModel,
        strength: Float,
        scale: Float,
        view: (Float, Float, Float) -> Vector3f
    ) {
        val (breech, front) = model.rails ?: return

        painter.beam(
            view(breech.x, breech.y, breech.z), view(front.x, front.y, front.z),
            scale * 0.14f, scale * 0.16f, VIOLET, 0.7f * strength, 0.9f * strength
        )
    }
}
