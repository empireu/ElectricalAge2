package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.SteamCrackerBlockEntity
import org.eln2.mc.common.content.processing.SteamCrackerStatus

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object SteamCrackerGameTests {
    private val POSITION = arenaPosition(8, 8)
    private val EXECUTE = IFluidHandler.FluidAction.EXECUTE

    private fun GameTestHelper.placeCracker(): SteamCrackerBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get())

        return getBlockEntity(POSITION) as? SteamCrackerBlockEntity
            ?: gameTestFail("Could not place a steam cracker at $POSITION")
    }

    private fun GameTestHelper.port(side: Direction, height: Int = 0): IFluidHandler =
        level.getBlockEntity(absolutePos(POSITION.above(height)))
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)
            ?.resolve()
            ?.orElse(null)
            ?: gameTestFail("There is no fluid port in the $side at height $height")

    private fun IFluidHandler.fill(fluid: Fluid, amount: Int) = fill(FluidStack(fluid, amount), EXECUTE)

    private fun SteamCrackerBlockEntity.heatTo(kelvin: Double) = cell.graph.runSuspended {
        cell.thermal.thermalBody.temperature = Quantity(kelvin, KELVIN)
    }

    private fun SteamCrackerBlockEntity.checkStatus(expected: SteamCrackerStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected at ${cell.temperature}, progress $progress"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun steamCrackerSplitsPetroleumGasWhenItIsHotEnough(helper: GameTestHelper) {
        val cracker = helper.placeCracker()
        val feed = helper.port(Direction.NORTH)

        checkThat(feed.fill(Eln2ForgeFluids.PETROLEUM_GAS.get(), 1000) == 1000) {
            "The cracker does not take petroleum gas"
        }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                cracker.checkStatus(SteamCrackerStatus.NoFeed)
                feed.fill(Eln2ForgeFluids.STEAM.get(), 500)
            }
            .thenIdle(5)
            .thenExecute {
                cracker.checkStatus(SteamCrackerStatus.TooCold)
                cracker.heatTo(1200.0)
            }
            .thenIdle(2)
            .thenExecute { cracker.checkStatus(SteamCrackerStatus.TooHot) }
            .thenExecuteFor(120) { cracker.heatTo(1100.0) }
            .thenExecute {
                val west = helper.port(Direction.WEST, height = 1).drain(5000, EXECUTE)
                val east = helper.port(Direction.EAST, height = 1).drain(5000, EXECUTE)

                checkThat(west.isFluidStackIdentical(FluidStack(Eln2ForgeFluids.ETHYLENE.get(), 700))) {
                    "The west port gave ${west.amount} mB of ${west.displayName.string}, ${cracker.status}"
                }

                checkThat(east.isFluidStackIdentical(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 300))) {
                    "The east port gave ${east.amount} mB of ${east.displayName.string}"
                }

                checkThat(cracker.tanks.contents.all { it.isEmpty }) {
                    "Something is left in the tanks"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun dichloroethaneNeedsNoSteamAndLessHeat(helper: GameTestHelper) {
        val cracker = helper.placeCracker()

        helper.port(Direction.NORTH).fill(Eln2ForgeFluids.DICHLOROETHANE.get(), 10)

        helper.startSequence()
            .thenExecuteFor(5) { cracker.heatTo(1100.0) }
            .thenExecute { cracker.checkStatus(SteamCrackerStatus.TooHot) }
            .thenExecuteFor(120) { cracker.heatTo(790.0) }
            .thenExecute {
                val made = cracker.tanks.outputs.map { Pair(it.fluid, it.amount) }

                checkThat(
                    made == listOf(
                        Eln2ForgeFluids.VINYL_CHLORIDE.get() to 1000.0,
                        Eln2ForgeFluids.HYDROGEN_CHLORIDE.get() to 1000.0
                    )
                ) {
                    "The cracker made ${made.map { "${it.second} mB of ${it.first.fluidType}" }}, ${cracker.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bucketTakesTheFeedOutOfTheCracker(helper: GameTestHelper) {
        val petroleumGas = Eln2ForgeFluids.PETROLEUM_GAS
        val cracker = helper.placeCracker()

        helper.port(Direction.NORTH).fill(petroleumGas.get(), 2000)

        val fromPort = helper.clickWithBucket(POSITION, Direction.NORTH)
        val fromTop = helper.clickWithBucket(POSITION.above(), Direction.EAST)

        checkThat(fromPort.item == petroleumGas.bucket.get() && fromTop.item == petroleumGas.bucket.get()) {
            "The player holds $fromPort from the feed port and $fromTop from the upper block"
        }

        checkThat(cracker.tanks.contents.all { it.isEmpty }) {
            "Something is left in the tanks"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steamCrackerCoolsDownWhileItCracks(helper: GameTestHelper) {
        val cracker = helper.placeCracker()
        val feed = helper.port(Direction.NORTH)

        feed.fill(Eln2ForgeFluids.METHANE.get(), 16000)
        feed.fill(Eln2ForgeFluids.STEAM.get(), 16000)
        cracker.heatTo(1129.0)

        helper.startSequence()
            .thenIdle(40)
            .thenExecute {
                cracker.checkStatus(SteamCrackerStatus.Cracking)

                val power = !cracker.cell.reactionPower

                checkClose(-20000.0, power, 1.0, "Heat that the reaction takes up")

                checkThat(!cracker.cell.temperature < 1129.0) {
                    "The coil is still at ${cracker.cell.temperature}"
                }

                checkThat(helper.port(Direction.WEST).fill(Eln2ForgeFluids.METHANE.get(), 100) == 0) {
                    "A product port takes feed"
                }
            }
            .thenSucceed()
    }
}
