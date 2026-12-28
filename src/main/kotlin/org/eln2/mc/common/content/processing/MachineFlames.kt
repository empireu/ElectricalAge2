package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.client.Minecraft
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.joml.Quaternionf
import kotlin.math.sin

/**
 * Small flames of carbon monoxide that burn on top of a charge. The visual has to delete them.
 * @param positions The feet of the flames in the frame of the machine, in pixels.
 * */
@ClientOnly
class MachineFlames(ctx: VisualizationContext, positions: List<Vec3>, private val size: Double = 1.0) {
    private class Flame(val position: Vec3, val instance: TransformedInstance)

    private val burning = FramerateIndependentSmoother1d(SMOOTHING)

    private val flames = positions.map {
        Flame(it.scale(1.0 / 16.0), createEffect(ctx, FlwModels.MACHINE_FLAME, FlwMaterials.GLOWING))
    }

    fun pose(level: Level, isBurning: Boolean, toMachineFrame: (TransformedInstance) -> TransformedInstance) {
        burning.update(
            if (isBurning) {
                1.0
            }
            else {
                0.0
            }
        )

        val time = (level.gameTime % TIME_PERIOD + Minecraft.getInstance().partialTick) / 20.0

        flames.forEachIndexed { index, flame -> flame.pose(index, time, toMachineFrame) }
    }

    private fun Flame.pose(index: Int, time: Double, toMachineFrame: (TransformedInstance) -> TransformedInstance) {
        if (burning.value < MIN_FLAME) {
            instance.setZeroTransform().setChanged()

            return
        }

        val phase = time + 1.7 * index
        val flicker = 0.75 + 0.22 * sin(phase * 7.0) + 0.12 * sin(phase * 15.7 + index)
        val height = (size * burning.value * flicker).toFloat()
        val width = (size * burning.value * (0.8 + 0.2 * flicker)).toFloat()

        toMachineFrame(instance)
            .translate(position.x, position.y, position.z)
            .rotate(Quaternionf().rotationY((phase * TURN).toFloat()))
            .scale(width, height, width)
            .translate(-0.5, 0.0, -0.5)
            .setChanged()
    }

    fun delete() = flames.forEach { it.instance.delete() }

    companion object {
        private const val SMOOTHING = 0.6
        private const val TURN = 0.7
        private const val MIN_FLAME = 0.02
        private const val TIME_PERIOD = 24000L
    }
}
