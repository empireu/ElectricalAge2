package org.eln2.mc.client.guns

import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.world.item.ItemStack
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.client.render.foundation.HandAnchor
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.modules.Eln2Tools
import org.joml.Vector3f

private const val PIXEL = 1.0f / 16.0f

class AttachmentModel(
    val model: PartialModel,
    val sightLine: Vector3f = Vector3f(),
    val eyeRelief: Float = 0.3f,
    val lens: Vector3f = Vector3f()
)

data class ShotStyle(
    val slugColor: GlowColor,
    val flashColor: GlowColor,
    val flashSize: Float,
    val flashTime: Double,
    val leavesTracer: Boolean,
    val sparkCount: Int
)

class GunModel(
    val body: PartialModel,
    val lamps: List<PartialModel>,
    val muzzle: Vector3f,
    val rails: Pair<Vector3f, Vector3f>?,
    val mounts: Map<AttachmentSlot, Vector3f>,
    val hipPosition: Vector3f,
    val firstPersonScale: Float,
    val style: ShotStyle
) {
    fun anchorPosition(stack: ItemStack, anchor: HandAnchor): Vector3f? = when (anchor) {
        HandAnchor.Muzzle -> Vector3f(muzzle).mul(PIXEL)
        HandAnchor.Light -> lightPosition(stack)
    }

    fun lensPosition(slot: AttachmentSlot, attachment: ItemStack): Vector3f? {
        val item = attachment.item as? GunAttachmentItem ?: return null
        val mount = mounts[slot] ?: return null

        return Vector3f(mount).add(GunModels.of(item).lens).mul(PIXEL)
    }

    private fun lightPosition(stack: ItemStack): Vector3f? {
        val (slot, attachment) = GunAttachments.all(stack).entries.firstOrNull {
            (it.value.item as GunAttachmentItem).attachment.light != null
        } ?: return null

        return lensPosition(slot, attachment)
    }

    fun aimedPosition(stack: ItemStack): Vector3f {
        val sight = GunAttachments.get(stack, AttachmentSlot.Sight).item as? GunAttachmentItem
            ?: return hipPosition

        val model = GunModels.of(sight)

        val eye = Vector3f(mounts.getValue(AttachmentSlot.Sight))
            .add(model.sightLine)
            .mul(PIXEL)
            .sub(0.5f, 0.5f, 0.5f)
            .mul(firstPersonScale)

        return Vector3f(0.0f, 0.0f, -model.eyeRelief).sub(eye)
    }
}

@ClientOnly
object GunModels {
    private val guns by lazy {
        mapOf(
            Eln2Tools.COILGUN.get() to GunModel(
                body = FlwModels.COILGUN,
                lamps = FlwModels.COILGUN_LAMPS,
                muzzle = Vector3f(8.0f, 8.4f, -7.0f),
                rails = null,
                mounts = mapOf(
                    AttachmentSlot.Sight to Vector3f(8.0f, 11.1f, 13.0f),
                    AttachmentSlot.Side to Vector3f(6.0f, 8.4f, 8.0f)
                ),
                hipPosition = Vector3f(0.59f, -0.38f, -0.69f),
                firstPersonScale = 0.62f,
                style = ShotStyle(
                    slugColor = GlowColor(0.75f, 0.9f, 1.0f),
                    flashColor = GlowColor(0.35f, 0.75f, 1.0f),
                    flashSize = 0.35f,
                    flashTime = 0.09,
                    leavesTracer = false,
                    sparkCount = 14
                )
            ),
            Eln2Tools.RAILGUN.get() to GunModel(
                body = FlwModels.RAILGUN,
                lamps = FlwModels.RAILGUN_LAMPS,
                muzzle = Vector3f(8.0f, 8.4f, -15.0f),
                rails = Pair(Vector3f(8.0f, 8.4f, 12.0f), Vector3f(8.0f, 8.4f, -14.0f)),
                mounts = mapOf(
                    AttachmentSlot.Sight to Vector3f(8.0f, 12.9f, 15.0f),
                    AttachmentSlot.Side to Vector3f(5.2f, 8.4f, 9.0f)
                ),
                hipPosition = Vector3f(0.6f, -0.42f, -0.74f),
                firstPersonScale = 0.62f,
                style = ShotStyle(
                    slugColor = GlowColor(0.45f, 0.7f, 1.0f),
                    flashColor = GlowColor(0.62f, 0.3f, 1.0f),
                    flashSize = 1.5f,
                    flashTime = 0.28,
                    leavesTracer = true,
                    sparkCount = 110
                )
            )
        )
    }

    private val attachments by lazy {
        mapOf(
            Eln2Tools.IRON_SIGHTS.get() to AttachmentModel(
                FlwModels.IRON_SIGHTS,
                sightLine = Vector3f(0.0f, 1.2f, 3.0f),
                eyeRelief = 0.32f
            ),
            Eln2Tools.SCOPE.get() to AttachmentModel(
                FlwModels.SCOPE,
                sightLine = Vector3f(0.0f, 2.6f, 5.0f),
                eyeRelief = 0.16f
            ),
            Eln2Tools.GUN_FLASHLIGHT.get() to AttachmentModel(
                FlwModels.GUN_FLASHLIGHT,
                lens = Vector3f(-1.3f, 0.0f, -4.6f)
            ),
            Eln2Tools.LASER_SIGHT.get() to AttachmentModel(
                FlwModels.LASER_SIGHT,
                lens = Vector3f(-1.1f, 0.0f, -3.2f)
            )
        )
    }

    fun of(gun: GunItem) = guns.getValue(gun)

    fun of(attachment: GunAttachmentItem) = attachments.getValue(attachment)
}
