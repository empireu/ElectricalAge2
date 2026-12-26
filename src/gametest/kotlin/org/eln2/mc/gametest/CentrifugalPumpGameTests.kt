package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.gametest.framework.GameTestSequence
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.CentrifugalPumpBlockEntity
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.PumpIntake
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CentrifugalPumpGameTests {
    private val POSITION = BlockPos(8, 5, 8)
    private const val GRAVITY = 9.81

    private val OPTIONS get() = Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS

    private fun GameTestHelper.fillBox(low: BlockPos, high: BlockPos, block: Block) {
        BlockPos.betweenClosed(low, high).forEach { setBlock(it.immutable(), block) }
    }

    private fun GameTestHelper.placeBasin(depthBelowPump: Int, fluid: Block, vararg offsets: Pair<Int, Int>) {
        val bottom = POSITION.below(depthBelowPump)

        fillBox(bottom.offset(-3, -1, -3), bottom.offset(3, 0, 3), Blocks.STONE)
        offsets.forEach { (x, z) -> setBlock(bottom.offset(x, 0, z), fluid) }
    }

    private fun GameTestHelper.placePump() =
        placeCellBlock(POSITION, Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.block.get()) as CentrifugalPumpBlockEntity

    private fun CentrifugalPumpBlockEntity.pump(volume: Double) {
        intake.requestScan()
        update(volume)
    }

    private fun GameTestHelper.placeFlywheel(pump: CentrifugalPumpBlockEntity): Part {
        val flywheel = placePart(POSITION.north(), Eln2Kinetic.IRON_FLYWHEEL_PART)

        checkThat(pump.cell.connections.contains(flywheel.cell())) {
            "The flywheel is not connected to the pump"
        }

        return flywheel
    }

    private fun CentrifugalPumpBlockEntity.spin(flywheel: Part, speed: Double) = cell.graph.runSuspended {
        flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
    }

    private fun checkCrankedPump(helper: GameTestHelper, crank: Part, pump: CentrifugalPumpBlockEntity, minimumFlow: Double) {
        val player = helper.makeMockPlayer()
        var initialAmount = 0.0

        fun GameTestSequence.crankFor(ticks: Int) = thenExecuteFor(ticks) {
            crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
        }

        helper.startSequence()
            .crankFor(60)
            .thenExecute {
                initialAmount = pump.tank.amount
            }
            .crankFor(100)
            .thenExecute {
                val flow = (pump.tank.amount - initialAmount) / (100.0 * SECONDS_PER_TICK)

                checkThat(pump.status == CentrifugalPumpBlockEntity.Status.Pumping) {
                    "The status is ${pump.status}"
                }

                checkThat(flow > minimumFlow) {
                    "The crank only pumps $flow mB/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun handCrankDrivesThePumpDirectly(helper: GameTestHelper) {
        helper.placeBasin(1, Blocks.WATER, 0 to 0, 1 to 0, 0 to 1, 1 to 1)

        val pump = helper.placePump()
        val crank = helper.placePart(
            POSITION.north(), Eln2Kinetic.HAND_CRANK_PART, facing = FacingDirection.SOUTH
        )

        checkThat(pump.cell.connections.contains(crank.cell())) {
            "The crank is not connected to the pump"
        }

        checkCrankedPump(helper, crank, pump, 1.5)
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun handCrankPumpsDeeperThroughAGearbox(helper: GameTestHelper) {
        helper.placeBasin(2, Blocks.WATER, 0 to 0, 1 to 0, 0 to 1, 1 to 1)

        val pump = helper.placePump()

        val gearbox = helper.placePart(
            POSITION.north(), Eln2Kinetic.IRON_GEARBOX_2.partInfo, facing = FacingDirection.SOUTH
        )

        val crank = helper.placePart(
            POSITION.north(2), Eln2Kinetic.HAND_CRANK_PART, facing = FacingDirection.SOUTH
        )

        checkThat(pump.cell.connections.contains(gearbox.cell()) && gearbox.cell().connections.contains(crank.cell())) {
            "The crank is not connected to the pump"
        }

        checkCrankedPump(helper, crank, pump, 1.5)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpCurveNeverGivesMoreThanItsEfficiency(helper: GameTestHelper) {
        val rated = !OPTIONS.ratedAngularVelocity

        checkClose(OPTIONS.ratedFlow, OPTIONS.flow(rated, 0.0), 1e-9, "Rated flow")

        for (lift in 1..OPTIONS.maxSuctionLift) {
            val minimum = !OPTIONS.minimumAngularVelocity(lift.toDouble())

            checkClose(0.0, OPTIONS.flow(0.999 * minimum, lift.toDouble()), 1e-9, "Flow below the minimum speed")

            checkThat(OPTIONS.flow(1.01 * minimum, lift.toDouble()) > 0.0) {
                "There is no flow above the minimum speed at $lift m"
            }

            for (step in 1..30) {
                val speed = 0.1 * step * rated
                val flow = OPTIONS.flow(speed, lift.toDouble())
                val shaftPower = OPTIONS.torque(speed, flow, 1.0) * speed
                val usefulPower = flow * GRAVITY * lift

                checkThat(usefulPower <= OPTIONS.efficiency * shaftPower + 1e-9) {
                    "At $speed rad/s and $lift m the pump delivers $usefulPower W from $shaftPower W"
                }
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpDoesNotDrainAnInfiniteSource(helper: GameTestHelper) {
        val sources = arrayOf(0 to 0, 1 to 0, 0 to 1, 1 to 1)

        helper.placeBasin(2, Blocks.WATER, *sources)

        val pump = helper.placePump()

        repeat(10) {
            pump.pump(150.0)
        }

        checkClose(1500.0, pump.tank.getAmountOf(Fluids.WATER), 1e-6, "Pumped water")

        sources.forEach { (x, z) ->
            helper.assertBlockPresent(Blocks.WATER, POSITION.below(2).offset(x, 0, z))
        }

        repeat(40) {
            pump.pump(150.0)
        }

        checkClose(OPTIONS.tankCapacity, pump.tank.amount, 1.0, "Water in the full tank")

        checkThat(pump.status == CentrifugalPumpBlockEntity.Status.TankFull) {
            "The status with a full tank is ${pump.status}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpTakesFiniteSourcesOneByOne(helper: GameTestHelper) {
        helper.placeBasin(1, Blocks.LAVA, 0 to 0, 1 to 0, 2 to 0)

        val pump = helper.placePump()
        val basin = POSITION.below()

        pump.pump(999.0)
        checkClose(0.0, pump.tank.amount, 1e-6, "Lava before a whole block was pumped")
        helper.assertBlockPresent(Blocks.LAVA, basin.offset(2, 0, 0))

        pump.pump(1.0)
        checkClose(1000.0, pump.tank.getAmountOf(Fluids.LAVA), 1e-6, "Lava after a whole block was pumped")

        checkThat(!helper.getBlockState(basin.offset(2, 0, 0)).fluidState.isSource) {
            "The farthest block was not taken"
        }

        repeat(5) {
            pump.pump(1000.0)
        }

        checkClose(3000.0, pump.tank.amount, 1e-6, "Lava from three blocks")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpFindsFluidOnlyThroughAnOpenShaft(helper: GameTestHelper) {
        helper.placeBasin(4, Blocks.WATER, 0 to 0, 1 to 0, 0 to 1, 1 to 1)

        val pump = helper.placePump()

        pump.pump(0.0)

        checkThat(pump.intake.hose.segments == 3 && pump.intake.suction?.lift == 4.0) {
            "The hose has ${pump.intake.hose.segments} segments and the lift is ${pump.intake.suction?.lift}"
        }

        helper.setBlock(POSITION.below(2), Blocks.STONE)
        pump.pump(10.0)

        checkThat(pump.status == CentrifugalPumpBlockEntity.Status.NoFluid && pump.tank.amount == 0.0) {
            "The pump works through stone, it is ${pump.status}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun pumpDeliversItsFlowThroughPipes(helper: GameTestHelper) {
        helper.placeBasin(2, Blocks.WATER, 0 to 0, 1 to 0, 0 to 1, 1 to 1)

        val pump = helper.placePump()
        val flywheel = helper.placeFlywheel(pump)
        val pipe = Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get()
        val tankPosition = POSITION.offset(0, 0, 3)
        val speed = !OPTIONS.ratedAngularVelocity

        helper.setBlock(POSITION.offset(0, 0, 1), pipe)
        helper.setBlock(POSITION.offset(0, 0, 2), pipe)
        helper.placeCellBlock(tankPosition, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())

        val tank = helper.getBlockEntity(tankPosition) as PhaseChangeModuleBlockEntity

        fun delivered() = tank.liquidTank.getAmountOf(Fluids.WATER)

        var initialAmount = 0.0

        helper.startSequence()
            .thenExecuteFor(20) {
                pump.spin(flywheel, speed)
            }
            .thenExecute {
                initialAmount = delivered() + pump.tank.amount
            }
            .thenExecuteFor(100) {
                pump.spin(flywheel, speed)
            }
            .thenExecute {
                val expected = OPTIONS.flow(speed, 2.0) * 100.0 * SECONDS_PER_TICK

                helper.assertBlockPresent(Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.block.get(), POSITION)

                checkThat(pump.status == CentrifugalPumpBlockEntity.Status.Pumping) {
                    "The status is ${pump.status}"
                }

                checkClose(expected, delivered() + pump.tank.amount - initialAmount, 0.05 * expected, "Pumped water")

                checkThat(delivered() > 0.8 * expected) {
                    "Only ${delivered()} mB arrived in the tank"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun pumpTakesItsEnergyFromTheShaft(helper: GameTestHelper) {
        helper.placeBasin(4, Blocks.WATER, 0 to 0, 1 to 0, 0 to 1, 1 to 1)

        val pump = helper.placePump()
        val flywheel = helper.placeFlywheel(pump)
        val flywheelNode = flywheel.cellAs<FlywheelCell>().kinetic.node
        val pumpNode = pump.cell.kinetic.node

        fun kineticEnergy() = pump.cell.graph.runSuspended {
            0.5 * flywheelNode.inertia * flywheelNode.angularVelocity * flywheelNode.angularVelocity +
                0.5 * pumpNode.inertia * pumpNode.angularVelocity * pumpNode.angularVelocity
        }

        var initialEnergy = 0.0
        var initialAmount = 0.0

        helper.startSequence()
            .thenExecuteAfter(5) {
                pump.spin(flywheel, 80.0)
            }
            .thenExecuteAfter(5) {
                initialEnergy = kineticEnergy()
                initialAmount = pump.tank.amount
            }
            .thenExecuteAfter(100) {
                val usefulWork = (pump.tank.amount - initialAmount) * GRAVITY * 4.0
                val lostEnergy = initialEnergy - kineticEnergy()

                checkThat(pump.tank.amount - initialAmount > 50.0) {
                    "The pump only moved ${pump.tank.amount - initialAmount} mB"
                }

                checkThat(usefulWork < OPTIONS.efficiency * lostEnergy) {
                    "The water gained $usefulWork J and the shaft lost $lostEnergy J"
                }

                pump.spin(flywheel, 0.8 * !OPTIONS.minimumAngularVelocity(4.0))
            }
            .thenExecuteAfter(5) {
                checkThat(pump.status == CentrifugalPumpBlockEntity.Status.TooSlow && pump.cell.flow == 0.0) {
                    "Below the minimum speed the pump is ${pump.status} at ${abs(pumpNode.angularVelocity)} rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpConnectsToPipesOnlyAtItsOutlets(helper: GameTestHelper) {
        val pump = helper.placePump()
        val outlets = setOf(Direction.UP, Direction.SOUTH)

        Direction.entries.forEach { side ->
            checkThat(pump.getCapability(ForgeCapabilities.FLUID_HANDLER, side).isPresent == outlets.contains(side)) {
                "The outlet on $side is wrong"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpKeepsItsContentsWhenSaved(helper: GameTestHelper) {
        helper.placeBasin(1, Blocks.LAVA, 0 to 0, 1 to 0)

        val pump = helper.placePump()

        pump.pump(1000.0)
        pump.pump(400.0)

        val tag = pump.saveWithoutMetadata()

        pump.tank.fluids.clear()
        pump.load(tag)

        checkClose(1000.0, pump.tank.getAmountOf(Fluids.LAVA), 1e-6, "Loaded lava")

        pump.pump(600.0)
        checkClose(2000.0, pump.tank.getAmountOf(Fluids.LAVA), 1e-6, "Lava after finishing the second block")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun partlyDrawnBlockSurvivesAReload(helper: GameTestHelper) {
        helper.placeBasin(1, Blocks.LAVA, 0 to 0)

        val pump = helper.placePump()

        pump.pump(400.0)
        checkClose(400.0, pump.intake.pendingVolume, 1e-6, "Volume drawn from the block")

        val restored = PumpIntake(pump)

        restored.loadNbt(pump.intake.saveNbt())
        restored.update(0.0)

        checkClose(400.0, restored.pendingVolume, 1e-6, "Volume drawn from the block after loading")
        helper.succeed()
    }
}
