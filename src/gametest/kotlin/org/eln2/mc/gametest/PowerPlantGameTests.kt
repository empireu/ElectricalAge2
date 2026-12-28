package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.sim.electrical.PotentialSource
import org.eln2.mc.MODID
import org.eln2.mc.common.content.AlternatorCell
import org.eln2.mc.common.content.ClutchCell
import org.eln2.mc.common.content.DcMotorCell
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.DieselEngineCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.FuelEngineStatus
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PowerPlantGameTests {
    private val ENGINE = BlockPos(8, PART_LAYER, 7)

    private fun GameTestHelper.placeFueledEngine(): DieselEngineBlockEntity {
        placeBigBlockFacingNorth(ENGINE, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = getBlockEntity(ENGINE) as? DieselEngineBlockEntity
            ?: gameTestFail("Could not place a diesel engine at $ENGINE")

        engine.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE)

        return engine
    }

    private fun <T> DieselEngineBlockEntity.read(action: (DieselEngineCell) -> T) = cell.graph.runSuspended {
        action(cell)
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun crankedFlywheelStartsTheDieselEngine(helper: GameTestHelper) {
        val engine = helper.placeFueledEngine()
        val clutch = helper.placePart(8, 8, Eln2Kinetic.FRICTION_CLUTCH_PART)
        val flywheel = helper.placePart(8, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val crank = helper.placePart(8, 10, Eln2Kinetic.HAND_CRANK_PART)
        val player = helper.makeMockPlayer()
        val flywheelNode = flywheel.cellAs<FlywheelCell>().kinetic.node
        val clutchCell = clutch.cellAs<ClutchCell>()

        checkConnected(crank, flywheel)
        checkConnected(flywheel, clutch)

        checkThat(engine.cell.connections.contains(clutchCell)) {
            "The clutch did not connect to the engine"
        }

        var initialSpeed = 0.0

        helper.startSequence()
            .thenExecute {
                flywheel.graph().runSuspended {
                    flywheelNode.angularVelocity = CRANKED_SPEED
                    crank.cellAs<HandCrankCell>().kinetic.node.angularVelocity = -CRANKED_SPEED
                }
            }
            .thenExecuteFor(20) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                initialSpeed = flywheel.graph().runSuspended { abs(flywheelNode.angularVelocity) }
                clutchCell.normallyEngaged = true
            }
            .thenExecuteAfter(60) {
                clutchCell.normallyEngaged = false
            }
            .thenExecuteAfter(200) {
                val speed = engine.read { abs(it.kinetic.node.angularVelocity) }

                checkThat(engine.cell.status == FuelEngineStatus.Running && speed > 100.0) {
                    "From a flywheel at $initialSpeed rad/s the engine reached $speed rad/s and is ${engine.cell.status}"
                }

                checkThat(helper.partOrNullAt(BlockPos(8, PART_LAYER, 10)) === crank) {
                    "The hand crank broke"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun dieselGeneratorFeedsAGrid(helper: GameTestHelper) {
        val engine = helper.placeFueledEngine()
        val generator = helper.placePart(8, 8, Eln2Kinetic.BASIC_DC_MOTOR_PART, FacingDirection.NORTH)
        val source = helper.placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        helper.placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(10, 8, GROUND_ITEM)

        checkThat(engine.cell.connections.contains(generator.cell())) {
            "The generator did not connect to the engine"
        }

        val motorCell = generator.cellAs<DcMotorCell>()
        val gridSource = source.cellAs<VoltageSourceCell>().voltageSource.source
        val heatingValue = !FluidFuelManager.getFuel(Eln2ForgeFluids.DIESEL.get())!!.heatingValue

        fun fuelLeft() = engine.read { !it.fuelEnergy } + engine.tank.amount * heatingValue

        source.setSourcePotential(GRID_POTENTIAL)

        engine.read {
            it.kinetic.node.angularVelocity = -105.0
            motorCell.kinetic.node.angularVelocity = 105.0
        }

        var initialFuel = 0.0
        var energyFromGrid = 0.0

        helper.startSequence()
            .thenExecuteAfter(60) {
                initialFuel = fuelLeft()
            }
            .thenExecuteFor(100) {
                energyFromGrid += engine.read { gridSource.potential * gridSource.current } * SECONDS_PER_TICK
            }
            .thenExecute {
                val burned = initialFuel - fuelLeft()
                val delivered = -energyFromGrid

                checkThat(delivered > 0.3 * burned && delivered < 0.42 * burned) {
                    "The grid received $delivered J from $burned J of fuel"
                }
            }
            .thenSucceed()
    }

    private class AlternatorPlant(
        val engine: DieselEngineBlockEntity,
        val alternator: AlternatorCell,
        val gridSource: PotentialSource
    )

    private fun GameTestHelper.placeAlternatorPlant(gridPotential: Double): AlternatorPlant {
        val engine = placeFueledEngine()
        val alternator = placePart(8, 8, Eln2Kinetic.ALTERNATOR_PART, FacingDirection.NORTH)
        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        placePart(10, 8, GROUND_ITEM)
        source.setSourcePotential(gridPotential)

        checkThat(engine.cell.connections.contains(alternator.cell())) {
            "The alternator did not connect to the engine"
        }

        val alternatorCell = alternator.cellAs<AlternatorCell>()

        engine.read {
            it.kinetic.node.angularVelocity = -105.0
            alternatorCell.kinetic.node.angularVelocity = 105.0
        }

        return AlternatorPlant(engine, alternatorCell, source.cellAs<VoltageSourceCell>().voltageSource.source)
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun alternatorCarriesTheDieselEngine(helper: GameTestHelper) {
        val plant = helper.placeAlternatorPlant(235.5)
        val heatingValue = !FluidFuelManager.getFuel(Eln2ForgeFluids.DIESEL.get())!!.heatingValue

        fun fuelLeft() = plant.engine.read { !it.fuelEnergy } + plant.engine.tank.amount * heatingValue

        var initialFuel = 0.0
        var delivered = 0.0

        helper.startSequence()
            .thenExecuteAfter(100) {
                initialFuel = fuelLeft()
                plant.engine.read { plant.alternator.thermal.thermalBody.temperature = Quantity(390.0) }
            }
            .thenExecuteFor(100) {
                delivered -= plant.engine.read {
                    plant.gridSource.potential * plant.gridSource.current
                } * SECONDS_PER_TICK
            }
            .thenExecute {
                val burned = initialFuel - fuelLeft()
                val power = delivered / 5.0
                val temperature = plant.engine.read { !plant.alternator.thermal.thermalBody.temperature }

                checkThat(power > 30000.0 && delivered > 0.34 * burned && delivered < 0.42 * burned) {
                    "The grid received $power W, $delivered J from $burned J of fuel"
                }

                checkThat(temperature < 390.0) {
                    "The alternator heats up past 390 K, to $temperature K"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 800)
    @JvmStatic
    fun overloadedAlternatorDoesNotStallTheEngine(helper: GameTestHelper) {
        val plant = helper.placeAlternatorPlant(200.0)

        helper.startSequence()
            .thenExecuteAfter(600) {
                val speed = plant.engine.read { abs(it.kinetic.node.angularVelocity) }
                val power = -plant.engine.read { plant.gridSource.potential * plant.gridSource.current }

                checkThat(speed > 60.0 && power > 25000.0) {
                    "The overloaded engine turns at $speed rad/s and the grid receives $power W, " +
                        "the alternator is ${plant.alternator.status}"
                }
            }
            .thenSucceed()
    }

    private const val CRANKED_SPEED = 16.5
    private const val GRID_POTENTIAL = 210.0
}
