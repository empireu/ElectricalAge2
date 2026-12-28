package org.eln2.mc.common.content.guns

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.damagesource.DamageType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.entity.PartEntity
import net.minecraftforge.event.level.BlockEvent
import org.ageseries.libage.data.*
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.network.Networking
import org.eln2.mc.resource
import kotlin.math.max
import kotlin.random.Random
import kotlin.random.asJavaRandom

class SurfaceHit(val position: Vec3, val plate: ArmorPlate, val strike: (SurfaceStrike) -> Unit)

interface BallisticTarget {
    fun findSurfaces(start: Vec3, end: Vec3): List<SurfaceHit>
}

/**
 * Implemented by the block entities of blocks with an armor plate. Projectiles don't break these blocks.
 * */
interface ArmoredBlockEntity {
    /**
     * Finds the plate that was hit, or null if the hit missed the armor.
     * */
    fun findSurface(hit: BlockHitResult, shooter: ServerPlayer): SurfaceHit?
}

enum class ImpactKind {
    Block,
    Creature,
    Metal,
    Glass,
    Rubber
}

class GunProjectile(
    val id: Int,
    val shot: GunShot,
    val shooter: ServerPlayer,
    val level: ServerLevel,
    start: Vec3,
    velocity: Vec3
) {
    private val options = shot.ballistics
    private val struckEntities = HashSet<Entity>()
    private var flight = BallisticFlight(options, start, velocity)
    private var damageFactor = 1.0
    private var penetration = !options.penetration
    private var remainingTargets = options.maximumTargets
    private var lastStepTime = Long.MIN_VALUE

    var isFinished = false
        private set

    val position get() = flight.position

    private val damage get() = options.damage * damageFactor * flight.energyFactor

    fun step() {
        if (lastStepTime == level.gameTime) {
            return
        }

        lastStepTime = level.gameTime

        val steps = flight.stepsFor(TICK)

        repeat(steps) {
            if (!isFinished) {
                advance(TICK / steps)
            }
        }

        if (!isFinished && (flight.isSpent || flight.position.y < level.minBuildHeight - VOID_DEPTH)) {
            isFinished = true
        }
    }

    private fun advance(dt: Double) {
        val start = flight.position

        flight.advance(dt)

        if (!level.hasChunksAt(BlockPos.containing(start), BlockPos.containing(flight.position))) {
            isFinished = true
            return
        }

        val block = level.clip(
            ClipContext(start, flight.position, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter)
        )

        val end = if (block.type == HitResult.Type.MISS) {
            flight.position
        }
        else {
            block.location
        }

        for ((_, strike) in findStrikes(start, end)) {
            if (!strike()) {
                return
            }
        }

        if (block.type == HitResult.Type.BLOCK) {
            strikeBlock(block)
        }
    }

    private fun findStrikes(start: Vec3, end: Vec3): List<Pair<Double, () -> Boolean>> {
        val strikes = ArrayList<Pair<Double, () -> Boolean>>()
        val ballisticTargets = LinkedHashSet<BallisticTarget>()

        val candidates = level.getEntities(shooter, AABB(start, end).inflate(SEARCH_MARGIN)) {
            it.isAlive && !it.isSpectator && it.isPickable && it.rootVehicle !== shooter.rootVehicle
        }

        for (candidate in candidates) {
            val owner = (candidate as? PartEntity<*>)?.parent ?: candidate

            if (owner is BallisticTarget) {
                if (owner !== shooter.rootVehicle) {
                    ballisticTargets.add(owner)
                }

                continue
            }

            if (owner in struckEntities) {
                continue
            }

            val box = candidate.boundingBox.inflate(TARGET_MARGIN)

            val position = if (box.contains(start)) {
                start
            }
            else {
                box.clip(start, end).orElse(null) ?: continue
            }

            strikes.add(Pair(position.distanceToSqr(start)) { strikeEntity(candidate, owner, position) })
        }

        ballisticTargets.flatMap { it.findSurfaces(start, end) }.forEach { surface ->
            strikes.add(Pair(surface.position.distanceToSqr(start)) { strikeSurface(surface) })
        }

        strikes.sortBy { it.first }

        return strikes
    }

    private fun strikeEntity(entity: Entity, owner: Entity, position: Vec3): Boolean {
        if (!struckEntities.add(owner)) {
            return true
        }

        val direction = flight.velocity.normalize()
        val source = shot.gun.options.createDamageSource(level, shooter)

        if (entity is LivingEntity) {
            val surface = PlateCarrierItem.findSurface(entity, position, direction)
            val bluntDamage = damage * Eln2Tools.PLATE_CARRIER_OPTIONS.bluntFactor

            if (surface != null && !strikeSurface(surface)) {
                entity.hurt(source, bluntDamage.toFloat())
                return false
            }
        }

        entity.hurt(source, damage.toFloat())

        if (entity is LivingEntity) {
            entity.knockback(options.knockback, -direction.x, -direction.z)
        }

        remainingTargets--
        damageFactor *= options.pierceFactor

        val isStopped = remainingTargets <= 0

        impact(position, direction.reverse(), ImpactKind.Creature, null, isStopped)

        return !isStopped
    }

    private fun strikeSurface(surface: SurfaceHit): Boolean {
        val plate = surface.plate
        val direction = flight.velocity.normalize()
        val resistance = !plate.effectiveThickness(direction)
        val power = penetration * flight.energyFactor

        val outcome = when {
            power > resistance -> StrikeOutcome.Pierced
            plate.deflects(direction) -> StrikeOutcome.Deflected
            else -> StrikeOutcome.Stopped
        }

        surface.strike(
            SurfaceStrike(
                damage,
                outcome,
                Quantity(flight.velocity.length(), METER_PER_SECOND),
                flight.energy,
                plate.obliquity(direction),
                Quantity(power, METER),
                Quantity(resistance, METER)
            )
        )

        if (outcome == StrikeOutcome.Pierced) {
            penetration -= resistance / max(flight.energyFactor, MINIMUM_ENERGY_FACTOR)
            damageFactor *= 1.0 - resistance / power
            impact(surface.position, plate.normal, plate.material.impactKind, null, false)

            return true
        }

        if (outcome == StrikeOutcome.Stopped) {
            impact(surface.position, plate.normal, plate.material.impactKind, null, true)

            return false
        }

        val velocity = plate.deflect(direction).scale(flight.velocity.length() * RICOCHET_SPEED)

        flight = BallisticFlight(
            options,
            surface.position.add(plate.normal.scale(SURFACE_CLEARANCE)),
            velocity,
            flight.distance
        )

        impact(surface.position, plate.normal, plate.material.impactKind, null, false, velocity)

        return false
    }

    private fun strikeBlock(hit: BlockHitResult) {
        val armoredBlock = level.getBlockEntity(hit.blockPos) as? ArmoredBlockEntity
        val surface = armoredBlock?.findSurface(hit, shooter)

        if (surface != null) {
            if (strikeSurface(surface)) {
                leaveBlock(hit)
            }

            return
        }

        val state = level.getBlockState(hit.blockPos)
        val normal = Vec3.atLowerCornerOf(hit.direction.normal)

        impact(hit.location, normal, ImpactKind.Block, state, true)

        if (options.breaksBlocks && armoredBlock == null) {
            breakBlock(hit.blockPos, state)
        }
    }

    private fun leaveBlock(hit: BlockHitResult) {
        val direction = flight.velocity.normalize()
        val outside = hit.location.add(direction.scale(BLOCK_DIAGONAL))
        val exit = AABB(hit.blockPos).clip(outside, hit.location).orElse(hit.location)

        flight = BallisticFlight(
            options, exit.add(direction.scale(SURFACE_CLEARANCE)), flight.velocity, flight.distance
        )
    }

    private fun breakBlock(position: BlockPos, state: BlockState) {
        if (!canBreak(position, state)) {
            return
        }

        val event = BlockEvent.BreakEvent(level, position, state, shooter)

        if (!MinecraftForge.EVENT_BUS.post(event)) {
            level.destroyBlock(position, false, shooter)
        }
    }

    private fun canBreak(position: BlockPos, state: BlockState) =
        state.getDestroySpeed(level, position) >= 0.0f &&
            shooter.mayBuild() &&
            level.mayInteract(shooter, position) &&
            (!state.requiresCorrectToolForDrops() || PICKAXE.isCorrectToolForDrops(state))

    private fun impact(
        position: Vec3,
        normal: Vec3,
        kind: ImpactKind,
        state: BlockState?,
        isFinal: Boolean,
        velocity: Vec3? = null
    ) {
        if (isFinal) {
            isFinished = true
        }

        GunProjectiles.sendToWitnesses(
            level, position, position,
            GunImpactMessage(id, shot.gun, position, normal, kind, state, isFinal, velocity)
        )
    }

    companion object {
        const val TICK = 0.05
        private const val SEARCH_MARGIN = 4.0
        private const val TARGET_MARGIN = 0.1
        private const val VOID_DEPTH = 64
        private const val RICOCHET_SPEED = 0.6
        private const val SURFACE_CLEARANCE = 0.02
        private const val BLOCK_DIAGONAL = 2.0
        private const val MINIMUM_ENERGY_FACTOR = 0.05
        private val PICKAXE by lazy { ItemStack(Items.NETHERITE_PICKAXE) }
    }
}

