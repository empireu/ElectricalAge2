package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.FluidUtil
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DivingGearGameTests {
    private val POSITION = arenaPosition(8, 8)
    private val OPTIONS get() = Eln2Tools.OXYGEN_TANK_OPTIONS
    private val TANK get() = Eln2Tools.OXYGEN_TANK.get()

    private fun GameTestHelper.placePool() {
        for (x in -2..2) {
            for (z in -2..2) {
                setBlock(POSITION.offset(x, -1, z), Blocks.GLASS)

                for (y in 0..3) {
                    val block = if (x == -2 || x == 2 || z == -2 || z == 2) {
                        Blocks.GLASS
                    }
                    else {
                        Blocks.WATER
                    }

                    setBlock(POSITION.offset(x, y, z), block)
                }
            }
        }
    }

    private fun GameTestHelper.placeDiver(oxygen: Int, hasHelmet: Boolean = true): ServerPlayer {
        val player = placeServerPlayer(POSITION)
        val tank = ItemStack(TANK)

        TANK.setOxygen(tank, oxygen)
        player.setGameMode(GameType.SURVIVAL)
        player.setItemSlot(EquipmentSlot.CHEST, tank)

        if (hasHelmet) {
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack(Eln2Tools.DIVING_HELMET.get()))
        }

        return player
    }

    private val ServerPlayer.oxygen get() = TANK.getOxygen(getItemBySlot(EquipmentSlot.CHEST))

    @GameTest(template = ARENA)
    @JvmStatic
    fun oxygenTankIsFilledFromATankWithOxygen(helper: GameTestHelper) {
        val storage = helper.placeCellBlock(POSITION, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())
            .getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
            .orElseThrow { AssertionError("The iron tank stores no fluids") }

        val oxygen = FluidStack(Eln2ForgeFluids.OXYGEN.get(), 1500)
        val player = helper.placeServerPlayer(POSITION.south(2))

        player.setGameMode(GameType.SURVIVAL)

        checkThat(storage.fill(oxygen, IFluidHandler.FluidAction.EXECUTE) == 1500) {
            "The iron tank does not take oxygen"
        }

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(TANK))

        FluidUtil.interactWithFluidHandler(
            player, InteractionHand.MAIN_HAND, helper.level, helper.absolutePos(POSITION), Direction.UP
        )

        checkThat(TANK.getOxygen(player.mainHandItem) == 1500) {
            "The oxygen tank holds ${TANK.getOxygen(player.mainHandItem)} mB"
        }

        val handler = FluidUtil.getFluidHandler(player.mainHandItem).orElseThrow { AssertionError("No fluid handler") }

        checkThat(handler.fill(FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE) == 0) {
            "The oxygen tank takes water"
        }

        checkThat(
            handler.fill(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 9000), IFluidHandler.FluidAction.EXECUTE)
                == OPTIONS.capacity - 1500
        ) {
            "The oxygen tank does not stop at its capacity"
        }

        player.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun diverBreathesUntilTheOxygenRunsOut(helper: GameTestHelper) {
        helper.placePool()

        val diver = helper.placeDiver(oxygen = 14)

        helper.startSequence()
            .thenExecuteFor(50) { diver.baseTick() }
            .thenExecute {
                checkThat(diver.isUnderWater && diver.airSupply == diver.maxAirSupply) {
                    "The diver has ${diver.airSupply} ticks of air, under water: ${diver.isUnderWater}"
                }

                checkClose(14.0 - 50.0 / OPTIONS.ticksPerMillibucket, diver.oxygen.toDouble(), 1.01, "Oxygen")
            }
            .thenExecuteFor(50) { diver.baseTick() }
            .thenExecute {
                checkThat(diver.oxygen == 0 && diver.airSupply < diver.maxAirSupply - 20) {
                    "The diver has ${diver.oxygen} mB of oxygen and ${diver.airSupply} ticks of air"
                }

                diver.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oxygenTankNeedsAHelmetAndLastsOnLand(helper: GameTestHelper) {
        helper.placePool()

        val diver = helper.placeDiver(oxygen = 100, hasHelmet = false)

        helper.startSequence()
            .thenExecuteFor(20) { diver.baseTick() }
            .thenExecute {
                checkThat(diver.oxygen == 100 && diver.airSupply < diver.maxAirSupply - 10) {
                    "The diver breathes without a helmet"
                }

                val dryPlace = helper.absolutePos(POSITION.above(6))

                diver.moveTo(dryPlace.x + 0.5, dryPlace.y.toDouble(), dryPlace.z + 0.5)
                diver.setItemSlot(EquipmentSlot.HEAD, ItemStack(Eln2Tools.DIVING_HELMET.get()))
            }
            .thenExecuteFor(20) { diver.baseTick() }
            .thenExecute {
                checkThat(diver.oxygen == 100) {
                    "The oxygen is used up on land"
                }

                diver.leave()
            }
            .thenSucceed()
    }
}
