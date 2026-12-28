package org.eln2.mc.client.render

import net.minecraft.client.renderer.item.ItemProperties
import net.minecraft.core.BlockPos
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import org.eln2.mc.common.content.CompassNeedleState
import org.eln2.mc.common.content.MinersCompassItem
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.requireIsOnRenderThread
import org.eln2.mc.resource
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.atan2

object MinersCompassNeedle {
    private const val SEARCH_INTERVAL = 10
    private const val NORTH = -0.25
    private const val ACCELERATION = 0.1
    private const val DAMPING = 0.8

    private class Needle {
        var ore: BlockPos? = null
        var state = CompassNeedleState.North
        var rotation = 0.0
        private var velocity = 0.0
        private var lastTick = Long.MIN_VALUE
        private var nextSearchTick = Long.MIN_VALUE

        fun update(compass: MinersCompassItem, entity: Entity) {
            val level = entity.level()
            val tick = level.gameTime

            if (tick == lastTick) {
                return
            }

            if (tick >= nextSearchTick || tick < lastTick) {
                ore = compass.findOre(level, entity.eyePosition)
                nextSearchTick = tick + SEARCH_INTERVAL
            }

            lastTick = tick
            state = MinersCompassItem.getNeedleState(entity.eyePosition, ore)

            val difference = Mth.positiveModulo(findRotation(entity) - rotation + 0.5, 1.0) - 0.5
            velocity = (velocity + difference * ACCELERATION) * DAMPING
            rotation = Mth.positiveModulo(rotation + velocity, 1.0)
        }

        private fun findRotation(entity: Entity): Double {
            val direction = ore?.let {
                val offset = Vec3.atCenterOf(it).subtract(entity.position())
                atan2(offset.z, offset.x) / (2.0 * PI)
            } ?: NORTH

            return 0.75 - entity.visualRotationYInDegrees / 360.0 + direction
        }
    }

    private val needles = WeakHashMap<Entity, Needle>()

    fun register() {
        val compass = Eln2Tools.MINERS_COMPASS.get()

        fun findNeedle(entity: Entity?): Needle? {
            if (entity == null) {
                return null
            }

            requireIsOnRenderThread()

            return needles.getOrPut(entity) { Needle() }.also { it.update(compass, entity) }
        }

        ItemProperties.register(compass, resource("angle")) { stack, _, entity, _ ->
            findNeedle(entity ?: stack.entityRepresentation)?.rotation?.toFloat() ?: 0.0f
        }

        ItemProperties.register(compass, resource("needle")) { stack, _, entity, _ ->
            findNeedle(entity ?: stack.entityRepresentation)?.state?.ordinal?.toFloat() ?: 0.0f
        }
    }

    fun clear() = needles.clear()
}
