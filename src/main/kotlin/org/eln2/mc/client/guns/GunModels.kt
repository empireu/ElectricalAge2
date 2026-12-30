package org.eln2.mc.client.guns

import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.world.item.ItemStack
import org.ageseries.libage.mathematics.smoothstep
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.client.render.foundation.HandAnchor
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.GunAttachment
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Tools
import org.joml.Vector3f
import kotlin.math.min

private const val PIXEL = 1.0f / 16.0f

class AttachmentModel(
    val model: PartialModel,
    val sightLine: Vector3f = Vector3f(),
    val eyeRelief: Float = 0.3f,
    val lens: Vector3f = Vector3f(),
    val muzzleExtension: Float = 0.0f
)

enum class GunAction {
    Shot,
    Reload
}

/**
 * The time in which a part moves away and comes back, in seconds after a shot or as a share of the reload.
 * */
class GunPartMotion(val action: GunAction, val start: Double, val end: Double) {
    fun displacementAt(time: Double): Float {
        val progress = (time - start) / (end - start)

        return smoothstep(min(progress, 1.0 - progress) / RAMP).toFloat()
    }

    companion object {
        private const val RAMP = 0.3
    }
}

/**
 * A part of a gun that moves while it shoots or is reloaded.
 * @param turn Angle around the barrel in degrees.
 * */
class MovingGunPart(
    val model: PartialModel,
    val travel: Vector3f,
    val turn: Float,
    val motions: List<GunPartMotion>
)

data class ShotStyle(
    val slugColor: GlowColor,
    val flashColor: GlowColor,
    val flashSize: Float,
    val flashTime: Double,
    val leavesTracer: Boolean,
    val sparkCount: Int,
    val slugSize: Float = 1.0f,
    val burnsPowder: Boolean = false
)

/**
 * Where and when a gun throws out the case of a cartridge.
 * */
class CaseEjection(val position: Vector3f, val delay: Double)

