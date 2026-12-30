package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.smoothstep
import org.eln2.mc.MODID
import java.util.Locale
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

const val SPEED_OF_SOUND = 343.0

/**
 * @param isPyrophoric If the metal burns after it goes through armor.
 * */
data class BallisticOptions(
    val mass: Quantity<Mass>,
    val muzzleSpeed: Quantity<Velocity>,
    val speedVariation: Double,
    val drag: Double,
    val flatDistance: Quantity<Distance>,
    val maximumDistance: Quantity<Distance>,
    val damage: Double,
    val penetration: Quantity<Distance>,
    val maximumTargets: Int,
    val pierceFactor: Double,
    val knockback: Double,
    val breaksBlocks: Boolean,
    val gravityFactor: Double = 1.0,
    val isPyrophoric: Boolean = false
)

class BallisticFlight(
    val options: BallisticOptions,
    position: Vec3,
    velocity: Vec3,
    distance: Double = 0.0
) {
    var position = position
        private set

    var velocity = velocity
        private set

    var distance = distance
        private set

    val isSpent get() = distance >= !options.maximumDistance

    val energyFactor get() = velocity.lengthSqr() / (!options.muzzleSpeed * !options.muzzleSpeed)

    val energy get() = Quantity(0.5 * !options.mass * velocity.lengthSqr(), JOULE)

    fun stepsFor(dt: Double) = ceil(velocity.length() * dt / MAXIMUM_STEP).toInt().coerceAtLeast(1)

    fun advance(dt: Double) {
        val gravity = GRAVITY * options.gravityFactor
        val fall = gravity * smoothstep((distance - !options.flatDistance) / DROP_TRANSITION) * dt
        val start = position
        val remainingSpeed = exp(-options.drag * velocity.length() * dt)

        velocity = velocity.scale(remainingSpeed).add(0.0, -fall, 0.0)
        position = start.add(velocity.scale(dt))
        distance += position.distanceTo(start)
    }

    companion object {
        private const val GRAVITY = 9.81
        private const val DROP_TRANSITION = 12.0
        private const val MAXIMUM_STEP = 8.0
    }
}

/**
 * @param steelFactor Thickness of steel that is as strong as this material with a thickness of 1.
 * @param strengthPerHit The share of its strength that a plate keeps after a hit.
 * */
enum class ArmorMaterial(
    val steelFactor: Double,
    val ricochetAngle: Double,
    val impactKind: ImpactKind,
    val strengthPerHit: Double = 1.0
) {
    Steel(1.0, 72.0, ImpactKind.Metal),
    Iron(0.6, 76.0, ImpactKind.Metal),
    SheetMetal(0.8, 80.0, ImpactKind.Metal),
    Glass(0.35, 82.0, ImpactKind.Glass),
    Rubber(0.1, 91.0, ImpactKind.Rubber),
    Paper(0.05, 91.0, ImpactKind.Rubber),
    BoronCarbide(1.8, 88.0, ImpactKind.Glass, 0.65),
    SiliconCarbide(1.4, 88.0, ImpactKind.Glass, 0.75),
    Alumina(1.2, 88.0, ImpactKind.Glass, 0.6),
    Aluminium(0.4, 78.0, ImpactKind.Metal),
    Titanium(0.85, 73.0, ImpactKind.Metal);

    val isBrittle get() = strengthPerHit < 1.0

    fun strengthAfter(hits: Int) = strengthPerHit.pow(hits)
}

class ArmorPlate(
    val material: ArmorMaterial,
    val thickness: Quantity<Distance>,
    val normal: Vec3,
    val strength: Double = 1.0
) {
    fun obliquity(direction: Vec3) = Math.toDegrees(acos((-direction.normalize().dot(normal)).coerceIn(0.0, 1.0)))

    fun effectiveThickness(direction: Vec3): Quantity<Distance> {
        val cosine = max(-direction.normalize().dot(normal), MINIMUM_COSINE)

        return Quantity(!thickness * material.steelFactor * strength / cosine, METER)
    }

    fun deflects(direction: Vec3) = obliquity(direction) >= material.ricochetAngle

    fun deflect(direction: Vec3): Vec3 {
        val forward = direction.normalize()
        val inward = forward.dot(normal)

        return forward.subtract(normal.scale(inward * (1.0 + RESTITUTION))).normalize()
    }

    companion object {
        private const val MINIMUM_COSINE = 0.01
        private const val RESTITUTION = 0.35
    }
}

enum class StrikeOutcome(val color: ChatFormatting) {
    Pierced(ChatFormatting.GREEN),
    Deflected(ChatFormatting.GOLD),
    Stopped(ChatFormatting.RED);

    val translationKey get() = "ballistics.$MODID.${name.lowercase(Locale.ROOT)}"

    companion object {
        fun byIndex(index: Int) = entries.getOrElse(index) { Stopped }
    }
}

/**
 * What a projectile did to an armor plate.
 * @param damage Damage behind the plate if it is pierced, and to the plate otherwise.
 * @param angle Angle between the path and the normal of the plate, in degrees.
 * @param penetration Thickness of steel that the projectile goes through at its speed.
 * @param resistance Thickness of steel that is as strong as the plate at this angle.
 * */
class SurfaceStrike(
    val damage: Double,
    val outcome: StrikeOutcome,
    val speed: Quantity<Velocity>,
    val energy: Quantity<Energy>,
    val angle: Double,
    val penetration: Quantity<Distance>,
    val resistance: Quantity<Distance>
) {
    val isPierced get() = outcome == StrikeOutcome.Pierced

    val angleText get() = String.format(Locale.ROOT, "%.0f\u00b0", angle)

    fun describe(): Component = Component.translatable(outcome.translationKey).withStyle(outcome.color).append(
        Component.translatable(
            "ballistics.$MODID.report",
            speed.classify(), energy.classify(), angleText, millimeters(penetration), millimeters(resistance)
        ).withStyle(ChatFormatting.WHITE)
    )

    fun save() = CompoundTag().also {
        it.putDouble(DAMAGE, damage)
        it.putInt(OUTCOME, outcome.ordinal)
        it.putDouble(SPEED, !speed)
        it.putDouble(ENERGY, !energy)
        it.putDouble(ANGLE, angle)
        it.putDouble(PENETRATION, !penetration)
        it.putDouble(RESISTANCE, !resistance)
    }

    companion object {
        private const val DAMAGE = "damage"
        private const val OUTCOME = "outcome"
        private const val SPEED = "speed"
        private const val ENERGY = "energy"
        private const val ANGLE = "angle"
        private const val PENETRATION = "penetration"
        private const val RESISTANCE = "resistance"

        fun load(tag: CompoundTag) = SurfaceStrike(
            tag.getDouble(DAMAGE),
            StrikeOutcome.byIndex(tag.getInt(OUTCOME)),
            Quantity(tag.getDouble(SPEED), METER_PER_SECOND),
            Quantity(tag.getDouble(ENERGY), JOULE),
            tag.getDouble(ANGLE),
            Quantity(tag.getDouble(PENETRATION), METER),
            Quantity(tag.getDouble(RESISTANCE), METER)
        )
    }
}

fun millimeters(distance: Quantity<Distance>): String = String.format(Locale.ROOT, "%.1f mm", !distance * 1000.0)
