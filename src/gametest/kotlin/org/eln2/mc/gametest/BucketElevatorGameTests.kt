package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.BucketElevatorBlockEntity
import org.eln2.mc.common.content.BucketElevatorFrameBlock
import org.eln2.mc.common.content.ConveyorBeltBlockEntity
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.PI

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object BucketElevatorGameTests {
    private const val HEIGHT = 3
    private const val SPEED = 60.0
    private val POSITION = arenaPosition(8, 8)
    private val OUTPUT_POSITION = POSITION.above(HEIGHT).north()
    private val OPTIONS get() = Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS
    private val FRAME get() = Eln2Kinetic.BUCKET_ELEVATOR_FRAME_BLOCK

    private fun GameTestHelper.placeElevator(height: Int = HEIGHT): BucketElevatorBlockEntity {
        val elevator = placeCellBlock(
            POSITION, Eln2Kinetic.BUCKET_ELEVATOR_BLOCK.block.get()
        ) as BucketElevatorBlockEntity

        repeat(height) { setBlock(POSITION.above(it + 1), FRAME.block.get()) }

        checkThat(elevator.facing == Direction.NORTH) {
            "The elevator faces ${elevator.facing}"
        }

        return elevator
    }

    private fun GameTestHelper.placeFlywheel(elevator: BucketElevatorBlockEntity): Part {
        val flywheel = placePart(POSITION.west(), Eln2Kinetic.IRON_FLYWHEEL_PART, facing = FacingDirection.EAST)

        checkThat(elevator.cell.connections.contains(flywheel.cell())) {
            "The flywheel is not connected to the elevator"
        }

        return flywheel
    }

    private fun BucketElevatorBlockEntity.spin(flywheel: Part, speed: Double) = cell.graph.runSuspended {
        flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
    }

    private fun BucketElevatorBlockEntity.count() = chain.itemCount + inventory.getStackInSlot(0).count

    @GameTest(template = ARENA)
    @JvmStatic
    fun liftingTorqueDoesTheWorkOfLifting(helper: GameTestHelper) {
        val height = 7.0
        val angle = height / !OPTIONS.travelPerRevolution * 2.0 * PI

        checkClose(
            64 * !OPTIONS.itemMass * 9.81 * height / OPTIONS.efficiency, OPTIONS.liftingTorque(64) * angle, 1e-6, "Work"
        )

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun elevatorLiftsItemsIntoAChest(helper: GameTestHelper) {
        val elevator = helper.placeElevator()
        val flywheel = helper.placeFlywheel(elevator)

        helper.setBlock(OUTPUT_POSITION, Blocks.CHEST)

        val chest = helper.getBlockEntity(OUTPUT_POSITION) as ChestBlockEntity
        var inserted = 0

        elevator.spin(flywheel, -SPEED)

        helper.startSequence()
            .thenExecuteFor(150) {
                if (inserted < 320 && elevator.inventory.getStackInSlot(0).isEmpty) {
                    elevator.inventory.insertItem(0, ItemStack(Items.COBBLESTONE, 64), false)
                    inserted += 64
                }

                checkThat(elevator.count() + chest.countItem(Items.COBBLESTONE) == inserted) {
                    "Of $inserted items, ${elevator.count()} are in the elevator and " +
                        "${chest.countItem(Items.COBBLESTONE)} in the chest"
                }
            }
            .thenExecute {
                checkThat(elevator.height == HEIGHT) {
                    "The elevator is ${elevator.height} blocks high"
                }

                checkThat(elevator.cell.loadTorque > 0.0 || chest.countItem(Items.COBBLESTONE) > 0) {
                    "The elevator lifted nothing, it is ${elevator.status}"
                }
            }
            .thenExecuteAfter(150) {
                checkThat(chest.countItem(Items.COBBLESTONE) == 320) {
                    "Only ${chest.countItem(Items.COBBLESTONE)} of $inserted items arrived, it is ${elevator.status}"
                }

                checkClose(0.0, elevator.cell.loadTorque, 1e-9, "Load of the empty elevator")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun beltsFeedAndUnloadTheElevator(helper: GameTestHelper) {
        val elevator = helper.placeElevator()
        val flywheel = helper.placeFlywheel(elevator)
        val feed = helper.placeBelt(POSITION.south(), Direction.NORTH)

        helper.setBlock(OUTPUT_POSITION.below(), Blocks.STONE)

        val outlet = helper.placeBelt(OUTPUT_POSITION, Direction.NORTH)
        val feedDrive = helper.placePart(POSITION.south().west(), Eln2Kinetic.IRON_FLYWHEEL_PART, facing = FacingDirection.EAST)

        feed.insert(0.2, 0.0, ItemStack(Items.IRON_INGOT, 40), false)
        elevator.spin(flywheel, SPEED)

        feed.cell.graph.runSuspended {
            feedDrive.cellAs<FlywheelCell>().kinetic.node.angularVelocity = SPEED
        }

        fun ConveyorBeltBlockEntity.count() = track.items.sumOf { it.stack.count }

        helper.startSequence()
            .thenExecuteAfter(5) {
                val direction = feed.cell.graph.runSuspended { feed.cell.kinetic.node.angularVelocity }

                if (direction < 0.0) {
                    feed.cell.graph.runSuspended {
                        feedDrive.cellAs<FlywheelCell>().kinetic.node.angularVelocity = -SPEED
                    }
                }
            }
            .thenExecuteAfter(250) {
                checkThat(outlet.count() == 40) {
                    "The outlet belt has ${outlet.count()} items, the elevator ${elevator.count()}, " +
                        "the feeding belt ${feed.count()}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun blockedElevatorWaitsAndDropsItsLoadWhenShortened(helper: GameTestHelper) {
        val elevator = helper.placeElevator()
        val flywheel = helper.placeFlywheel(elevator)

        helper.setBlock(OUTPUT_POSITION, Blocks.STONE)
        elevator.spin(flywheel, SPEED)
        elevator.inventory.insertItem(0, ItemStack(Items.GOLD_INGOT, 30), false)

        helper.startSequence()
            .thenExecuteAfter(200) {
                checkThat(elevator.status == BucketElevatorBlockEntity.Status.Blocked && elevator.count() == 30) {
                    "The elevator is ${elevator.status} with ${elevator.count()} items"
                }

                val restored = BucketElevatorBlockEntity(elevator.blockPos, elevator.blockState)

                restored.load(elevator.saveWithFullMetadata())

                checkThat(restored.height == HEIGHT && restored.count() == 30) {
                    "The restored elevator is ${restored.height} blocks high and holds ${restored.count()} items"
                }

                helper.setBlock(POSITION.above(HEIGHT), Blocks.AIR)
            }
            .thenExecuteAfter(30) {
                checkThat(elevator.height == HEIGHT - 1 && elevator.count() == 0) {
                    "The elevator is ${elevator.height} blocks high and holds ${elevator.count()} items"
                }

                helper.assertItemEntityCountIs(Items.GOLD_INGOT, POSITION, 6.0, 30)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun usingAFrameMakesTheElevatorHigher(helper: GameTestHelper) {
        helper.placeElevator(height = 1)

        val player = helper.makeMockPlayer()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(FRAME.item.get(), 5))

        repeat(2) {
            BucketElevatorFrameBlock.extend(
                helper.level, helper.absolutePos(POSITION), player, InteractionHand.MAIN_HAND
            )
        }

        helper.assertBlockPresent(FRAME.block.get(), POSITION.above(3))
        helper.assertBlockPresent(Blocks.AIR, POSITION.above(4))
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun framesAreNotPlacedAboveTheMaximumHeight(helper: GameTestHelper) {
        helper.placeElevator(OPTIONS.maxHeight)

        val player = helper.makeMockPlayer()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(FRAME.item.get(), 5))
        BucketElevatorFrameBlock.extend(
            helper.level, helper.absolutePos(POSITION), player, InteractionHand.MAIN_HAND
        )

        val isExtended = !helper.getBlockState(POSITION.above(OPTIONS.maxHeight + 1)).isAir

        for (height in OPTIONS.maxHeight + 1 downTo 1) {
            helper.setBlock(POSITION.above(height), Blocks.AIR)
        }

        checkThat(!isExtended && player.mainHandItem.count == 5) {
            "A frame was placed above the maximum height, the player has ${player.mainHandItem.count} of 5 left"
        }

        helper.succeed()
    }
}
