package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.sim.MassConnection
import org.eln2.mc.MODID
import org.eln2.mc.common.content.SteamProperties
import org.eln2.mc.common.content.SteamTurbineBlockEntity
import org.eln2.mc.common.content.SteamTurbineCell
import org.eln2.mc.common.content.SteamTurbineKineticPortCell
import org.eln2.mc.common.content.SteamTurbineStatus
import org.eln2.mc.common.content.SteamTurbineThermalPortCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.cells.foundation.CellGraph
import kotlin.math.abs
import kotlin.math.pow

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object SteamTurbineGameTests {
    private const val HOTTEST_TANK_STEAM = 773.15
    private const val FULL_INPUT = SteamTurbineBlockEntity.SteamTurbineFluidHandler.INPUT_STEAM_CAPACITY
    private const val EXPANSION_FACTOR = 100.0

    private val MODEL get() = Eln2SteamTurbine.STEAM_TURBINE_MODEL
    private val STEAM get() = Eln2ForgeFluids.STEAM.get()
    private val PRESSURE_STEAM get() = Eln2ForgeFluids.PRESSURE_STEAM.get()
    private val POSITION = arenaPosition(6, 6)

    private fun GameTestHelper.placeTurbine(): SteamTurbineBlockEntity {
        val absolute = absolutePos(POSITION)
        val floor = absolute.below()
        val player = FakePlayerFactory.getMinecraft(level)
        val item = Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get()

        setBlock(POSITION.below(), Blocks.STONE)
        player.moveTo(absolute.x + 0.5, absolute.y + 4.0, absolute.z + 0.5, 0.0f, 90.0f)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))

        val hit = BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false)

        item.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))

        return getBlockEntity(POSITION) as? SteamTurbineBlockEntity
            ?: gameTestFail("Could not place a turbine at $POSITION")
    }

    private fun <T> SteamTurbineBlockEntity.read(reader: SteamTurbineCell.() -> T): T = cell.graph.runSuspended {
        cell.reader()
    }

    private fun SteamTurbineBlockEntity.fillSteam(amount: Double, temperature: Double, steam: Fluid = STEAM) {
        cell.graph.runSuspended {
            fluidHandler.inputHandler.fillThermal(
                FractionalFluidStack(steam, amount),
                OptionalDouble.wrap(temperature),
                IFluidHandler.FluidAction.EXECUTE
            )
        }
    }

    private fun SteamTurbineCell.kineticPorts() = connections.filterIsInstance<SteamTurbineKineticPortCell>()

    private fun SteamTurbineCell.thermalPorts() = connections.filterIsInstance<SteamTurbineThermalPortCell>()

    private fun SteamTurbineCell.expectedPortSpeed(port: SteamTurbineKineticPortCell): Double {
        val shaftEnd = kinetic.offerExtension(port.kinetic) ?: gameTestFail("The shaft does not reach the port")
        val portEnd = port.kinetic.offerExtension(kinetic) ?: gameTestFail("The port does not reach the shaft")

        return -shaftEnd.pole * portEnd.pole * kinetic.node.angularVelocity
    }

    private fun SteamTurbineCell.shaftEnergy() =
        kinetic.node.kineticEnergy + kineticPorts().sumOf { it.kinetic.node.kineticEnergy }

    private fun SteamTurbineCell.thermalEnergy() =
        (thermal.simulation ?: gameTestFail("The thermal object has no simulation")).masses.sumOf { !it.energy }

    private fun SteamTurbineCell.steamConsumedSoFar() =
        FULL_INPUT - (fluidHandler() ?: gameTestFail("The cell has no fluid handler")).inputSteam + deltaSteamConsumed

    private fun SteamTurbineCell.holdSpeed(speed: Double) {
        kinetic.node.angularVelocity = speed
        kineticPorts().forEach { it.kinetic.node.angularVelocity = expectedPortSpeed(it) }
    }

    private fun requireProperties(steam: Fluid = STEAM) =
        SteamProperties.load(steam) ?: gameTestFail("$steam has no properties")

    private fun SteamTurbineBlockEntity.supplyEverything() {
        fillSteam(FULL_INPUT, HOTTEST_TANK_STEAM, PRESSURE_STEAM)
        fluidHandler.coolingHandler.fill(FluidStack(Fluids.WATER, 200), IFluidHandler.FluidAction.EXECUTE)
        fluidHandler.outputHandler.drainThermal(FULL_INPUT, IFluidHandler.FluidAction.EXECUTE)
    }

    private fun GameTestHelper.checkEnergyIsAccountedFor(initialVelocity: Double) {
        val turbine = placeTurbine()

        turbine.read {
            holdSpeed(initialVelocity)
        }

        val energyBefore = turbine.read { thermalEnergy() + shaftEnergy() }
        val coldBefore = turbine.read { !thermal.thermalBody.temperature }

        turbine.fillSteam(FULL_INPUT, HOTTEST_TANK_STEAM)

        startSequence()
            .thenExecuteAfter(10) {
                val properties = SteamProperties.load() ?: gameTestFail("Steam has no properties")

                turbine.read {
                    val consumed = steamConsumedSoFar()
                    val cold = 0.5 * (coldBefore + !thermal.thermalBody.temperature)
                    val exhaust = properties.exhaustEnthalpy(cold, !MODEL.condensationBand)
                    val released = consumed * (properties.steamEnthalpy(HOTTEST_TANK_STEAM) - exhaust)
                    val gained = thermalEnergy() + shaftEnergy() - energyBefore

                    checkThat(consumed > 0.0) {
                        "The turbine consumed no steam"
                    }

                    checkClose(released, gained, released * 0.01, "Energy gained by the turbine")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun steamPropertiesMatchTheDataFiles(helper: GameTestHelper) {
        val steam = requireProperties()
        val pressureSteam = requireProperties(PRESSURE_STEAM)

        checkClose(2.0, steam.steamHeatCapacity, 1e-9, "Steam heat capacity per gas mB")
        checkClose(4.186, steam.waterHeatCapacity, 1e-9, "Water heat capacity per gas mB")
        checkClose(2260.0, steam.latentHeat, 1e-9, "Latent heat per gas mB")
        checkClose(373.15, steam.boilingPoint, 1e-9, "Boiling point")
        checkClose(2.5, pressureSteam.steamHeatCapacity, 1e-9, "Pressure steam heat capacity per gas mB")
        checkClose(1714.0, pressureSteam.latentHeat, 1e-9, "Latent heat under pressure per gas mB")
        checkClose(523.15, pressureSteam.boilingPoint, 1e-9, "Boiling point under pressure")
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun fullSupplyMakesTwoHundredKilowattsAndStaysCool(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.read {
            thermal.thermalBody.temperature = Quantity(330.0, KELVIN)
        }

        helper.startSequence()
            .thenExecuteFor(200) {
                turbine.supplyEverything()
                turbine.read { holdSpeed(!MODEL.ratedAngularVelocity) }
            }
            .thenExecute {
                val cell = turbine.cell

                checkClose(200e3, !cell.shaftPower, 15e3, "Shaft power")
                checkThat(cell.efficiency in 0.27..0.33) { "The efficiency is ${cell.efficiency}" }

                val condenser = turbine.read { !thermal.thermalBody.temperature }

                checkThat(condenser in 310.0..345.0) { "The condenser is at $condenser K" }
                checkThat(cell.status == SteamTurbineStatus.Running) { "The status is ${cell.status}" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shaftFrictionAtTheRatedSpeedIsASmallPartOfTheRating(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val node = turbine.cell.kinetic.node
        val speed = !MODEL.ratedAngularVelocity
        val frictionPower = (node.viscousDamping * speed + node.coulombFriction) * speed

        checkThat(frictionPower < 2000.0) {
            "The shaft loses $frictionPower W at its rated speed"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun thermalPortsConductWellEnoughForManyRadiators(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        val conductance = turbine.read {
            val simulation = thermal.simulation ?: gameTestFail("The thermal object has no simulation")

            simulation.connections.filterIsInstance<MassConnection>()
                .filter { it.a === thermal.thermalBody || it.b === thermal.thermalBody }
                .sumOf { it.conductance }
        }

        checkThat(conductance >= 4000.0) {
            "The ports conduct only $conductance W/K"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun turbineWithoutSteamStaysAtRest(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkClose(0.0, turbine.read { kinetic.node.angularVelocity }, 1e-9, "Shaft speed")
                checkClose(0.0, turbine.fluidHandler.outputWater, 1e-9, "Water produced")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steamFlowFollowsTheFillAndCondensesIntoWater(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.fillSteam(FULL_INPUT, 600.0)

        var steamBefore = 0.0
        var tickBefore = 0L

        helper.startSequence()
            .thenExecuteFor(5) { turbine.read { holdSpeed(50.0) } }
            .thenExecute {
                steamBefore = turbine.fluidHandler.inputSteam
                tickBefore = helper.tick
            }
            .thenExecuteFor(20) { turbine.read { holdSpeed(50.0) } }
            .thenExecute {
                val handler = turbine.fluidHandler
                val steps = (helper.tick - tickBefore) * CellGraph.SUBSTEPS
                val expected = steamBefore * (1.0 - MODEL.maxFlowRate / FULL_INPUT * CellGraph.DT).pow(steps.toInt())

                checkClose(expected, handler.inputSteam, steamBefore * 0.02, "Steam left")
                checkClose(
                    (FULL_INPUT - handler.inputSteam) / EXPANSION_FACTOR, handler.outputWater, 1e-6, "Water produced"
                )
                checkClose(600.0, handler.inputTemperature, 1e-6, "Input temperature")
                checkClose(0.0, handler.outputSteam, 1e-9, "Exhaust steam")

                checkThat(abs(handler.outputTemperature - turbine.read { !thermal.thermalBody.temperature }) < 3.0) {
                    "The water left at ${handler.outputTemperature} K, not at the temperature of the condenser"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyBitOfSteamTurnsIntoWater(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.fillSteam(1.0, 600.0)

        helper.startSequence()
            .thenExecuteAfter(40) {
                val handler = turbine.fluidHandler

                checkThat(handler.inputSteam in 0.0..0.7) { "There are still ${handler.inputSteam} mB of steam" }
                checkClose(
                    1.0 / EXPANSION_FACTOR, handler.outputWater + handler.inputSteam / EXPANSION_FACTOR, 1e-6, "Mass"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turbineSpinsUpFromStandstill(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        helper.startSequence()
            .thenExecuteFor(60) { turbine.supplyEverything() }
            .thenExecute {
                val speed = turbine.read { kinetic.node.angularVelocity }

                checkThat(speed > !MODEL.ratedAngularVelocity) {
                    "The shaft only reached $speed rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun energyOfTheSteamIsAccountedForFromRest(helper: GameTestHelper) {
        helper.checkEnergyIsAccountedFor(0.0)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun energyOfTheSteamIsAccountedForWhileSpinningBackwards(helper: GameTestHelper) {
        helper.checkEnergyIsAccountedFor(-50.0)
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun heatReachesTheThermalPortsAndTheShaftReachesTheKineticPorts(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val ambient = !turbine.cell.environmentData.ambientTemperature

        turbine.fillSteam(FULL_INPUT, HOTTEST_TANK_STEAM)

        helper.startSequence()
            .thenExecuteAfter(40) {
                turbine.read {
                    val thermalPorts = thermalPorts()
                    val kineticPorts = kineticPorts()

                    checkThat(thermalPorts.size == 2 && kineticPorts.size == 2) {
                        "Expected 2 thermal and 2 kinetic ports, got ${thermalPorts.size} and ${kineticPorts.size}"
                    }

                    checkThat(!thermal.thermalBody.temperature > ambient + 0.5) {
                        "The cold side did not warm up"
                    }

                    thermalPorts.forEach {
                        checkThat(!it.thermalWire.thermalBody.temperature > ambient + 0.01) {
                            "The thermal port did not warm up"
                        }
                    }

                    kineticPorts.forEach {
                        checkClose(expectedPortSpeed(it), it.kinetic.node.angularVelocity, 0.1, "Port speed")
                    }

                    checkClose(0.0, kineticPorts.sumOf { it.kinetic.node.angularVelocity }, 0.1, "Ports on both ends")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hotColdSideExhaustsSteamInsteadOfWater(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.read {
            thermal.thermalBody.temperature = Quantity(420.0, KELVIN)
        }

        turbine.fillSteam(FULL_INPUT, HOTTEST_TANK_STEAM)

        helper.startSequence()
            .thenExecuteAfter(10) {
                val handler = turbine.fluidHandler

                checkThat(handler.outputSteam > 0.0) { "There is no exhaust" }
                checkClose(FULL_INPUT - handler.inputSteam, handler.outputSteam, 1e-6, "Exhaust steam")
                checkClose(0.0, handler.outputWater, 1e-9, "Water produced")
            }
            .thenSucceed()
    }

    private fun GameTestHelper.checkTurbineIsDestroyed() {
        succeedWhen {
            checkThat(getBlockState(POSITION).isAir) {
                "The turbine is still standing"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun turbineBreaksDownWhenSpunPastItsLimit(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val floor = POSITION.below()

        helper.setBlock(floor, Blocks.DIRT)

        turbine.read {
            kinetic.node.angularVelocity = !MODEL.breakdownAngularVelocity * 1.5
        }

        helper.succeedWhen {
            checkThat(helper.getBlockState(POSITION).isAir) {
                "The turbine is still standing"
            }

            checkThat(helper.getBlockState(floor).isAir) {
                "The breakdown did not blow up the floor"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun turbineBreaksDownWhenTheColdSideOverheats(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.read {
            thermal.thermalBody.temperature = MODEL.breakdownTemperature + Quantity(50.0, KELVIN)
        }

        helper.checkTurbineIsDestroyed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turbineWaitsForItsFullOutputToBeDrained(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val handler = turbine.fluidHandler
        val capacity = SteamTurbineBlockEntity.SteamTurbineFluidHandler.OUTPUT_WATER_CAPACITY

        handler.outputWater = capacity
        handler.outputFluidEnergy = capacity * handler.waterCp * 300.0

        turbine.fillSteam(FULL_INPUT, HOTTEST_TANK_STEAM)

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkThat(!helper.getBlockState(POSITION).isAir) {
                    "The turbine did not survive a full output"
                }

                checkClose(FULL_INPUT, handler.inputSteam, 1e-9, "Steam used while the output is full")
                checkClose(capacity, handler.outputWater, 1e-9, "Water in the full output")

                handler.outputHandler.drainThermal(capacity, IFluidHandler.FluidAction.EXECUTE)
            }
            .thenExecuteAfter(20) {
                checkThat(handler.inputSteam < FULL_INPUT) {
                    "The turbine did not resume once its output was drained"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun unloadedTurbineHoldsItsSpeedBelowTheGovernorLimit(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        var previousSpeed = 0.0

        val sequence = helper.startSequence().thenExecuteFor(100) { turbine.supplyEverything() }

        repeat(30) {
            sequence
                .thenExecuteFor(10) { turbine.supplyEverything() }
                .thenExecute {
                    val speed = turbine.read { kinetic.node.angularVelocity }

                    checkThat(speed >= previousSpeed - 0.05) {
                        "The governor oscillates, the shaft slowed from $previousSpeed to $speed rad/s"
                    }

                    checkThat(speed < !MODEL.governorClosedAngularVelocity) {
                        "The shaft passed the governor limit at $speed rad/s"
                    }

                    previousSpeed = speed
                }
        }

        sequence
            .thenExecute {
                checkThat(previousSpeed > !MODEL.governorOpenAngularVelocity) {
                    "The unloaded shaft only reached $previousSpeed rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun steamBelowTheBoilingPointDoesNotRunTheTurbine(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()

        turbine.fillSteam(FULL_INPUT, 320.0)

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkClose(FULL_INPUT, turbine.fluidHandler.inputSteam, 1e-9, "Steam used")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun steamWithoutATemperatureArrivesAtTheBoilingPoint(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val handler = turbine.fluidHandler
        val properties = SteamProperties.load() ?: gameTestFail("Steam has no properties")

        turbine.cell.graph.runSuspended {
            handler.inputHandler.fill(FluidStack(STEAM, 1000), IFluidHandler.FluidAction.EXECUTE)
        }

        checkClose(properties.boilingPoint, handler.inputTemperature, 1e-9, "Temperature of the steam")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fluidHandlersOnlyAcceptWhatTheyShould(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val handler = turbine.fluidHandler

        checkClose(
            0.0,
            handler.inputHandler.fillFractional(
                FractionalFluidStack(Fluids.WATER, 10.0),
                IFluidHandler.FluidAction.EXECUTE
            ),
            1e-9,
            "Water accepted by the input"
        )

        checkThat(handler.outputHandler.fill(FluidStack(STEAM, 10), IFluidHandler.FluidAction.EXECUTE) == 0) {
            "The output accepted fluid"
        }

        turbine.fillSteam(FULL_INPUT * 2.0, 600.0)

        checkClose(
            0.0,
            handler.inputHandler.fillFractional(
                FractionalFluidStack(PRESSURE_STEAM, 10.0),
                IFluidHandler.FluidAction.EXECUTE
            ),
            1e-9,
            "Pressure steam accepted on top of plain steam"
        )

        checkThat(handler.coolingHandler.fill(FluidStack(STEAM, 10), IFluidHandler.FluidAction.EXECUTE) == 0) {
            "The cooling water port accepted steam"
        }

        val coolingWater = handler.coolingHandler.fill(
            FluidStack(Fluids.WATER, 500), IFluidHandler.FluidAction.EXECUTE
        )

        checkThat(coolingWater == 200) {
            "The cooling water port took $coolingWater mB"
        }

        handler.coolingWater = 199.5

        checkClose(
            0.5,
            handler.coolingHandler.fillFractional(
                FractionalFluidStack(Fluids.WATER, 0.8),
                IFluidHandler.FluidAction.EXECUTE
            ),
            1e-9,
            "Fraction of cooling water accepted"
        )

        checkClose(FULL_INPUT, handler.inputSteam, 1e-9, "Input is limited by its capacity")

        handler.outputWater = 10.0
        handler.outputFluidEnergy = 10.0 * handler.waterCp * 320.0

        val drained = handler.outputHandler.drainThermal(4.0, IFluidHandler.FluidAction.EXECUTE)
            ?: gameTestFail("Nothing drained from the output")

        checkClose(4.0, drained.packet.amount, 1e-9, "Water drained")
        checkClose(320.0, drained.temperature, 1e-9, "Temperature of the drained water")
        checkClose(6.0, handler.outputWater, 1e-9, "Water left")

        handler.addExhaust(0.0, 12000.0, 380.0)

        checkThat(handler.outputHandler.getFluidInTank(0).fluid == STEAM) {
            "The fuller tank does not come first"
        }

        val exhaust = handler.outputHandler.drainThermal(100.0, IFluidHandler.FluidAction.EXECUTE)
            ?: gameTestFail("No exhaust steam drained from the output")

        checkThat(exhaust.packet.fluid == STEAM) { "The output gave ${exhaust.packet.fluid} first" }
        checkClose(100.0, exhaust.packet.amount, 1e-9, "Exhaust steam drained")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun drainingWholeMillibucketsKeepsTheFraction(helper: GameTestHelper) {
        val handler = helper.placeTurbine().fluidHandler
        val output = handler.outputHandler

        handler.outputWater = 2.5
        handler.outputFluidEnergy = 2.5 * handler.waterCp * 320.0

        val simulated = output.drain(10, IFluidHandler.FluidAction.SIMULATE)

        checkClose(2.5, handler.outputWater, 1e-9, "Water after a simulation")

        val water = output.drain(10, IFluidHandler.FluidAction.EXECUTE)

        checkThat(simulated.amount == 2 && water.amount == 2) {
            "The turbine promised ${simulated.amount} mB and gave ${water.amount} mB of 2.5 mB"
        }

        checkClose(0.5, handler.outputWater, 1e-9, "Water left")
        checkClose(0.5 * handler.waterCp * 320.0, handler.outputFluidEnergy, 1e-6, "Energy left")

        output.drain(FluidStack(handler.waterFluid, 10), IFluidHandler.FluidAction.EXECUTE)
        checkClose(0.5, handler.outputWater, 1e-9, "Water left after asking for water")

        handler.outputSteam = 5.25

        val steam = output.drain(10, IFluidHandler.FluidAction.EXECUTE)

        checkThat(steam.fluid == handler.steamFluid && steam.amount == 5) {
            "The turbine gave ${steam.amount} mB of ${steam.fluid} instead of 5 mB of steam"
        }

        checkClose(0.25, handler.outputSteam, 1e-9, "Steam left")
        checkClose(0.5, handler.outputWater, 1e-9, "Water left after draining steam")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fluidHandlerKeepsItsContentsWhenSaved(helper: GameTestHelper) {
        val turbine = helper.placeTurbine()
        val handler = turbine.fluidHandler

        handler.inputSteam = 100.0
        handler.inputFluidEnergy = 100.0 * handler.steamCp * 500.0
        handler.outputWater = 2.0
        handler.outputSteam = 30.0
        handler.outputFluidEnergy = 1234.0

        val tag = CompoundTag()

        handler.saveNbt(tag)

        handler.inputSteam = 0.0
        handler.inputFluidEnergy = 0.0
        handler.outputWater = 0.0
        handler.outputSteam = 0.0
        handler.outputFluidEnergy = 0.0

        handler.loadNbt(tag)

        checkClose(100.0, handler.inputSteam, 1e-9, "Input steam")
        checkClose(500.0, handler.inputTemperature, 1e-9, "Input temperature")
        checkClose(2.0, handler.outputWater, 1e-9, "Output water")
        checkClose(30.0, handler.outputSteam, 1e-9, "Output steam")
        checkClose(1234.0, handler.outputFluidEnergy, 1e-9, "Output energy")
        helper.succeed()
    }
}
