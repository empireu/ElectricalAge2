package org.eln2.mc.common.fluids.foundation

import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.BlockTags
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.level.material.FlowingFluid
import net.minecraft.world.level.material.FluidState
import net.minecraftforge.fluids.ForgeFlowingFluid
import org.eln2.mc.client.render.foundation.LiquidParticles
import kotlin.math.min
import kotlin.math.sqrt

class LiquidSource(properties: Properties) : ForgeFlowingFluid.Source(properties) {
    override fun animateTick(level: Level, position: BlockPos, state: FluidState, random: RandomSource) {
        LiquidEffects.animate(level, position, state, random)
    }
}

class FlowingLiquid(properties: Properties) : ForgeFlowingFluid.Flowing(properties) {
    override fun animateTick(level: Level, position: BlockPos, state: FluidState, random: RandomSource) {
        LiquidEffects.animate(level, position, state, random)
    }
}

object LiquidEffects {
    private const val FLOW_SOUND_INTERVAL = 64
    private const val SPECK_INTERVAL = 10
    private const val DRIP_INTERVAL = 10
    private const val DRIP_OFFSET = 0.05
    private const val SPLASH_STRENGTH = 0.2
    private const val HORIZONTAL_SPLASH_WEIGHT = 0.2

    fun findLiquid(entity: Entity): BasicForgeFluidType? {
        if (!entity.isInFluidType) {
            return null
        }

        val type = entity.maxHeightFluidType as? BasicForgeFluidType
            ?: return null

        return if (type.isLighterThanAir) {
            null
        }
        else {
            type
        }
    }

    fun splashVolume(entity: Entity): Float {
        val velocity = entity.deltaMovement
        val horizontal = (velocity.x * velocity.x + velocity.z * velocity.z) * HORIZONTAL_SPLASH_WEIGHT

        return min(1.0, sqrt(horizontal + velocity.y * velocity.y) * SPLASH_STRENGTH).toFloat()
    }

    fun splash(entity: Entity, type: BasicForgeFluidType, sound: SoundEvent, volume: Float) {
        val level = entity.level()

        entity.playSound(sound, volume, type.soundPitch * level.random.triangle(1.0, 0.4).toFloat())

        if (level.isClientSide) {
            LiquidParticles.splash(entity, type)
        }

        entity.gameEvent(GameEvent.SPLASH)
    }

    fun animate(level: Level, position: BlockPos, state: FluidState, random: RandomSource) {
        val type = state.fluidType as? BasicForgeFluidType
            ?: return

        if (type.isLighterThanAir) {
            return
        }

        if (!state.isSource && !state.getValue(FlowingFluid.FALLING)) {
            if (random.nextInt(FLOW_SOUND_INTERVAL) == 0) {
                level.playLocalSound(
                    position.x + 0.5, position.y + 0.5, position.z + 0.5,
                    SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS,
                    random.nextFloat() * 0.25f + 0.75f,
                    (random.nextFloat() + 0.5f) * type.soundPitch,
                    false
                )
            }
        }
        else if (random.nextInt(SPECK_INTERVAL) == 0) {
            LiquidParticles.speck(
                type,
                position.x + random.nextDouble(),
                position.y + random.nextDouble(),
                position.z + random.nextDouble()
            )
        }

        if (random.nextInt(DRIP_INTERVAL) == 0) {
            drip(level, position.below(), type, random)
        }
    }

    private fun drip(level: Level, ceiling: BlockPos, type: BasicForgeFluidType, random: RandomSource) {
        val state = level.getBlockState(ceiling)

        if (!state.isCollisionShapeFullBlock(level, ceiling) || state.`is`(BlockTags.IMPERMEABLE)) {
            return
        }

        val below = ceiling.below()
        val stateBelow = level.getBlockState(below)

        if (!stateBelow.fluidState.isEmpty || stateBelow.isCollisionShapeFullBlock(level, below)) {
            return
        }

        LiquidParticles.drip(
            type,
            ceiling.x + random.nextDouble(),
            ceiling.y - DRIP_OFFSET,
            ceiling.z + random.nextDouble()
        )
    }
}
