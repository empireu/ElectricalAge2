package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.GasBearingRockBlock
import org.eln2.mc.common.content.GasWell
import org.eln2.mc.common.content.GasWellheadBlockEntity
import org.eln2.mc.common.content.ReservoirRockBlock
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GasWellheadGameTests {
    private const val PLENTY_OF_WORK = 1e6
    private const val FLYWHEEL_SPEED = 40.0
    private val POSITION = BlockPos(8, 6, 8)
    private val WELL_TOP = POSITION.below()
    private val OPTIONS get() = Eln2Petroleum.GAS_WELLHEAD_OPTIONS
    private val ROCK get() = Eln2Petroleum.GAS_BEARING_ROCK.get()

    private fun GameTestHelper.placeColumn(vararg blocks: Block) = blocks.forEachIndexed { depth, block ->
        setBlock(WELL_TOP.below(depth), block)
    }

    private fun GameTestHelper.placeWellhead(): GasWellheadBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get())

        return getBlockEntity(POSITION) as? GasWellheadBlockEntity
            ?: gameTestFail("Could not place a gas wellhead at $POSITION")
    }

    private fun GasWellheadBlockEntity.addCasings(count: Int) {
        casings.insertItem(0, ItemStack(Eln2Petroleum.WELL_CASING.item.get(), count), false)
    }

    private fun GasWellheadBlockEntity.work(updates: Int, work: Double = 0.0) = repeat(updates) {
        well.requestScan()
        well.update(SECONDS_PER_TICK, work)
    }

    private fun GasWellheadBlockEntity.checkStatus(expected: GasWell.Status) {
        checkThat(well.status == expected) {
            "The status is ${well.status} instead of $expected, depth ${well.depth}"
        }
    }

    private fun GameTestHelper.levelsLeft(vararg depths: Int) = depths.sumOf {
        ReservoirRockBlock.getSaturation(getBlockState(WELL_TOP.below(it))) ?: 0
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun wellheadDrillsToTheGasAndLetsItFlow(helper: GameTestHelper) {
        helper.placeColumn(Blocks.STONE, Blocks.DIRT, ROCK, ROCK, Blocks.BEDROCK)

        val wellhead = helper.placeWellhead()

        wellhead.work(1)
        wellhead.checkStatus(GasWell.Status.NeedsCasing)
        wellhead.addCasings(5)
        wellhead.work(1)
        wellhead.checkStatus(GasWell.Status.Drilling)
        wellhead.work(2, PLENTY_OF_WORK)
        wellhead.work(1)
        wellhead.checkStatus(GasWell.Status.Flowing)

        checkThat(wellhead.well.depth == 2 && wellhead.casings.getStackInSlot(0).count == 3) {
            "The well is ${wellhead.well.depth} deep with ${wellhead.casings.getStackInSlot(0).count} casings left"
        }

        val before = wellhead.tank.amount

        wellhead.work(10)

        val expected = 10 * SECONDS_PER_TICK * OPTIONS.maxFlowRate * wellhead.well.pressure

        checkClose(expected, wellhead.tank.amount - before, 1e-6, "Gas that came up")

        fun outlet(side: Direction) = wellhead.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve()

        val gas = outlet(Direction.EAST).get().drain(1000, IFluidHandler.FluidAction.EXECUTE)

        checkThat(gas.fluid == Eln2ForgeFluids.METHANE.get() && gas.amount > 0) {
            "The outlet gave ${gas.amount} mB of ${gas.displayName.string}"
        }

        checkThat(outlet(Direction.WEST).isPresent && outlet(Direction.SOUTH).isEmpty) {
            "The gas comes out on the wrong sides"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gasWellRunsDryWithoutLosingGas(helper: GameTestHelper) {
        helper.placeColumn(ROCK, ROCK, Blocks.BEDROCK)

        val wellhead = helper.placeWellhead()
        val initial = helper.levelsLeft(0, 1) * GasBearingRockBlock.GAS_PER_LEVEL
        var collected = 0.0

        wellhead.work(1)

        val fullPressure = OPTIONS.pressure(OPTIONS.fullPressureLevels)

        checkThat(wellhead.well.pressure < fullPressure && fullPressure == 1.0) {
            "Two rocks already have a pressure of ${wellhead.well.pressure}"
        }

        repeat((initial / OPTIONS.maxFlowRate / OPTIONS.minimumPressure / SECONDS_PER_TICK).toInt() + 100) {
            wellhead.well.update(SECONDS_PER_TICK, 0.0)
            collected += wellhead.tank.amount
            wellhead.tank.fluids.clear()
            wellhead.tank.incrementVersion()
        }

        checkClose(initial, collected, 1e-3, "Gas from the whole reservoir")

        checkThat(helper.levelsLeft(0, 1) == 0) {
            "${helper.levelsLeft(0, 1)} levels are left in the rock"
        }

        wellhead.work(1)
        wellhead.checkStatus(GasWell.Status.NeedsCasing)
        checkClose(0.0, wellhead.well.pressure, 1e-9, "Pressure of a dry well")
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun turningShaftDrillsAGasWell(helper: GameTestHelper) {
        helper.placeColumn(Blocks.DIRT, ROCK)
        helper.setBlock(POSITION.north().below(), Blocks.STONE)

        val wellhead = helper.placeWellhead()
        val flywheel = helper.placePart(POSITION.north(), Eln2Kinetic.IRON_FLYWHEEL_PART, facing = FacingDirection.SOUTH)
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        checkThat(wellhead.cell.connections.contains(flywheelCell)) {
            "The flywheel is not connected to the wellhead"
        }

        wellhead.addCasings(1)

        helper.startSequence()
            .thenExecuteFor(200) {
                flywheel.graph().runSuspended {
                    flywheelCell.kinetic.node.angularVelocity = FLYWHEEL_SPEED
                }
            }
            .thenExecute {
                wellhead.checkStatus(GasWell.Status.Flowing)

                checkThat(wellhead.tank.amount > 0.0) {
                    "No gas came up"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun wellheadDoesNotDrillThroughProtectedBlocks(helper: GameTestHelper) {
        helper.placeColumn(Blocks.DIRT, Blocks.STONE, ROCK)

        val wellhead = helper.placeWellhead()

        wellhead.addCasings(5)

        helper.withProtectedBlock(WELL_TOP.below()) {
            wellhead.work(6, PLENTY_OF_WORK)
        }

        helper.assertBlockPresent(Eln2Petroleum.WELL_CASING.get(), WELL_TOP)
        helper.assertBlockPresent(Blocks.STONE, WELL_TOP.below())

        checkThat(wellhead.casings.getStackInSlot(0).count == 4) {
            "The wellhead has ${wellhead.casings.getStackInSlot(0).count} of 5 casings left after one block"
        }

        wellhead.checkStatus(GasWell.Status.Blocked)
        helper.succeed()
    }
}
