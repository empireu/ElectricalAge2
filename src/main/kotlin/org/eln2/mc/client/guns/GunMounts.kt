package org.eln2.mc.client.guns

import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.dynamicLight.DynamicLightSource
import org.eln2.mc.common.content.guns.GunAimMessage
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunMount
import org.eln2.mc.common.content.guns.GunTurretBlockEntity
import org.eln2.mc.common.content.guns.GunnerReference

/**
 * Keeps the gun mounts near the player, for their lasers and lights.
 * */
@ClientOnly
object GunMounts {
    private class TrackedMount(val view: GunMountView) {
        var light: DynamicLightSource? = null
    }

    private val mounts = HashMap<BlockPos, TrackedMount>()

    val views get() = mounts.values.map { it.view }

    fun track(position: BlockPos, mount: GunMount) {
        if (mounts[position]?.view?.mount !== mount) {
            mounts.put(position, TrackedMount(GunMountView(GunnerReference.Mount(position), mount)))?.let { remove(it) }
        }
    }

    fun onAim(message: GunAimMessage) {
        val level = Minecraft.getInstance().level

        (level?.getBlockEntity(message.position) as? GunTurretBlockEntity)?.receiveAim(message)
    }

    fun tick() {
        mounts.values.removeIf {
            if (it.view.isGone) {
                remove(it)
            }

            it.view.isGone
        }

        mounts.values.forEach { updateLight(it) }
    }

    fun clear() {
        mounts.values.forEach { remove(it) }
        mounts.clear()
    }

    private fun remove(mount: TrackedMount) {
        mount.light?.let { DynamicLightManager.removeLightSource(it) }
        mount.light = null
    }

    private fun updateLight(mount: TrackedMount) {
        val light = GunAttachments.light(mount.view.gunStack)

        if (light == null) {
            remove(mount)
            return
        }

        if (mount.light == null) {
            mount.light = DynamicLightManager.createLightSource(
                poseUpdater = { findLightPose(mount.view, it) },
                color = light.color,
                intensity = light.nominalIntensity,
                range = light.nominalRange,
                halfAngleDeg = light.halfAngleDeg
            )
        }
    }

    private fun findLightPose(view: GunMountView, partialTick: Float): Pair<Vec3, Vec3> {
        val direction = view.viewVector(partialTick)
        val lens = GunModels.findLens(view.gunStack) { it.light != null }
        val position = lens?.let { view.findGunPoint(it, partialTick) } ?: view.muzzlePosition(partialTick)

        return Pair(position, direction)
    }
}
