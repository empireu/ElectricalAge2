package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FlareStackBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Petroleum

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FlareStackGameTests {
    private val POSITION = arenaPosition(8, 8)

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun flareStackBurnsGasAndGoesOut(helper: GameTestHelper) {
        helper.placeBigBlockFacingNorth(POSITION, Eln2Petroleum.FLARE_STACK_BLOCK_ITEM.get())

        val flareStack = helper.getBlockEntity(POSITION) as? FlareStackBlockEntity
            ?: gameTestFail("Could not place a flare stack at $POSITION")

        val handler = flareStack.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST).resolve().get()

        fun fill(fluid: Fluid) = handler.fill(FluidStack(fluid, 1000), IFluidHandler.FluidAction.EXECUTE)

        fun isLit() = helper.getBlockState(POSITION).getValue(BlockStateProperties.LIT)

        listOf(Fluids.WATER, Eln2ForgeFluids.DIESEL.get(), Eln2ForgeFluids.OXYGEN.get()).forEach {
            checkThat(fill(it) == 0) {
                "The flare stack takes ${it.fluidType}"
            }
        }

        checkThat(!isLit()) {
            "The flare stack burns without gas"
        }

        checkThat(fill(Eln2ForgeFluids.METHANE.get()) == 1000) {
            "The flare stack does not take methane"
        }

        checkThat(handler.drain(1000, IFluidHandler.FluidAction.EXECUTE).isEmpty) {
            "A pipe took the gas out again"
        }

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkThat(isLit() && flareStack.power > 10000.0) {
                    "The flame has ${flareStack.power} W"
                }
            }
            .thenExecuteAfter(260) {
                checkThat(flareStack.tank.isEmpty && !isLit()) {
                    "${flareStack.tank.fluidAmount} mB are left, the flame has ${flareStack.power} W"
                }
            }
            .thenSucceed()
    }
}
