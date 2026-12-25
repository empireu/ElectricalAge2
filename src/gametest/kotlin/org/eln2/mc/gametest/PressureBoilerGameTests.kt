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
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Quantity
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.PressureBoilerBlockEntity
import org.eln2.mc.common.content.PressureBoilerHeatPortCell
import org.eln2.mc.common.content.PressureBoilerStatus
import org.eln2.mc.common.content.SteamTurbineBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PressureBoilerGameTests {
    private val POSITION = arenaPosition(4, 10)
    private val TURBINE_POSITION = arenaPosition(10, 8)
    private val COOLING_TANK_POSITION = arenaPosition(11, 10)
    private val EXECUTE = IFluidHandler.FluidAction.EXECUTE
    private const val BOILING_POINT = 523.15
    private const val GLOWING = 1000.0

    private fun GameTestHelper.placeBoiler(): PressureBoilerBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get())

        return getBlockEntity(POSITION) as? PressureBoilerBlockEntity
            ?: gameTestFail("Could not place a boiler at $POSITION")
    }

    private fun GameTestHelper.portAt(position: BlockPos, side: Direction) =
        level.getBlockEntity(absolutePos(position))
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)
            ?.resolve()
            ?.orElse(null)

    private fun GameTestHelper.feedPort() = portAt(POSITION.north(4), Direction.NORTH) as? IThermalFluidHandler
        ?: gameTestFail("There is no feed port at the back")

    private fun GameTestHelper.placePipes(vararg positions: BlockPos) = positions.forEach {
        setBlock(it, Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get())
    }

    private fun GameTestHelper.pipeThePlant() {
        placePipes(*(4..8).map { arenaPosition(it, 8).above(3) }.toTypedArray())
        placePipes(*(0..3).map { arenaPosition(8, 7).above(it) }.toTypedArray())

        placePipes(arenaPosition(13, 7), arenaPosition(13, 6))
        placePipes(*(4..13).map { arenaPosition(it, 5) }.toTypedArray())

        setBlock(COOLING_TANK_POSITION.below(), Blocks.STONE)
        placeCellBlock(COOLING_TANK_POSITION, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())
        placePipes(COOLING_TANK_POSITION.north())

        val tank = portAt(COOLING_TANK_POSITION, Direction.UP) ?: gameTestFail("There is no cooling water tank")

        tank.fill(FluidStack(Fluids.WATER, 2000), EXECUTE)
    }

    private fun GameTestHelper.steamPort() = portAt(POSITION.north(2).above(2), Direction.UP) as? IThermalFluidHandler
        ?: gameTestFail("There is no steam port on top")

    private fun PressureBoilerBlockEntity.heatTo(kelvin: Double) = cell.graph.runSuspended {
        cell.thermal.thermalBody.temperature = Quantity(kelvin, KELVIN)
    }

    private fun IThermalFluidHandler.fillWater(amount: Double, temperature: Double) = fillThermal(
        FractionalFluidStack(Fluids.WATER, amount), OptionalDouble.wrap(temperature), EXECUTE
    )

    @GameTest(template = ARENA)
    @JvmStatic
    fun pressureBoilerHasItsPortsWhereTheTooltipSays(helper: GameTestHelper) {
        val boiler = helper.placeBoiler()
        val heatPorts = boiler.cell.connections.count { it is PressureBoilerHeatPortCell }

        checkThat(heatPorts == 10) {
            "The boiler has $heatPorts heat ports"
        }

        val feed = helper.feedPort()
        val steam = helper.steamPort()

        checkThat(feed.fill(FluidStack(Eln2ForgeFluids.STEAM.get(), 100), EXECUTE) == 0) {
            "The feed port takes steam"
        }

        checkThat(feed.fill(FluidStack(Fluids.WATER, 5000), EXECUTE) == 1200) {
            "The boiler takes ${boiler.drum.water} mB of water"
        }

        checkThat(feed.drain(1000, EXECUTE).isEmpty && steam.fill(FluidStack(Fluids.WATER, 100), EXECUTE) == 0) {
            "A port works in the wrong direction"
        }

        listOf(Direction.DOWN, Direction.EAST).forEach {
            checkThat(helper.portAt(POSITION.north(4), it) == null) {
                "There is a port in the $it of the back"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun pressureBoilerTurnsWaterIntoPressureSteam(helper: GameTestHelper) {
        val boiler = helper.placeBoiler()

        helper.feedPort().fillWater(1000.0, BOILING_POINT)

        helper.startSequence()
            .thenExecuteFor(60) { boiler.heatTo(750.0) }
            .thenExecute {
                checkThat(boiler.status == PressureBoilerStatus.Boiling) {
                    "The status is ${boiler.status}"
                }

                checkThat(boiler.waterSignal in 10..12) {
                    "The comparator reads ${boiler.waterSignal}"
                }

                val lost = 1000.0 - boiler.drum.water
                val made = boiler.drum.steam
                val drained = helper.steamPort().drainThermal(5000.0, EXECUTE)
                    ?: gameTestFail("There is no steam")

                checkThat(drained.packet.fluid == Eln2ForgeFluids.PRESSURE_STEAM.get()) {
                    "The boiler makes ${drained.packet.fluid}"
                }

                checkThat(made > 100.0) { "There are only $made mB of steam" }
                checkClose(made, drained.packet.amount, 1e-9, "Drained steam")
                checkClose(lost * 100.0, made, 1e-6, "Mass of the steam")
                checkThat(drained.temperature in 650.0..750.0) {
                    "The steam leaves at ${drained.temperature} K"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun closedBoilerOpensItsSafetyValveInsteadOfBursting(helper: GameTestHelper) {
        val boiler = helper.placeBoiler()
        val feed = helper.feedPort()

        feed.fillWater(1200.0, 545.0)

        helper.startSequence()
            .thenExecuteFor(200) {
                boiler.heatTo(850.0)
                feed.fillWater(10.0, 545.0)
            }
            .thenExecute {
                checkThat(boiler.status == PressureBoilerStatus.Venting) {
                    "The status is ${boiler.status} at ${boiler.drum.waterTemperature} K"
                }

                checkClose(3200.0, boiler.drum.steam, 1.0, "Steam in the full boiler")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun waterOnGlowingTubesMakesTheBoilerExplode(helper: GameTestHelper) {
        val boiler = helper.placeBoiler()

        helper.startSequence()
            .thenExecuteFor(20) { boiler.heatTo(GLOWING) }
            .thenExecute {
                checkThat(helper.getBlockState(POSITION).block == Eln2SteamTurbine.PRESSURE_BOILER_BLOCK.get()) {
                    "The empty boiler is gone before water reached it"
                }

                helper.feedPort().fillWater(3.0, 300.0)

                checkThat(boiler.drum.isCracked) {
                    "The tubes did not crack"
                }
            }
            .thenWaitUntil {
                checkThat(helper.getBlockState(POSITION).isAir) {
                    "The boiler is still standing"
                }
            }
            .thenExecute {
                checkThat(helper.getBlockState(POSITION.north(4)).isAir) {
                    "A part of the boiler is left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1500, batch = LONG_BATCH)
    @JvmStatic
    fun eightBurnersRunTheTurbineAtFullPowerThroughPipes(helper: GameTestHelper) {
        val boiler = helper.placeBoiler()

        val burners = listOf(POSITION.east(2), POSITION.west(2)).flatMap { side ->
            (0..3).map { distance ->
                val position = side.north(distance)

                helper.setBlock(position.below(), Blocks.STONE)
                MachinePorts.placeCellBlock(
                    helper.level,
                    helper.absolutePos(position),
                    Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get().defaultBlockState()
                )
                helper.getBlockEntity(position) as FuelBurnerBlockEntity
            }
        }

        helper.placeBigBlockFacingNorth(TURBINE_POSITION, Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get())

        val turbine = helper.getBlockEntity(TURBINE_POSITION) as SteamTurbineBlockEntity

        burners.forEach { burner ->
            checkThat(burner.cell.connections.any { it is PressureBoilerHeatPortCell }) {
                "The burner at ${burner.blockPos} does not reach the boiler"
            }

            burner.cell.graph.runSuspended {
                burner.cell.changeSetpoint(Quantity(1100.0, KELVIN))
                burner.cell.thermal.thermalBody.temperature = Quantity(800.0, KELVIN)
            }
        }

        helper.feedPort().fillWater(1000.0, BOILING_POINT)
        boiler.heatTo(700.0)
        helper.pipeThePlant()

        helper.startSequence()
            .thenExecuteFor(1200) {
                burners.forEach {
                    it.tank.fill(FluidStack(Eln2ForgeFluids.HEAVY_OIL.get(), 4000), EXECUTE)
                }

                turbine.cell.graph.runSuspended {
                    turbine.cell.kinetic.node.angularVelocity =
                        !Eln2SteamTurbine.STEAM_TURBINE_MODEL.ratedAngularVelocity
                }
            }
            .thenExecute {
                val power = !turbine.cell.shaftPower
                val heat = burners.sumOf { !it.cell.heatOutput }

                LOG.info(
                    "STEAM PLANT {} W from {} W of heat, {} mB/s of steam at {} K, tubes {}, water {} mB, {}, " +
                        "inlet {} mB, outlet {} mB, cooling water {} mB",
                    power, heat, turbine.cell.steamFlow, turbine.fluidHandler.inputTemperature,
                    boiler.cell.temperature, boiler.drum.water, boiler.status, turbine.fluidHandler.inputSteam,
                    turbine.fluidHandler.outputWater, turbine.fluidHandler.coolingWater
                )

                checkClose(200e3, power, 25e3, "Shaft power")
                checkThat(power < heat * 0.33) { "$power W from $heat W is too good" }
                checkThat(boiler.drum.water > 900.0) { "The water does not come back, ${boiler.drum.water} mB left" }
                checkThat(turbine.fluidHandler.outputWater < 10.0) { "Water backs up in the turbine" }
                checkThat(turbine.fluidHandler.coolingWater > 150.0) { "The cooling water does not arrive" }
                checkThat(boiler.status in listOf(PressureBoilerStatus.Boiling, PressureBoilerStatus.Venting)) {
                    "The status is ${boiler.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pressureBoilerKeepsItsContentsWhenSaved(helper: GameTestHelper) {
        val boiler = helper.placeBoiler()

        helper.feedPort().fillWater(700.0, 400.0)

        val tag = boiler.saveWithFullMetadata()

        helper.setBlock(POSITION, Blocks.AIR)

        val loaded = PressureBoilerBlockEntity(helper.absolutePos(POSITION), boiler.blockState)

        loaded.load(tag)
        checkClose(700.0, loaded.drum.water, 1.0, "Water")
        checkClose(400.0, loaded.drum.waterTemperature, 1.0, "Temperature of the water")
        helper.succeed()
    }
}
