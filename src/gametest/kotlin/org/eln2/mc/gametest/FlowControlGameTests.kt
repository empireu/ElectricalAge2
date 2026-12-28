package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.fluid.*
import org.eln2.mc.common.content.fluid.FluidPipeBlockEntity.ModuleType
import org.eln2.mc.common.content.modules.Eln2FlowControl
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.MultipleFluidTank
import org.eln2.mc.common.fluids.foundation.MultipleFractionalFluidTank
import org.eln2.mc.common.parts.foundation.Part

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FlowControlGameTests {
    private const val SETTLE_TICKS = 10
    private const val FLOW_TICKS = 40
    private const val TICKS_PER_SECOND = 20.0
    private const val DEVICE_X = 6
    private const val AMOUNT_TOLERANCE = 1e-6

    private val WATER: Fluid get() = Fluids.WATER
    private val STEAM: Fluid get() = Eln2ForgeFluids.STEAM.source.get()

    private fun tank(capacity: Double, amount: Double = 0.0, fluid: Fluid = WATER) =
        MultipleFractionalFluidTank(capacity, false).also {
            if (amount > 0.0) {
                it.fillFractional(FractionalFluidStack(fluid, amount), FluidAction.EXECUTE)
            }
        }

    private fun GameTestHelper.placePipe(position: BlockPos): FluidPipeBlockEntity {
        setBlock(position, Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get())

        return getBlockEntity(position) as? FluidPipeBlockEntity
            ?: gameTestFail("There is no pipe at $position")
    }

    private fun FluidPipeBlockEntity.attach(handler: IFluidHandler, module: ModuleType) {
        val endpoint = FluidPipeNetwork.Endpoint(handler, this, Direction.UP)

        val endpoints = if (module.networkImportsFromEndpoint) {
            network.importEndpointsByPipe
        }
        else {
            network.exportEndpointsByPipe
        }

        endpoints.getOrPut(this) { ArrayList() }.add(endpoint)
        network.endpointsCache.clear()
        modules[Direction.UP.get3DDataValue()] = module
    }

    private fun <T : FlowDeviceBlockEntity<*>> GameTestHelper.placeDevice(block: Block, z: Int = 6): T {
        @Suppress("UNCHECKED_CAST")
        return placeCellBlock(arenaPosition(DEVICE_X, z), block) as T
    }

    private fun GameTestHelper.placeReference(z: Int, value: Double) =
        placePart(DEVICE_X, z, Eln2Signal.SIGNAL_REFERENCE_PART).also { it.setReference(value) }

    private fun Part.setReference(value: Double) = graph().runSuspended {
        cellAs<SignalReferenceCell>().value = value
    }

    private class Line(val inletPipe: FluidPipeBlockEntity, val outletPipe: FluidPipeBlockEntity)

    private fun GameTestHelper.placeLine(z: Int = 6) = Line(
        placePipe(arenaPosition(DEVICE_X - 1, z)),
        placePipe(arenaPosition(DEVICE_X + 1, z))
    )

    private fun Line.attach(source: IFluidHandler, destination: IFluidHandler) {
        checkThat(inletPipe.network !== outletPipe.network) {
            "The device should keep the two pipes apart"
        }

        inletPipe.attach(source, ModuleType.ExtractionValve)
        outletPipe.attach(destination, ModuleType.InsertionValve)
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalValveOpensAboveItsThreshold(helper: GameTestHelper) {
        val valve = helper.placeDevice<SignalValveBlockEntity>(Eln2FlowControl.SIGNAL_VALVE_BLOCK.block.get())
        val reference = helper.placeReference(7, 30.0)
        val line = helper.placeLine()
        val source = tank(1000.0, 500.0)
        val destination = tank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                line.attach(source, destination)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkThat(!valve.cell.isOpen) {
                    "The valve should stay closed at 30 V"
                }

                checkClose(0.0, destination.amount, AMOUNT_TOLERANCE, "Water behind the closed valve")
                reference.setReference(70.0)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkThat(valve.cell.isOpen) {
                    "The valve should open at 70 V"
                }

                checkThat(destination.amount > FLOW_TICKS - 10.0) {
                    "Only ${destination.amount} mB passed the open valve"
                }

                checkClose(500.0, source.amount + destination.amount, AMOUNT_TOLERANCE, "Total water")
                valve.invert(helper.makeMockPlayer())
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                checkThat(!valve.cell.isOpen) {
                    "The inverted valve should close at 70 V"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun flowMeterMeasuresTheMassOfLiquidsAndGasesAlike(helper: GameTestHelper) {
        val meters = listOf(3 to WATER, 9 to STEAM).map { (z, fluid) ->
            val meter = helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get(), z)
            val line = helper.placeLine(z)
            val source = tank(100_000.0, 50_000.0, fluid)
            val destination = tank(100_000.0)

            helper.startSequence().thenExecuteAfter(SETTLE_TICKS) {
                line.attach(source, destination)
            }

            meter
        }

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS + 2 * FLOW_TICKS) {
                meters.forEach {
                    checkClose(20.0, it.cell.massFlow, 0.1, "Flow of one pipe connection in kg/s")

                    val signal = it.cell.graph.runSuspended { it.cell.signals.outputSource.signal }

                    checkClose(40.0, signal, 0.5, "Signal at a full scale of 50 kg/s")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun flowControllerHoldsTheFlowThatTheSignalAsksFor(helper: GameTestHelper) {
        val controller = helper.placeDevice<FlowControllerBlockEntity>(
            Eln2FlowControl.FLOW_CONTROLLER_BLOCK.block.get()
        )

        helper.placeReference(7, 25.0)

        val line = helper.placeLine()
        val source = tank(1000.0, 500.0)
        val destination = tank(1000.0)
        var initialAmount = 0.0

        controller.cell.fullScale = 20.0

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                line.attach(source, destination)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                initialAmount = destination.amount
            }
            .thenExecuteAfter(FLOW_TICKS) {
                val expectedFlow = 20.0 * signalAtInput(25.0) / 100.0
                val expectedAmount = expectedFlow * FLOW_TICKS / TICKS_PER_SECOND

                checkClose(expectedAmount, destination.amount - initialAmount, 0.3, "Water that passed in mB")
                checkClose(expectedFlow, controller.cell.massFlow, 0.1, "Measured flow in kg/s")
                checkClose(500.0, source.amount + destination.amount, AMOUNT_TOLERANCE, "Total water")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun slowFlowStillReachesTanksThatTakeWholeMillibuckets(helper: GameTestHelper) {
        val controller = helper.placeDevice<FlowControllerBlockEntity>(
            Eln2FlowControl.FLOW_CONTROLLER_BLOCK.block.get()
        )

        val line = helper.placeLine()
        val source = tank(1000.0, 500.0)
        val destination = MultipleFluidTank(1000, false)

        controller.cell.fullScale = 5.0

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                line.attach(source, destination)
            }
            .thenExecuteAfter(2 * FLOW_TICKS) {
                val expected = 5.0 * 2 * FLOW_TICKS / TICKS_PER_SECOND
                val amount = destination.getFluidInTank(0).amount.toDouble()

                checkClose(expected, amount, 2.0, "Water that passed in mB")
                checkClose(500.0, source.amount + amount, AMOUNT_TOLERANCE, "Total water")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun parallelDevicesDoNotLoseFluidAtAFullTank(helper: GameTestHelper) {
        val capacity = 60.0
        val source = tank(1000.0, 500.0)
        val destination = tank(capacity)
        val rows = listOf(5, 7)

        rows.forEach { helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get(), it) }

        val inlets = (5..7).map { helper.placePipe(arenaPosition(DEVICE_X - 1, it)) }
        val outlets = (5..7).map { helper.placePipe(arenaPosition(DEVICE_X + 1, it)) }

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                Line(inlets[1], outlets[1]).attach(source, destination)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkThat(destination.amount > FLOW_TICKS - 5.0) {
                    "Only ${destination.amount} mB arrived"
                }
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(capacity, destination.amount, 1e-3, "Water in the full tank")
                destination.drainFractional(0.5, FluidAction.EXECUTE)
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                // The pipes can hold back what did not fit, until there is room for it.
                destination.drainFractional(0.5, FluidAction.EXECUTE)
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                checkClose(capacity, destination.amount, 1e-3, "Water in the tank that is full again")
                checkClose(499.0, source.amount + destination.amount, 1e-3, "Total water")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun aCircleOfDevicesComesToRest(helper: GameTestHelper) {
        val forward = helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get(), 5)

        helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get(), 7).also {
            helper.setBlock(
                arenaPosition(DEVICE_X, 7),
                it.blockState.setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)
            )
        }

        val left = (5..7).map { helper.placePipe(arenaPosition(DEVICE_X - 1, it)) }
        (5..7).forEach { helper.placePipe(arenaPosition(DEVICE_X + 1, it)) }

        val source = tank(1000.0, 500.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                left[1].attach(source, ModuleType.ExtractionValve)

                val inlet = forward.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST)
                    .resolve()
                    .get()

                checkThat(!inlet.isFluidValid(0, FluidStack(WATER, 1))) {
                    "Nothing in the circle takes water"
                }
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                checkClose(500.0, source.amount, AMOUNT_TOLERANCE, "Water in the source")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun aPipeBehindTheMeterPullsOutOfTheTankInFrontOfIt(helper: GameTestHelper) {
        val meter = helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get())
        val tankPosition = arenaPosition(DEVICE_X - 1, 6)

        helper.placeBlock(tankPosition, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())

        val tankHandler = helper.getBlockEntity(tankPosition)!!
            .getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.EAST)
            .resolve()
            .get() as IFractionalFluidHandler

        tankHandler.fillFractional(FractionalFluidStack(WATER, 200.0), FluidAction.EXECUTE)

        val outletPipe = helper.placePipe(arenaPosition(DEVICE_X + 1, 6))
        val destination = tank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                outletPipe.attach(destination, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(2 * FLOW_TICKS) {
                checkClose(20.0, meter.cell.massFlow, 0.1, "Measured flow in kg/s")
                checkClose(200.0, tankHandler.storedAmount + destination.amount, 1e-3, "Total water")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fluidDoesNotGoBackThroughADevice(helper: GameTestHelper) {
        val meter = helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get())
        val line = helper.placeLine()
        val source = tank(1000.0, 500.0)
        val destination = tank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                line.outletPipe.attach(source, ModuleType.ExtractionValve)
                line.inletPipe.attach(destination, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(500.0, source.amount, AMOUNT_TOLERANCE, "Water behind the meter")

                Direction.entries.forEach { side ->
                    val isPort = side == Direction.WEST || side == Direction.EAST

                    checkThat(meter.getCapability(ForgeCapabilities.FLUID_HANDLER, side).isPresent == isPort) {
                        "Only the left and the right side should take fluid, not $side"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun flowDevicesKeepTheirSettings(helper: GameTestHelper) {
        val valve = helper.placeDevice<SignalValveBlockEntity>(Eln2FlowControl.SIGNAL_VALVE_BLOCK.block.get(), 3)
        val meter = helper.placeDevice<FlowMeterBlockEntity>(Eln2FlowControl.FLOW_METER_BLOCK.block.get(), 9)

        valve.cell.threshold = 12.0
        valve.cell.inverted = true
        meter.cell.fullScale = 5000.0

        val valveData = valve.cell.createTag()
        val meterData = meter.cell.createTag()

        valve.cell.threshold = 90.0
        valve.cell.inverted = false
        meter.cell.fullScale = 1.0

        valve.cell.loadTag(valveData)
        meter.cell.loadTag(meterData)

        checkClose(12.0, valve.cell.threshold, 1e-9, "Threshold")
        checkClose(1000.0, meter.cell.fullScale, 1e-9, "The full scale is limited")
        checkThat(valve.cell.inverted) {
            "The valve should stay inverted"
        }

        helper.succeed()
    }
}
