package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.PlayLevelSoundEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.GhostLightServer
import org.eln2.mc.common.LightBulbItem
import org.eln2.mc.common.content.LampPoleBlockEntity
import org.eln2.mc.common.content.PolarLightCell
import org.eln2.mc.common.content.PoweredLightPart
import org.eln2.mc.common.content.SolarLightPart
import org.eln2.mc.common.content.modules.Eln2Lights
import org.eln2.mc.common.events.Scheduler
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.mathematics.FacingDirection
import java.util.function.Consumer
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object LightGameTests {
    private const val BULB_POWER_RATING = 100.0
    private const val BULB_DAMAGE_RATE = 1e-6

    private class PoweredBulb(val source: Part, val load: LoadCircuit)

    private fun GameTestHelper.placePoweredBulb(withBulb: Boolean = true): PoweredBulb {
        val load = placeBulbLoad(4, 4, withBulb)
        placePart(4, 6, ELECTRICAL_WIRE_ITEM)
        val source = placePart(4, 7, VOLTAGE_SOURCE_ITEM, FacingDirection.NORTH)

        checkConnected(partAt(4, 6), source)

        return PoweredBulb(source, load)
    }

    private fun Part.lightVolumeState() = (this as PoweredLightPart<*>).instance().stateIncrement

    @GameTest(template = ARENA)
    @JvmStatic
    fun lampWithoutABulbDoesNotConduct(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb(withBulb = false)

        powered.source.setSourcePotential(240.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                powered.source.graph().runSuspended {
                    checkClose(0.0, powered.load.loadCell.current, 1e-5, "Current through an empty lamp")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bulbDrawsItsRatedPowerAtItsRatedPotential(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb()

        powered.source.setSourcePotential(240.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                powered.source.graph().runSuspended {
                    val cell = powered.load.loadCell
                    val totalResistance = BULB_RESISTANCE + VOLTAGE_SOURCE_RESISTANCE +
                        2.0 * ELECTRICAL_WIRE_RESISTANCE + GROUND_RESISTANCE
                    val expectedCurrent = 240.0 / totalResistance

                    checkClose(expectedCurrent, abs(cell.current), expectedCurrent * 0.01, "Bulb current")
                    checkClose(BULB_POWER_RATING, abs(cell.power), BULB_POWER_RATING * 0.01, "Bulb power")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bulbPowerScalesWithTheSquareOfThePotential(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb()

        powered.source.setSourcePotential(120.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                powered.source.graph().runSuspended {
                    val expected = 120.0 * 120.0 / BULB_RESISTANCE

                    checkClose(expected, abs(powered.load.loadCell.power), expected * 0.01, "Bulb power at half potential")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun bulbLifeDropsInProportionToItsPower(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb()
        val measuredTicks = 100
        var initialLife = 0.0

        powered.source.setSourcePotential(240.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                initialLife = powered.source.graph().runSuspended {
                    powered.load.loadCell.life
                }
            }
            .thenExecuteAfter(measuredTicks) {
                val finalLife = powered.source.graph().runSuspended {
                    powered.load.loadCell.life
                }

                val expected = measuredTicks * SECONDS_PER_TICK * BULB_DAMAGE_RATE

                checkClose(expected, initialLife - finalLife, expected * 0.1, "Bulb life consumed")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun poweredBulbEmitsLightIntoTheWorld(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb()

        powered.source.setSourcePotential(240.0)

        helper.succeedWhen {
            val state = helper.partAt(4, 4).lightVolumeState()

            checkThat(state > 0) {
                "A bulb at its rated power left the light volume at state $state"
            }
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun unpoweredBulbEmitsNoLight(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb()

        powered.source.setSourcePotential(0.0)

        helper.startSequence()
            .thenExecuteAfter(20) {
                val state = helper.partAt(4, 4).lightVolumeState()

                checkThat(state == 0) {
                    "An unpowered bulb left the light volume at state $state"
                }
            }
            .thenSucceed()
    }

    private fun GameTestHelper.droppedBulbs(position: BlockPos) = level
        .getEntitiesOfClass(ItemEntity::class.java, AABB(absolutePos(position)).inflate(3.0))
        .map { it.item }
        .filter { it.item is LightBulbItem }

    @GameTest(template = ARENA)
    @JvmStatic
    fun craftedBulbIsNewAndUsedUpByTheLamp(helper: GameTestHelper) {
        val lamp = helper.placePart(4, 4, Eln2Lights.LIGHT_PART)
        val cell = lamp.cellAs<PolarLightCell>()
        val player = helper.makeMockPlayer()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Lights.LIGHT_BULB_240V_100W.get(), 2))
        lamp.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))

        checkClose(1.0, cell.life, 1e-9, "Life of a crafted bulb")

        checkThat(player.mainHandItem.count == 1) {
            "The player has ${player.mainHandItem} after installing one of two bulbs"
        }

        cell.life = 0.5
        helper.breakPartAt(4, 4)

        val bulbs = helper.droppedBulbs(arenaPosition(4, 4))

        checkThat(bulbs.size == 1 && bulbs.single().count == 1) {
            "The broken lamp dropped $bulbs"
        }

        checkClose(0.5, Eln2Lights.LIGHT_BULB_240V_100W.get().getLife(bulbs.single()), 1e-9, "Life of the dropped bulb")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun lampPoleTakesABulbAtItsHeadAndDropsIt(helper: GameTestHelper) {
        val position = arenaPosition(8, 8)
        val player = helper.makeMockPlayer()

        helper.placeBigBlockFacingNorth(position, Eln2Lights.LAMP_POLE_BLOCK_ITEM.get())

        val pole = helper.getBlockEntity(position) as LampPoleBlockEntity
        val head = helper.absolutePos(position.above(5))
        val hit = BlockHitResult(Vec3.atCenterOf(head), Direction.UP, head, false)

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Lights.LIGHT_BULB_240V_100W.get(), 2))
        helper.level.getBlockState(head).use(helper.level, player, InteractionHand.MAIN_HAND, hit)

        checkThat(pole.cell.lightBulb != null && player.mainHandItem.count == 1) {
            "The pole has the bulb ${pole.cell.lightBulb} and the player has ${player.mainHandItem}"
        }

        helper.level.destroyBlock(helper.absolutePos(position), false)

        val bulbs = helper.droppedBulbs(position)

        checkThat(bulbs.size == 1) {
            "The broken pole dropped $bulbs"
        }

        checkThat(runCatching { Scheduler.getManager(pole) }.isFailure) {
            "The broken pole still receives events"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun burnedOutBulbIsHeard(helper: GameTestHelper) {
        val powered = helper.placePoweredBulb()
        val position = helper.absolutePos(arenaPosition(4, 4))
        val sounds = ArrayList<SoundEvent>()

        val listener = Consumer<PlayLevelSoundEvent.AtPosition> { event ->
            val sound = event.sound

            if (sound != null && BlockPos.containing(event.position) == position) {
                sounds.add(sound.value())
            }
        }

        powered.source.setSourcePotential(240.0)
        powered.source.graph().runSuspended {
            powered.load.loadCell.life = 2e-6
        }

        MinecraftForge.EVENT_BUS.addListener(
            EventPriority.NORMAL, false, PlayLevelSoundEvent.AtPosition::class.java, listener
        )

        helper.startSequence()
            .thenExecuteAfter(60) {
                MinecraftForge.EVENT_BUS.unregister(listener)

                checkThat(powered.load.loadCell.lightBulb == null) {
                    "The bulb did not burn out, its life is ${powered.load.loadCell.life}"
                }

                checkThat(sounds.contains(SoundEvents.FIRE_EXTINGUISH)) {
                    "The players heard $sounds"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gardenLightShinesAgainAfterItWasEmpty(helper: GameTestHelper) {
        val light = helper.placePart(4, 4, Eln2Lights.SMALL_GARDEN_LIGHT) as SolarLightPart

        helper.setBlock(arenaPosition(4, 4).above(2), Blocks.STONE)
        light.energy = 0.0

        helper.startSequence()
            .thenExecuteAfter(40) {
                light.energy = 0.5
            }
            .thenExecuteAfter(20) {
                checkThat(light.energy < 0.5) {
                    "The recharged light does not use its energy"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun ghostLightCanBeDestroyedTwice(helper: GameTestHelper) {
        val light = GhostLightServer.createHandle(helper.level, helper.absolutePos(arenaPosition(4, 4)))
            ?: gameTestFail("Could not create a light")

        light.setBrightness(10)
        light.destroy()
        light.destroy()

        checkThat(runCatching { light.setBrightness(5) }.isFailure) {
            "A destroyed light can still change its brightness"
        }

        helper.succeed()
    }
}
