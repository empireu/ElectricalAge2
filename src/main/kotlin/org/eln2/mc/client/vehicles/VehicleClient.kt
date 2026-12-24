package org.eln2.mc.client.vehicles

import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraftforge.client.event.InputEvent
import net.minecraftforge.client.event.ViewportEvent
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.vehicles.VehicleEntity

@ClientOnly
class VehicleEngineSound(private val vehicle: VehicleEntity) : AbstractTickableSoundInstance(
    vehicle.options.engineSound.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom()
) {
    init {
        looping = true
        delay = 0
        update()
    }

    override fun tick() {
        if (vehicle.isRemoved || !vehicle.isEngineRunning) {
            stop()
            return
        }

        update()
    }

    private fun update() {
        x = vehicle.x
        y = vehicle.y
        z = vehicle.z
        pitch = ((0.8 + 0.7 * vehicle.engineLoad) * vehicle.options.enginePitch).toFloat()
        volume = (0.35 + 0.25 * vehicle.engineLoad).toFloat()
    }
}

@ClientOnly
object VehicleClient {
    fun leanCamera(event: ViewportEvent.ComputeCameraAngles) {
        val vehicle = event.camera.entity.vehicle as? VehicleEntity
            ?: return

        if (event.camera.isDetached || !Minecraft.getInstance().options.bobView().get()) {
            return
        }

        val partialTick = event.partialTick.toFloat()
        val relativeYaw = Math.toRadians((event.yaw - vehicle.getViewYRot(partialTick)).toDouble())

        event.roll += Math.toDegrees(vehicle.poseAt(partialTick).viewRoll(relativeYaw)).toFloat()
    }

    fun onClick(event: InputEvent.InteractionKeyMappingTriggered) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val vehicle = player.vehicle as? VehicleEntity ?: return

        if (!event.isUseItem || vehicle.controllingPassenger !== player) {
            return
        }

        val stack = player.getItemInHand(InteractionHand.MAIN_HAND)

        if (stack.useDuration > 0 && stack.item !is GunItem) {
            return
        }

        event.isCanceled = true
        event.setSwingHand(false)
        minecraft.setScreen(DashboardScreen(vehicle))
    }
}
