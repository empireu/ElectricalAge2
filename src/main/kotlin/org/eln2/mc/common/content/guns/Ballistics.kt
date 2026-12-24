package org.eln2.mc.common.content.guns

import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.smoothstep
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max

data class BallisticOptions(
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
    val breaksBlocks: Boolean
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

    fun stepsFor(dt: Double) = ceil(velocity.length() * dt / MAXIMUM_STEP).toInt().coerceAtLeast(1)

    fun advance(dt: Double) {
        val fall = GRAVITY * smoothstep((distance - !options.flatDistance) / DROP_TRANSITION) * dt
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

enum class ArmorMaterial(val steelFactor: Double, val ricochetAngle: Double, val impactKind: ImpactKind) {
    Steel(1.0, 72.0, ImpactKind.Metal),
    SheetMetal(0.8, 80.0, ImpactKind.Metal),
    Glass(0.35, 82.0, ImpactKind.Glass),
    Rubber(0.1, 91.0, ImpactKind.Rubber)
}

class ArmorPlate(val material: ArmorMaterial, val thickness: Quantity<Distance>, val normal: Vec3) {
    fun obliquity(direction: Vec3) = Math.toDegrees(acos((-direction.normalize().dot(normal)).coerceIn(0.0, 1.0)))

    fun effectiveThickness(direction: Vec3): Quantity<Distance> {
        val cosine = max(-direction.normalize().dot(normal), MINIMUM_COSINE)

        return Quantity(!thickness * material.steelFactor / cosine, METER)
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
