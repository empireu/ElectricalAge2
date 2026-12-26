package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.content.processing.PhaseChangeModuleCell.PhaseChangeSimulation.TransferBuffer
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DistillationGameTests {
    private const val LINK_TICKS = 5

    private fun GameTestHelper.placeTank(x: Int) = placeCellBlock(
        arenaPosition(x, 6), Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get()
    ) as PhaseChangeModuleBlockEntity

    @GameTest(template = ARENA)
    @JvmStatic
    fun emptiedTankTakesGasAgain(helper: GameTestHelper) {
        val tank = helper.placeTank(6)
        val position = helper.absolutePos(arenaPosition(6, 6))
        val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false)
        val emptyCapacity = tank.gasTank.remainingCapacity

        tank.liquidTank.fillFractional(FractionalFluidStack(Fluids.WATER, 3000.0), IFluidHandler.FluidAction.EXECUTE)
        tank.applyWrench(Eln2Tools.WRENCH.get(), UseOnContext(helper.makeMockPlayer(), InteractionHand.MAIN_HAND, hit))

        checkClose(0.0, tank.liquidTank.amount, 0.0, "Liquid after the wrench")
        checkClose(emptyCapacity, tank.gasTank.remainingCapacity, 1e-9, "Space for gas after the wrench")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun transferOfAMissingFluidIsSkipped(helper: GameTestHelper) {
        val source = helper.placeTank(5)
        val destination = helper.placeTank(6)

        helper.startSequence()
            .thenExecuteAfter(LINK_TICKS) {
                val sourceSimulation = source.cell.distillation
                val destinationSimulation = destination.cell.distillation

                sourceSimulation.prepareForSimulation()
                destinationSimulation.prepareForSimulation()

                try {
                    checkThat(destinationSimulation.targetBlockEntities[Direction.WEST.get3DDataValue()] === source) {
                        "The tanks are not linked"
                    }

                    sourceSimulation.outboundBuffers[Direction.EAST.get3DDataValue()].push(
                        Fluids.WATER, 10.0, TransferBuffer.TargetTank.Liquid
                    )

                    val failure = runCatching { destinationSimulation.transferPass() }.exceptionOrNull()

                    checkThat(failure == null) {
                        "The transfer failed with $failure"
                    }

                    checkClose(0.0, destination.liquidTank.amount, 0.0, "Liquid that came out of an empty tank")
                }
                finally {
                    sourceSimulation.finalizePass()
                    destinationSimulation.finalizePass()
                }
            }
            .thenSucceed()
    }
}
