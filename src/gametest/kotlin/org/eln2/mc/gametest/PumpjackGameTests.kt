package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.OilBearingRockBlock
import org.eln2.mc.common.content.PumpjackBlockEntity
import org.eln2.mc.common.content.PumpjackLinkage
import org.eln2.mc.common.content.PumpjackWell
import org.eln2.mc.common.content.ReservoirRockBlock
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PumpjackGameTests {
    private val POSITION = BlockPos(8, 6, 11)
    private val WELL_TOP = BlockPos(8, 5, 8)
    private const val TICK = 0.05
    private const val PLENTY_OF_WORK = 1e6
    private const val FLYWHEEL_SPEED = 60.0

    private val OPTIONS get() = Eln2Petroleum.PUMPJACK_OPTIONS
    private val ROCK get() = Eln2Petroleum.OIL_BEARING_ROCK.get()
    private val CASING get() = Eln2Petroleum.WELL_CASING.get()

    private fun GameTestHelper.placePumpjack(): PumpjackBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get())

        val pumpjack = getBlockEntity(POSITION) as? PumpjackBlockEntity
            ?: gameTestFail("Could not place a pumpjack at $POSITION")

        checkThat(pumpjack.wellheadPos.below() == absolutePos(WELL_TOP)) {
            "The well starts at ${pumpjack.wellheadPos.below()} instead of ${absolutePos(WELL_TOP)}"
        }

        return pumpjack
    }

    private fun GameTestHelper.placeColumn(vararg blocks: Block) {
        blocks.forEachIndexed { index, block -> setBlock(WELL_TOP.below(index), block) }
    }

    private fun PumpjackBlockEntity.addCasings(count: Int) {
        casings.insertItem(0, ItemStack(Eln2Petroleum.WELL_CASING.item.get(), count), false)
    }

    private fun PumpjackBlockEntity.work(updates: Int, volume: Double = 0.0, work: Double = PLENTY_OF_WORK) {
        repeat(updates) {
            well.requestScan()
            well.update(TICK, volume, work)
        }
    }

    private fun PumpjackBlockEntity.workWithGasOutlet(updates: Int, volume: Double) {
        repeat(updates) {
            work(1, volume)
            gasTank.fluids.clear()
            gasTank.incrementVersion()
        }
    }

    private fun GameTestHelper.oilInRocks(vararg depths: Int) = depths.sumOf {
        (ReservoirRockBlock.getSaturation(getBlockState(WELL_TOP.below(it))) ?: 0) * OilBearingRockBlock.OIL_PER_LEVEL
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackLinkageKeepsThePitmanLength(helper: GameTestHelper) {
        val displacements = ArrayList<Double>()

        for (degrees in 0 until 360 step 5) {
            val angle = Math.toRadians(degrees.toDouble())
            val elevation = PumpjackLinkage.beamElevation(angle)
            val tailY = PumpjackLinkage.PIVOT_Y + PumpjackLinkage.BEAM_ARM * sin(elevation)
            val tailZ = PumpjackLinkage.PIVOT_Z + PumpjackLinkage.BEAM_ARM * cos(elevation)

            checkClose(
                PumpjackLinkage.PITMAN_LENGTH,
                hypot(tailY - PumpjackLinkage.pinY(angle), tailZ - PumpjackLinkage.pinZ(angle)),
                1e-9,
                "Pitman length at $degrees degrees"
            )

            displacements.add(PumpjackLinkage.rodDisplacement(angle))
        }

        checkClose(0.9, displacements.max() - displacements.min(), 0.05, "Rod stroke")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackTorqueDoesTheWorkOfOneStroke(helper: GameTestHelper) {
        val steps = 1000
        val shaftStep = 2.0 * PI * OPTIONS.shaftTurnsPerStroke / steps

        val work = (0 until steps).sumOf {
            OPTIONS.pumpingTorque(0.85, 70.0, 2.0 * PI * it / steps) * shaftStep
        }

        checkClose(10.0 * 0.85 * 9.81 * 70.0 / 0.7, work, 1.0, "Work per stroke")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackDrillsWithCasingsUntilItReachesOil(helper: GameTestHelper) {
        helper.placeColumn(Blocks.STONE, Blocks.DIRT, ROCK)

        val pumpjack = helper.placePumpjack()

        pumpjack.work(1)

        checkThat(pumpjack.well.status == PumpjackWell.Status.NeedsCasing) {
            "Without casings the status is ${pumpjack.well.status}"
        }

        helper.assertBlockPresent(Blocks.STONE, WELL_TOP)

        pumpjack.addCasings(5)
        pumpjack.work(4)

        helper.assertBlockPresent(CASING, WELL_TOP)
        helper.assertBlockPresent(CASING, WELL_TOP.below())
        helper.assertBlockPresent(ROCK, WELL_TOP.below(2))

        checkThat(pumpjack.casings.getStackInSlot(0).count == 3) {
            "Expected 3 casings left, got ${pumpjack.casings.getStackInSlot(0).count}"
        }

        checkThat(pumpjack.well.status == PumpjackWell.Status.Pumping && pumpjack.well.depth == 2) {
            "Expected to pump at depth 2, got ${pumpjack.well.status} at ${pumpjack.well.depth}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackStopsAtUnbreakableBlocksAndMachines(helper: GameTestHelper) {
        val pumpjack = helper.placePumpjack()

        pumpjack.addCasings(5)

        listOf(Blocks.BEDROCK, Blocks.CHEST).forEach { block ->
            helper.setBlock(WELL_TOP, block)
            pumpjack.work(3)

            helper.assertBlockPresent(block, WELL_TOP)

            checkThat(pumpjack.well.status == PumpjackWell.Status.Blocked) {
                "Above $block the status is ${pumpjack.well.status}"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackIsNotSlowedDownByFluids(helper: GameTestHelper) {
        val pumpjack = helper.placePumpjack()

        pumpjack.addCasings(2)

        listOf(Blocks.WATER, Blocks.LAVA).forEachIndexed { index, block ->
            val position = WELL_TOP.below(index)

            helper.setBlock(position, block)
            pumpjack.work(1, work = 1.01 * OPTIONS.drillingEnergy(0.0))
            helper.assertBlockPresent(CASING, position)
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackDrainsTheReservoirWithoutLosingOil(helper: GameTestHelper) {
        helper.placeColumn(ROCK, ROCK, Blocks.BEDROCK)

        val initial = helper.oilInRocks(0, 1)
        val pumpjack = helper.placePumpjack()

        pumpjack.work(10, volume = 7.0)

        checkClose(70.0, pumpjack.tank.amount, 1e-6, "Pumped oil")

        val taken = initial - helper.oilInRocks(0, 1)

        checkThat(taken >= 70.0 && taken < 70.0 + OilBearingRockBlock.OIL_PER_LEVEL) {
            "The rock lost $taken mB for 70 mB of oil"
        }

        checkThat(helper.oilInRocks(0) > helper.oilInRocks(1)) {
            "The rock closest to the well should be drained last"
        }

        pumpjack.workWithGasOutlet(100, volume = 7.0)

        checkClose(initial, pumpjack.tank.amount, 1e-6, "Oil after draining the reservoir")
        checkClose(0.0, helper.oilInRocks(0, 1), 1e-6, "Oil left in the rock")

        checkThat(pumpjack.well.status == PumpjackWell.Status.NeedsCasing) {
            "A drained well should ask for casings to go deeper, got ${pumpjack.well.status}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackStopsWhenItsTankIsFullAndGivesOilThroughTheWellhead(helper: GameTestHelper) {
        helper.placeColumn(*Array(4) { ROCK })

        val pumpjack = helper.placePumpjack()
        val capacity = OPTIONS.tankCapacity

        repeat(4) { index ->
            (-4..4).forEach { x -> (-4..4).forEach { z -> helper.setBlock(WELL_TOP.below(index).offset(x, 0, z), ROCK) } }
        }

        pumpjack.workWithGasOutlet(20, volume = 500.0)

        checkClose(capacity, pumpjack.tank.amount, 1.0, "Full tank")

        checkThat(pumpjack.well.status == PumpjackWell.Status.TankFull) {
            "With a full tank the status is ${pumpjack.well.status}"
        }

        val handler = helper.level.getBlockEntity(pumpjack.wellheadPos)
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
            ?.resolve()
            ?.orElse(null)
            ?: gameTestFail("The wellhead has no fluid handler")

        val crudeOil = FluidStack(Eln2ForgeFluids.CRUDE_OIL.get(), 100)

        checkThat(handler.drain(1000, IFluidHandler.FluidAction.EXECUTE).let { it.amount == 1000 && it.fluid == crudeOil.fluid }) {
            "Could not drain a bucket of crude oil from the wellhead"
        }

        checkThat(handler.fill(crudeOil, IFluidHandler.FluidAction.EXECUTE) == 0) {
            "Oil can be pushed into the wellhead"
        }

        pumpjack.work(1, volume = 1.0)

        checkThat(pumpjack.well.status == PumpjackWell.Status.Pumping) {
            "After draining the tank the status is ${pumpjack.well.status}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun spinningShaftPumpsTheStrokeVolume(helper: GameTestHelper) {
        helper.placeColumn(ROCK, ROCK, ROCK)

        val initial = helper.oilInRocks(0, 1, 2)
        val pumpjack = helper.placePumpjack()
        val flywheel = helper.placePart(POSITION.west(), Eln2Kinetic.IRON_FLYWHEEL_PART, facing = FacingDirection.EAST)
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        checkThat(flywheelCell.connections.contains(pumpjack.cell)) {
            "The flywheel did not connect to the side of the pumpjack"
        }

        flywheel.graph().runSuspended {
            flywheelCell.kinetic.node.angularVelocity = FLYWHEEL_SPEED
        }

        var turns = 0.0
        var previousAngle = 0.0

        val sequence = helper.startSequence()

        sequence.thenExecuteAfter(20) {
            pumpjack.cell.graph.runSuspended {
                checkThat(abs(pumpjack.cell.kinetic.node.angularVelocity) > 0.5 * FLYWHEEL_SPEED) {
                    "The pumpjack turns at ${pumpjack.cell.kinetic.node.angularVelocity}"
                }

                previousAngle = pumpjack.cell.crankAngle
                turns = pumpjack.tank.amount / OPTIONS.strokeVolume
            }
        }

        sequence.thenExecuteFor(200) {
            pumpjack.cell.graph.runSuspended {
                val angle = pumpjack.cell.crankAngle
                val step = (angle - previousAngle + PI).mod(2.0 * PI) - PI

                turns += abs(step) / (2.0 * PI)
                previousAngle = angle
            }
        }

        sequence.thenExecute {
            val pumped = pumpjack.tank.amount

            checkThat(turns > 2.0) {
                "The crank only made $turns turns"
            }

            checkClose(turns * OPTIONS.strokeVolume, pumped, OPTIONS.strokeVolume, "Pumped oil after $turns strokes")

            checkThat(initial - helper.oilInRocks(0, 1, 2) >= pumped) {
                "More oil was pumped than the rock lost"
            }
        }.thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackCollectsGasOnItsRightSideAndStopsWithoutRoomForIt(helper: GameTestHelper) {
        helper.placeColumn(ROCK, ROCK, ROCK)

        val pumpjack = helper.placePumpjack()
        val wellhead = helper.level.getBlockEntity(pumpjack.wellheadPos)!!

        checkThat(
            Direction.entries.none { pumpjack.getCapability(ForgeCapabilities.FLUID_HANDLER, it).isPresent }
        ) {
            "A pipe can take oil out of the gearbox"
        }

        fun drain(side: Direction) = wellhead.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().get()
            .drain(1000, IFluidHandler.FluidAction.EXECUTE)

        pumpjack.work(3, volume = 10.0)

        checkClose(30.0 * OPTIONS.gasPerOil, pumpjack.gasTank.amount, 1e-6, "Collected gas")

        val gas = drain(Direction.EAST)
        val oil = drain(Direction.WEST)

        checkThat(gas.fluid == Eln2ForgeFluids.METHANE.get() && gas.amount == 300) {
            "The right side of the wellhead gave ${gas.amount} mB of ${gas.displayName.string}"
        }

        checkThat(oil.fluid == Eln2ForgeFluids.CRUDE_OIL.get() && oil.amount == 30) {
            "The left side of the wellhead gave ${oil.amount} mB of ${oil.displayName.string}"
        }

        pumpjack.gasTank.mergeStack(
            FractionalFluidStack(Eln2ForgeFluids.METHANE.get(), OPTIONS.gasTankCapacity - 50.0), false
        )

        pumpjack.work(2, volume = 10.0)

        checkClose(50.0 / OPTIONS.gasPerOil, pumpjack.tank.amount, 1e-6, "Oil pumped until the gas tank is full")
        checkClose(OPTIONS.gasTankCapacity, pumpjack.gasTank.amount, 1e-6, "Gas in the full tank")

        checkThat(pumpjack.well.status == PumpjackWell.Status.GasTankFull) {
            "The status with a full gas tank is ${pumpjack.well.status}"
        }

        drain(Direction.EAST)
        pumpjack.well.requestScan()
        pumpjack.work(1, volume = 10.0)

        checkThat(pumpjack.well.status == PumpjackWell.Status.Pumping) {
            "The status with room for gas is ${pumpjack.well.status}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackKeepsItsContentsWhenSaved(helper: GameTestHelper) {
        helper.placeColumn(ROCK, ROCK)

        val pumpjack = helper.placePumpjack()

        pumpjack.addCasings(7)
        pumpjack.work(3, volume = 11.0)

        val tag = pumpjack.saveWithoutMetadata()

        pumpjack.work(3, volume = 11.0)
        pumpjack.casings.extractItem(0, 7, false)
        pumpjack.load(tag)

        checkClose(33.0, pumpjack.tank.amount, 1e-6, "Loaded oil")
        checkClose(33.0 * OPTIONS.gasPerOil, pumpjack.gasTank.amount, 1e-6, "Loaded gas")

        checkThat(pumpjack.casings.getStackInSlot(0).count == 7) {
            "Expected 7 casings, got ${pumpjack.casings.getStackInSlot(0)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakingThePumpjackRemovesAllOfItAndLeavesTheWell(helper: GameTestHelper) {
        helper.placeColumn(CASING, ROCK)

        helper.placePumpjack().addCasings(3)
        helper.level.destroyBlock(helper.absolutePos(WELL_TOP.above(2)), true)

        helper.runAfterDelay(2) {
            BlockPos.betweenClosed(POSITION.offset(0, 0, -3), POSITION.offset(0, 3, 0)).forEach {
                helper.assertBlockPresent(Blocks.AIR, it.immutable())
            }

            helper.assertBlockPresent(CASING, WELL_TOP)
            helper.assertItemEntityCountIs(Eln2Petroleum.WELL_CASING.item.get(), POSITION, 6.0, 3)
            helper.assertItemEntityCountIs(Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get(), POSITION, 6.0, 1)
            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pumpjackDoesNotDrillThroughProtectedBlocks(helper: GameTestHelper) {
        helper.placeColumn(Blocks.DIRT, Blocks.STONE, ROCK)

        val pumpjack = helper.placePumpjack()

        pumpjack.addCasings(5)

        helper.withProtectedBlock(WELL_TOP.below()) {
            pumpjack.work(6)
        }

        helper.assertBlockPresent(CASING, WELL_TOP)
        helper.assertBlockPresent(Blocks.STONE, WELL_TOP.below())

        checkThat(pumpjack.casings.getStackInSlot(0).count == 4) {
            "The pumpjack has ${pumpjack.casings.getStackInSlot(0).count} of 5 casings left after one block"
        }

        checkThat(pumpjack.well.status == PumpjackWell.Status.Blocked) {
            "The status over a protected block is ${pumpjack.well.status}"
        }

        helper.succeed()
    }
}
