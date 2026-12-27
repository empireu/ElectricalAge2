package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Block
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.DieselEngineCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.PumpjackBlockEntity
import org.eln2.mc.common.content.fluid.FluidPipeBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.FractionatorBaseBlockEntity
import org.eln2.mc.common.content.processing.FractionatorCondenserBlockEntity
import org.eln2.mc.common.content.processing.FractionatorTrayBlockEntity
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object RefiningGameTests {
    private val BOILER = BlockPos(8, 2, 8)
    private const val CRUDE_OIL = 100.0

    private class Refinery(helper: GameTestHelper, base: BlockPos) {
        val boiler = helper.placeModule(base, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get())
        val dieselTray: PhaseChangeModuleBlockEntity
        val naphthaTray: PhaseChangeModuleBlockEntity

        init {
            val column = Eln2Processing.DISTILLATION_COLUMN_BLOCK.block.get()
            val condenser = Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get()

            helper.placeCellBlock(base.above(1), column)
            dieselTray = helper.placeModule(base.above(2), condenser)
            helper.placeCellBlock(base.above(3), column)
            naphthaTray = helper.placeModule(base.above(4), condenser)
        }

        fun holdTemperatures() {
            boiler.hold(650.0)
            dieselTray.hold(430.0)
            naphthaTray.hold(300.0)
        }
    }

    private fun GameTestHelper.placeModule(position: BlockPos, block: Block) =
        placeCellBlock(position, block) as PhaseChangeModuleBlockEntity

    private fun PhaseChangeModuleBlockEntity.hold(temperature: Double) {
        cell.graph.runSuspended {
            cell.wire.thermalBody.temperature = Quantity(temperature, KELVIN)
        }
    }

    private fun GameTestHelper.placePipes(vararg positions: BlockPos) {
        positions.forEach { setBlock(it, Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get()) }
    }

    private fun GameTestHelper.attachValve(position: BlockPos, side: Direction, valve: FluidPipeBlockEntity.ModuleType) {
        val pipe = getBlockEntity(position) as? FluidPipeBlockEntity
            ?: gameTestFail("There is no pipe at $position")

        pipe.modules[side.get3DDataValue()] = valve
        pipe.neighborChanged()

        checkThat(pipe.modules[side.get3DDataValue()] == valve) {
            "The pipe at $position does not see a machine on its $side side"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 800)
    @JvmStatic
    fun oilFromTheGroundRunsAnEngine(helper: GameTestHelper) {
        val rock = Eln2Petroleum.OIL_BEARING_ROCK.get()

        helper.setBlock(BlockPos(3, 1, 9), rock)
        helper.setBlock(BlockPos(3, 0, 9), rock)
        helper.placeBigBlockFacingNorth(BlockPos(3, 2, 12), Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get())
        helper.placeBigBlockFacingNorth(BlockPos(10, 2, 8), Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val pumpjack = helper.getBlockEntity(BlockPos(3, 2, 12)) as PumpjackBlockEntity
        val engine = helper.getBlockEntity(BlockPos(10, 2, 8)) as DieselEngineBlockEntity
        val refinery = Refinery(helper, BlockPos(3, 2, 6))
        val flywheel = helper.placePart(2, 12, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST)

        helper.placePipes(BlockPos(3, 2, 8), BlockPos(3, 2, 7))
        helper.placePipes(*Array(6) { BlockPos(4 + it, 4, 6) }, BlockPos(9, 3, 6), BlockPos(9, 2, 6))

        val sequence = helper.startSequence()

        sequence.thenExecuteAfter(5) {
            helper.attachValve(BlockPos(3, 2, 8), Direction.SOUTH, FluidPipeBlockEntity.ModuleType.ExtractionValve)
            helper.attachValve(BlockPos(3, 2, 7), Direction.NORTH, FluidPipeBlockEntity.ModuleType.InsertionValve)
            helper.attachValve(BlockPos(4, 4, 6), Direction.WEST, FluidPipeBlockEntity.ModuleType.ExtractionValve)
            helper.attachValve(BlockPos(9, 2, 6), Direction.EAST, FluidPipeBlockEntity.ModuleType.InsertionValve)

            flywheel.graph().runSuspended {
                flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = 60.0
            }
        }

        sequence.thenExecuteFor(500) {
            refinery.holdTemperatures()
        }

        sequence.thenExecute {
            val diesel = Eln2ForgeFluids.DIESEL.get()

            checkThat(engine.tank.fluid.fluid == diesel && engine.tank.fluidAmount >= 5) {
                "The engine got ${engine.tank.fluidAmount} mB of ${engine.tank.fluid.displayName.string}, the pumpjack " +
                    "is ${pumpjack.well.status} with ${pumpjack.tank.amount} mB, the boiler holds " +
                    "${refinery.boiler.liquidTank.amount} mB, the tray ${refinery.dieselTray.liquidTank.amount} mB"
            }

            engine.cell.graph.runSuspended {
                engine.cell.kinetic.node.angularVelocity = 20.0
            }
        }

        sequence.thenExecuteAfter(100) {
            val speed = engine.cell.graph.runSuspended { engine.cell.kinetic.node.angularVelocity }

            checkThat(engine.cell.status == DieselEngineCell.Status.Running && speed > 100.0) {
                "The engine turns at $speed rad/s, its status is ${engine.cell.status}"
            }
        }

        sequence.thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun columnSplitsCrudeOilIntoItsProducts(helper: GameTestHelper) {
        val refinery = Refinery(helper, BOILER)

        refinery.boiler.sideHandler.fillFractional(
            FractionalFluidStack(Eln2ForgeFluids.CRUDE_OIL.source.get(), CRUDE_OIL),
            IFluidHandler.FluidAction.EXECUTE
        )

        helper.startSequence()
            .thenExecuteFor(400) {
                refinery.holdTemperatures()
            }
            .thenExecute {
                val diesel = refinery.dieselTray.liquidTank.getAmountOf(Eln2ForgeFluids.DIESEL.source.get())
                val naphtha = refinery.naphthaTray.liquidTank.getAmountOf(Eln2ForgeFluids.NAPHTHA.source.get())
                val kerosene = refinery.naphthaTray.liquidTank.getAmountOf(Eln2ForgeFluids.KEROSENE.source.get())
                val residue = refinery.boiler.liquidTank.getAmountOf(Eln2ForgeFluids.ATMOSPHERIC_RESIDUE.source.get())
                val toppedCrude = 0.96 * 0.729 * CRUDE_OIL
                val heavyOil = 0.829 * toppedCrude

                checkClose(0.96 * 0.271 * CRUDE_OIL, naphtha, 0.5, "Naphtha")
                checkClose(0.171 * toppedCrude, kerosene, 0.5, "Kerosene")
                checkClose(0.448 * heavyOil, diesel, 0.5, "Diesel")
                checkClose(0.552 * heavyOil, residue, 0.5, "Atmospheric residue")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1200)
    @JvmStatic
    fun cokeOvenGasBecomesCreosoteAndPitch(helper: GameTestHelper) {
        val base = BlockPos(8, 2, 8)
        val module = helper.placeModule(
            BlockPos(4, 2, 8), Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get()
        )

        val column = helper.placeCellBlock(
            base, Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get()
        ) as FractionatorBaseBlockEntity

        val tray = helper.placeBlock(
            base.above(), Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get()
        ) as FractionatorTrayBlockEntity

        val condenser = helper.placeCellBlock(
            base.above(2), Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get()
        ) as FractionatorCondenserBlockEntity

        helper.placePipes(BlockPos(5, 2, 8), BlockPos(6, 2, 8), BlockPos(7, 2, 8))

        column.cell.graph.runSuspended {
            column.cell.thermal.thermalBody.temperature = Quantity(650.0, KELVIN)
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                helper.attachValve(BlockPos(5, 2, 8), Direction.WEST, FluidPipeBlockEntity.ModuleType.ExtractionValve)
                helper.attachValve(BlockPos(7, 2, 8), Direction.EAST, FluidPipeBlockEntity.ModuleType.InsertionValve)
            }
            .thenExecuteFor(900) {
                module.sideHandler.fillFractional(
                    FractionalFluidStack(Eln2ForgeFluids.COKE_GAS.source.get(), 100.0),
                    IFluidHandler.FluidAction.EXECUTE
                )

                module.hold(300.0)
                module.gasTank.drain(
                    FluidStack(Eln2ForgeFluids.FUEL_GAS.get(), 10000),
                    IFluidHandler.FluidAction.EXECUTE
                )

                column.cell.graph.runSuspended {
                    column.cell.thermal.thermalBody.energy += Quantity(60000.0 * SECONDS_PER_TICK, JOULE)
                }

                condenser.cell.graph.runSuspended {
                    condenser.cell.thermal.thermalBody.temperature = Quantity(300.0, KELVIN)
                }
            }
            .thenExecute {
                val tanks = mapOf(
                    Eln2ForgeFluids.NAPHTHA.get() to condenser.tank,
                    Eln2ForgeFluids.CREOSOTE.get() to tray.tank,
                    Eln2ForgeFluids.PITCH.get() to column.residueTank
                )

                tanks.forEach { (fluid, tank) ->
                    checkThat(tank.fluid == fluid) {
                        "The tank for ${fluid.fluidType} holds ${tank.fluid?.fluidType}, the column is " +
                            "${column.column.status}, its feed tank holds ${column.feedTank.amount} mB and the module " +
                            "${module.liquidTank.amount} mB"
                    }
                }

                val (naphtha, creosote, pitch) = tanks.values.map { it.amount }
                val products = naphtha + creosote + pitch

                checkThat(products > 50.0) {
                    "The column made $products mB, it is ${column.column.status}, its feed tank holds " +
                        "${column.feedTank.amount} mB and the module ${module.liquidTank.amount} mB"
                }

                checkClose(0.1, naphtha / products, 0.01, "Share of naphtha")
                checkClose(0.45, creosote / products, 0.01, "Share of creosote")
                checkClose(0.45, pitch / products, 0.01, "Share of pitch")
            }
            .thenSucceed()
    }
}
