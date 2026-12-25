package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.LampFuel
import org.eln2.mc.common.content.MinersHelmetItem
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2ForgeFluids.requireBottle
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MinersHelmetGameTests {
    private const val LIGHT_UPDATE_TICKS = 30
    private val POSITION = arenaPosition(8, 8)
    private val CARBIDE get() = Eln2Ingredients.CALCIUM_CARBIDE.get()
    private val HELMET get() = Eln2Tools.MINERS_HELMET.get()
    private val OPTIONS get() = Eln2Tools.CARBIDE_LAMP_OPTIONS

    private fun GameTestHelper.placeShell(block: Block) {
        for (x in -1..1) {
            for (z in -1..1) {
                for (y in -1..3) {
                    if (x != 0 || z != 0 || y == -1 || y == 3) {
                        setBlock(POSITION.offset(x, y, z), block)
                    }
                }
            }
        }
    }

    private fun GameTestHelper.placeMiner(carbide: Int): ServerPlayer {
        val player = placeServerPlayer(POSITION)

        player.setGameMode(GameType.SURVIVAL)
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack(HELMET))

        if (carbide > 0) {
            player.inventory.setItem(12, ItemStack(CARBIDE, carbide))
        }

        return player
    }

    private val ServerPlayer.helmet get() = getItemBySlot(EquipmentSlot.HEAD)

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun carbideLampBurnsOnlyInTheDark(helper: GameTestHelper) {
        helper.placeShell(Blocks.STONE)

        val miner = helper.placeMiner(carbide = 3)
        var fuelTicks = 0

        helper.startSequence()
            .thenIdle(LIGHT_UPDATE_TICKS)
            .thenExecuteFor(60) { MinersHelmetItem.onPlayerTickEnd(miner) }
            .thenExecute {
                fuelTicks = HELMET.getFuelTicks(miner.helmet)

                checkThat(MinersHelmetItem.isLit(miner.helmet)) {
                    "The lamp is off in the dark"
                }

                checkThat(miner.inventory.countItem(CARBIDE) == 2) {
                    "${miner.inventory.countItem(CARBIDE)} pieces of carbide are left"
                }

                checkClose(OPTIONS.ticksPerCarbide - 60.0, fuelTicks.toDouble(), 20.0, "Remaining burning time")

                helper.placeShell(Blocks.GLASS)
            }
            .thenIdle(LIGHT_UPDATE_TICKS)
            .thenExecuteFor(60) { MinersHelmetItem.onPlayerTickEnd(miner) }
            .thenExecute {
                checkThat(!MinersHelmetItem.isLit(miner.helmet)) {
                    "The lamp is on in daylight, the brightness is " +
                        "${helper.level.getMaxLocalRawBrightness(helper.absolutePos(POSITION.above()))}"
                }

                checkThat(HELMET.getFuelTicks(miner.helmet) == fuelTicks) {
                    "The lamp burnt carbide while it was off"
                }

                miner.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun minersHelmetBurnsCreosoteWithoutCarbide(helper: GameTestHelper) {
        helper.placeShell(Blocks.STONE)

        val miner = helper.placeMiner(carbide = 0)
        val creosote = Eln2ForgeFluids.CREOSOTE.requireBottle().bottleItem.get()

        miner.inventory.setItem(12, ItemStack(creosote))

        helper.startSequence()
            .thenIdle(LIGHT_UPDATE_TICKS)
            .thenExecuteFor(60) { MinersHelmetItem.onPlayerTickEnd(miner) }
            .thenExecute {
                val fuel = MinersHelmetItem.getFuel(miner.helmet)

                checkThat(MinersHelmetItem.isLit(miner.helmet) && fuel == LampFuel.Creosote) {
                    "The lamp burns $fuel, it is lit: ${MinersHelmetItem.isLit(miner.helmet)}"
                }

                checkThat(OPTIONS.intensityFor(fuel) < OPTIONS.intensityFor(LampFuel.Carbide)) {
                    "Creosote is as bright as carbide"
                }

                checkThat(miner.inventory.countItem(creosote) == 0) {
                    "The bottle of creosote is still full"
                }

                checkThat(miner.inventory.countItem(Items.GLASS_BOTTLE) == 1) {
                    "The glass bottle did not come back"
                }

                miner.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun carbideLampNeedsCarbide(helper: GameTestHelper) {
        helper.placeShell(Blocks.STONE)

        val miner = helper.placeMiner(carbide = 0)

        helper.startSequence()
            .thenIdle(LIGHT_UPDATE_TICKS)
            .thenExecuteFor(40) { MinersHelmetItem.onPlayerTickEnd(miner) }
            .thenExecute {
                checkThat(!MinersHelmetItem.isLit(miner.helmet)) {
                    "The lamp burns without carbide"
                }

                miner.leave()
            }
            .thenSucceed()
    }
}
