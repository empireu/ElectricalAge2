package org.eln2.mc.client.guns

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundSource
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.gunnerReference
import java.util.UUID

/**
 * Follows the gun of the [gunner]. The gun of the local player is heard without a direction.
 * */
@ClientOnly
abstract class HeldGunSound(protected val gunner: GunnerView, event: SoundEvent) :
    AbstractTickableSoundInstance(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom())
{
    init {
        if (gunner.isLocalPlayer) {
            relative = true
            attenuation = SoundInstance.Attenuation.NONE
        }
    }

    protected fun follow() {
        if (relative) {
            return
        }

        val position = gunner.eyePosition(1.0f)

        x = position.x
        y = position.y
        z = position.z
    }
}

@ClientOnly
fun createSoundAtListener(event: SoundEvent, pitch: Double) = SimpleSoundInstance(
    event.location, SoundSource.PLAYERS, 1.0f, pitch.toFloat(), SoundInstance.createUnseededRandom(),
    false, 0, SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true
)

@ClientOnly
fun createSoundAt(event: SoundEvent, position: Vec3, volume: Double, pitch: Double) = SimpleSoundInstance(
    event.location, SoundSource.PLAYERS, volume.toFloat(), pitch.toFloat(), SoundInstance.createUnseededRandom(),
    false, 0, SoundInstance.Attenuation.NONE, position.x, position.y, position.z, false
)

@ClientOnly
class GunActionSound(gunner: GunnerView, event: SoundEvent) : HeldGunSound(gunner, event) {
    init {
        follow()
    }

    override fun tick() {
        if (gunner.isGone) {
            stop()
            return
        }

        follow()
    }
}

@ClientOnly
class GunChargingSound(player: AbstractClientPlayer, event: SoundEvent) : HeldGunSound(CreatureView(player), event) {
    var charge = 0.0

    private var target = 0.0f

    init {
        looping = true
        delay = 0
        volume = 0.01f
        update()
    }

    fun setActive(isActive: Boolean) {
        target = if (isActive) {
            FULL_VOLUME
        }
        else {
            0.0f
        }
    }

    private fun update() {
        follow()
        pitch = (0.75 + 0.55 * charge).toFloat()
    }

    override fun tick() {
        volume = Mth.approach(volume, target, FADE_STEP)

        if (gunner.isGone || (volume <= 0.0f && target <= 0.0f)) {
            stop()
            return
        }

        update()
    }

    companion object {
        private const val FULL_VOLUME = 0.55f
        private const val FADE_STEP = 0.11f
    }
}

@ClientOnly
object GunChargingSounds {
    private const val CHARGING_TIMEOUT = 14

    private class Charging(val gun: ElectricGunItem, var energy: Double) {
        var ticksSinceIncrease = CHARGING_TIMEOUT
        var sound: GunChargingSound? = null
    }

    private val states = HashMap<UUID, Charging>()

    fun clear() = states.clear()

    fun isCharging(player: AbstractClientPlayer) =
        (states[player.uuid]?.ticksSinceIncrease ?: CHARGING_TIMEOUT) < CHARGING_TIMEOUT

    fun tick(level: ClientLevel) {
        val seen = HashSet<UUID>()

        for (player in level.players()) {
            val stack = player.mainHandItem
            val gun = stack.item as? ElectricGunItem ?: continue
            val energy = gun.getEnergy(stack)
            var state = states[player.uuid]

            seen.add(player.uuid)

            if (state?.gun !== gun) {
                state?.sound?.setActive(false)
                state = Charging(gun, energy)
                states[player.uuid] = state
            }

            update(player, state!!, energy)
        }

        states.entries.removeIf { (uuid, state) ->
            if (uuid !in seen) {
                state.sound?.setActive(false)
            }

            uuid !in seen
        }
    }

    private fun isDischarging(player: AbstractClientPlayer, gun: GunItem) =
        GunEffects.isSequenceRunning(player.gunnerReference) ||
            gun.options.sequenceTicks > 0 && player.cooldowns.isOnCooldown(gun)

    private fun update(player: AbstractClientPlayer, state: Charging, energy: Double) {
        if (energy > state.energy) {
            state.ticksSinceIncrease = 0
        }
        else {
            state.ticksSinceIncrease++
        }

        state.energy = energy

        val capacity = !state.gun.storeCapacity
        val isCharging = state.ticksSinceIncrease < CHARGING_TIMEOUT && energy < capacity * 0.999
        val isActive = isCharging && !isDischarging(player, state.gun)

        if (isActive && state.sound?.isStopped != false) {
            state.sound = GunChargingSound(player, state.gun.electric.chargingSound.get()).also {
                it.charge = energy / capacity
                Minecraft.getInstance().soundManager.queueTickingSound(it)
            }
        }

        state.sound?.setActive(isActive)
        state.sound?.charge = energy / capacity
    }
}