object GunProjectiles {
    private const val WITNESS_DISTANCE = 160.0
    private const val MAXIMUM_PROJECTILES = 512

    private val projectiles = HashMap<ResourceKey<Level>, ArrayList<GunProjectile>>()
    private var nextId = 0

    fun launch(shooter: ServerPlayer, shot: GunShot, direction: Vec3): GunProjectile {
        val options = shot.ballistics
        val level = shooter.serverLevel()
        val variation = 1.0 + options.speedVariation * Random.asJavaRandom().nextGaussian().coerceIn(-2.5, 2.5)
        val velocity = direction.scale(!options.muzzleSpeed * variation).add(GunShooters.trackerOf(shooter).velocity)
        val projectile = GunProjectile(nextId++, shot, shooter, level, shooter.eyePosition, velocity)
        val end = shooter.eyePosition.add(velocity.normalize().scale(!options.maximumDistance))

        sendToWitnesses(
            level, shooter.eyePosition, end,
            GunShotMessage(shooter.id, projectile.id, shot, shooter.eyePosition, velocity)
        )

        GunNoise.alertMonsters(shooter, shot, velocity)
        projectile.step()

        if (!projectile.isFinished) {
            val active = projectiles.getOrPut(level.dimension()) { ArrayList() }

            if (active.size >= MAXIMUM_PROJECTILES) {
                active.removeAt(0)
            }

            active.add(projectile)
        }

        return projectile
    }

