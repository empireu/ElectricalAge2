package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.content.FuelCellBlockEntity
import org.eln2.mc.common.content.FuelCellCell
import org.eln2.mc.common.content.ThermalConduitCell
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Hydrogen
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.PressureElectrolyzerBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HydrogenGameTests {
    private const val X = 8
    private const val Z = 8
    private const val START_TICKS = 60
    private const val MEASURING_TICKS = 40

    private val POSITION = arenaPosition(X, Z)
    private val ROOM_TEMPERATURE = Quantity<Temperature>(20.0, CELSIUS)
    private val HYDROGEN get() = Eln2ForgeFluids.HYDROGEN.source.get()
    private val METHANE get() = Eln2ForgeFluids.METHANE.source.get()

    private class FuelCellRig(helper: GameTestHelper, block: Block) {
        val sink: Part = helper.placePart(X - 2, Z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val machine: FuelCellBlockEntity
        val cell: FuelCellCell get() = machine.cell
        val options get() = cell.options

        init {
            helper.placePart(X - 1, Z, ELECTRICAL_WIRE_ITEM)
            machine = helper.placeCellBlock(POSITION, block) as FuelCellBlockEntity
            helper.placePart(X + 1, Z, ELECTRICAL_WIRE_ITEM)
            helper.placePart(X + 2, Z, GROUND_ITEM)
        }

        fun feed() = machine.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP)
            .resolve()
            .get()
            .fill(FluidStack(options.fuel, 10_000), FluidAction.EXECUTE)

        fun checkStatus(expected: FuelCellCell.Status) =
            checkThat(cell.status == expected) { "The fuel cell is ${cell.status} and not $expected" }
    }

    private fun checkRating(helper: GameTestHelper, block: Block) {
        val rig = FuelCellRig(helper, block)
        val options = rig.options
        var fuelBefore = 0.0
        var waterBefore = 0.0
        var temperatureBefore = 0.0

        rig.sink.setSourcePotential(!options.ratedPotential)
        rig.feed()

        fun temperature() = !rig.cell.thermal.thermalBody.temperature

        helper.startSequence()
            .thenExecuteFor(START_TICKS) { rig.feed() }
            .thenExecute {
                fuelBefore = rig.machine.fuelTank.amount
                waterBefore = rig.machine.waterTank.amount
                temperatureBefore = temperature()
            }
            .thenExecuteAfter(MEASURING_TICKS / 4) {
                val seconds = MEASURING_TICKS / 4 * SECONDS_PER_TICK
                val fuel = (fuelBefore - rig.machine.fuelTank.amount) / seconds
                val water = (rig.machine.waterTank.amount - waterBefore) / seconds
                val power = !rig.cell.outputPower
                val body = rig.cell.thermal.thermalBody
                val heat = (temperature() - temperatureBefore) * !body.mass * !body.material.specificHeat / seconds

                LOG.info("Fuel cell: $power W, ${rig.cell.outputCurrent}, $fuel mB/s, water $water mB/s, $heat W")
                rig.checkStatus(FuelCellCell.Status.Generating)
                checkClose(!options.ratedPower, power, 0.03 * !options.ratedPower, "Power")
                checkClose(options.ratedFuelFlow, fuel, 0.15 * options.ratedFuelFlow, "Fuel")
                checkClose(fuel * options.waterPerFuel, water, 1e-3 + 1e-3 * water, "Water")
                checkClose(!options.ratedHeat, heat, 0.15 * !options.ratedHeat, "Heat")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hydrogenFuelCellReachesItsRating(helper: GameTestHelper) =
        checkRating(helper, Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get())

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun methanolFuelCellReachesItsRating(helper: GameTestHelper) =
        checkRating(helper, Eln2Hydrogen.METHANOL_FUEL_CELL_BLOCK.block.get())

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fuelCellLimitsAShortCircuitAndStopsWithoutFuel(helper: GameTestHelper) {
        val rig = FuelCellRig(helper, Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get())

        rig.sink.setSourcePotential(0.0)

        helper.startSequence()
            .thenExecuteFor(100) { rig.feed() }
            .thenExecute {
                rig.checkStatus(FuelCellCell.Status.Overloaded)
                checkClose(!rig.options.maxCurrent, !rig.cell.outputCurrent, 10.0, "Current of a short circuit")
                rig.machine.fuelTank.drainFractional(3000.0, FluidAction.EXECUTE)
            }
            .thenExecuteAfter(90) {
                rig.checkStatus(FuelCellCell.Status.NoFuel)
                checkClose(0.0, !rig.cell.outputCurrent, 1.0, "Current without fuel")
                checkClose(0.0, rig.machine.fuelTank.amount, 1.0, "Hydrogen that is left")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fuelCellTakesNoCurrentFromTheGrid(helper: GameTestHelper) {
        val rig = FuelCellRig(helper, Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get())

        rig.sink.setSourcePotential(100.0)
        rig.feed()

        helper.startSequence()
            .thenExecuteAfter(START_TICKS) {
                rig.checkStatus(FuelCellCell.Status.NoLoad)
                checkClose(rig.options.fuelCapacity, rig.machine.fuelTank.amount, 1.0, "Hydrogen")
                checkClose(
                    !rig.cell.environmentData.ambientTemperature,
                    !rig.cell.thermal.thermalBody.temperature, 1.0, "Temperature"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hotFuelCellGivesLessPower(helper: GameTestHelper) {
        val rig = FuelCellRig(helper, Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get())

        fun heat(temperature: Double) = rig.cell.graph.runSuspended {
            rig.cell.thermal.thermalBody.temperature = Quantity(temperature, CELSIUS)
        }

        rig.sink.setSourcePotential(!rig.options.ratedPotential)

        helper.startSequence()
            .thenExecuteFor(START_TICKS) {
                heat(95.0)
                rig.feed()
            }
            .thenExecute {
                rig.checkStatus(FuelCellCell.Status.TooHot)
                checkThat(!rig.cell.outputCurrent < 0.4 * !rig.options.ratedCurrent) {
                    "It still gives ${rig.cell.outputCurrent}"
                }
            }
            .thenExecuteFor(20) { heat(111.0) }
            .thenExecute { checkClose(0.0, !rig.cell.outputCurrent, 1.0, "Current of a cell that is too hot") }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun twoRadiatorBlocksCoolTheHydrogenFuelCell(helper: GameTestHelper) {
        val rig = FuelCellRig(helper, Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get())
        val radiator = Eln2Wires.THERMAL_RADIATOR_BLOCK.block.get()
        val cells = listOf(1, 2).map {
            (helper.placeCellBlock(POSITION.south(it), radiator) as CellBlockEntity<*>).cell as ThermalConduitCell
        }

        val bodies = listOf(rig.cell.thermal.thermalBody) + cells.map { it.thermalWire.thermalBody }
        var energyBefore = 0.0

        fun energy() = bodies.sumOf { !it.energy }

        checkThat(rig.cell.connections.contains(cells.first())) { "The radiator block does not connect" }
        rig.sink.setSourcePotential(!rig.options.ratedPotential)

        helper.startSequence()
            .thenExecuteFor(20) { rig.feed() }
            .thenExecute {
                rig.cell.graph.runSuspended {
                    bodies.zip(listOf(84.0, 70.0, 61.0)).forEach { (body, temperature) ->
                        body.temperature = Quantity(temperature, CELSIUS)
                    }
                }
            }
            .thenExecuteFor(20) { rig.feed() }
            .thenExecute { energyBefore = energy() }
            .thenExecuteFor(80) { rig.feed() }
            .thenExecute {
                val temperatures = bodies.map { it.temperature .. CELSIUS }

                rig.checkStatus(FuelCellCell.Status.Generating)
                LOG.info("Fuel cell with two radiator blocks: $temperatures C, from $energyBefore J to ${energy()} J")
                checkThat(energy() < energyBefore) { "The radiators don't get rid of the heat, $temperatures C" }
                checkThat(temperatures.first() < 85.0) { "The cell heats up to ${temperatures.first()} C" }
            }
            .thenSucceed()
    }

    private fun GameTestHelper.placeElectrolyzer(): PressureElectrolyzerBlockEntity {
        val source = placePart(X - 2, Z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(X - 1, Z, ELECTRICAL_WIRE_ITEM)

        val machine = placeCellBlock(
            POSITION, Eln2Hydrogen.PRESSURE_ELECTROLYZER_BLOCK.block.get()
        ) as PressureElectrolyzerBlockEntity

        placePart(X + 1, Z, ELECTRICAL_WIRE_ITEM)
        placePart(X + 2, Z, GROUND_ITEM)
        source.setSourcePotential(240.0)

        return machine
    }

    private fun PressureElectrolyzerBlockEntity.feed() = getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.SOUTH)
        .resolve()
        .get()
        .fill(FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE)

    private fun PressureElectrolyzerBlockEntity.checkStatus(expected: PressureElectrolyzerBlockEntity.Status) =
        checkThat(status == expected) { "The electrolyzer is $status and not $expected" }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun electrolyzerFillsTheLinedTankAtHighPressure(helper: GameTestHelper) {
        helper.placeBigBlockFacingNorth(
            POSITION.north(), Eln2ForgeFluids.LARGE_LINED_PRESSURE_TANK_BLOCK_ITEM.get()
        )

        val tank = helper.getBlockEntity(POSITION.north()) as PressureTankBlockEntity
        val machine = helper.placeElectrolyzer()
        val capacity = 50.0 * tank.options.volume

        checkClose(capacity, tank.roomFor(HYDROGEN), 1e-6, "Room for hydrogen in the lined tank")

        val almostFull = capacity - 400.0 * START_TICKS * SECONDS_PER_TICK - 3000.0
        var hydrogenBefore = 0.0
        var waterBefore = 0.0

        tank.compress(HYDROGEN, almostFull, ROOM_TEMPERATURE)

        fun stored() = tank.content.parent.amount

        helper.startSequence()
            .thenExecuteAfter(5) {
                machine.checkStatus(PressureElectrolyzerBlockEntity.Status.NoWater)
                machine.feed()
            }
            .thenExecuteAfter(START_TICKS) {
                machine.checkStatus(PressureElectrolyzerBlockEntity.Status.Working)
                hydrogenBefore = stored()
                waterBefore = machine.waterTank.amount
            }
            .thenExecuteAfter(MEASURING_TICKS) {
                val seconds = MEASURING_TICKS * SECONDS_PER_TICK
                val flow = (stored() - hydrogenBefore) / seconds
                val power = !machine.cell.inputPower
                val expected = Eln2Hydrogen.PRESSURE_ELECTROLYZER_OPTIONS.flow(50.0)

                LOG.info("Pressure electrolyzer: $flow mB/s at ${tank.pressure} bar for $power W")
                checkClose(20_000.0, power, 400.0, "Power of the electrolyzer")
                checkClose(expected, flow, 0.05 * expected, "Hydrogen")
                checkClose(flow * seconds / 200.0, waterBefore - machine.waterTank.amount, 1e-3, "Water")
                checkThat(machine.oxygenTank.amount > 500.0) { "There is no oxygen" }
            }
            .thenExecuteAfter(150) {
                machine.checkStatus(PressureElectrolyzerBlockEntity.Status.TankFull)
                checkThat(stored() <= capacity + 1e-6 && stored() > capacity - 100.0) {
                    "The tank holds ${stored()} of $capacity mB"
                }
                checkThat(!machine.cell.inputPower < 1.0) { "It takes power for a full tank" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun electrolyzerNeedsATankWithoutOtherGas(helper: GameTestHelper) {
        val machine = helper.placeElectrolyzer()

        machine.feed()

        helper.startSequence()
            .thenExecuteAfter(20) {
                machine.checkStatus(PressureElectrolyzerBlockEntity.Status.NoTank)
                checkThat(!machine.cell.inputPower < 1.0) { "It takes power without a tank" }

                helper.placeBigBlockFacingNorth(
                    POSITION.north(), Eln2ForgeFluids.STEEL_PRESSURE_TANK_BLOCK_ITEM.get()
                )

                (helper.getBlockEntity(POSITION.north()) as PressureTankBlockEntity)
                    .compress(METHANE, 100.0, ROOM_TEMPERATURE)
            }
            .thenExecuteAfter(20) { machine.checkStatus(PressureElectrolyzerBlockEntity.Status.OtherGas) }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hydrogenIsStillNoNormalFuel(helper: GameTestHelper) {
        checkThat(FluidFuelManager.getFuel(HYDROGEN) == null) { "Hydrogen burns as a normal fuel" }
        helper.succeed()
    }
}
