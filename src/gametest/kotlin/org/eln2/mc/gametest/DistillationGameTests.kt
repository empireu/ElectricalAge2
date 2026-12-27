package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.content.processing.PhaseChangeModuleCell.PhaseChangeSimulation.TransferBuffer
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DistillationGameTests {
    private const val LINK_TICKS = 5
    private const val COKE_GAS_FLOW = 2.0
    private const val EXCESSIVE_COKE_GAS_FLOW = 20.0
    private const val COKE_GAS_CONDENSATION_POINT = 394.95
    private const val FUEL_GAS_SHARE = 0.13

    private class Outflow {
        var fuelGas = 0.0
        var cokeGas = 0.0

        fun pull(module: PhaseChangeModuleBlockEntity) {
            val probe = module.topFaceHandler.drainFractional(1.0, IFluidHandler.FluidAction.SIMULATE)

            if (probe.isEmpty) {
                return
            }

            val drained = module.topFaceHandler.drainFractional(
                probe.copyWithAmount(100.0), IFluidHandler.FluidAction.EXECUTE
            )

            if (drained.fluid == Eln2ForgeFluids.FUEL_GAS.get()) {
                fuelGas += drained.amount
            }
            else {
                cokeGas += drained.amount
            }
        }
    }

    private fun GameTestHelper.placeCondenser() = placeCellBlock(
        arenaPosition(6, 6), Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get()
    ) as PhaseChangeModuleBlockEntity

    private fun PhaseChangeModuleBlockEntity.hold(temperature: Double) {
        cell.graph.runSuspended {
            cell.wire.thermalBody.temperature = Quantity(temperature, KELVIN)
        }
    }

    private fun PhaseChangeModuleBlockEntity.feedCokeGas(amount: Double) = gasTank.fillFractional(
        FractionalFluidStack(Eln2ForgeFluids.COKE_GAS.source.get(), amount), IFluidHandler.FluidAction.EXECUTE
    )

    private fun GameTestHelper.placeTank(x: Int) = placeCellBlock(
        arenaPosition(x, 6), Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get()
    ) as PhaseChangeModuleBlockEntity

    @GameTest(template = ARENA)
    @JvmStatic
    fun emptiedTankTakesGasAgain(helper: GameTestHelper) {
        val tank = helper.placeTank(6)
        val position = helper.absolutePos(arenaPosition(6, 6))
        val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false)
        val emptyCapacity = tank.gasTank.remainingCapacity

        tank.liquidTank.fillFractional(FractionalFluidStack(Fluids.WATER, 3000.0), IFluidHandler.FluidAction.EXECUTE)
        tank.applyWrench(Eln2Tools.WRENCH.get(), UseOnContext(helper.makeMockPlayer(), InteractionHand.MAIN_HAND, hit))

        checkClose(0.0, tank.liquidTank.amount, 0.0, "Liquid after the wrench")
        checkClose(emptyCapacity, tank.gasTank.remainingCapacity, 1e-9, "Space for gas after the wrench")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun transferOfAMissingFluidIsSkipped(helper: GameTestHelper) {
        val source = helper.placeTank(5)
        val destination = helper.placeTank(6)

        helper.startSequence()
            .thenExecuteAfter(LINK_TICKS) {
                val sourceSimulation = source.cell.distillation
                val destinationSimulation = destination.cell.distillation

                sourceSimulation.prepareForSimulation()
                destinationSimulation.prepareForSimulation()

                try {
                    checkThat(destinationSimulation.targetBlockEntities[Direction.WEST.get3DDataValue()] === source) {
                        "The tanks are not linked"
                    }

                    sourceSimulation.outboundBuffers[Direction.EAST.get3DDataValue()].push(
                        Fluids.WATER, 10.0, TransferBuffer.TargetTank.Liquid
                    )

                    val failure = runCatching { destinationSimulation.transferPass() }.exceptionOrNull()

                    checkThat(failure == null) {
                        "The transfer failed with $failure"
                    }

                    checkClose(0.0, destination.liquidTank.amount, 0.0, "Liquid that came out of an empty tank")
                }
                finally {
                    sourceSimulation.finalizePass()
                    destinationSimulation.finalizePass()
                }
            }
            .thenSucceed()
    }

    private fun checkCooledCondenser(helper: GameTestHelper, isFedFirst: Boolean) {
        val module = helper.placeCondenser()
        val outflow = Outflow()
        var fed = 0.0

        helper.startSequence()
            .thenExecuteAfter(LINK_TICKS) {
                module.hold(300.0)
            }
            .thenExecuteFor(200) {
                module.hold(300.0)

                if (!isFedFirst) {
                    outflow.pull(module)
                }

                fed += module.feedCokeGas(COKE_GAS_FLOW)

                if (isFedFirst) {
                    outflow.pull(module)
                }
            }
            .thenExecute {
                val stored = module.gasTank.getAmountOf(Eln2ForgeFluids.FUEL_GAS.get())
                val waiting = module.gasTank.getAmountOf(Eln2ForgeFluids.COKE_GAS.get())

                checkClose(0.0, outflow.cokeGas, 0.0, "Coke gas in the outlet")
                checkClose((fed - waiting) * FUEL_GAS_SHARE, outflow.fuelGas + stored, 0.01, "Fuel gas")
                checkThat(stored <= COKE_GAS_FLOW) {
                    "$stored mB of fuel gas wait in the module"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun cooledCondenserFedFirstReleasesOnlyFuelGas(helper: GameTestHelper) =
        checkCooledCondenser(helper, isFedFirst = true)

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun cooledCondenserPulledFirstReleasesOnlyFuelGas(helper: GameTestHelper) =
        checkCooledCondenser(helper, isFedFirst = false)

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun condenserWithTooLittleCoolingLetsCokeGasThrough(helper: GameTestHelper) {
        val module = helper.placeCondenser()
        val outflow = Outflow()
        var fed = 0.0

        helper.startSequence()
            .thenExecuteAfter(LINK_TICKS) {
                module.hold(COKE_GAS_CONDENSATION_POINT)
            }
            .thenExecuteFor(300) {
                outflow.pull(module)
                fed += module.feedCokeGas(EXCESSIVE_COKE_GAS_FLOW)
            }
            .thenExecute {
                val coalTar = module.liquidTank.getAmountOf(Eln2ForgeFluids.COAL_TAR.source.get())
                val condensed = coalTar / (1.0 - FUEL_GAS_SHARE) * 100.0
                val waiting = module.gasTank.getAmountOf(Eln2ForgeFluids.COKE_GAS.get())
                val stored = module.gasTank.getAmountOf(Eln2ForgeFluids.FUEL_GAS.get())

                checkThat(outflow.cokeGas > 0.0 && outflow.fuelGas > 0.0) {
                    "${outflow.cokeGas} mB of coke gas and ${outflow.fuelGas} mB of fuel gas came out"
                }

                checkClose(fed, outflow.cokeGas + waiting + condensed, 0.1, "Coke gas in all places")
                checkClose(condensed * FUEL_GAS_SHARE, outflow.fuelGas + stored, 0.1, "Fuel gas in all places")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun moduleReleasesSteamJustBelowTheBoilingPoint(helper: GameTestHelper) {
        val module = helper.placeCondenser()
        val steam = Eln2ForgeFluids.STEAM.get()

        module.gasTank.fillFractional(FractionalFluidStack(steam, 500.0), IFluidHandler.FluidAction.EXECUTE)
        module.hold(373.15 - 1e-5)

        val released = module.topFaceHandler.drainFractional(1000.0, IFluidHandler.FluidAction.SIMULATE)

        checkThat(released.fluid == steam) {
            "The module released ${released.fluid.fluidType}"
        }

        checkClose(500.0, released.amount, 0.1, "Released steam")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun finishedGasesLeaveOneAfterTheOther(helper: GameTestHelper) {
        val module = helper.placeCondenser()
        val petroleumGas = Eln2ForgeFluids.PETROLEUM_GAS.get()
        val naphthaGas = Eln2ForgeFluids.NAPHTHA_GAS.get()

        module.gasTank.fillFractional(FractionalFluidStack(petroleumGas, 60.0), IFluidHandler.FluidAction.EXECUTE)
        module.gasTank.fillFractional(FractionalFluidStack(naphthaGas, 90.0), IFluidHandler.FluidAction.EXECUTE)
        module.hold(450.0)

        val first = module.topFaceHandler.drainFractional(100.0, IFluidHandler.FluidAction.EXECUTE)
        val second = module.topFaceHandler.drainFractional(100.0, IFluidHandler.FluidAction.EXECUTE)

        checkThat(first.fluid == naphthaGas && second.fluid == petroleumGas) {
            "The module released ${first.fluid.fluidType} and then ${second.fluid.fluidType}"
        }

        checkClose(90.0, first.amount, 1e-6, "Naphtha gas")
        checkClose(60.0, second.amount, 1e-6, "Petroleum gas")
        checkClose(0.0, module.gasTank.amount, 1e-6, "Gas left in the module")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun sideHoldsBackLiquidThatIsAboutToBoil(helper: GameTestHelper) {
        val module = helper.placeCondenser()
        val crudeOil = Eln2ForgeFluids.CRUDE_OIL.source.get()
        val stabilizedCrude = Eln2ForgeFluids.STABILIZED_CRUDE.source.get()

        module.liquidTank.fillFractional(FractionalFluidStack(crudeOil, 0.8), IFluidHandler.FluidAction.EXECUTE)
        module.liquidTank.fillFractional(FractionalFluidStack(stabilizedCrude, 0.5), IFluidHandler.FluidAction.EXECUTE)
        module.hold(400.0)

        val released = module.sideHandler.drainFractional(10.0, IFluidHandler.FluidAction.EXECUTE)

        checkThat(released.fluid == stabilizedCrude) {
            "The module released ${released.fluid.fluidType}"
        }

        checkClose(0.5, released.amount, 1e-6, "Stabilized crude")
        checkClose(0.8, module.liquidTank.getAmountOf(crudeOil), 1e-6, "Crude oil left in the module")
        helper.succeed()
    }
}
