package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.MultiJointCell
import org.eln2.mc.common.content.WaterWheelBlockEntity
import org.eln2.mc.common.content.WaterWheelCell
import org.eln2.mc.common.content.WaterWheelFlow
import org.eln2.mc.common.content.WaterWheelPaddle
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.KineticProcessingCell
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object WaterWheelGameTests {
    private val HUB = BlockPos(8, 4, 8)
    private const val RIGHT_FALL = 10
    private const val LEFT_FALL = 6
    private const val SPIN_UP_TICKS = 200

    private val OPTIONS get() = Eln2Kinetic.WATER_WHEEL_OPTIONS

    private fun GameTestHelper.useWheelItemOn(position: BlockPos) {
        val absolute = absolutePos(position)
        val player = FakePlayerFactory.getMinecraft(level)
        val item = Eln2Kinetic.WATER_WHEEL_BLOCK_ITEM.get()

        player.moveTo(absolute.x + 0.5, absolute.y.toDouble(), absolute.z + 3.5, 180.0f, 0.0f)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))

        val hit = BlockHitResult(Vec3.atCenterOf(absolute), Direction.SOUTH, absolute, false)

        item.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))
    }

    private fun GameTestHelper.placeWheel(): WaterWheelBlockEntity {
        useWheelItemOn(HUB)

        return getBlockEntity(HUB) as? WaterWheelBlockEntity
            ?: gameTestFail("Could not place a water wheel at $HUB")
    }

    private fun GameTestHelper.fillBox(low: BlockPos, high: BlockPos, block: Block) {
        BlockPos.betweenClosed(low, high).forEach { setBlock(it.immutable(), block) }
    }

    private fun GameTestHelper.digMillRace() {
        fillBox(BlockPos(3, 1, 7), BlockPos(13, 2, 9), Blocks.STONE)
        fillBox(BlockPos(4, 2, 8), BlockPos(12, 2, 8), Blocks.AIR)
    }

    private fun GameTestHelper.pourWater(x: Int) {
        val source = BlockPos(x, 7, 8)

        Direction.Plane.HORIZONTAL.forEach { setBlock(source.relative(it), Blocks.STONE) }
        setBlock(source, Blocks.WATER)
    }

    private fun <T> WaterWheelBlockEntity.read(action: (WaterWheelCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    private fun WaterWheelBlockEntity.angularVelocity() = read { it.kinetic.node.angularVelocity }

    private fun flowOf(paddles: Int, tangentialVelocity: Double): WaterWheelFlow {
        val massFlow = OPTIONS.massFlowPerSide / WaterWheelPaddle.PADDLES_PER_SIDE * paddles
        val radius = !OPTIONS.paddleRadius

        return WaterWheelFlow(massFlow * radius * tangentialVelocity, massFlow * radius * radius, paddles, false)
    }

    private fun peakPower(flow: WaterWheelFlow): Double {
        val freeSpeed = flow.push / flow.drag

        return (0..100).maxOf {
            val speed = freeSpeed * it / 100.0

            flow.torque(speed, OPTIONS.maxWaterTorque) * speed
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun waterWheelPowerGrowsWithTheHeadOfWater(helper: GameTestHelper) {
        val undershot = peakPower(flowOf(3, !OPTIONS.streamVelocity))
        val backshot = peakPower(flowOf(3, !OPTIONS.fallVelocity))

        checkClose(600.0, undershot, 10.0, "Power of a stream below the wheel")
        checkClose(1837.0, backshot, 20.0, "Power of water falling beside the wheel")

        val stalled = flowOf(12, !OPTIONS.fallVelocity).torque(0.0, OPTIONS.maxWaterTorque)

        checkThat(stalled < !Eln2Kinetic.IRON_JOINT_MAX_TORQUE * 0.95) {
            "A stalled wheel twists its shaft with $stalled N m"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun waterWheelNeedsRoomToBePlaced(helper: GameTestHelper) {
        helper.setBlock(HUB.below(), Blocks.STONE)
        helper.useWheelItemOn(HUB)
        helper.assertBlockPresent(Blocks.AIR, HUB)
        helper.setBlock(HUB.below(), Blocks.AIR)
        helper.placeWheel()
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun fallingWaterTurnsTheWheelAndItsShaft(helper: GameTestHelper) {
        helper.digMillRace()

        val wheel = helper.placeWheel()
        val flywheel = helper.placePart(HUB.north(), Eln2Kinetic.IRON_FLYWHEEL_PART)
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        checkThat(wheel.cell.connections.contains(flywheelCell)) {
            "The flywheel is not connected to the hub"
        }

        helper.pourWater(RIGHT_FALL)

        helper.startSequence()
            .thenExecuteAfter(SPIN_UP_TICKS) {
                checkThat(wheel.cell.flow.wetPaddles == 6 && wheel.cell.status == WaterWheelCell.Status.Driven) {
                    "The wheel is ${wheel.cell.status} with ${wheel.cell.flow}"
                }

                val speed = wheel.angularVelocity()

                checkClose(-1.34, speed, 0.03, "Speed of the wheel without a load")
                checkClose(speed, wheel.read { flywheelCell.kinetic.node.angularVelocity }, 0.02, "Speed of the flywheel")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun gearboxesTurnTheSlowWheelIntoAFastShaft(helper: GameTestHelper) {
        helper.digMillRace()

        val wheel = helper.placeWheel()
        val first = helper.placePart(HUB.north(), Eln2Kinetic.IRON_GEARBOX_4.partInfo)
        val second = helper.placePart(HUB.north(2), Eln2Kinetic.IRON_GEARBOX_4.partInfo)
        val flywheel = helper.placePart(HUB.north(3), Eln2Kinetic.IRON_FLYWHEEL_PART)

        checkConnected(first, second)
        checkConnected(second, flywheel)
        helper.pourWater(LEFT_FALL)

        helper.startSequence()
            .thenExecuteAfter(SPIN_UP_TICKS) {
                val slow = wheel.angularVelocity()
                val fast = wheel.read { flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity }

                checkThat(slow > 0.8) {
                    "The wheel turns at $slow rad/s"
                }

                checkClose(16.0 * slow, abs(fast), 0.5, "Speed behind two gearboxes")
            }
            .thenSucceed()
    }

    private fun GameTestHelper.placeCrusherAcross(position: BlockPos): CellBlockEntity<*> {
        val crusher = Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.block.get()
        val state = crusher.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST)
        val absolute = absolutePos(position)

        setBlock(position, state)
        crusher.setPlacedBy(level, absolute, state, makeMockPlayer(), ItemStack.EMPTY)

        return getBlockEntity(position) as? CellBlockEntity<*>
            ?: gameTestFail("There is no crusher at $position")
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun woodenShaftsCarryTheWheelToACrusher(helper: GameTestHelper) {
        helper.digMillRace()

        val wheel = helper.placeWheel()
        val first = helper.placePart(HUB.north(), Eln2Kinetic.WOODEN_GEARBOX_4.partInfo)
        val second = helper.placePart(HUB.north(2), Eln2Kinetic.WOODEN_GEARBOX_4.partInfo)
        val joint = helper.placePart(HUB.north(3), Eln2Kinetic.WOODEN_STRAIGHT_JOINT.partInfo)
        val crusher = helper.placeCrusherAcross(HUB.north(4))
        val crusherCell = crusher.cell as KineticProcessingCell

        checkConnected(first, second)
        checkConnected(second, joint)
        checkThat(crusherCell.connections.contains(joint.cell())) {
            "The shaft did not connect to the crusher"
        }

        val inventory = crusher.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null)
            ?: gameTestFail("The crusher has no inventory")

        inventory.insertItem(0, ItemStack(Items.IRON_INGOT, 64), false)
        helper.pourWater(LEFT_FALL)

        helper.startSequence()
            .thenExecuteAfter(SPIN_UP_TICKS) {
                val (speed, torque) = wheel.read {
                    Pair(crusherCell.processingSpeed, first.cellAs<MultiJointCell>().kinetic.maxTorqueForStress)
                }

                LOG.info("Crusher behind wooden shafts: ${speed * 100.0} percent, $torque N m on the first gearbox")

                checkThat(speed > 0.35) {
                    "The crusher runs at ${speed * 100.0} percent of its speed"
                }

                checkThat(torque < 0.6 * !Eln2Kinetic.WOODEN_JOINT_MAX_TORQUE) {
                    "One crusher puts $torque N m on the first gearbox"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun waterOnBothSidesCancelsOut(helper: GameTestHelper) {
        helper.digMillRace()

        val wheel = helper.placeWheel()

        helper.pourWater(RIGHT_FALL)
        helper.pourWater(LEFT_FALL)

        helper.startSequence()
            .thenExecuteAfter(SPIN_UP_TICKS) {
                checkThat(wheel.cell.flow.wetPaddles == 9) {
                    "Expected water on three sides, got ${wheel.cell.flow}"
                }

                checkClose(0.0, wheel.angularVelocity(), 0.05, "Speed between two waterfalls")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun stillWaterBrakesTheWheel(helper: GameTestHelper) {
        helper.digMillRace()
        helper.fillBox(BlockPos(4, 2, 8), BlockPos(12, 2, 8), Blocks.WATER)

        val wheel = helper.placeWheel()

        wheel.read { it.kinetic.node.angularVelocity = 1.0 }

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkThat(wheel.cell.status == WaterWheelCell.Status.StillWater && wheel.cell.flow.wetPaddles == 3) {
                    "The wheel is ${wheel.cell.status} with ${wheel.cell.flow}"
                }

                checkClose(0.0, wheel.angularVelocity(), 0.05, "Speed in still water")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun obstructedWheelIsNotDriven(helper: GameTestHelper) {
        helper.digMillRace()
        helper.setBlock(HUB.above(2), Blocks.STONE)

        val wheel = helper.placeWheel()

        helper.pourWater(RIGHT_FALL)

        helper.startSequence()
            .thenExecuteAfter(SPIN_UP_TICKS) {
                checkThat(wheel.cell.status == WaterWheelCell.Status.Obstructed) {
                    "The wheel is ${wheel.cell.status}"
                }

                checkClose(0.0, wheel.angularVelocity(), 1e-6, "Speed of an obstructed wheel")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun waterWheelRemembersItsWaterWhenSaved(helper: GameTestHelper) {
        helper.digMillRace()

        val wheel = helper.placeWheel()

        helper.pourWater(RIGHT_FALL)

        helper.startSequence()
            .thenExecuteAfter(100) {
                val cell = wheel.cell
                val graph = cell.graph
                val tag = graph.runSuspended { graph.toNbt() }
                val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
                    .getCellByLocator(cell.locator) as WaterWheelCell

                checkThat(cell.flow.wetPaddles > 0 && restored.flow == cell.flow) {
                    "Saved ${cell.flow}, restored ${restored.flow}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakingAnyBlockRemovesTheWholeWheel(helper: GameTestHelper) {
        helper.placeWheel()
        helper.level.destroyBlock(helper.absolutePos(HUB.offset(1, 1, 0)), true)

        BlockPos.betweenClosed(HUB.offset(-1, -1, 0), HUB.offset(1, 1, 0)).forEach {
            helper.assertBlockPresent(Blocks.AIR, it.immutable())
        }

        helper.assertItemEntityCountIs(Eln2Kinetic.WATER_WHEEL_BLOCK_ITEM.get(), HUB, 3.0, 1)
        helper.succeed()
    }
}
