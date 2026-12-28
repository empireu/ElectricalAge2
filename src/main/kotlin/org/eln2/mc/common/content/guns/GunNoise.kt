package org.eln2.mc.common.content.guns

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.monster.Monster
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Monsters walk toward shots that they hear.
 * A suppressor hides the bang at the gun, but not the crack that a supersonic projectile makes along its path.
 * */
object GunNoise {
    private const val MONSTER_HEARING = 0.25
    private const val CRACK_DISTANCE = 16.0
    private const val CRACK_LENGTH = 64.0
    private const val ALERT_INTERVAL = 10
    private const val WALKING_SPEED = 1.0

    fun findHearingDistance(report: GunReport) = !report.range * MONSTER_HEARING

    fun alertMonsters(gunner: Gunner, shot: GunShot, velocity: Vec3) {
        if (!gunner.tryAlert(ALERT_INTERVAL)) {
            return
        }

        val level = gunner.level
        val start = gunner.origin

        alert(level, start, start, findHearingDistance(shot.report))

        if (velocity.length() > SPEED_OF_SOUND) {
            val end = start.add(velocity.normalize().scale(CRACK_LENGTH))

            alert(level, start, end, CRACK_DISTANCE)
        }
    }

    private fun alert(level: ServerLevel, start: Vec3, end: Vec3, distance: Double) {
        val monsters = level.getEntitiesOfClass(Monster::class.java, AABB(start, end).inflate(distance)) {
            it.isAlive && !it.isNoAi && it.target == null && it.navigation.isDone
        }

        for (monster in monsters) {
            val source = GunProjectiles.closestPoint(monster.eyePosition, start, end)

            if (monster.eyePosition.distanceTo(source) < distance) {
                monster.navigation.moveTo(source.x, source.y, source.z, WALKING_SPEED)
            }
        }
    }
}

class ProjectilePass(val position: Vec3, val distance: Double)

class ProjectilePassDetector {
    private var isApproaching = false
    private var isFinished = false

    fun advance(listener: Vec3, start: Vec3, end: Vec3, speed: Double): ProjectilePass? {
        val length = start.distanceTo(end)

        if (isFinished || length < SMALLEST_LENGTH) {
            return null
        }

        val direction = end.subtract(start).scale(1.0 / length)
        val closest = listener.subtract(start).dot(direction)
        val distance = start.add(direction.scale(closest)).distanceTo(listener)
        val source = closest - findShockWaveLead(distance, speed)

        if (source > length) {
            isApproaching = true

            return null
        }

        isFinished = true

        if (source < 0.0 && !isApproaching) {
            return null
        }

        return ProjectilePass(start.add(direction.scale(max(source, 0.0))), distance)
    }

    private fun findShockWaveLead(distance: Double, speed: Double): Double {
        val mach = speed / SPEED_OF_SOUND

        return if (mach > 1.0) {
            distance / sqrt(mach * mach - 1.0)
        }
        else {
            0.0
        }
    }

    companion object {
        private const val SMALLEST_LENGTH = 1e-6
    }
}
