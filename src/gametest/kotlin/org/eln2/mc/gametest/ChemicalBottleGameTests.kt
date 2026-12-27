package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2ForgeFluids.requireBottle
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ChemicalBottleGameTests {
    private val POSITION = arenaPosition(6, 6)

    private fun GameTestHelper.placeTank(vararg contents: Pair<Fluid, Double>): PhaseChangeModuleBlockEntity {
        setBlock(POSITION, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())

        val tank = getBlockEntity(POSITION) as PhaseChangeModuleBlockEntity

        tank.cell.graph.runSuspended {
            contents.forEach { (fluid, amount) ->
                tank.liquidTank.fillFractional(FractionalFluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)
            }
        }

        return tank
    }

    private fun PhaseChangeModuleBlockEntity.amount() = cell.graph.runSuspended {
        liquidTank.fluids.sumOf { it.amount }
    }

    private fun GameTestHelper.click(player: ServerPlayer, item: Item): Item {
        val position = absolutePos(POSITION)
        val stack = ItemStack(item)

        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        player.gameMode.useItemOn(
            player, level, stack, InteractionHand.MAIN_HAND,
            BlockHitResult(Vec3.atCenterOf(position), Direction.NORTH, position, false)
        )

        return player.mainHandItem.item
    }

    private fun GameTestHelper.placeSurvivalPlayer(): ServerPlayer {
        val player = placeServerPlayer(arenaPosition(6, 8))

        player.setGameMode(GameType.SURVIVAL)
        player.isShiftKeyDown = true

        return player
    }

    private fun checkBottle(helper: GameTestHelper, fluid: Fluid, bottle: Item, volume: Double) {
        val tank = helper.placeTank(fluid to volume * 1.5)
        val player = helper.placeSurvivalPlayer()

        try {
            checkThat(helper.click(player, Items.GLASS_BOTTLE) == bottle) {
                "The bottle was not filled, the player holds ${player.mainHandItem}"
            }

            checkClose(volume * 0.5, tank.amount(), 0.01, "Amount after filling a bottle")

            checkThat(helper.click(player, Items.GLASS_BOTTLE) == Items.GLASS_BOTTLE) {
                "A tank with less than a bottle filled one"
            }

            checkThat(helper.click(player, bottle) == Items.GLASS_BOTTLE) {
                "The bottle was not emptied, the player holds ${player.mainHandItem}"
            }

            checkClose(volume * 1.5, tank.amount(), 0.01, "Amount after emptying the bottle")
        }
        finally {
            player.leave()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pitchBottleHoldsASmallPortion(helper: GameTestHelper) {
        checkBottle(helper, Eln2ForgeFluids.PITCH.get(), Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get(), 50.0)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bottlesOfOvenProductsAreSmall(helper: GameTestHelper) {
        listOf(Eln2ForgeFluids.CREOSOTE, Eln2ForgeFluids.NAPHTHA).forEach {
            checkBottle(helper, it.get(), it.requireBottle().bottleItem.get(), 50.0)
            helper.destroyBlock(POSITION)
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bottleTakesOnlyPitchOutOfAMixture(helper: GameTestHelper) {
        val tank = helper.placeTank(
            Eln2ForgeFluids.PITCH.get() to 600.0,
            Eln2ForgeFluids.HEAVY_COAL_TAR.get() to 400.0
        )
        val player = helper.placeSurvivalPlayer()

        try {
            checkThat(helper.click(player, Items.GLASS_BOTTLE) == Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get()) {
                "The bottle was not filled, the player holds ${player.mainHandItem}"
            }

            checkClose(950.0, tank.amount(), 0.01, "Amount after filling a bottle")
        }
        finally {
            player.leave()
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun almostPurePitchFillsABottle(helper: GameTestHelper) {
        val tank = helper.placeTank(
            Eln2ForgeFluids.PITCH.get() to 970.0,
            Eln2ForgeFluids.HEAVY_COAL_TAR.get() to 30.0
        )
        val player = helper.placeSurvivalPlayer()

        try {
            checkThat(helper.click(player, Items.GLASS_BOTTLE) == Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get()) {
                "The bottle was not filled, the player holds ${player.mainHandItem}"
            }

            checkClose(950.0, tank.amount(), 0.01, "Amount after filling a bottle")
        }
        finally {
            player.leave()
        }

        helper.succeed()
    }
}
