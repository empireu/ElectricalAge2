package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.sim.MassConnection
import org.eln2.mc.MODID
import org.eln2.mc.common.content.DcMotorCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.FuelEngineStatus
import org.eln2.mc.common.content.GasTurbineBlockEntity
import org.eln2.mc.common.content.GasTurbineCell
import org.eln2.mc.common.content.PressureBoilerHeatPortCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GasTurbineGameTests {
    private val POSITION = arenaPosition(8, 8)

    private val OPTIONS get() = Eln2Petroleum.GAS_TURBINE_OPTIONS
    private val KEROSENE get() = Eln2ForgeFluids.KEROSENE.get()
    private val RATED_SPEED get() = !OPTIONS.ratedAngularVelocity

    private fun GameTestHelper.placeTurbine(fuel: Int = 1000): GasTurbineBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Petroleum.GAS_TURBINE_BLOCK_ITEM.get())

        val turbine = getBlockEntity(POSITION) as? GasTurbineBlockEntity
            ?: gameTestFail("Could not place a gas turbine at $POSITION")

        if (fuel > 0) {
            turbine.tank.fill(FluidStack(KEROSENE, fuel), IFluidHandler.FluidAction.EXECUTE)
        }

        return turbine
    }

    private fun <T> GasTurbineBlockEntity.read(action: (GasTurbineCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    private fun GasTurbineBlockEntity.spin(speed: Double) = read {
        it.kinetic.node.angularVelocity = speed
    }

    private fun GasTurbineBlockEntity.speed() = read { abs(it.kinetic.node.angularVelocity) }

    private fun GasTurbineBlockEntity.checkStatus(status: FuelEngineStatus) = checkThat(cell.status == status) {
        "The status is ${cell.status} instead of $status"
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gasTurbineTakesOnlyCleanFuels(helper: GameTestHelper) {
        val turbine = helper.placeTurbine(fuel = 0)

        val handler = helper.level.getBlockEntity(turbine.fuelPortPos)
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
            ?.resolve()
            ?.orElse(null)
            ?: gameTestFail("The fuel port has no fluid handler")

        fun accepts(fluid: Fluid) = handler.fill(FluidStack(fluid, 100), IFluidHandler.FluidAction.SIMULATE) > 0

        listOf(
            Eln2ForgeFluids.METHANE, Eln2ForgeFluids.NAPHTHA, Eln2ForgeFluids.KEROSENE, Eln2ForgeFluids.DIESEL
        ).forEach {
            checkThat(accepts(it.get())) {
                "The turbine refuses ${it.get().fluidType.descriptionId}"
            }
        }

        listOf(Fluids.WATER, Eln2ForgeFluids.CRUDE_OIL.get(), Eln2ForgeFluids.HEAVY_OIL.get()).forEach {
            checkThat(!accepts(it)) {
                "The turbine takes ${it.fluidType.descriptionId}"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun gasTurbineTakesOverAboveItsIgnitionSpeed(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.spin(0.8 * !OPTIONS.ignitionAngularVelocity)

        helper.startSequence()
            .thenExecuteAfter(40) {
                turbine.checkStatus(FuelEngineStatus.TurningTooSlow)
                turbine.spin(1.1 * !OPTIONS.ignitionAngularVelocity)
            }
            .thenExecuteAfter(300) {
                val speed = turbine.speed()

                turbine.checkStatus(FuelEngineStatus.Running)

                checkThat(speed > RATED_SPEED && speed < !OPTIONS.cutoffAngularVelocity) {
                    "Without a load the turbine turns at $speed rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun motorStartsTheGasTurbine(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val motor = helper.placePart(8, 9, Eln2Kinetic.BASIC_DC_MOTOR_PART, FacingDirection.NORTH)
        val source = helper.placePart(6, 9, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        helper.placePart(7, 9, ELECTRICAL_WIRE_ITEM)
        helper.placePart(9, 9, ELECTRICAL_WIRE_ITEM)
        helper.placePart(10, 9, GROUND_ITEM)

        checkThat(turbine.cell.connections.contains(motor.cellAs<DcMotorCell>())) {
            "The motor did not connect to the turbine"
        }

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = STARTER_POTENTIAL
        }

        helper.startSequence()
            .thenExecuteAfter(200) {
                turbine.checkStatus(FuelEngineStatus.Running)

                checkThat(turbine.speed() < 0.6 * RATED_SPEED) {
                    "The connected motor does not hold the turbine back, it turns at ${turbine.speed()} rad/s"
                }

                helper.breakPartAt(7, 9)
            }
            .thenExecuteAfter(200) {
                checkThat(turbine.speed() > RATED_SPEED) {
                    "Without the motor the turbine only reached ${turbine.speed()} rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun compressorStopsTheTurbineWithoutFuel(helper: GameTestHelper) {
        val turbine = helper.placeTurbine(fuel = 0)

        turbine.spin(RATED_SPEED)

        helper.startSequence()
            .thenExecuteAfter(60) {
                turbine.checkStatus(FuelEngineStatus.NoFuel)

                checkThat(turbine.speed() < 0.7 * RATED_SPEED) {
                    "After three seconds it still turns at ${turbine.speed()} rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun gasTurbineCarriesItsRatedLoad(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val flywheel = helper.placePart(8, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val flywheelNode = flywheel.cellAs<FlywheelCell>().kinetic.node
        val heatingValue = !FluidFuelManager.getFuel(KEROSENE)!!.heatingValue

        turbine.read {
            it.kinetic.node.angularVelocity = RATED_SPEED
            flywheelNode.angularVelocity = -RATED_SPEED
            flywheelNode.coulombFriction = LOAD_TORQUE
        }

        fun fuelLeft() = turbine.read { !it.fuelEnergy } + turbine.tank.amount * heatingValue

        var initialFuel = 0.0

        helper.startSequence()
            .thenExecuteAfter(100) {
                initialFuel = fuelLeft()
            }
            .thenExecuteAfter(100) {
                val speed = turbine.speed()
                val shaftPower = LOAD_TORQUE * speed
                val fuelPower = (initialFuel - fuelLeft()) / 5.0

                checkThat(speed > 0.95 * RATED_SPEED) {
                    "Under a load of $LOAD_TORQUE N m it slows down to $speed rad/s"
                }

                checkThat(shaftPower / fuelPower in 0.28..0.35) {
                    "It makes $shaftPower W out of $fuelPower W in the fuel"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun signalControlsTheFuelOfTheGasTurbine(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val reference = helper.placePart(9, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        turbine.read {
            referenceCell.value = 0.0
            it.kinetic.node.angularVelocity = 0.8 * RATED_SPEED
        }

        helper.startSequence()
            .thenExecuteAfter(10) {
                turbine.checkStatus(FuelEngineStatus.ThrottleClosed)

                checkThat(turbine.read { it.engineTorque } < 0.0) {
                    "The turbine still drives the shaft"
                }

                turbine.read {
                    referenceCell.value = 100.0
                }
            }
            .thenExecuteAfter(100) {
                checkThat(turbine.speed() > RATED_SPEED) {
                    "With a signal of 100 V the turbine turns at ${turbine.speed()} rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun exchangerCarriesTheExhaustHeatIntoABoiler(helper: GameTestHelper) {
        val turbine = helper.placeTurbine(fuel = 0)

        helper.placeBigBlockFacingNorth(POSITION.west(2), Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get())

        val conductance = turbine.read {
            val body = it.thermal.thermalBody
            val simulation = it.thermal.simulation ?: gameTestFail("The thermal object has no simulation")

            simulation.connections.filterIsInstance<MassConnection>()
                .filter { connection -> connection.a === body || connection.b === body }
                .sumOf { connection -> connection.conductance }
        }

        checkClose(PORT_CONDUCTANCE, conductance, 1.0, "Conductance into the boiler")

        val heat = !OPTIONS.heatIntoBoiler(OPTIONS.ratedCycle, BOILER_TEMPERATURE, 0.5 * conductance)

        checkThat(heat > 130000.0 && heat < !OPTIONS.exhaustHeat(OPTIONS.ratedCycle, BOILER_TEMPERATURE)) {
            "A hot boiler gets $heat W from the exhaust"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun exhaustOfTheGasTurbineHeatsABoiler(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        helper.placeBigBlockFacingNorth(POSITION.west(2), Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get())

        val port = turbine.cell.connections.filterIsInstance<PressureBoilerHeatPortCell>().singleOrNull()
            ?: gameTestFail("The exhaust does not reach the boiler, it is connected to ${turbine.cell.connections}")

        val coldTemperature = turbine.read { !port.thermal.thermalBody.temperature }

        turbine.spin(RATED_SPEED)

        helper.startSequence()
            .thenExecuteAfter(200) {
                val temperature = turbine.read { !port.thermal.thermalBody.temperature }

                checkThat(temperature > coldTemperature + 20.0) {
                    "The boiler is only at $temperature K"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun exchangerGetsNoHotterThanTheExhaust(helper: GameTestHelper) {
        val cycle = OPTIONS.ratedCycle

        checkThat(!OPTIONS.exhaustHeat(cycle, 500.0) > 200000.0) {
            "A boiler gets only ${!OPTIONS.exhaustHeat(cycle, 500.0)} W"
        }

        checkClose(
            0.0, !OPTIONS.exhaustHeat(cycle, cycle.exhaust), 1e-9,
            "Heat into an exchanger as hot as the exhaust"
        )
        checkClose(0.0, !OPTIONS.exhaustHeat(cycle, 1500.0), 1e-9, "Heat into an exchanger that is hotter")

        checkThat(OPTIONS.breakdownTemperature > Quantity(!OPTIONS.cycle.maxExhaustTemperature, KELVIN)) {
            "The exhaust can melt its own exchanger"
        }

        helper.succeed()
    }

    private const val BOILER_TEMPERATURE = 520.0
    private const val PORT_CONDUCTANCE = 3000.0
    private const val STARTER_POTENTIAL = 120.0
    private const val LOAD_TORQUE = 1700.0
}
