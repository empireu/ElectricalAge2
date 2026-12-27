package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.BasicFuelBurnerBlockEntity
import org.eln2.mc.common.content.BasicFuelBurnerCell
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.FuelBurnerCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.processing.PhaseChangeModuleCell
import org.eln2.mc.common.fluids.foundation.FluidFuelManager

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FuelBurnerGameTests {
    private val POSITION = arenaPosition(8, 8)
    private val OPTIONS get() = Eln2HeatGenerators.FUEL_BURNER_OPTIONS
    private val HEAVY_OIL get() = Eln2ForgeFluids.HEAVY_OIL.get()
    private val FUEL_GAS get() = Eln2ForgeFluids.FUEL_GAS.get()

    private fun GameTestHelper.placeBurner(fluid: Fluid = HEAVY_OIL, amount: Int = 100): FuelBurnerBlockEntity {
        val burner = placeCellBlock(POSITION, Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()) as FuelBurnerBlockEntity

        if (amount > 0) {
            burner.tank.fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)
        }

        return burner
    }

    private fun <T> FuelBurnerBlockEntity.read(action: (FuelBurnerCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    private fun FuelBurnerBlockEntity.setTemperature(temperature: Double) = read {
        it.thermal.thermalBody.temperature = Quantity(temperature, KELVIN)
    }

    private fun FuelBurnerBlockEntity.temperature() = read { !it.thermal.thermalBody.temperature }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fuelBurnerTakesOnlyFuels(helper: GameTestHelper) {
        val burner = helper.placeBurner(amount = 0)

        val rejected = listOf(
            Fluids.WATER,
            Eln2ForgeFluids.HYDROGEN.get(),
            Eln2ForgeFluids.HHO_GAS.get(),
            Eln2ForgeFluids.BITUMEN.get(),
            Eln2ForgeFluids.COAL_TAR.get(),
            Eln2ForgeFluids.CREOSOTE.get()
        )

        rejected.forEach {
            val filled = burner.tank.fill(FluidStack(it, 100), IFluidHandler.FluidAction.EXECUTE)

            checkThat(filled == 0) {
                "The burner takes ${ForgeRegistries.FLUIDS.getKey(it)}"
            }
        }

        listOf(HEAVY_OIL, FUEL_GAS, Eln2ForgeFluids.NAPHTHA.get(), Eln2ForgeFluids.METHANE.get()).forEach {
            val filled = burner.tank.fill(FluidStack(it, 100), IFluidHandler.FluidAction.SIMULATE)

            checkThat(filled == 100) {
                "The burner does not take ${ForgeRegistries.FLUIDS.getKey(it)}"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pipesCannotTakeFuelOutOfABurnerButBucketsCan(helper: GameTestHelper) {
        val burner = helper.placeBurner(amount = 2000)

        Direction.entries.forEach { side ->
            val port = burner.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().get()

            checkThat(port.drain(1000, IFluidHandler.FluidAction.SIMULATE).isEmpty) {
                "The burner gives fuel back on its $side side"
            }

            checkThat(port.fill(FluidStack(HEAVY_OIL, 10), IFluidHandler.FluidAction.SIMULATE) == 10) {
                "The burner takes no fuel on its $side side"
            }
        }

        checkThat(helper.clickWithBucket(POSITION, Direction.NORTH).item == Eln2ForgeFluids.HEAVY_OIL.bucket.get()) {
            "A bucket got no fuel out of the burner"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun refiningDoesNotAddFuelEnergy(helper: GameTestHelper) {
        val feeds = ForgeRegistries.FLUIDS.values.filter { FluidFuelManager.getFuel(it) != null }

        feeds.forEach { feed ->
            val heatingValue = !FluidFuelManager.getFuel(feed)!!.liquidHeatingValue
            val refinedHeatingValue = refinedHeatingValue(feed)

            checkThat(refinedHeatingValue <= heatingValue * 1.003) {
                "${ForgeRegistries.FLUIDS.getKey(feed)} holds $heatingValue J, its products hold $refinedHeatingValue J"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fuelBurnerTurnsFuelIntoHeat(helper: GameTestHelper) {
        val burner = helper.placeBurner(FUEL_GAS, 4000)
        val heatingValue = !FluidFuelManager.getFuel(FUEL_GAS)!!.heatingValue
        val ambient = !burner.cell.environmentData.ambientTemperature
        val body = burner.cell.thermal.thermalBody

        fun fuelLeft() = burner.read { !it.fuelEnergy } + burner.tank.amount * heatingValue

        burner.setTemperature(ambient)

        val initialFuel = fuelLeft()
        val initialHeat = burner.read { !body.energy }

        helper.startSequence()
            .thenExecuteAfter(100) {
                val burned = initialFuel - fuelLeft()
                val heat = burner.read { !body.energy } - initialHeat
                val temperature = burner.temperature()

                checkClose(!OPTIONS.ratedPower * 5.0, burned, 0.05 * burned, "Fuel burned in five seconds")

                checkThat(heat < burned && heat > burned * OPTIONS.efficiency(temperature, ambient) - 10000.0) {
                    "$burned J of fuel gave $heat J, the hull is at $temperature K"
                }

                checkThat(helper.getBlockState(POSITION).getValue(BlockStateProperties.LIT)) {
                    "The flame is not visible"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun fuelBurnerHoldsItsTemperature(helper: GameTestHelper) {
        val burner = helper.placeBurner()

        burner.cell.changeSetpoint(Quantity(600.0, KELVIN))
        burner.setTemperature(585.0)

        helper.startSequence()
            .thenExecuteAfter(100) {
                val temperature = burner.temperature()

                checkThat(temperature > 598.0 && temperature <= 600.0) {
                    "The hull is at $temperature K"
                }

                burner.cell.changeSetpoint(Quantity(5000.0, KELVIN))
                checkClose(!OPTIONS.maxSetpoint, !burner.cell.setpoint, 1e-9, "Highest setpoint")
                burner.cell.changeSetpoint(Quantity(500.0, KELVIN))
            }
            .thenExecuteAfter(10) {
                checkThat(burner.cell.status == FuelBurnerCell.Status.AtSetpoint) {
                    "Above the setpoint the status is ${burner.cell.status}"
                }

                checkThat(!helper.getBlockState(POSITION).getValue(BlockStateProperties.LIT)) {
                    "The flame is still visible"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun signalLimitsTheFuelBurner(helper: GameTestHelper) {
        val burner = helper.placeBurner()
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        checkThat(burner.cell.connections.contains(reference.cell())) {
            "The signal did not connect to the front of the burner"
        }

        fun firingRateWith(signal: Double): () -> Unit = {
            burner.read {
                referenceCell.value = signal
                it.thermal.thermalBody.temperature = Quantity(400.0, KELVIN)
            }
        }

        helper.startSequence()
            .thenExecute(firingRateWith(0.0))
            .thenExecuteAfter(5) {
                checkThat(burner.cell.status == FuelBurnerCell.Status.SwitchedOff) {
                    "With a signal of 0 V the status is ${burner.cell.status}"
                }
            }
            .thenExecute(firingRateWith(40.0))
            .thenExecuteAfter(5) {
                checkClose(0.4, burner.read { it.firingRate }, 0.01, "Firing rate at 40 V")
            }
            .thenExecute(firingRateWith(100.0))
            .thenExecuteAfter(5) {
                checkClose(1.0, burner.read { it.firingRate }, 0.01, "Firing rate at 100 V")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fuelBurnerHeatsABoilerNextToIt(helper: GameTestHelper) {
        val burner = helper.placeBurner()

        val boiler = helper.placeCellBlock(
            POSITION.east(),
            Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get()
        )

        val boilerCell = boiler.cell as PhaseChangeModuleCell

        checkThat(burner.cell.connections.contains(boilerCell)) {
            "The boiler did not connect to the burner"
        }

        burner.setTemperature(780.0)

        helper.startSequence()
            .thenExecuteFor(150) {
                burner.read {
                    boilerCell.wire.thermalBody.temperature = Quantity(373.15, KELVIN)
                }
            }
            .thenExecute {
                val output = burner.read { !it.heatOutput }

                checkThat(output > 50000.0) {
                    "The burner delivers $output W to a boiler at 100 degrees, its hull is at ${burner.temperature()} K"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun noFuelBreaksTheBasicBurner(helper: GameTestHelper) {
        val fuels = ForgeRegistries.FLUIDS.values.mapNotNull { FluidFuelManager.getFuel(it) }
        val breakdown = Eln2HeatGenerators.BASIC_FUEL_BURNER_OPTIONS.breakdownTemperature

        fuels.forEach { fuel ->
            checkThat(!fuel.freeBurningTemperature > 500.0 && fuel.freeBurningTemperature < breakdown) {
                "${ForgeRegistries.FLUIDS.getKey(fuel.fluid)} burns at ${!fuel.freeBurningTemperature} K"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun basicFuelBurnerGetsAsHotAsItsFuel(helper: GameTestHelper) {
        val burner = helper.placeCellBlock(
            POSITION, Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.block.get()
        ) as BasicFuelBurnerBlockEntity

        val cell = burner.cell
        val gas = Eln2ForgeFluids.COKE_GAS.get()
        val fuel = FluidFuelManager.getFuel(gas)!!
        val fullPower = !cell.options.fullPower(fuel)

        fun setTemperature(temperature: Double) = cell.graph.runSuspended {
            cell.thermal.thermalBody.temperature = Quantity(temperature, KELVIN)
        }

        fun heatOutput() = cell.graph.runSuspended { !cell.heatOutput }

        burner.tank.fill(FluidStack(gas, 1000), IFluidHandler.FluidAction.EXECUTE)
        setTemperature(!cell.environmentData.ambientTemperature)

        helper.startSequence()
            .thenExecuteAfter(100) {
                val fuelPower = cell.graph.runSuspended { !cell.fuelPower }

                checkThat(cell.isBurning) {
                    "The status is ${cell.status}"
                }

                checkClose(fullPower, fuelPower, 1.0, "Fuel power")
                checkClose(1000.0 - 5.0 * 2.5, burner.tank.amount, 3.0, "Gas left after five seconds")

                checkThat(heatOutput() > 0.9 * fullPower) {
                    "A cold burner gives ${heatOutput()} W of $fullPower W"
                }

                setTemperature(!fuel.freeBurningTemperature + 50.0)
            }
            .thenExecuteAfter(2) {
                checkThat(cell.isBurning && heatOutput() == 0.0) {
                    "A hull that is hotter than the flame gets ${heatOutput()} W"
                }

                cell.changeValve(0.5)
                setTemperature(!cell.environmentData.ambientTemperature)
            }
            .thenExecuteAfter(2) {
                checkClose(0.5 * fullPower, cell.graph.runSuspended { !cell.fuelPower }, 1.0, "Power at half valve")
                cell.changeValve(-1.0)
            }
            .thenExecuteAfter(2) {
                checkThat(cell.status == BasicFuelBurnerCell.Status.ValveClosed && heatOutput() == 0.0) {
                    "With a closed valve the status is ${cell.status}"
                }

                cell.changeValve(0.35)

                val graphTag = cell.graph.runSuspended { cell.graph.toNbt() }
                val restored = CellGraph.fromNbt(graphTag, CellGraphManager(helper.level), helper.level)
                val restoredCell = restored.getCellByLocator(cell.locator) as BasicFuelBurnerCell

                checkClose(0.35, restoredCell.valve, 1e-9, "Restored valve")
                checkClose(!fuel.freeBurningTemperature, !restoredCell.freeBurningTemperature, 1e-9, "Restored flame")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fuelBurnerKeepsItsFuelAndSetpoint(helper: GameTestHelper) {
        val burner = helper.placeBurner(HEAVY_OIL, 1234)

        burner.cell.changeSetpoint(Quantity(654.0, KELVIN))

        val tag = burner.saveWithoutMetadata()
        val graphTag = burner.read { it.graph.toNbt() }

        burner.tank.drain(4000, IFluidHandler.FluidAction.EXECUTE)
        burner.load(tag)

        checkThat(burner.tank.fluid == HEAVY_OIL && burner.tank.amount > 1230) {
            "The tank holds ${burner.tank.amount} mB"
        }

        val restored = CellGraph.fromNbt(graphTag, CellGraphManager(helper.level), helper.level)
        val restoredCell = restored.getCellByLocator(burner.cell.locator) as FuelBurnerCell

        checkClose(654.0, !restoredCell.setpoint, 1e-9, "Setpoint")
        helper.succeed()
    }
}
