package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object RefiningGameTests {
    private val BOILER = BlockPos(8, 2, 8)
    private const val CRUDE_OIL = 100.0

    private fun GameTestHelper.placeCellBlock(position: BlockPos, block: Block): BlockEntity {
        setBlock(position, block)

        val absolute = absolutePos(position)

        block.setPlacedBy(level, absolute, level.getBlockState(absolute), makeMockPlayer(), ItemStack.EMPTY)

        return getBlockEntity(position) ?: gameTestFail("No block entity at $position")
    }

    private fun GameTestHelper.placeModule(position: BlockPos, block: Block) =
        placeCellBlock(position, block) as PhaseChangeModuleBlockEntity

    private fun PhaseChangeModuleBlockEntity.hold(temperature: Double) {
        cell.graph.runSuspended {
            cell.wire.thermalBody.temperature = Quantity(temperature, KELVIN)
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun columnSplitsCrudeOilIntoNaphthaDieselAndBitumen(helper: GameTestHelper) {
        val column = Eln2Processing.DISTILLATION_COLUMN_BLOCK.block.get()
        val condenser = Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get()

        val boiler = helper.placeModule(BOILER, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get())
        helper.placeCellBlock(BOILER.above(1), column)
        val dieselTray = helper.placeModule(BOILER.above(2), condenser)
        helper.placeCellBlock(BOILER.above(3), column)
        val naphthaTray = helper.placeModule(BOILER.above(4), condenser)

        boiler.sideHandler.fillFractional(
            FractionalFluidStack(Eln2ForgeFluids.CRUDE_OIL.source.get(), CRUDE_OIL),
            IFluidHandler.FluidAction.EXECUTE
        )

        helper.startSequence()
            .thenExecuteFor(400) {
                boiler.hold(650.0)
                dieselTray.hold(400.0)
                naphthaTray.hold(300.0)
            }
            .thenExecute {
                val diesel = dieselTray.liquidTank.getAmountOf(Eln2ForgeFluids.DIESEL.source.get())
                val naphtha = naphthaTray.liquidTank.getAmountOf(Eln2ForgeFluids.NAPHTHA.source.get())
                val bitumen = boiler.liquidTank.getAmountOf(Eln2ForgeFluids.BITUMEN.source.get())

                checkClose(0.4 * CRUDE_OIL, naphtha, 0.5, "Naphtha")
                checkClose(0.6 * 0.6 * CRUDE_OIL, diesel, 0.5, "Diesel")
                checkClose(0.6 * 0.4 * CRUDE_OIL, bitumen, 0.5, "Bitumen")
            }
            .thenSucceed()
    }
}