    fun onLevelTickEnd(level: ServerLevel) {
        val active = projectiles[level.dimension()]
            ?: return

        active.toList().forEach { it.step() }
        active.removeIf { it.isFinished }
    }

    fun clearAll() = projectiles.clear()

    fun sendToWitnesses(level: ServerLevel, start: Vec3, end: Vec3, message: Any) {
        for (player in level.players()) {
            if (distanceToPath(player.eyePosition, start, end) < WITNESS_DISTANCE) {
                Networking.send(message, player)
            }
        }
    }

    fun distanceToPath(point: Vec3, start: Vec3, end: Vec3) = point.distanceTo(closestPoint(point, start, end))

    fun closestPoint(point: Vec3, start: Vec3, end: Vec3): Vec3 {
        val path = end.subtract(start)
        val lengthSquared = path.lengthSqr()

        if (lengthSquared < 1e-9) {
            return start
        }

        val fraction = (point.subtract(start).dot(path) / lengthSquared).coerceIn(0.0, 1.0)

        return start.add(path.scale(fraction))
    }
}

object GunDamage {
    val SLUG: ResourceKey<DamageType> = ResourceKey.create(Registries.DAMAGE_TYPE, resource("slug"))
    val SABOT: ResourceKey<DamageType> = ResourceKey.create(Registries.DAMAGE_TYPE, resource("sabot"))
}

fun GunOptions.createDamageSource(level: ServerLevel, shooter: ServerPlayer) = DamageSource(
    level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(damageType), shooter
)
