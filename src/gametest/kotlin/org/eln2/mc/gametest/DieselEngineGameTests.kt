package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.sim.MassConnection
import org.eln2.mc.MODID
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.DieselEngineCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.FuelEngineStatus
import org.eln2.mc.common.content.MultiJointCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.extensions.data3D
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DieselEngineGameTests {
    private val POSITION = BlockPos(8, 2, 8)
    private const val CRANKING_SPEED = 20.0

    private val OPTIONS get() = Eln2Petroleum.DIESEL_ENGINE_OPTIONS
    private val DIESEL get() = Eln2ForgeFluids.DIESEL.get()

    private fun GameTestHelper.placeEngine(fuel: Int = 100): DieselEngineBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = getBlockEntity(POSITION) as? DieselEngineBlockEntity
            ?: gameTestFail("Could not place a diesel engine at $POSITION")

        if (fuel > 0) {
            engine.tank.fill(FluidStack(DIESEL, fuel), IFluidHandler.FluidAction.EXECUTE)
        }

        return engine
    }

    private fun <T> DieselEngineBlockEntity.read(action: (DieselEngineCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    private fun DieselEngineBlockEntity.spin(speed: Double) = read {
        it.kinetic.node.angularVelocity = speed
    }

    private fun checkAttached(engine: DieselEngineBlockEntity, part: Part) {
        checkThat(engine.cell.connections.contains(part.cell())) {
            "The ${part.javaClass.simpleName} did not connect to the engine"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun dieselEngineIsRatedForFortyKilowatts(helper: GameTestHelper) {
        val governed = !OPTIONS.governedAngularVelocity
        val friction = OPTIONS.node.frictionDescription
        val brakeTorque = OPTIONS.fullTorque(governed) - !friction.coulombFriction - friction.damping * governed

        checkClose(40000.0, brakeTorque * governed, 1500.0, "Power on the shaft")
        checkClose(0.0, OPTIONS.fullTorque(!OPTIONS.ignitionAngularVelocity * 0.99), 1e-9, "Torque below ignition")
        checkClose(1.0, OPTIONS.governorOpening(governed), 1e-9, "Governor at the rated speed")
        checkClose(0.0, OPTIONS.governorOpening(!OPTIONS.cutoffAngularVelocity), 1e-9, "Governor at the cutoff")

        val lugging = OPTIONS.fullTorque(15.0)
        val rated = OPTIONS.fullTorque(governed)

        checkThat(lugging < 0.5 * rated) {
            "The engine makes $lugging N m when it is lugging and $rated N m at its rated speed"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun dieselEngineTakesOnlyDieselThroughTheFuelPort(helper: GameTestHelper) {
        val engine = helper.placeEngine(fuel = 0)

        val handler = helper.level.getBlockEntity(engine.fuelPortPos)
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
            ?.resolve()
            ?.orElse(null)
            ?: gameTestFail("The fuel port has no fluid handler")

        checkThat(handler.fill(FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE) == 0) {
            "The engine takes water"
        }

        checkThat(handler.fill(FluidStack(DIESEL, 5000), IFluidHandler.FluidAction.EXECUTE) == OPTIONS.tankCapacity.toInt()) {
            "The engine did not fill its tank"
        }

        checkThat(handler.drain(100, IFluidHandler.FluidAction.EXECUTE).isEmpty) {
            "Fuel can be pulled out of the engine"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun dieselEngineOnlyStartsWhenItIsCranked(helper: GameTestHelper) {
        val engine = helper.placeEngine()

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkClose(0.0, engine.read { it.kinetic.node.angularVelocity }, 1e-9, "Speed before cranking")
                engine.spin(CRANKING_SPEED)
            }
            .thenExecuteAfter(100) {
                val speed = engine.read { it.kinetic.node.angularVelocity }

                checkThat(speed > !OPTIONS.governedAngularVelocity && speed < !OPTIONS.cutoffAngularVelocity) {
                    "Without a load the engine turns at $speed rad/s"
                }

                checkThat(engine.cell.status == FuelEngineStatus.Running) {
                    "The status is ${engine.cell.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun dieselEngineRunsInEitherDirection(helper: GameTestHelper) {
        val engine = helper.placeEngine()

        engine.spin(-CRANKING_SPEED)

        helper.startSequence()
            .thenExecuteAfter(100) {
                val speed = engine.read { it.kinetic.node.angularVelocity }

                checkThat(speed < -!OPTIONS.governedAngularVelocity) {
                    "Cranked backwards, the engine turns at $speed rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun dieselEngineNeedsFuel(helper: GameTestHelper) {
        val engine = helper.placeEngine(fuel = 0)

        engine.spin(CRANKING_SPEED)

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkClose(0.0, engine.read { it.kinetic.node.angularVelocity }, 0.1, "Speed without fuel")

                checkThat(engine.cell.status == FuelEngineStatus.NoFuel) {
                    "The status is ${engine.cell.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun dieselEngineTurnsFuelIntoWorkAndHeat(helper: GameTestHelper) {
        val engine = helper.placeEngine(fuel = 1)
        val flywheel = helper.placePart(8, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val flywheelNode = flywheel.cellAs<FlywheelCell>().kinetic.node

        checkAttached(engine, flywheel)

        class Energies(val fuel: Double, val kinetic: Double, val friction: Double, val block: Double)

        fun measure() = engine.read {
            val node = it.kinetic.node

            Energies(
                !it.fuelEnergy + engine.tank.amount * !FluidFuelManager.getFuel(DIESEL)!!.heatingValue,
                node.kineticEnergy + flywheelNode.kineticEnergy,
                node.heatFromFriction + flywheelNode.heatFromFriction,
                !it.thermal.thermalBody.energy
            )
        }

        lateinit var initial: Energies

        helper.startSequence()
            .thenExecuteAfter(5) {
                engine.read {
                    it.kinetic.node.angularVelocity = 60.0
                    flywheelNode.angularVelocity = -60.0
                }

                initial = measure()
            }
            .thenExecuteAfter(100) {
                val final = measure()
                val fuel = initial.fuel - final.fuel
                val work = (final.kinetic - initial.kinetic) + (final.friction - initial.friction)

                checkThat(fuel > 100000.0) {
                    "The engine burned only $fuel J"
                }

                checkClose(OPTIONS.combustionEfficiency, work / fuel, 0.01, "Efficiency")

                val coolant = final.block - initial.block

                checkThat(coolant > 0.15 * fuel && coolant < 0.35 * fuel) {
                    "The engine block took $coolant J of the $fuel J in the fuel"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun overloadedDieselEngineStalls(helper: GameTestHelper) {
        val engine = helper.placeEngine()
        val flywheel = helper.placePart(8, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val flywheelNode = flywheel.cellAs<FlywheelCell>().kinetic.node

        checkAttached(engine, flywheel)

        engine.read {
            it.kinetic.node.angularVelocity = 90.0
            flywheelNode.angularVelocity = -90.0
            flywheelNode.coulombFriction = 300.0
            flywheelNode.staticFriction = 300.0
        }

        helper.startSequence()
            .thenExecuteAfter(80) {
                val speed = engine.read { it.kinetic.node.angularVelocity }

                checkThat(speed > 80.0) {
                    "The engine slowed down to $speed rad/s under a load it should carry"
                }

                engine.read {
                    flywheelNode.coulombFriction = 2000.0
                    flywheelNode.staticFriction = 2000.0
                }
            }
            .thenExecuteAfter(200) {
                checkClose(0.0, engine.read { it.kinetic.node.angularVelocity }, 0.1, "Speed when overloaded")

                checkThat(engine.cell.status == FuelEngineStatus.TurningTooSlow) {
                    "The status is ${engine.cell.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hotDieselEngineShutsDownInsteadOfBreaking(helper: GameTestHelper) {
        val engine = helper.placeEngine()

        engine.read {
            it.kinetic.node.angularVelocity = 90.0
            it.thermal.thermalBody.temperature = Quantity(140.0, CELSIUS)
        }

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkThat(engine.cell.status == FuelEngineStatus.Overheated) {
                    "The status is ${engine.cell.status}"
                }

                checkClose(0.0, engine.read { it.engineTorque }, 1e-9, "Torque of the hot engine")
                helper.assertBlockPresent(Eln2Petroleum.DIESEL_ENGINE_BLOCK.get(), POSITION)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun radiatorCoolsTheDieselEngine(helper: GameTestHelper) {
        val engine = helper.placeEngine(fuel = 0)
        val radiator = helper.placePart(7, 8, Eln2Wires.THERMAL_RADIATOR_PART)

        checkAttached(engine, radiator)

        engine.read {
            it.thermal.thermalBody.temperature = Quantity(100.0, CELSIUS)
        }

        helper.startSequence()
            .thenExecuteAfter(100) {
                val temperature = engine.read { it.thermal.thermalBody.temperature .. CELSIUS }

                checkThat(temperature < 97.0) {
                    "The engine is still at $temperature C"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun coolantPortCarriesTheHeatOfFullLoad(helper: GameTestHelper) {
        val engine = helper.placeEngine(fuel = 0)
        val radiator = helper.placePart(7, 8, Eln2Wires.THERMAL_RADIATOR_PART)
        val radiatorBody = radiator.cellAs<ThermalWireCell>().thermalWire.thermalBody

        val conductance = engine.read {
            val simulation = it.thermal.simulation ?: gameTestFail("The thermal object has no simulation")

            simulation.connections.filterIsInstance<MassConnection>()
                .filter { connection -> connection.a === radiatorBody || connection.b === radiatorBody }
                .sumOf { connection -> connection.conductance }
        }

        val carried = conductance * 50.0
        val rejected = !OPTIONS.coolantPower(!OPTIONS.governedAngularVelocity)

        checkThat(carried > rejected) {
            "The port carries $carried W at 50 K, the engine rejects $rejected W"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun signalControlsTheThrottle(helper: GameTestHelper) {
        val engine = helper.placeEngine()
        val reference = helper.placePart(9, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        checkAttached(engine, reference)

        engine.read {
            referenceCell.value = 0.0
            it.kinetic.node.angularVelocity = 90.0
        }

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(engine.cell.status == FuelEngineStatus.ThrottleClosed) {
                    "With a signal of 0 V the status is ${engine.cell.status}"
                }

                engine.read {
                    referenceCell.value = 100.0
                    it.kinetic.node.angularVelocity = 60.0
                }
            }
            .thenExecuteAfter(80) {
                val speed = engine.read { it.kinetic.node.angularVelocity }

                checkThat(speed > !OPTIONS.governedAngularVelocity) {
                    "With a signal of 100 V the engine turns at $speed rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun jointOnTheEngineTurnsAgainstItsSign(helper: GameTestHelper) {
        val engine = helper.placeEngine()
        val joint = helper.placePart(
            8, 9, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo, FacingDirection.NORTH
        )

        checkAttached(engine, joint)
        engine.spin(CRANKING_SPEED)

        helper.startSequence()
            .thenExecuteAfter(40) {
                val (engineSpeed, jointSpeed) = engine.read {
                    val jointNode = joint.cellAs<MultiJointCell>().kinetic.nodes[Base6Direction3d.Front.data3D]
                        ?: gameTestFail("The joint has no shaft")

                    Pair(it.kinetic.node.angularVelocity, jointNode.angularVelocity)
                }

                checkClose(-engineSpeed, jointSpeed, abs(engineSpeed) * 0.01, "Speed of the joint")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun dieselEngineKeepsItsFuelWhenSaved(helper: GameTestHelper) {
        val engine = helper.placeEngine(fuel = 321)
        val tag = engine.saveWithoutMetadata()

        engine.tank.drain(300, IFluidHandler.FluidAction.EXECUTE)
        engine.load(tag)

        checkThat(engine.tank.amount == 321.0 && engine.tank.fluid == DIESEL) {
            "Loaded ${engine.tank.amount} mB of ${engine.tank.fluid}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakingTheDieselEngineRemovesAllOfIt(helper: GameTestHelper) {
        helper.placeEngine()
        helper.level.destroyBlock(helper.absolutePos(POSITION.offset(0, 1, -1)), true)

        helper.runAfterDelay(2) {
            BlockPos.betweenClosed(POSITION.offset(0, 0, -2), POSITION.above()).forEach {
                helper.assertBlockPresent(Blocks.AIR, it.immutable())
            }

            helper.assertItemEntityCountIs(Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get(), POSITION, 6.0, 1)
            helper.succeed()
        }
    }
}
