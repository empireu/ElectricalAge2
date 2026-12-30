package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.CarSuspension
import org.eln2.mc.common.content.vehicles.RoadSurface
import org.eln2.mc.common.content.vehicles.VehicleControls
import org.eln2.mc.common.content.vehicles.VehicleItem
import org.eln2.mc.common.content.vehicles.VehiclePose
import org.eln2.mc.common.content.vehicles.VehicleSwitch
import org.eln2.mc.common.content.vehicles.VehicleSwitchMessage
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object BuggyGameTests {
    private val OPTIONS get() = Eln2Vehicles.BUGGY_OPTIONS
    private val DIESEL get() = Eln2ForgeFluids.DIESEL.get()
    private val FUEL_ENERGY get() = !FluidFuelManager.getFuel(DIESEL)!!.heatingValue
    private const val NORTH_YAW = 180.0f

    private class RemoteControlledBuggy(level: Level) : CarEntity(
        Eln2Vehicles.BUGGY_ENTITY.get(), level, OPTIONS, { Eln2Vehicles.BUGGY_ITEM.get() }
    ) {
        var controls: VehicleControls? = null

        override fun readControls() = controls
    }

    private fun createBuggy(level: Level) = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level))

    private fun GameTestHelper.pave(block: Block = Blocks.STONE) {
        for (x in 0 until 16) {
            for (z in 0 until 16) {
                setBlock(arenaPosition(x, z).below(), block)
            }
        }
    }

    private fun GameTestHelper.placeBuggy(fuel: Int = 100, z: Int = 13): RemoteControlledBuggy {
        val buggy = RemoteControlledBuggy(level)
        val position = absoluteVec(Vec3.atBottomCenterOf(arenaPosition(8, z)))

        buggy.moveTo(position.x, position.y, position.z, NORTH_YAW, 0.0f)

        if (fuel > 0) {
            buggy.tank.fill(FluidStack(DIESEL, fuel), IFluidHandler.FluidAction.EXECUTE)
        }

        buggy.setIgnition(true)
        level.addFreshEntity(buggy)

        return buggy
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun betterGroundMakesTheBuggyFaster(helper: GameTestHelper) {
        fun topSpeed(surface: RoadSurface): Double {
            var speed = 0.0

            repeat(4000) {
                speed = OPTIONS.nextSpeed(surface, speed, 1.0, true, 0.05)
            }

            return speed
        }

        checkClose(20.9, topSpeed(RoadSurface.Road), 0.2, "Top speed on asphalt")
        checkClose(18.5, topSpeed(RoadSurface.Hard), 0.2, "Top speed on stone")
        checkClose(14.3, topSpeed(RoadSurface.Soft), 0.2, "Top speed on grass")
        checkClose(9.3, topSpeed(RoadSurface.Loose), 0.2, "Top speed on sand")

        checkThat(RoadSurface.of(Eln2Petroleum.ASPHALT.block.get().defaultBlockState()) == RoadSurface.Road) {
            "Asphalt is not a road"
        }

        checkThat(RoadSurface.of(Blocks.GRASS_BLOCK.defaultBlockState()) == RoadSurface.Soft) {
            "Grass is not soft"
        }

        checkThat(RoadSurface.of(Blocks.SAND.defaultBlockState()) == RoadSurface.Loose) {
            "Sand is not loose"
        }

        checkThat(RoadSurface.of(Blocks.PACKED_ICE.defaultBlockState()) == RoadSurface.Ice) {
            "Ice is not slippery"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyDrivesStraightAndBurnsFuelForItsWork(helper: GameTestHelper) {
        helper.pave(Eln2Petroleum.ASPHALT.block.get())

        val buggy = helper.placeBuggy()
        var start = Vec3.ZERO

        helper.startSequence()
            .thenExecuteAfter(5) {
                start = buggy.position()
                buggy.controls = VehicleControls(1.0, 0.0)
            }
            .thenExecuteAfter(21) {
                val movement = buggy.position().subtract(start)

                checkClose(8.3, buggy.speed, 0.8, "Speed after one second")
                checkClose(-5.0, movement.z, 1.2, "Distance after one second")
                checkClose(0.0, movement.x, 1e-3, "Sideways movement")
                checkClose(0.0, movement.y, 1e-3, "Vertical movement")

                val motionEnergy = 0.5 * !OPTIONS.mass * buggy.speed * buggy.speed
                val leastBurned = motionEnergy / OPTIONS.vehicle.efficiency
                val burned = FUEL_ENERGY - !buggy.fuelEnergy

                checkThat(burned > leastBurned && burned < leastBurned * 1.5) {
                    "The buggy burned $burned J to get $motionEnergy J"
                }

                buggy.controls = VehicleControls(-1.0, 0.0)
            }
            .thenExecuteAfter(24) {
                checkThat(buggy.speed < 0.0 && buggy.speed >= -!OPTIONS.reverseSpeed - 0.5) {
                    "The buggy is not driving backwards, its speed is ${buggy.speed}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyClimbsBlocksAndStopsAtWalls(helper: GameTestHelper) {
        helper.pave()

        for (x in 0 until 16) {
            for (z in 0..9) {
                helper.setBlock(arenaPosition(x, z), Blocks.STONE)
            }

            helper.setBlock(arenaPosition(x, 3).above(), Blocks.STONE)
            helper.setBlock(arenaPosition(x, 3).above(2), Blocks.STONE)
        }

        val buggy = helper.placeBuggy()

        buggy.controls = VehicleControls(1.0, 0.0)

        helper.startSequence()
            .thenExecuteAfter(60) {
                val position = helper.relativeVec(buggy.position())

                checkClose(PART_LAYER + 1.0, position.y, 1e-3, "Height")
                checkClose(4.0 + buggy.bbWidth / 2.0, position.z, 0.05, "Position at the wall")
                checkClose(0.0, buggy.speed, 0.5, "Speed at the wall")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyLeansWithTheGroundUnderItsWheels(helper: GameTestHelper) {
        helper.pave()

        val buggy = helper.placeBuggy(z = 8)

        fun checkPose(name: String, pitch: Double, roll: Double) {
            val pose = buggy.groundPose()
                ?: gameTestFail("The buggy is in the air")

            checkClose(pitch, pose.pitch, 0.02, "Pitch $name")
            checkClose(roll, pose.roll, 0.02, "Roll $name")
            checkThat(pose.heave <= 0.0) { "The body floats ${pose.heave} m above the ground $name" }
        }

        fun fill(xs: IntRange, zs: IntRange, block: Block) {
            for (x in xs) {
                for (z in zs) {
                    helper.setBlock(arenaPosition(x, z), block)
                }
            }
        }

        checkPose("on flat ground", 0.0, 0.0)

        fill(6..10, 6..7, Blocks.STONE)
        checkPose("in front of a step", atan2(1.0, 2.0), 0.0)

        fill(6..10, 6..7, Blocks.AIR)
        fill(6..10, 9..10, Blocks.SMOOTH_STONE_SLAB)
        checkPose("with the rear on slabs", -atan2(0.5, 2.0), 0.0)

        fill(6..10, 9..10, Blocks.AIR)
        fill(6..7, 6..10, Blocks.SMOOTH_STONE_SLAB)
        checkPose("with the left side on slabs", 0.0, atan2(0.5, 1.5))

        fill(6..7, 6..10, Blocks.AIR)
        buggy.setPos(buggy.position().add(0.0, 4.0, 0.0))

        checkThat(buggy.groundPose() == null) {
            "The buggy still touches the ground from 4 m above it"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggySuspensionSwingsAndSettles(helper: GameTestHelper) {
        val target = VehiclePose(0.4, -0.2, -0.3)
        val suspension = CarSuspension()
        val poses = List(100) {
            suspension.update(target, SECONDS_PER_TICK)
            suspension.pose
        }

        val highest = poses.maxOf { it.pitch }

        checkThat(poses.first().pitch < 0.25 * target.pitch) {
            "The body jumps to ${poses.first().pitch} rad in one tick"
        }

        checkThat(highest > 1.05 * target.pitch && highest < 1.5 * target.pitch) {
            "The body swings to $highest rad"
        }

        checkClose(target.pitch, poses.last().pitch, 1e-3, "Settled pitch")
        checkClose(target.roll, poses.last().roll, 1e-3, "Settled roll")
        checkClose(target.heave, poses.last().heave, 1e-3, "Settled height")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun riderSeesTheBuggyLean(helper: GameTestHelper) {
        val climbing = VehiclePose(0.3, 0.0, 0.0)
        val banked = VehiclePose(0.0, 0.2, 0.0)

        checkClose(-0.3, climbing.viewPitch(0.0), 1e-9, "View forwards while climbing")
        checkClose(0.3, climbing.viewPitch(PI), 1e-9, "View backwards while climbing")
        checkClose(0.0, climbing.viewRoll(0.0), 1e-9, "Horizon forwards while climbing")
        checkClose(0.3, climbing.viewRoll(PI / 2.0), 1e-9, "Horizon to the right while climbing")
        checkClose(0.2, banked.viewRoll(0.0), 1e-9, "Horizon forwards on a bank")
        checkClose(0.2, banked.viewPitch(PI / 2.0), 1e-9, "View to the lower side of a bank")

        val nose = climbing.transform(Vec3(0.0, 0.0, 1.0))
        val rightSide = banked.transform(Vec3(-1.0, 0.0, 0.0))

        checkClose(sin(0.3), nose.y, 1e-9, "Height of the nose while climbing")
        checkClose(-sin(0.2), rightSide.y, 1e-9, "Height of the right side on a bank")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyTurnsLeft(helper: GameTestHelper) {
        helper.pave()

        val buggy = helper.placeBuggy()

        helper.startSequence()
            .thenExecuteAfter(5) {
                buggy.controls = VehicleControls(0.6, 1.0)
            }
            .thenExecuteAfter(20) {
                val start = helper.relativeVec(buggy.position())

                checkThat(buggy.yRot < NORTH_YAW - 15.0f && buggy.yRot > NORTH_YAW - 120.0f) {
                    "The buggy faces ${buggy.yRot} degrees"
                }

                checkThat(start.x < 8.4) {
                    "The buggy did not turn to the west, it is at $start"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyNeedsFuelAndAir(helper: GameTestHelper) {
        helper.pave()

        val buggy = helper.placeBuggy(fuel = 0)
        val start = buggy.position()

        checkThat(buggy.tank.fill(FluidStack(Eln2ForgeFluids.NAPHTHA.get(), 100), IFluidHandler.FluidAction.EXECUTE) == 0) {
            "The buggy accepts naphtha"
        }

        buggy.controls = VehicleControls(1.0, 0.0)

        helper.startSequence()
            .thenExecuteAfter(15) {
                checkThat(!buggy.isEngineRunning && buggy.position().distanceTo(start) < 0.01) {
                    "The buggy drives without fuel"
                }

                buggy.tank.fill(FluidStack(DIESEL, 1), IFluidHandler.FluidAction.EXECUTE)
            }
            .thenExecuteAfter(5) {
                checkThat(buggy.isEngineRunning) {
                    "The engine is off with fuel in the tank"
                }

                for (x in 5..11) {
                    for (z in 5..15) {
                        for (y in 0..1) {
                            helper.setBlock(arenaPosition(x, z).above(y), Blocks.WATER)
                        }
                    }
                }
            }
            .thenExecuteAfter(5) {
                checkThat(!buggy.isEngineRunning) {
                    "The engine runs under water"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyKeepsItsFuelAndCargo(helper: GameTestHelper) {
        helper.pave()

        val buggy = helper.placeBuggy(fuel = 700)

        buggy.trunk.setItem(20, ItemStack(Items.DIAMOND, 7))

        val restored = createBuggy(helper.level)

        restored.load(buggy.saveWithoutId(CompoundTag()))

        checkThat(restored.tank.fluidAmount == 700 && restored.trunk.getItem(20).count == 7) {
            "The restored buggy has ${restored.tank.fluidAmount} mB and ${restored.trunk.getItem(20)}"
        }

        checkThat(VehicleItem.FUEL in checkNotNull(buggy.createItem().tag)) {
            "The item has lost the fuel"
        }

        val player = helper.makeMockSurvivalPlayer()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.WRENCH.get()))

        helper.startSequence()
            .thenExecuteAfter(2) {
                buggy.interact(player, InteractionHand.MAIN_HAND)

                checkThat(!buggy.isRemoved) {
                    "The wrench picks up the buggy without sneaking"
                }

                player.isShiftKeyDown = true
                buggy.interact(player, InteractionHand.MAIN_HAND)

                checkThat(buggy.isRemoved) {
                    "The wrench does not pick up the buggy"
                }

                helper.assertItemEntityCountIs(Items.DIAMOND, arenaPosition(8, 13), 4.0, 7)
                helper.assertItemEntityCountIs(Eln2Vehicles.BUGGY_ITEM.get(), arenaPosition(8, 13), 4.0, 1)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun playerFuelsLoadsAndEntersTheBuggy(helper: GameTestHelper) {
        helper.pave()

        val buggy = createBuggy(helper.level)
        val position = helper.absoluteVec(Vec3.atBottomCenterOf(arenaPosition(8, 8)))
        val player = helper.placeServerPlayer(arenaPosition(8, 11))

        player.abilities.instabuild = false
        buggy.moveTo(position.x, position.y, position.z, NORTH_YAW, 0.0f)
        helper.level.addFreshEntity(buggy)

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2ForgeFluids.DIESEL.get().bucket))
        buggy.interact(player, InteractionHand.MAIN_HAND)

        checkThat(buggy.tank.fluidAmount == 1000 && player.mainHandItem.`is`(Items.BUCKET)) {
            "The tank has ${buggy.tank.fluidAmount} mB and the player holds ${player.mainHandItem}"
        }

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
        player.isShiftKeyDown = true
        buggy.interact(player, InteractionHand.MAIN_HAND)

        checkThat(player.containerMenu is ChestMenu && player.vehicle == null) {
            "The trunk is not open"
        }

        player.closeContainer()
        player.isShiftKeyDown = false
        buggy.interact(player, InteractionHand.MAIN_HAND)

        checkThat(player.vehicle == buggy && buggy.controllingPassenger == player) {
            "The player is not driving"
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(!buggy.isEngineRunning) {
                    "The engine starts without the ignition"
                }

                VehicleSwitchMessage(VehicleSwitch.Engine, true).apply(player)
                VehicleSwitchMessage(VehicleSwitch.Headlights, true).apply(player)
            }
            .thenExecuteAfter(2) {
                checkThat(buggy.isEngineRunning && buggy.areHeadlightsOn) {
                    "The dashboard does not work"
                }

                checkThat(abs(player.y - buggy.y) < 0.2 && player.distanceTo(buggy) < 0.6f) {
                    "The driver sits at ${player.position()}, the buggy is at ${buggy.position()}"
                }

                player.stopRiding()

                checkThat(player.distanceTo(buggy) > 1.2f && abs(player.y - buggy.y) < 0.1) {
                    "The player got out at ${player.position()}, the buggy is at ${buggy.position()}"
                }

                player.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun buggyRunsOverMonsters(helper: GameTestHelper) {
        helper.pave(Eln2Petroleum.ASPHALT.block.get())

        val zombie = helper.spawnWithNoFreeWill(EntityType.HUSK, arenaPosition(8, 5))
        val buggy = helper.placeBuggy()

        zombie.isNoAi = true

        helper.startSequence()
            .thenExecuteAfter(5) {
                buggy.controls = VehicleControls(1.0, 0.0)
            }
            .thenExecuteAfter(30) {
                checkThat(zombie.health < zombie.maxHealth) {
                    "The husk at ${helper.relativeVec(zombie.position())} was not hurt, " +
                        "the buggy is at ${helper.relativeVec(buggy.position())}"
                }
            }
            .thenSucceed()
    }
}
