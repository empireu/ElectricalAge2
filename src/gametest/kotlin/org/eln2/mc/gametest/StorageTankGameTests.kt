package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.ForgeHooks
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.OptionalDouble
import org.eln2.mc.MODID
import org.eln2.mc.common.content.fluid.LargeTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object StorageTankGameTests {
    private const val TANK_X = 6
    private const val TANK_Z = 8
    private const val CAPACITY = 100_000.0
    private const val HOT = 400.0

    private val WATER: Fluid get() = Fluids.WATER
    private val STEAM: Fluid get() = Eln2ForgeFluids.STEAM.source.get()
    private val CREOSOTE: Fluid get() = Eln2ForgeFluids.CREOSOTE.source.get()

    private fun GameTestHelper.placeLargeTank(): LargeTankBlockEntity {
        val position = arenaPosition(TANK_X, TANK_Z)

        placeBigBlockFacingNorth(position, Eln2ForgeFluids.LARGE_TANK_BLOCK_ITEM.get())

        return getBlockEntity(position) as? LargeTankBlockEntity
            ?: gameTestFail("Could not place a large tank at $position")
    }

    private fun LargeTankBlockEntity.fill(fluid: Fluid, amount: Double) =
        content.fillFractional(FractionalFluidStack(fluid, amount), FluidAction.EXECUTE)

    private fun GameTestHelper.hasPort(x: Int, y: Int, z: Int, side: Direction): Boolean {
        val position: BlockPos = arenaPosition(TANK_X + x, TANK_Z + z).above(y)

        return level.getBlockEntity(absolutePos(position))
            ?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)
            ?.isPresent == true
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun largeTankStoresOneLiquidAndNoGas(helper: GameTestHelper) {
        val tank = helper.placeLargeTank()

        checkClose(0.0, tank.fill(STEAM, 1000.0), 1e-6, "Steam in the tank")
        checkClose(60_000.0, tank.fill(WATER, 60_000.0), 1e-6, "Water in the tank")
        checkClose(0.0, tank.fill(CREOSOTE, 1000.0), 1e-6, "Creosote on top of the water")
        checkClose(CAPACITY - 60_000.0, tank.fill(WATER, CAPACITY), 1e-6, "Water until the tank is full")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun largeTankHasAPortOnEverySideAndOnTheRoof(helper: GameTestHelper) {
        helper.placeLargeTank()

        val ports = listOf(
            Triple(0, 0, 0) to Direction.SOUTH,
            Triple(0, 0, -2) to Direction.NORTH,
            Triple(-1, 0, -1) to Direction.WEST,
            Triple(1, 0, -1) to Direction.EAST,
            Triple(0, 2, -1) to Direction.UP
        )

        ports.forEach { (block, side) ->
            val (x, y, z) = block

            checkThat(helper.hasPort(x, y, z, side)) { "There is no port at $block" }
        }

        checkThat(!helper.hasPort(1, 0, 0, Direction.EAST)) { "The corner has a port" }
        checkThat(!helper.hasPort(0, 1, 0, Direction.SOUTH)) { "The wall has a port" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bucketOnTheWallFillsTheLargeTank(helper: GameTestHelper) {
        val tank = helper.placeLargeTank()
        val player = helper.makeMockPlayer()
        val wall = helper.absolutePos(arenaPosition(TANK_X + 1, TANK_Z)).above(1)

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.WATER_BUCKET))
        ForgeHooks.onRightClickBlock(
            player, InteractionHand.MAIN_HAND, wall, BlockHitResult(Vec3.atCenterOf(wall), Direction.SOUTH, wall, false)
        )

        checkClose(1000.0, tank.content.parent.amount, 1e-6, "Water after one bucket")
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hotLiquidCoolsSlowlyInTheLargeTank(helper: GameTestHelper) {
        val tank = helper.placeLargeTank()
        var initialTemperature = 0.0

        helper.startSequence()
            .thenExecuteAfter(5) {
                val tooHot = tank.content.fillThermal(
                    FractionalFluidStack(CREOSOTE, 1000.0), OptionalDouble.wrap(900.0), FluidAction.EXECUTE
                )

                checkClose(0.0, tooHot, 1e-6, "Creosote at 900 K")

                tank.content.fillThermal(
                    FractionalFluidStack(CREOSOTE, 20_000.0), OptionalDouble.wrap(HOT), FluidAction.EXECUTE
                )

                initialTemperature = !tank.content.temperature

                checkThat(initialTemperature in !tank.content.ambientTemperature + 30.0..HOT) {
                    "The tank has $initialTemperature K after filling"
                }
            }
            .thenExecuteAfter(100) {
                val temperature = !tank.content.temperature

                checkThat(temperature < initialTemperature && temperature > initialTemperature - 1.0) {
                    "The tank went from $initialTemperature K to $temperature K in 5 seconds"
                }

                val drained = tank.content.drainThermal(100.0, FluidAction.EXECUTE)
                    ?: gameTestFail("Nothing came out")

                checkClose(temperature, drained.temperature, 0.01, "Temperature of the creosote")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun largeTankKeepsItsContentWhenSaved(helper: GameTestHelper) {
        val tank = helper.placeLargeTank()

        tank.content.fillThermal(FractionalFluidStack(CREOSOTE, 5000.0), OptionalDouble.wrap(HOT), FluidAction.EXECUTE)

        val restored = LargeTankBlockEntity(tank.blockPos, tank.blockState)

        restored.load(tank.saveWithoutMetadata())
        checkClose(5000.0, restored.content.parent.amount, 1e-6, "Creosote")
        checkClose(!tank.content.temperature, !restored.content.temperature, 1e-6, "Temperature")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakingOneBlockRemovesTheWholeLargeTank(helper: GameTestHelper) {
        helper.placeLargeTank()
        helper.level.destroyBlock(helper.absolutePos(arenaPosition(TANK_X + 1, TANK_Z - 2)).above(2), false)

        for (x in -1..1) {
            for (y in 0..2) {
                for (z in -2..0) {
                    val position = arenaPosition(TANK_X + x, TANK_Z + z).above(y)

                    checkThat(helper.getBlockState(position).isAir) { "The block at $position is still there" }
                }
            }
        }

        helper.succeed()
    }
}
