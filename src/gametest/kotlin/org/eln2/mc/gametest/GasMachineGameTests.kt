package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Power
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.common.content.PressureBoilerHeatPortCell
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.processing.AbsorptionColumnBlockEntity
import org.eln2.mc.common.content.processing.AirMachineBlockEntity
import org.eln2.mc.common.content.processing.AirSeparatorBlockEntity
import org.eln2.mc.common.content.processing.FluidReactorBlockEntity
import org.eln2.mc.common.content.processing.GasMachineStatus
import org.eln2.mc.common.content.processing.HotGasPortBlockEntity
import org.eln2.mc.common.content.processing.HydrogenChlorideOvenBlockEntity
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GasMachineGameTests {
    private val POSITION = arenaPosition(8, 10)
    private val COLUMN = POSITION.north()
    private val HOT_GAS_PORT = POSITION.north(2)

    // The long side of the boiler touches the hot gas port:
    private val BOILER = HOT_GAS_PORT.north(2).west(2)

    private inline fun <reified T : BlockEntity> GameTestHelper.placeMachine(item: Item): T {
        placeBigBlockFacingNorth(POSITION, item)

        return getBlockEntity(POSITION) as? T
            ?: gameTestFail("Could not place $item at $POSITION")
    }

    private fun GameTestHelper.connectSource(machine: AirMachineBlockEntity, potential: Double) {
        val source = placePart(6, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val wires = listOf(placePart(7, 10, ELECTRICAL_WIRE_ITEM), placePart(9, 10, ELECTRICAL_WIRE_ITEM))

        placePart(10, 10, GROUND_ITEM)

        wires.forEach {
            checkThat(machine.cell.connections.contains(it.cell())) {
                "The machine is not connected to the wire at ${it.placement.position}"
            }
        }

        source.setSourcePotential(potential)
    }

    private fun AirMachineBlockEntity.checkPower() {
        val rated = !options.load.ratedPower

        checkThat(abs(!cell.inputPower - rated) < 0.05 * rated) {
            "The machine takes ${cell.inputPower.classify()} instead of ${options.load.ratedPower.classify()}, $status"
        }
    }

    private fun AirMachineBlockEntity.checkStatus(expected: GasMachineStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected, ${cell.inputPower.classify()}"
        }
    }

    private fun FluidReactorBlockEntity.checkStatus(expected: GasMachineStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected"
        }
    }

    private fun GameTestHelper.handlerAt(position: BlockPos, side: Direction): IFluidHandler =
        getBlockEntity(position)?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)?.resolve()?.orElse(null)
            ?: gameTestFail("No fluids at $position on side $side")

    private fun GameTestHelper.findHandler(position: BlockPos, side: Direction): IFluidHandler? =
        getBlockEntity(position)?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)?.resolve()?.orElse(null)

    private fun FluidReactorBlockEntity.fill(fluid: Fluid, amount: Int) =
        tanks.pipeHandler.fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)

    private fun FluidReactorBlockEntity.amountOf(fluid: Fluid) =
        tanks.outputs.filter { it.fluid == fluid }.sumOf { it.amount }

    @GameTest(template = ARENA)
    @JvmStatic
    fun primitiveBirkelandEydeFurnaceBurnsAir(helper: GameTestHelper) {
        val furnace = helper.placeMachine<AirMachineBlockEntity>(
            Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get()
        )

        helper.connectSource(furnace, 240.0)

        helper.startSequence()
            .thenIdle(60)
            .thenExecute {
                furnace.checkPower()
                furnace.checkStatus(GasMachineStatus.Working)

                val gas = furnace.tanks[0].amount

                checkThat(furnace.tanks[0].fluid == Eln2ForgeFluids.NITROGEN_DIOXIDE.get() && gas in 500.0..1000.0) {
                    "The furnace made $gas mB in 3 seconds"
                }

                checkThat(furnace.blockState.getValue(BlockStateProperties.LIT)) {
                    "The furnace works but does not glow"
                }

                val outlet = helper.handlerAt(POSITION.above(2), Direction.UP)

                checkThat(outlet.fill(FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE) == 0) {
                    "The furnace takes water"
                }

                checkThat(outlet.drain(100, IFluidHandler.FluidAction.EXECUTE).amount == 100) {
                    "No gas comes out of the chamber"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun birkelandEydeFurnaceDoesNotRunBackwards(helper: GameTestHelper) {
        val furnace = helper.placeMachine<AirMachineBlockEntity>(
            Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get()
        )

        helper.connectSource(furnace, -240.0)

        helper.startSequence()
            .thenIdle(40)
            .thenExecute {
                furnace.checkStatus(GasMachineStatus.ReversedPolarity)

                checkThat(furnace.tanks[0].isEmpty) {
                    "The furnace makes gas with reversed polarity"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun birkelandEydeFurnaceHeatsABoiler(helper: GameTestHelper) {
        val furnace = helper.placeMachine<AirMachineBlockEntity>(Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ITEM.get())
        val port = helper.getBlockEntity(HOT_GAS_PORT) as? HotGasPortBlockEntity
            ?: gameTestFail("The furnace has no hot gas port")

        helper.placeBigBlock(BOILER, Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get(), Direction.EAST)

        checkThat(port.cell.connections.any { it is PressureBoilerHeatPortCell }) {
            "The hot gas does not reach the boiler, it is connected to ${port.cell.connections}"
        }

        val coldTemperature = !port.cell.temperature

        helper.connectSource(furnace, 400.0)

        helper.startSequence()
            .thenIdle(100)
            .thenExecute {
                furnace.checkPower()

                checkThat(!port.cell.temperature > coldTemperature + 20.0) {
                    "The port is only at ${port.cell.temperature.classify()}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hotGasPortGetsNoHotterThanTheGas(helper: GameTestHelper) {
        val options = Eln2Chemistry.HOT_GAS_OPTIONS
        val power = Quantity<Power>(70000.0)

        checkThat(!options.transferredPower(power, Quantity(293.15, KELVIN)) > 0.95 * !power) {
            "A cold port does not get the whole power"
        }

        listOf(options.gasTemperature, Quantity(2.0 * !options.gasTemperature, KELVIN)).forEach {
            checkThat(!options.transferredPower(power, it) == 0.0) {
                "A port at ${it.classify()} is still heated"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun airSeparatorSplitsAir(helper: GameTestHelper) {
        val separator = helper.placeMachine<AirSeparatorBlockEntity>(Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get())

        helper.connectSource(separator, 240.0)

        helper.startSequence()
            .thenIdle(60)
            .thenExecute {
                separator.checkPower()

                val amounts = separator.tanks.map { it.amount }

                checkThat(amounts[0] in 1500.0..3000.0 && amounts[0] > 3.0 * amounts[1] && amounts[1] > 15.0 * amounts[2]) {
                    "The separator made $amounts"
                }

                listOf(
                    Direction.UP to Eln2ForgeFluids.NITROGEN.get(),
                    Direction.EAST to Eln2ForgeFluids.OXYGEN.get(),
                    Direction.WEST to Eln2ForgeFluids.ARGON.get()
                ).forEach { (side, fluid) ->
                    val stack = helper.handlerAt(COLUMN, side).drain(10, IFluidHandler.FluidAction.EXECUTE)

                    checkThat(stack.fluid == fluid && stack.amount == 10) {
                        "$stack comes out at the $side"
                    }
                }

                checkThat(helper.findHandler(COLUMN, Direction.NORTH) == null) {
                    "The back of the column has a port"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun airSeparatorOnlyStopsWhenAllTanksAreFull(helper: GameTestHelper) {
        val separator = helper.placeMachine<AirSeparatorBlockEntity>(Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get())

        fun fillTank(index: Int) = separator.tanks[index].fill(
            FluidStack(separator.options.products[index].fluid, 16000), IFluidHandler.FluidAction.EXECUTE
        )

        helper.connectSource(separator, 240.0)
        fillTank(AirSeparatorBlockEntity.NITROGEN)

        helper.startSequence()
            .thenIdle(40)
            .thenExecute {
                separator.checkStatus(GasMachineStatus.Working)
                fillTank(AirSeparatorBlockEntity.OXYGEN)
                fillTank(AirSeparatorBlockEntity.ARGON)
            }
            .thenIdle(20)
            .thenExecute {
                separator.checkStatus(GasMachineStatus.OutputFull)

                checkThat(!separator.cell.inputPower < 100.0) {
                    "The full separator still takes ${separator.cell.inputPower.classify()}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun absorptionColumnMakesNitricAcid(helper: GameTestHelper) {
        val column = helper.placeMachine<AbsorptionColumnBlockEntity>(
            Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get()
        )

        column.fill(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), 3000)

        helper.startSequence()
            .thenIdle(10)
            .thenExecute {
                column.checkStatus(GasMachineStatus.NoFeed)
                column.fill(Fluids.WATER, 100)
            }
            .thenIdle(70)
            .thenExecute {
                val acid = column.amountOf(Eln2ForgeFluids.NITRIC_ACID.get())

                checkThat(acid == 60.0 && column.tanks.inputs.sumOf { it.amount } == 70.0) {
                    "The column made $acid mB of acid, ${column.tanks.inputs.map { it.amount }} are left"
                }

                val outlet = helper.handlerAt(POSITION.above(), Direction.EAST)
                val stack = outlet.drain(1000, IFluidHandler.FluidAction.EXECUTE)

                checkThat(stack.fluid == Eln2ForgeFluids.NITRIC_ACID.get() && stack.amount == 60) {
                    "$stack comes out of the column"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun hydrogenChlorideOvenHasToBeLit(helper: GameTestHelper) {
        val oven = helper.placeMachine<HydrogenChlorideOvenBlockEntity>(
            Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get()
        )

        oven.ignite()

        checkThat(!oven.isBurning) {
            "The empty oven can be lit"
        }

        listOf(Eln2ForgeFluids.HYDROGEN.get(), Eln2ForgeFluids.CHLORINE.get()).forEach { oven.fill(it, 2000) }

        helper.startSequence()
            .thenIdle(30)
            .thenExecute {
                oven.checkStatus(GasMachineStatus.NotLit)
                oven.ignite()
            }
            .thenIdle(50)
            .thenExecute {
                val gas = oven.amountOf(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get())

                checkThat(gas == 4000.0) {
                    "The oven made $gas mB of hydrogen chloride, ${oven.status}"
                }

                checkThat(oven.isBurning) {
                    "The flame goes out at once when the gas ends"
                }
            }
            .thenIdle(110)
            .thenExecute {
                checkThat(!oven.isBurning && !oven.blockState.getValue(BlockStateProperties.LIT)) {
                    "The oven burns without gas"
                }
            }
            .thenSucceed()
    }
}
