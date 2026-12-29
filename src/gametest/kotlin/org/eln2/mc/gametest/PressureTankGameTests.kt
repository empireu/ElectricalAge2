package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.GasCompressorBlockEntity
import org.eln2.mc.common.content.processing.GasCompressorOptions
import org.eln2.mc.common.content.processing.GasCompressorStatus
import org.eln2.mc.common.content.processing.MotorProcessingCell
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PressureTankGameTests {
    private const val COMPRESSOR_X = 8
    private const val COMPRESSOR_Z = 8
    private const val VOLUME = 8000.0
    private const val SPIN_UP_TICKS = 200
    private const val MEASURING_TICKS = 100

    private val ROOM_TEMPERATURE: Quantity<Temperature> = Quantity(20.0, CELSIUS)
    private val METHANE: Fluid get() = Eln2ForgeFluids.METHANE.source.get()
    private val HYDROGEN: Fluid get() = Eln2ForgeFluids.HYDROGEN.source.get()
    private val STEEL_TANK get() = Eln2ForgeFluids.STEEL_PRESSURE_TANK_BLOCK_ITEM.get()

    private fun GameTestHelper.placeTank(position: BlockPos, item: Item): PressureTankBlockEntity {
        placeBigBlockFacingNorth(position, item)

        return getBlockEntity(position) as? PressureTankBlockEntity
            ?: gameTestFail("Could not place a pressure tank at $position")
    }

    private fun GameTestHelper.portAt(position: BlockPos, side: Direction) =
        level.getBlockEntity(absolutePos(position))
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)
            ?.resolve()
            ?.orElse(null) as? IFractionalFluidHandler

    private fun GameTestHelper.placeMotorCompressor(
        machine: Eln2Processing.ProcessingMachineRegistryItem,
        potential: Double
    ): GasCompressorBlockEntity<*> {
        val source = placePart(COMPRESSOR_X - 2, COMPRESSOR_Z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(COMPRESSOR_X - 1, COMPRESSOR_Z, ELECTRICAL_WIRE_ITEM)

        val compressor = placeCellBlock(
            arenaPosition(COMPRESSOR_X, COMPRESSOR_Z), machine.blockAndItem.block.get()
        ) as GasCompressorBlockEntity<*>

        placePart(COMPRESSOR_X + 1, COMPRESSOR_Z, ELECTRICAL_WIRE_ITEM)
        placePart(COMPRESSOR_X + 2, COMPRESSOR_Z, GROUND_ITEM)
        source.setSourcePotential(potential)

        return compressor
    }

    private fun GasCompressorBlockEntity<*>.feed(fluid: Fluid) =
        intake.fillFractional(FractionalFluidStack(fluid, 1000.0), FluidAction.EXECUTE)

    @GameTest(template = ARENA)
    @JvmStatic
    fun steelTankTakesLessHydrogenThanMethane(helper: GameTestHelper) {
        val first = helper.placeTank(arenaPosition(4, 7), STEEL_TANK)
        val second = helper.placeTank(arenaPosition(7, 7), STEEL_TANK)
        val aluminium = helper.placeTank(
            arenaPosition(10, 7), Eln2ForgeFluids.ALUMINIUM_PRESSURE_TANK_BLOCK_ITEM.get()
        )

        fun PressureTankBlockEntity.press(fluid: Fluid) = compress(fluid, 1e9, ROOM_TEMPERATURE)

        checkClose(50.0 * VOLUME, first.press(METHANE), 1e-3, "Methane in steel")
        checkClose(50.0, first.pressure, 1e-6, "Pressure of the methane")
        checkClose(10.0 * VOLUME, second.press(HYDROGEN), 1e-3, "Hydrogen in steel")
        checkClose(0.0, second.press(METHANE), 1e-6, "Methane on top of the hydrogen")
        checkClose(50.0 * VOLUME, aluminium.press(HYDROGEN), 1e-3, "Hydrogen in aluminium")

        listOf(
            Fluids.WATER,
            Eln2ForgeFluids.STEAM.source.get(),
            Eln2ForgeFluids.PRESSURE_STEAM.source.get(),
            Eln2ForgeFluids.HHO_GAS.source.get()
        ).forEach {
            checkThat(!PressureTankBlockEntity.isStorable(it)) { "The tank takes $it" }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pipesOnlyTakeGasOutOfThePressureTank(helper: GameTestHelper) {
        val position = arenaPosition(4, 7)
        val large = arenaPosition(9, 9)
        val tank = helper.placeTank(position, STEEL_TANK)
        val largeTank = helper.placeTank(large, Eln2ForgeFluids.LARGE_PRESSURE_TANK_BLOCK_ITEM.get())

        tank.compress(METHANE, 20_000.0, ROOM_TEMPERATURE)
        largeTank.compress(METHANE, 20_000.0, ROOM_TEMPERATURE)

        listOf(
            position to Direction.WEST,
            position.above() to Direction.UP,
            large to Direction.SOUTH,
            large.east() to Direction.SOUTH,
            large.north(3) to Direction.NORTH,
            large.east().north(3) to Direction.NORTH
        ).forEach { (block, side) ->
            val port = helper.portAt(block, side)
                ?: gameTestFail("There is no port at $block")

            checkClose(
                0.0, port.fillFractional(FractionalFluidStack(METHANE, 100.0), FluidAction.EXECUTE), 1e-9,
                "Gas from a pipe"
            )
            checkClose(100.0, port.drainFractional(100.0, FluidAction.EXECUTE).amount, 1e-6, "Gas into a pipe")
        }

        checkThat(helper.portAt(large.north(), Direction.WEST) == null) { "The wall of the large tank has a port" }
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun industrialCompressorFillsATankNearItsLimit(helper: GameTestHelper) {
        val compressor = helper.placeMotorCompressor(Eln2Processing.GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR, 240.0)
        val tank = helper.placeTank(arenaPosition(COMPRESSOR_X, COMPRESSOR_Z - 1), STEEL_TANK)
        val cell = compressor.cell as MotorProcessingCell

        tank.compress(METHANE, 45.0 * VOLUME, ROOM_TEMPERATURE)

        var initialAmount = 0.0

        helper.startSequence()
            .thenExecuteFor(SPIN_UP_TICKS) { compressor.feed(METHANE) }
            .thenExecute { initialAmount = tank.content.parent.amount }
            .thenExecuteFor(MEASURING_TICKS) { compressor.feed(METHANE) }
            .thenExecute {
                val flow = (tank.content.parent.amount - initialAmount) / (MEASURING_TICKS * SECONDS_PER_TICK)
                val (current, speed) = cell.graph.runSuspended {
                    Pair(abs(cell.motor.armatureResistor.current), cell.processingSpeed)
                }

                val work = flow * !GasCompressorOptions.workPerMillibucket(tank.pressure)

                LOG.info("Compressor: $flow mB/s, $current A, speed $speed, $work W into the gas, " +
                    "${cell.thermalWire.thermalBody.temperature}")

                checkClose(80.0, flow, 8.0, "Flow into the tank")
                checkThat(current * 240.0 > work && current * 240.0 < work * 1.25) {
                    "The motor takes ${current * 240.0} W for $work W of work"
                }
                checkThat(compressor.status == GasCompressorStatus.Running) { "It is ${compressor.status}" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun compressorStopsAtAFullTank(helper: GameTestHelper) {
        val compressor = helper.placeMotorCompressor(Eln2Processing.GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR, 240.0)
        val tank = helper.placeTank(arenaPosition(COMPRESSOR_X, COMPRESSOR_Z - 1), STEEL_TANK)

        tank.compress(HYDROGEN, 10.0 * VOLUME - 50.0, ROOM_TEMPERATURE)

        helper.startSequence()
            .thenExecuteFor(400) { compressor.feed(HYDROGEN) }
            .thenExecute {
                checkClose(10.0, tank.pressure, 1e-6, "Pressure of the hydrogen")
                checkThat(compressor.status == GasCompressorStatus.Full) { "It is ${compressor.status}" }
                checkThat(!compressor.cell.isActive) { "The compressor still runs" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun smallCompressorWorksWithTheBrushedMotor(helper: GameTestHelper) {
        val compressor = helper.placeMotorCompressor(Eln2Processing.GAS_COMPRESSOR_BRUSHED_DC_MOTOR, 50.0)
        val tank = helper.placeTank(
            arenaPosition(COMPRESSOR_X, COMPRESSOR_Z - 1),
            Eln2ForgeFluids.BRONZE_PRESSURE_TANK_BLOCK_ITEM.get()
        )

        tank.compress(METHANE, 9.0 * VOLUME, ROOM_TEMPERATURE)

        var initialAmount = 0.0

        helper.startSequence()
            .thenExecuteFor(SPIN_UP_TICKS) { compressor.feed(METHANE) }
            .thenExecute { initialAmount = tank.content.parent.amount }
            .thenExecuteFor(MEASURING_TICKS) { compressor.feed(METHANE) }
            .thenExecute {
                val flow = (tank.content.parent.amount - initialAmount) / (MEASURING_TICKS * SECONDS_PER_TICK)

                checkClose(2.2, flow, 0.4, "Flow into the bronze tank")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun compressorWithoutATankKeepsItsGas(helper: GameTestHelper) {
        val compressor = helper.placeMotorCompressor(Eln2Processing.GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR, 240.0)

        compressor.feed(METHANE)

        helper.startSequence()
            .thenExecuteAfter(SPIN_UP_TICKS) {
                checkClose(1000.0, compressor.intake.amount, 1e-6, "Gas in the compressor")
                checkThat(compressor.status == GasCompressorStatus.NoTank) { "It is ${compressor.status}" }
                checkThat(!compressor.cell.isActive) { "The compressor runs without a tank" }
            }
            .thenSucceed()
    }
}
