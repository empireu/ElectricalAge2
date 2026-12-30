@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.stats.Stats
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.ThrowableItemProjectile
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Agriculture

class DynamiteItem : Item(Properties().stacksTo(16)) {
    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)

        pLevel.playSound(
            null,
            pPlayer.x,
            pPlayer.y,
            pPlayer.z,
            SoundEvents.TNT_PRIMED,
            SoundSource.PLAYERS,
            0.75f,
            1.2f
        )

        pLevel.playSound(
            null,
            pPlayer.x,
            pPlayer.y,
            pPlayer.z,
            SoundEvents.SNOWBALL_THROW,
            SoundSource.PLAYERS,
            0.5f,
            0.7f
        )

        if (!pLevel.isClientSide) {
            val projectile = DynamiteEntity(pLevel, pPlayer)
            projectile.item = stack.copyWithCount(1)
            projectile.shootFromRotation(pPlayer, pPlayer.xRot, pPlayer.yRot, 0.0f, THROW_SPEED, THROW_INACCURACY)
            pLevel.addFreshEntity(projectile)
        }

        pPlayer.awardStat(Stats.ITEM_USED.get(this))
        pPlayer.cooldowns.addCooldown(this, THROW_COOLDOWN_TICKS)

        if (!pPlayer.abilities.instabuild) {
            stack.shrink(1)
        }

        return InteractionResultHolder.sidedSuccess(stack, pLevel.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.dynamite.purpose").withStyle(ChatFormatting.GRAY))
    }

    companion object {
        private const val THROW_SPEED = 0.95f
        private const val THROW_INACCURACY = 1.5f
        private const val THROW_COOLDOWN_TICKS = 10
    }
}

class DynamiteEntity : ThrowableItemProjectile {
    constructor(entityType: EntityType<out DynamiteEntity>, level: Level) : super(entityType, level)

    constructor(level: Level, owner: LivingEntity) : super(Eln2Agriculture.DYNAMITE_ENTITY.get(), owner, level)

    constructor(level: Level, x: Double, y: Double, z: Double) : super(
        Eln2Agriculture.DYNAMITE_ENTITY.get(), x, y, z, level
    )

    var fuseTicks: Int
        get() = entityData.get(FUSE_DATA)
        set(value) {
            entityData.set(FUSE_DATA, value)
        }

    override fun defineSynchedData() {
        super.defineSynchedData()
        entityData.define(FUSE_DATA, DEFAULT_FUSE_TICKS)
    }

    override fun getDefaultItem(): Item = Eln2Agriculture.DYNAMITE.get()

    override fun getGravity(): Float = GRAVITY

    override fun tick() {
        super.tick()

        val remaining = fuseTicks - 1
        fuseTicks = remaining

        if (level().isClientSide) {
            level().addParticle(
                ParticleTypes.SMOKE,
                x,
                y + 0.15,
                z,
                (random.nextDouble() - 0.5) * 0.03,
                0.04,
                (random.nextDouble() - 0.5) * 0.03
            )

            if (remaining % 2 == 0) {
                level().addParticle(
                    ParticleTypes.FLAME,
                    x,
                    y + 0.16,
                    z,
                    (random.nextDouble() - 0.5) * 0.02,
                    0.02,
                    (random.nextDouble() - 0.5) * 0.02
                )
            }
        }
        else if (remaining <= 0) {
            detonate()
        }
    }

    override fun onHitBlock(pResult: BlockHitResult) {
        val normal = Vec3.atLowerCornerOf(pResult.direction.normal)
        val velocity = deltaMovement
        val dot = velocity.dot(normal)
        val reflected = velocity.subtract(normal.scale(2.0 * dot)).scale(BOUNCE_DAMPING)

        if (pResult.direction == Direction.UP && reflected.lengthSqr() < SETTLE_SPEED_SQR) {
            deltaMovement = Vec3.ZERO
            isNoGravity = true
        }
        else {
            deltaMovement = reflected
        }
    }

    override fun onHitEntity(pResult: EntityHitResult) {
        deltaMovement = deltaMovement.scale(-0.2)
    }

    private fun detonate() {
        if (isRemoved) {
            return
        }

        discard()
        level().explode(this, x, y, z, BLAST_RADIUS, false, Level.ExplosionInteraction.TNT)
    }

    override fun addAdditionalSaveData(pCompound: CompoundTag) {
        super.addAdditionalSaveData(pCompound)
        pCompound.putInt(FUSE_KEY, fuseTicks)
    }

    override fun readAdditionalSaveData(pCompound: CompoundTag) {
        super.readAdditionalSaveData(pCompound)

        if (pCompound.contains(FUSE_KEY)) {
            fuseTicks = pCompound.getInt(FUSE_KEY)
        }
    }

    companion object {
        const val DEFAULT_FUSE_TICKS = 45
        const val BLAST_RADIUS = 3.5f

        private const val GRAVITY = 0.045f
        private const val BOUNCE_DAMPING = 0.30
        private const val SETTLE_SPEED_SQR = 0.015
        private const val FUSE_KEY = "fuseTicks"

        private val FUSE_DATA: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(DynamiteEntity::class.java, EntityDataSerializers.INT)
    }
}
