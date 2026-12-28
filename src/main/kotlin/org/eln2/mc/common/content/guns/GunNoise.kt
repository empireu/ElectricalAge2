package org.eln2.mc.common.content.guns

import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.monster.Monster
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*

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

    fun alertMonsters(shooter: ServerPlayer, shot: GunShot, velocity: Vec3) {
        if (!GunShooters.trackerOf(shooter).tryAlert(ALERT_INTERVAL)) {
            return
        }

        val level = shooter.serverLevel()
        val start = shooter.eyePosition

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
