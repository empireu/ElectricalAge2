package org.eln2.mc.client.guns

import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.projectile.ProjectileUtil
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.guns.BallisticOptions
import org.eln2.mc.common.content.guns.FireControl
import org.eln2.mc.common.content.guns.GunAttachments
import kotlin.math.roundToInt

@ClientOnly
object Rangefinder {
    private const val AIM_THRESHOLD = 0.7
    private const val INTERVAL = 4
    private const val SEARCH_MARGIN = 1.0

    var isActive = false
        private set

    var distance: Double? = null
        private set

    fun update(player: LocalPlayer, aim: Double) {
        val options = GunAttachments.rangefinder(player.mainHandItem)

        if (options == null || aim < AIM_THRESHOLD) {
            clear()
            return
        }

        if (!isActive || player.tickCount % INTERVAL == 0) {
            distance = measure(player, !options.maximumDistance)
        }

        isActive = true
    }

    fun clear() {
        isActive = false
        distance = null
    }

    private fun measure(player: LocalPlayer, maximumDistance: Double): Double? {
        val start = player.eyePosition
        val reach = start.add(player.lookAngle.scale(maximumDistance))

        val block = player.level().clip(
            ClipContext(start, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)
        )

        val end = if (block.type == HitResult.Type.MISS) {
            reach
        }
        else {
            block.location
        }

        val entity = ProjectileUtil.getEntityHitResult(
            player, start, end, AABB(start, end).inflate(SEARCH_MARGIN),
            { it.isPickable && !it.isSpectator && it.rootVehicle !== player.rootVehicle },
            start.distanceToSqr(end)
        )

        if (entity != null) {
            return entity.location.distanceTo(start)
        }

        return if (block.type == HitResult.Type.MISS) {
            null
        }
        else {
            block.location.distanceTo(start)
        }
    }
}

class ScopeMark(val distance: Int, val elevation: Double, val isLabeled: Boolean)

@ClientOnly
object ScopeMarks {
    private const val INTERVAL = 100
    private const val SHORT_INTERVAL = 50
    private const val SHORT_RANGE = 400.0

    private var ballistics: BallisticOptions? = null
    private var marks = emptyList<ScopeMark>()

    fun of(ballistics: BallisticOptions): List<ScopeMark> {
        if (ballistics !== this.ballistics) {
            this.ballistics = ballistics
            marks = create(ballistics)
        }

        return marks
    }

    private fun create(ballistics: BallisticOptions): List<ScopeMark> {
        val maximumDistance = !ballistics.maximumDistance

        val interval = if (maximumDistance > SHORT_RANGE) {
            INTERVAL
        }
        else {
            SHORT_INTERVAL
        }

        return (interval..maximumDistance.roundToInt() step interval).map {
            ScopeMark(it, FireControl.findElevation(ballistics, it.toDouble()), it % (2 * interval) == 0)
        }
    }
}