class GunModel(
    val body: PartialModel,
    val lamps: List<PartialModel>,
    val muzzle: Vector3f,
    val rails: Pair<Vector3f, Vector3f>?,
    val mounts: Map<AttachmentSlot, Vector3f>,
    val hipPosition: Vector3f,
    val firstPersonScale: Float,
    val style: ShotStyle,
    val parts: List<MovingGunPart> = emptyList(),
    val ejection: CaseEjection? = null
) {
    /**
     * The time from a shot until its first moving part starts to move, in seconds.
     * */
    val cycleDelay = parts
        .flatMap { it.motions }
        .filter { it.action == GunAction.Shot }
        .minOfOrNull { it.start }
        ?: 0.0

    fun findMuzzle(stack: ItemStack): Vector3f {
        val attachment = GunAttachments.get(stack, AttachmentSlot.Muzzle).item as? GunAttachmentItem
            ?: return muzzle

        return Vector3f(muzzle).sub(0.0f, 0.0f, GunModels.of(attachment).muzzleExtension)
    }

    fun anchorPosition(stack: ItemStack, anchor: HandAnchor): Vector3f? = when (anchor) {
        HandAnchor.Muzzle -> Vector3f(findMuzzle(stack)).mul(PIXEL)
        HandAnchor.Light -> lightPosition(stack)
    }

    private fun lightPosition(stack: ItemStack) = GunModels.findLens(stack) { it.light != null }?.mul(PIXEL)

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
    private val POWDER_STYLE = ShotStyle(
        slugColor = GlowColor(1.0f, 0.72f, 0.38f),
        flashColor = GlowColor(1.0f, 0.62f, 0.25f),
        flashSize = 0.5f,
        flashTime = 0.05,
        leavesTracer = false,
        sparkCount = 12,
        slugSize = 0.45f,
        burnsPowder = true
    )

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
            ),
            Eln2Firearms.AUTOMATIC_RIFLE.get() to GunModel(
                body = FlwModels.AUTOMATIC_RIFLE,
                lamps = emptyList(),
                muzzle = Vector3f(8.0f, 8.4f, -10.0f),
                rails = null,
                mounts = mapOf(
                    AttachmentSlot.Sight to Vector3f(8.0f, 11.1f, 13.0f),
                    AttachmentSlot.Side to Vector3f(6.4f, 8.2f, 3.0f),
                    AttachmentSlot.Muzzle to Vector3f(8.0f, 8.4f, -10.0f)
                ),
                hipPosition = Vector3f(0.57f, -0.38f, -0.72f),
                firstPersonScale = 0.62f,
                style = POWDER_STYLE,
                parts = listOf(
                    MovingGunPart(
                        FlwModels.AUTOMATIC_RIFLE_BOLT,
                        travel = Vector3f(0.0f, 0.0f, 3.0f),
                        turn = 0.0f,
                        motions = listOf(
                            GunPartMotion(GunAction.Shot, 0.0, 0.08),
                            GunPartMotion(GunAction.Reload, 0.76, 0.9)
                        )
                    ),
                    MovingGunPart(
                        FlwModels.AUTOMATIC_RIFLE_MAGAZINE,
                        travel = Vector3f(0.0f, -12.0f, 1.0f),
                        turn = 0.0f,
                        motions = listOf(GunPartMotion(GunAction.Reload, 0.14, 0.66))
                    )
                ),
                ejection = CaseEjection(Vector3f(9.7f, 9.0f, 12.0f), 0.0)
            ),
            Eln2Firearms.SNIPER_RIFLE.get() to GunModel(
                body = FlwModels.SNIPER_RIFLE,
                lamps = emptyList(),
                muzzle = Vector3f(8.0f, 8.4f, -15.5f),
                rails = null,
                mounts = mapOf(
                    AttachmentSlot.Sight to Vector3f(8.0f, 10.7f, 11.0f),
                    AttachmentSlot.Side to Vector3f(6.4f, 7.0f, 1.0f),
                    AttachmentSlot.Muzzle to Vector3f(8.0f, 8.4f, -15.5f)
                ),
                hipPosition = Vector3f(0.57f, -0.38f, -0.72f),
                firstPersonScale = 0.62f,
                style = POWDER_STYLE.copy(flashSize = 0.75f),
                parts = listOf(
                    MovingGunPart(
                        FlwModels.SNIPER_RIFLE_BOLT,
                        travel = Vector3f(0.0f, 0.0f, 4.6f),
                        turn = -65.0f,
                        motions = listOf(
                            GunPartMotion(GunAction.Shot, 0.35, 1.1),
                            GunPartMotion(GunAction.Reload, 0.7, 0.94)
                        )
                    ),
                    MovingGunPart(
                        FlwModels.SNIPER_RIFLE_MAGAZINE,
                        travel = Vector3f(0.0f, -10.0f, 0.0f),
                        turn = 0.0f,
                        motions = listOf(GunPartMotion(GunAction.Reload, 0.12, 0.62))
                    )
                ),
                ejection = CaseEjection(Vector3f(9.7f, 9.0f, 9.0f), 0.55)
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
            ),
            Eln2Tools.RANGEFINDER.get() to AttachmentModel(FlwModels.RANGEFINDER),
            Eln2Firearms.SUPPRESSOR.get() to AttachmentModel(
                FlwModels.SUPPRESSOR,
                muzzleExtension = 8.0f
            )
        )
    }

    /**
     * Finds the lens of the first attachment that matches, in pixels of the gun model.
     * */
    fun findLens(stack: ItemStack, predicate: (GunAttachment) -> Boolean): Vector3f? {
        val gun = stack.item as? GunItem
            ?: return null

        return GunAttachments.all(stack).firstNotNullOfOrNull { (slot, attachment) ->
            val item = attachment.item as GunAttachmentItem
            val mount = of(gun).mounts[slot]

            if (mount != null && predicate(item.attachment)) {
                Vector3f(mount).add(of(item).lens)
            }
            else {
                null
            }
        }
    }

    fun of(gun: GunItem) = guns.getValue(gun)

    fun of(attachment: GunAttachmentItem) = attachments.getValue(attachment)
}
