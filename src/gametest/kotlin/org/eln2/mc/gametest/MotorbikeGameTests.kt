package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.MoverType
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.MotorbikeEntity
import org.eln2.mc.common.content.vehicles.RoadSurface
import org.eln2.mc.common.content.vehicles.VehicleControls
import org.eln2.mc.common.content.vehicles.VehicleItem
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import org.eln2.mc.common.content.vehicles.VehicleSwitch
import org.eln2.mc.common.content.vehicles.VehicleSwitchMessage
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import kotlin.math.atan2
import kotlin.math.min

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MotorbikeGameTests {
    private val OPTIONS get() = Eln2Vehicles.MOTORBIKE_OPTIONS
    private val NAPHTHA get() = Eln2ForgeFluids.NAPHTHA.get()
    private const val NORTH_YAW = 180.0f

    private class RemoteControlledMotorbike(level: Level) : MotorbikeEntity(
        Eln2Vehicles.MOTORBIKE_ENTITY.get(), level, OPTIONS, { Eln2Vehicles.MOTORBIKE_ITEM.get() }
    ) {
        var controls: VehicleControls? = null

        override fun readControls() = controls

        override fun onMoved(movement: Vec3) {
            super.onMoved(movement)
            animate(movement)
        }
    }

    private fun GameTestHelper.pave(block: Block = Blocks.STONE) {
        for (x in 0 until 16) {
            for (z in 0 until 16) {
                setBlock(arenaPosition(x, z).below(), block)
            }
        }
    }

    private fun GameTestHelper.placeMotorbike(fuel: Int = 100, z: Int = 13): RemoteControlledMotorbike {
        val motorbike = RemoteControlledMotorbike(level)
        val position = absoluteVec(Vec3.atBottomCenterOf(arenaPosition(8, z)))

        motorbike.moveTo(position.x, position.y, position.z, NORTH_YAW, 0.0f)

        if (fuel > 0) {
            motorbike.tank.fill(FluidStack(NAPHTHA, fuel), IFluidHandler.FluidAction.EXECUTE)
        }

        motorbike.setIgnition(true)
        level.addFreshEntity(motorbike)

        return motorbike
    }

    private fun topSpeed(surface: RoadSurface, flatTires: Int = 0): Double {
        var speed = 0.0

        repeat(6000) {
            speed = OPTIONS.nextSpeed(surface, speed, 1.0, true, 0.05, flatTires)
        }

        return speed
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorbikeSpeedDependsOnTheGround(helper: GameTestHelper) {
        checkClose(18.2, topSpeed(RoadSurface.Road), 0.4, "Top speed on asphalt")
        checkClose(13.9, topSpeed(RoadSurface.Soft), 0.4, "Top speed on grass")
        checkClose(9.9, topSpeed(RoadSurface.Loose), 0.4, "Top speed on sand")

        val limping = topSpeed(RoadSurface.Soft, 1)

        checkThat(limping > 5.0 && limping < 0.9 * topSpeed(RoadSurface.Soft)) {
            "The motorbike drives $limping m/s with a flat tire"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorbikeBurnsFuelForItsWork(helper: GameTestHelper) {
        helper.pave(Blocks.GRASS_BLOCK)

        val motorbike = helper.placeMotorbike()
        val fuelEnergy = !FluidFuelManager.getFuel(NAPHTHA)!!.heatingValue
        var start = Vec3.ZERO

        helper.startSequence()
            .thenExecuteAfter(5) {
                start = motorbike.position()
                motorbike.controls = VehicleControls(1.0, 0.0)
            }
            .thenExecuteAfter(21) {
                val movement = motorbike.position().subtract(start)
                val motionEnergy = 0.5 * !OPTIONS.mass * motorbike.speed * motorbike.speed
                val burned = fuelEnergy - !motorbike.fuelEnergy

                checkThat(motorbike.speed > 4.0 && movement.z < -2.0) {
                    "The motorbike drives ${motorbike.speed} m/s after a way of $movement"
                }

                checkClose(0.0, movement.x, 1e-3, "Sideways movement")

                checkThat(burned > motionEnergy / OPTIONS.vehicle.efficiency) {
                    "The motorbike burned $burned J to get $motionEnergy J"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorbikeLeansIntoTheCurveAndStandsWhenParked(helper: GameTestHelper) {
        helper.pave()

        val motorbike = helper.placeMotorbike()

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkClose(1.0, motorbike.standAt(1.0f), 1e-6, "Kickstand of the parked motorbike")

                checkClose(-MotorbikeEntity.PARKED_LEAN, motorbike.poseAt(1.0f).roll, 0.03, "Lean on the kickstand")

                checkClose(-MotorbikeEntity.PARKED_LEAN, motorbike.restPose().roll, 1e-6, "Lean of the colliders")
                motorbike.controls = VehicleControls(0.6, 1.0)
            }
            .thenExecuteAfter(20) {
                val roll = motorbike.poseAt(1.0f).roll

                checkThat(motorbike.yRot < NORTH_YAW - 15.0f) {
                    "The motorbike faces ${motorbike.yRot} degrees"
                }

                checkThat(roll < -0.2 && roll > -0.75) {
                    "The motorbike leans $roll rad in a curve to the left"
                }

                checkClose(0.0, motorbike.standAt(1.0f), 1e-6, "Kickstand of the moving motorbike")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorbikePitchesWithTheGroundUnderItsWheels(helper: GameTestHelper) {
        helper.pave()

        val motorbike = helper.placeMotorbike(z = 8)
        val flat = motorbike.groundPose() ?: gameTestFail("The motorbike is in the air")

        checkClose(0.0, flat.pitch, 1e-6, "Pitch on flat ground")
        helper.setBlock(arenaPosition(8, 7), Blocks.STONE)

        val climbing = motorbike.groundPose() ?: gameTestFail("The motorbike is in the air")

        checkClose(atan2(1.0, 1.5), climbing.pitch, 0.02, "Pitch in front of a step")
        checkClose(0.0, climbing.roll, 1e-6, "Roll in front of a step")
        helper.succeed()
    }

    private fun GameTestHelper.placeLeaves(position: BlockPos) =
        setBlock(position, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true))

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorbikeRidesOverABumpUnderLowLeaves(helper: GameTestHelper) {
        helper.pave()

        for (x in 6..10) {
            for (z in 0..11) {
                helper.placeLeaves(arenaPosition(x, z).above(2))
                helper.placeLeaves(arenaPosition(x, z).above(3))
            }

            for (z in 7..9) {
                helper.setBlock(arenaPosition(x, z), Blocks.STONE)
            }
        }

        val motorbike = helper.placeMotorbike()
        val start = motorbike.position()
        var isClimbing = false
        var slowestSpeed = Double.POSITIVE_INFINITY

        motorbike.controls = VehicleControls(1.0, 0.0)

        helper.startSequence()
            .thenExecuteFor(37) {
                isClimbing = isClimbing || motorbike.y > start.y + 0.9

                if (isClimbing) {
                    slowestSpeed = min(slowestSpeed, motorbike.speed)
                }
            }
            .thenExecute {
                val way = start.z - motorbike.z

                checkThat(isClimbing && way > 9.0 && slowestSpeed > 5.0) {
                    "The motorbike rode $way m under the leaves, its lowest speed was $slowestSpeed m/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun serverAcceptsAMotorbikeThatLandsOnAStep(helper: GameTestHelper) {
        helper.pave()
        helper.setBlock(arenaPosition(8, 7), Blocks.STONE)

        val motorbike = helper.placeMotorbike(z = 8)
        val ground = motorbike.y
        val start = Vec3(motorbike.x, ground + 0.25, motorbike.z)
        val target = Vec3(start.x, ground + 1.0, start.z - 0.5)

        motorbike.moveTo(start.x, start.y, start.z)
        motorbike.setOnGround(false)
        motorbike.move(MoverType.PLAYER, target.subtract(start).subtract(0.0, 1e-6, 0.0))

        checkThat(motorbike.position().distanceTo(target) < 1e-3) {
            "The server moved the motorbike to ${motorbike.position()} instead of $target"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun leavesCarryTheMotorbike(helper: GameTestHelper) {
        helper.pave()

        for (x in 7..9) {
            for (z in 7..9) {
                helper.placeLeaves(arenaPosition(x, z))
            }
        }

        val motorbike = helper.placeMotorbike(z = 8)
        val ground = motorbike.y

        motorbike.moveTo(motorbike.x, ground + 2.5, motorbike.z)

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkClose(ground + 1.0, motorbike.y, 1e-3, "Height of the motorbike on the leaves")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun playerFuelsAndRidesTheMotorbike(helper: GameTestHelper) {
        helper.pave()

        val motorbike = checkNotNull(Eln2Vehicles.MOTORBIKE_ENTITY.get().create(helper.level))
        val position = helper.absoluteVec(Vec3.atBottomCenterOf(arenaPosition(8, 8)))
        val player = helper.placeServerPlayer(arenaPosition(8, 11))

        player.setGameMode(GameType.SURVIVAL)
        motorbike.moveTo(position.x, position.y, position.z, NORTH_YAW, 0.0f)
        helper.level.addFreshEntity(motorbike)

        fun use(stack: ItemStack) {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
            motorbike.interact(player, InteractionHand.MAIN_HAND)
        }

        use(ItemStack(Eln2ForgeFluids.DIESEL.get().bucket))
        use(ItemStack(checkNotNull(Eln2ForgeFluids.getChemicalBottle(Eln2ForgeFluids.DIESEL.get()))))

        checkThat(motorbike.tank.isEmpty) {
            "The motorbike takes diesel"
        }

        use(ItemStack(NAPHTHA.bucket))

        checkThat(motorbike.tank.isEmpty && player.mainHandItem.`is`(NAPHTHA.bucket)) {
            "A whole bucket went into the small tank"
        }

        val bottle = checkNotNull(Eln2ForgeFluids.getChemicalBottle(NAPHTHA))

        use(ItemStack(bottle))

        checkThat(motorbike.tank.fluidAmount == 50 && !player.mainHandItem.`is`(bottle)) {
            "The tank has ${motorbike.tank.fluidAmount} mB and the player holds ${player.mainHandItem}"
        }

        player.isShiftKeyDown = true
        use(ItemStack.EMPTY)

        checkThat(player.containerMenu !is ChestMenu) {
            "The motorbike has a trunk"
        }

        player.isShiftKeyDown = false
        use(ItemStack.EMPTY)

        checkThat(motorbike.controllingPassenger == player) {
            "The player is not riding"
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                VehicleSwitchMessage(VehicleSwitch.Engine, true).apply(player)
            }
            .thenExecuteAfter(2) {
                checkThat(motorbike.isEngineRunning) {
                    "The engine does not start"
                }

                player.stopRiding()

                checkThat(player.distanceTo(motorbike) > 0.6f) {
                    "The player got off at ${player.position()}, the motorbike is at ${motorbike.position()}"
                }

                player.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorbikeKeepsItsFuelAndDamage(helper: GameTestHelper) {
        helper.pave()

        val motorbike = helper.placeMotorbike(fuel = 130)

        motorbike.damagePart(VehiclePartOptions.WHEEL_REAR, 1000.0)

        checkThat(motorbike.flatTires == 1) {
            "The motorbike has ${motorbike.flatTires} flat tires"
        }

        val restored = checkNotNull(Eln2Vehicles.MOTORBIKE_ENTITY.get().create(helper.level))

        restored.load(motorbike.saveWithoutId(CompoundTag()))

        checkThat(restored.tank.fluidAmount == 130 && restored.flatTires == 1) {
            "The restored motorbike has ${restored.tank.fluidAmount} mB and ${restored.flatTires} flat tires"
        }

        val tag = checkNotNull(motorbike.createItem().tag)

        checkThat(VehicleItem.FUEL in tag && VehicleItem.PARTS in tag) {
            "The item has lost the fuel or the damage"
        }

        val player = helper.makeMockSurvivalPlayer()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.WRENCH.get()))
        player.isShiftKeyDown = true

        helper.startSequence()
            .thenExecuteAfter(2) {
                motorbike.interact(player, InteractionHand.MAIN_HAND)

                checkThat(motorbike.isRemoved) {
                    "The wrench does not pick up the motorbike"
                }

                helper.assertItemEntityCountIs(Eln2Vehicles.MOTORBIKE_ITEM.get(), arenaPosition(8, 13), 4.0, 1)
            }
            .thenSucceed()
    }
}
