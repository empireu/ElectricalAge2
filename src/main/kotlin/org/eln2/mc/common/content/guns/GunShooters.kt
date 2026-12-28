package org.eln2.mc.common.content.guns

import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.Mth
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import java.util.UUID

/**
 * Keeps the pause between shots. The [clock] counts ticks.
 * */
class GunCadence(private val clock: () -> Int) {
    private var readyTime = 0

    /**
     * Allows a shot that comes a few ticks early because of an uneven connection. The mean rate stays the same.
     * */
    fun isReady(tolerance: Int = 0) = clock() >= readyTime - tolerance

    fun addShot(ticks: Int) {
        readyTime = max(readyTime, clock()) + ticks
    }
}

class ShooterTracker {
    val accuracy = GunAccuracyState()
    val cadence = GunCadence { ticks }
    var isReloading = false
    private var ticks = 0
    private var nextAlertTime = 0

    var aim = 0.0
        private set

    val velocity: Vec3
        get() {
            if (positions.size < 2) {
                return Vec3.ZERO
            }

            return positions.last().subtract(positions.first()).scale(1.0 / ((positions.size - 1) * TICK))
        }

    private var gun: GunItem? = null
    private val positions = ArrayDeque<Vec3>()
    private var yaw = 0.0f
    private var pitch = 0.0f

    fun update(player: Player) {
        val stack = player.mainHandItem
        val gun = stack.item as? GunItem

        ticks++

        if (gun !== this.gun) {
            this.gun = gun
            aim = 0.0
        }

        val previousPosition = positions.lastOrNull() ?: player.position()
        val turn = hypot(Mth.degreesDifference(yaw, player.yRot).toDouble(), (player.xRot - pitch).toDouble())

        trackPosition(player.position())
        yaw = player.yRot
        pitch = player.xRot

        if (gun == null) {
            return
        }

        val isAiming = player.isUsingItem && player.useItem.item === gun && !isReloading

        val step = if (isAiming) {
            TICK / !gun.options.aimTime
        }
        else {
            -TICK / !gun.options.aimTime
        }

        aim = (aim + step).coerceIn(0.0, 1.0)

        accuracy.update(
            gun.accuracyOptions(stack),
            ShooterMotion(
                speed = findSpeed(player, previousPosition),
                turnRate = min(abs(turn), MAXIMUM_TURN) / TICK,
                isAirborne = isAirborne(player),
                isCrouching = player.isCrouching,
                aim = aim,
                strain = 1.0 - (player.health / player.maxHealth).toDouble().coerceIn(0.0, 1.0)
            ),
            TICK
        )
    }

    /**
     * Limits how often the monsters around the player are searched.
     * */
    fun tryAlert(interval: Int): Boolean {
        if (ticks < nextAlertTime) {
            return false
        }

        nextAlertTime = ticks + interval

        return true
    }

    private fun trackPosition(position: Vec3) {
        val previousPosition = positions.lastOrNull()

        if (previousPosition != null && previousPosition.distanceTo(position) > TELEPORT_DISTANCE) {
            positions.clear()
        }

        positions.addLast(position)

        if (positions.size > MAXIMUM_POSITIONS) {
            positions.removeFirst()
        }
    }

    private fun findSpeed(player: Player, previousPosition: Vec3): Double {
        val speed = min(player.position().distanceTo(previousPosition) / TICK, MAXIMUM_SPEED)

        return if (player.isPassenger) {
            speed * PASSENGER_FACTOR
        }
        else {
            speed
        }
    }

    private fun isAirborne(player: Player) =
        !player.onGround() && !player.isPassenger && !player.isInWater && !player.abilities.flying

    companion object {
        private const val TICK = 0.05
        private const val MAXIMUM_SPEED = 8.0
        private const val MAXIMUM_TURN = 30.0
        private const val PASSENGER_FACTOR = 0.3
        private const val MAXIMUM_POSITIONS = 5
        private const val TELEPORT_DISTANCE = 5.0
    }
}

object GunShooters {
    private class Reload(val gun: FirearmItem, val slot: Int) {
        var ticks = 0
    }

    private class Shooter {
        val tracker = ShooterTracker()
        var sequenceGun: GunItem? = null
        var sequenceTicks = 0
        var reload: Reload? = null
    }

    private const val CADENCE_TOLERANCE = 4
    private const val SEQUENCE_TOLERANCE = 4
    private const val SEQUENCE_TIMEOUT = 40

    private val shooters = HashMap<UUID, Shooter>()

