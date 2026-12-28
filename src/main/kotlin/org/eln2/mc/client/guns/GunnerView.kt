package org.eln2.mc.client.guns

import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.foundation.HandAnchor
import org.eln2.mc.client.render.foundation.HandAnchors
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunMount
import org.eln2.mc.common.content.guns.GunnerReference
import org.eln2.mc.common.content.guns.gunnerReference
import org.joml.Vector3f
import kotlin.math.tan

/**
 * What the effects need to know about a gunner.
 * */
@ClientOnly
interface GunnerView {
    val reference: GunnerReference

    val isLocalPlayer: Boolean

    val isGone: Boolean

    val velocity: Vec3

    val gunStack: ItemStack

    fun eyePosition(partialTick: Float): Vec3

    fun viewVector(partialTick: Float): Vec3

    fun muzzlePosition(partialTick: Float): Vec3

    /**
     * Finds where a [point] of the gun model is in the world.
     * */
    fun findGunPoint(point: Vector3f, partialTick: Float): Vec3

    companion object {
        fun find(reference: GunnerReference): GunnerView? {
            val level = Minecraft.getInstance().level
                ?: return null

            return when (reference) {
                is GunnerReference.Creature ->
                    (level.getEntity(reference.entityId) as? LivingEntity)?.let { CreatureView(it) }

                is GunnerReference.Mount ->
                    (level.getBlockEntity(reference.position) as? GunMount)?.let { GunMountView(reference, it) }
            }
        }
    }
}

@ClientOnly
class CreatureView(val creature: LivingEntity) : GunnerView {
    override val reference = creature.gunnerReference

    override val isLocalPlayer = creature is LocalPlayer

    override val isGone get() = creature.isRemoved

    override val velocity: Vec3 get() = creature.deltaMovement

    override val gunStack: ItemStack get() = creature.mainHandItem

    override fun eyePosition(partialTick: Float): Vec3 = creature.getEyePosition(partialTick)

    override fun viewVector(partialTick: Float): Vec3 = creature.getViewVector(partialTick)

    override fun muzzlePosition(partialTick: Float): Vec3 {
        val scale = (tan(Math.toRadians(GunClient.fieldOfView) / 2.0) /
            tan(Math.toRadians(HAND_FIELD_OF_VIEW) / 2.0)).toFloat()

        val anchor = HandAnchors.cameraRelativePosition(creature, InteractionHand.MAIN_HAND, HandAnchor.Muzzle, scale)

        if (anchor != null) {
            return Minecraft.getInstance().gameRenderer.mainCamera.position
                .add(anchor.x.toDouble(), anchor.y.toDouble(), anchor.z.toDouble())
        }

        return eyePosition(partialTick)
            .add(viewVector(partialTick).scale(0.8))
            .add(0.0, -0.12, 0.0)
    }

    /**
     * Only follows the length of the gun, because the exact pose of the hand isn't known here.
     * */
    override fun findGunPoint(point: Vector3f, partialTick: Float): Vec3 {
        val muzzlePosition = muzzlePosition(partialTick)

        val gun = gunStack.item as? GunItem
            ?: return muzzlePosition

        val model = GunModels.of(gun)
        val distance = (point.z - model.findMuzzle(gunStack).z) / 16.0f * model.firstPersonScale

        return muzzlePosition.subtract(viewVector(partialTick).scale(distance.toDouble()))
    }

    companion object {
        private const val HAND_FIELD_OF_VIEW = 70.0
    }
}

@ClientOnly
class GunMountView(override val reference: GunnerReference.Mount, val mount: GunMount) : GunnerView {
    override val isLocalPlayer get() = false

    override val isGone get() = mount.isGone

    override val velocity: Vec3 get() = Vec3.ZERO

    override val gunStack get() = mount.gunStack

    override fun eyePosition(partialTick: Float) = mount.pivot

    override fun viewVector(partialTick: Float) = mount.findDirection(partialTick)

    override fun muzzlePosition(partialTick: Float): Vec3 {
        val gun = gunStack.item as? GunItem
            ?: return mount.pivot

        return findGunPoint(GunModels.of(gun).findMuzzle(gunStack), partialTick)
    }

    override fun findGunPoint(point: Vector3f, partialTick: Float): Vec3 {
        val forward = viewVector(partialTick)
        val right = forward.cross(Vec3(0.0, 1.0, 0.0)).normalize()
        val up = right.cross(forward)
        val offset = Vector3f(point).sub(GUN_PIVOT).mul(GUN_SCALE / 16.0f)

        return mount.pivot
            .add(forward.scale(-offset.z.toDouble()))
            .add(up.scale(offset.y.toDouble()))
            .add(right.scale(offset.x.toDouble()))
    }

    companion object {
        const val GUN_SCALE = 0.8f

        val GUN_PIVOT = Vector3f(8.0f, 7.4f, 8.0f)
    }
}
