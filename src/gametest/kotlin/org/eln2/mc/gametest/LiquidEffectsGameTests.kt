package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.SoundActions
import net.minecraftforge.event.PlayLevelSoundEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.fluids.ForgeFluidRegistry
import org.eln2.mc.common.fluids.foundation.FlowingLiquid
import org.eln2.mc.common.fluids.foundation.LiquidSource
import java.util.function.Consumer

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object LiquidEffectsGameTests {
    private const val BASIN_LENGTH = 7
    private const val BASIN_DEPTH = 2
    private const val LISTENING_TICKS = 60

    private fun fillBasin(helper: GameTestHelper, liquid: Block) {
        for (x in 0..BASIN_LENGTH + 1) {
            for (z in 0..2) {
                for (layer in 0 until BASIN_DEPTH) {
                    val isInside = x in 1..BASIN_LENGTH && z == 1

                    val block = if (isInside) {
                        liquid
                    }
                    else {
                        Blocks.STONE
                    }

                    helper.setBlock(arenaPosition(2 + x, 4 + z).above(layer), block)
                }
            }
        }
    }

    private fun recordSounds(helper: GameTestHelper, duration: Int): List<SoundEvent> {
        val sounds = ArrayList<SoundEvent>()

        val bounds = AABB(
            helper.absolutePos(arenaPosition(2, 4)),
            helper.absolutePos(arenaPosition(4 + BASIN_LENGTH, 7).above(6))
        )

        val listener = Consumer<PlayLevelSoundEvent.AtPosition> {
            if (it.level === helper.level && bounds.contains(it.position)) {
                it.sound?.value()?.also(sounds::add)
            }
        }

        MinecraftForge.EVENT_BUS.addListener(
            EventPriority.NORMAL, false, PlayLevelSoundEvent.AtPosition::class.java, listener
        )

        helper.runAfterDelay(duration.toLong()) {
            MinecraftForge.EVENT_BUS.unregister(listener)
        }

        return sounds
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyLiquidHasBucketSoundsAndEffects(helper: GameTestHelper) {
        val actions = listOf(SoundActions.BUCKET_FILL, SoundActions.BUCKET_EMPTY)

        val fluids = ForgeFluidRegistry.FORGE_FLUIDS.entries.map { it.get() }

        checkThat(fluids.isNotEmpty() && fluids.all { it is LiquidSource || it is FlowingLiquid }) {
            "Some fluids have no effects"
        }

        fluids.map { it.fluidType }.distinct().forEach { type ->
            actions.forEach { action ->
                checkThat((type.getSound(action) == null) == type.isLighterThanAir) {
                    "$type has the sound ${type.getSound(action)} for ${action.name()}"
                }
            }
        }

        checkThat(Eln2ForgeFluids.BITUMEN.type.get().getSound(SoundActions.BUCKET_FILL) == SoundEvents.BUCKET_FILL_LAVA) {
            "Bitumen sounds like water"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun animalsSplashOnceWhenTheyFallIntoAcidicWater(helper: GameTestHelper) {
        fillBasin(helper, Eln2ForgeFluids.ACIDIC_WATER.block.get())
        val sounds = recordSounds(helper, LISTENING_TICKS)

        helper.spawnWithNoFreeWill(EntityType.CHICKEN, arenaPosition(6, 5).above(4))

        helper.runAfterDelay(LISTENING_TICKS.toLong()) {
            val splashes = sounds.count { it == SoundEvents.GENERIC_SPLASH }

            checkThat(splashes in 1..5) {
                "The chicken splashed $splashes times, the sounds were ${sounds.map { it.location }}"
            }

            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun animalsMakeSwimmingSoundsInAcidicWater(helper: GameTestHelper) {
        fillBasin(helper, Eln2ForgeFluids.ACIDIC_WATER.block.get())
        val sounds = recordSounds(helper, LISTENING_TICKS)
        val pig = helper.spawnWithNoFreeWill(EntityType.PIG, arenaPosition(6, 5).above())

        for (tick in 1 until LISTENING_TICKS) {
            helper.runAfterDelay(tick.toLong()) {
                val direction = if (tick / 10 % 2 == 0) {
                    1.0
                }
                else {
                    -1.0
                }

                pig.deltaMovement = Vec3(0.25 * direction, 0.02, 0.0)
            }
        }

        helper.runAfterDelay(LISTENING_TICKS.toLong()) {
            checkThat(sounds.any { it == SoundEvents.GENERIC_SWIM }) {
                "The pig swam silently, the sounds were ${sounds.map { it.location }}"
            }

            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gasesDoNotSplash(helper: GameTestHelper) {
        fillBasin(helper, Eln2ForgeFluids.METHANE.block.get())
        val sounds = recordSounds(helper, LISTENING_TICKS)

        helper.spawnWithNoFreeWill(EntityType.CHICKEN, arenaPosition(6, 5).above(4))

        helper.runAfterDelay(LISTENING_TICKS.toLong()) {
            checkThat(sounds.none { it == SoundEvents.GENERIC_SPLASH || it == SoundEvents.GENERIC_SWIM }) {
                "Methane splashed, the sounds were ${sounds.map { it.location }}"
            }

            helper.succeed()
        }
    }
}