    fun trackerOf(player: ServerPlayer) = shooters.getOrPut(player.uuid) { Shooter() }.tracker

    fun clearAll() = shooters.clear()

    fun clearPlayer(uuid: UUID) {
        shooters.remove(uuid)
    }

    fun onPlayerTickEnd(player: ServerPlayer) {
        if (player.mainHandItem.item !is GunItem) {
            shooters.remove(player.uuid)?.let {
                stopSequence(player, it)
                stopReload(player, it)
            }

            return
        }

        val shooter = shooters.getOrPut(player.uuid) { Shooter() }

        shooter.tracker.update(player)
        updateReload(player, shooter)
        updateSequence(player, shooter)
    }

    private fun updateSequence(player: ServerPlayer, shooter: Shooter) {
        val gun = shooter.sequenceGun
            ?: return

        shooter.sequenceTicks++

        val isOverdue = shooter.sequenceTicks > gun.options.sequenceTicks + SEQUENCE_TIMEOUT

        if (player.mainHandItem.item !== gun || !player.isAlive || isOverdue) {
            stopSequence(player, shooter)
        }
    }

    private fun stopSequence(player: ServerPlayer, shooter: Shooter) {
        val gun = shooter.sequenceGun
            ?: return

        shooter.sequenceGun = null
        player.sendGunMessage(GunSequenceMessage(player.gunnerReference, gun, false))
    }

    private fun updateReload(player: ServerPlayer, shooter: Shooter) {
        val reload = shooter.reload
            ?: return

        val isHeld = player.mainHandItem.item === reload.gun && player.inventory.selected == reload.slot

        if (!isHeld || !player.isAlive) {
            stopReload(player, shooter)
            return
        }

        reload.ticks++

        if (reload.ticks >= reload.gun.firearm.reloadTicks) {
            reload.gun.reload(player, player.mainHandItem)
            stopReload(player, shooter)
        }
    }

    private fun stopReload(player: ServerPlayer, shooter: Shooter) {
        val reload = shooter.reload
            ?: return

        shooter.reload = null
        shooter.tracker.isReloading = false
        player.sendGunMessage(GunReloadMessage(player.gunnerReference, reload.gun, false))
    }

    fun beginReload(player: ServerPlayer): Boolean {
        val stack = player.mainHandItem

        val gun = stack.item as? FirearmItem
            ?: return false

        val shooter = shooters.getOrPut(player.uuid) { Shooter() }

        if (shooter.reload != null || player.isSpectator || !player.isAlive) {
            return false
        }

        if (!gun.canReload(player, stack)) {
            if (gun.countAmmunition(player, stack) == 0) {
                gun.refuse(player, ShotResult.OutOfAmmunition)
            }

            return false
        }

        shooter.reload = Reload(gun, player.inventory.selected)
        shooter.tracker.isReloading = true
        player.sendGunMessage(GunReloadMessage(player.gunnerReference, gun, true))

        return true
    }

    fun beginSequence(player: ServerPlayer): Boolean {
        val stack = player.mainHandItem

        val gun = stack.item as? GunItem
            ?: return false

        val shooter = shooters.getOrPut(player.uuid) { Shooter() }

        if (gun.options.sequenceTicks == 0 || shooter.sequenceGun != null) {
            return false
        }

        val readiness = gun.checkReadiness(player, stack)

        if (readiness != ShotResult.Fired) {
            gun.refuse(player, readiness)
            return false
        }

        shooter.sequenceGun = gun
        shooter.sequenceTicks = 0
        player.sendGunMessage(GunSequenceMessage(player.gunnerReference, gun, true))

        return true
    }

    fun fire(player: ServerPlayer, direction: Vec3, pulse: Double): ShotResult {
        val gun = player.mainHandItem.item as? GunItem
            ?: return ShotResult.NotReady

        val tracker = trackerOf(player)

        if (tracker.isReloading || !tracker.cadence.isReady(CADENCE_TOLERANCE)) {
            return ShotResult.NotReady
        }

        if (gun.options.sequenceTicks > 0) {
            val shooter = shooters[player.uuid]
            val isComplete = shooter?.sequenceGun === gun &&
                shooter.sequenceTicks >= gun.options.sequenceTicks - SEQUENCE_TOLERANCE

            if (!isComplete) {
                return ShotResult.NotReady
            }

            shooter!!.sequenceGun = null
        }

        val result = gun.shoot(player, direction, pulse)

        if (result == ShotResult.NeedsReload) {
            beginReload(player)
        }

        return result
    }
}
