package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ThermalMass
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.AirStream
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.StirlingEngineBlockEntity
import org.eln2.mc.common.content.StirlingEngineCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.parts.foundation.Part

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object StirlingEngineGameTests {
    private val POSITION = arenaPosition(8, 8)
    private val OPTIONS get() = Eln2Kinetic.STIRLING_ENGINE_OPTIONS

    private fun GameTestHelper.placeEngine() = placeCellBlock(
        POSITION, Eln2Kinetic.STIRLING_ENGINE_BLOCK.block.get()
    ) as StirlingEngineBlockEntity

    private fun GameTestHelper.placeFlywheel(engine: StirlingEngineBlockEntity): Part {
        val flywheel = placePart(POSITION.north(), Eln2Kinetic.IRON_FLYWHEEL_PART)

        checkThat(engine.cell.connections.contains(flywheel.cell())) {
            "The flywheel is not connected to the engine"
        }

        return flywheel
    }

    private fun StirlingEngineBlockEntity.setTemperatures(hot: Double, cold: Double) = cell.graph.runSuspended {
        cell.thermal.b1.temperature = Quantity(hot, KELVIN)
        cell.thermal.b2.temperature = Quantity(cold, KELVIN)
    }

    private fun StirlingEngineBlockEntity.speed() = cell.graph.runSuspended {
        cell.kinetic.node.angularVelocity
    }

    private fun heatContent(body: ThermalMass) = !body.energy

    @GameTest(template = ARENA)
    @JvmStatic
    fun stirlingEngineNeverBeatsCarnot(helper: GameTestHelper) {
        for (hot in 350..1300 step 50) {
            val cold = 300.0
            val carnotEfficiency = 1.0 - cold / hot
            val efficiency = OPTIONS.efficiency(hot.toDouble(), cold)

            checkThat(efficiency > 0.0 && efficiency < 0.6 * carnotEfficiency) {
                "The efficiency is $efficiency at $hot K, the limit is $carnotEfficiency"
            }
        }

        val power = (0..100).maxOf { OPTIONS.torque(500.0, it.toDouble()) * it }

        checkClose(2190.0, power, 20.0, "Highest power with a difference of 500 K")
        checkClose(0.0, OPTIONS.torque(30.0, 0.0), 1e-9, "Torque with a small difference")
        checkClose(0.0, OPTIONS.torque(-500.0, 0.0), 1e-9, "Torque with a reversed difference")
        checkClose(0.0, OPTIONS.torque(500.0, 80.0), 1e-9, "Torque above the free speed")
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun stirlingEngineTurnsHeatIntoMotionAndConservesEnergy(helper: GameTestHelper) {
        val engine = helper.placeEngine()
        val flywheel = helper.placeFlywheel(engine)

        engine.setTemperatures(900.0, 300.0)

        val initialEnergy = engine.cell.graph.runSuspended {
            heatContent(engine.cell.thermal.b1) + heatContent(engine.cell.thermal.b2)
        }

        helper.startSequence()
            .thenExecuteAfter(200) {
                val (heat, kineticEnergy) = engine.cell.graph.runSuspended {
                    Pair(
                        heatContent(engine.cell.thermal.b1) + heatContent(engine.cell.thermal.b2),
                        flywheel.cellAs<FlywheelCell>().kinetic.node.kineticEnergy +
                            engine.cell.kinetic.node.kineticEnergy
                    )
                }

                val removedHeat = initialEnergy - heat

                checkThat(kineticEnergy > 2000.0) { "The flywheel only has $kineticEnergy J" }

                checkThat(removedHeat in 0.95 * kineticEnergy..kineticEnergy + 15000.0) {
                    "$removedHeat J of heat became $kineticEnergy J of motion"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun stirlingEngineNeedsADifference(helper: GameTestHelper) {
        val engine = helper.placeEngine()

        engine.setTemperatures(900.0, 890.0)

        helper.startSequence()
            .thenExecuteAfter(60) {
                checkClose(0.0, engine.speed(), 1e-6, "Speed with two hot sides")
                engine.setTemperatures(300.0, 900.0)
            }
            .thenExecuteAfter(60) {
                checkClose(0.0, engine.speed(), 1e-6, "Speed with the wrong side heated")
                engine.setTemperatures(700.0, 300.0)
            }
            .thenExecuteAfter(60) {
                checkThat(engine.speed() > 10.0) { "The engine only reaches ${engine.speed()} rad/s" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 4100)
    @JvmStatic
    fun stirlingEngineRunsOnAFuelBurner(helper: GameTestHelper) {
        val burner = helper.placeCellBlock(
            POSITION.west(), Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()
        ) as FuelBurnerBlockEntity

        val engine = helper.placeEngine()
        val flywheel = helper.placeFlywheel(engine)

        checkThat(burner.cell.connections.contains(engine.cell)) { "The burner is not connected to the engine" }
        burner.tank.fill(FluidStack(Eln2ForgeFluids.HEAVY_OIL.get(), 100), IFluidHandler.FluidAction.EXECUTE)

        helper.startSequence()
            .thenExecuteAfter(4000) {
                val temperatures = engine.cell.graph.runSuspended {
                    Pair(!engine.cell.thermal.b1.temperature, !engine.cell.thermal.b2.temperature)
                }

                LOG.info(
                    "The Stirling engine turns at ${engine.speed()} rad/s after 200 s, the sides have $temperatures K"
                )

                checkThat(temperatures.first < 1000.0) { "The burner overheats the engine to ${temperatures.first} K" }
                checkThat(engine.speed() > 15.0) { "The engine only turns at ${engine.speed()} rad/s" }

                val kineticEnergy = flywheel.graph().runSuspended {
                    flywheel.cellAs<FlywheelCell>().kinetic.node.kineticEnergy
                }

                checkThat(kineticEnergy > 10000.0) { "The flywheel only has $kineticEnergy J" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun stirlingEngineIsCooledByFansAndSaved(helper: GameTestHelper) {
        val engine = helper.placeEngine()

        engine.setTemperatures(800.0, 400.0)

        val graph = engine.cell.graph

        val (tag, cooledTemperature) = graph.runSuspended {
            val tag = graph.toNbt()

            repeat(20) {
                AirStream.cool(engine.cell, 6.0, SECONDS_PER_TICK)
            }

            tag to !engine.cell.thermal.b2.temperature
        }

        checkThat(cooledTemperature < 399.0) { "The fan does not cool the engine, it has $cooledTemperature K" }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
        val cell = restored.getCellByLocator(engine.cell.locator) as StirlingEngineCell

        checkClose(800.0, !cell.thermal.b1.temperature, 1.0, "Restored hot side")
        checkClose(400.0, !cell.thermal.b2.temperature, 1.0, "Restored cold side")
        helper.succeed()
    }
}
