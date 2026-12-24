package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.animal.IronGolem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.CoilgunItem
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CoilgunGameTests {
    private const val LANE = 8
    private const val NUGGETS = 8
    private val OPTIONS get() = Eln2Tools.COILGUN_OPTIONS
    private val GUN get() = Eln2Tools.COILGUN.get()
    private val POWER_CELL get() = Eln2InventoryPower.LEAD_ACID_POWER_CELL.get()

    private fun GameTestHelper.placeShooter(energy: Double): ServerPlayer {
        for (x in LANE - 1..LANE + 1) {
            for (z in 0..15) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }
        }

        val player = placeServerPlayer(arenaPosition(LANE, 14))
        val gun = ItemStack(GUN)

        GUN.setEnergy(gun, energy)
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, gun)
        player.inventory.setItem(9, ItemStack(Items.IRON_NUGGET, NUGGETS))
        player.xRot = 0.0f
        player.yRot = 180.0f
        player.yHeadRot = 180.0f

        return player
    }

    private fun GameTestHelper.placeGolem(z: Int): IronGolem =
        spawnWithNoFreeWill(EntityType.IRON_GOLEM, arenaPosition(LANE, z))

    private fun ServerPlayer.shoot() = GUN.use(level(), this, InteractionHand.MAIN_HAND).result.consumesAction()

    private val ServerPlayer.energy get() = GUN.getEnergy(mainHandItem)

    private val ServerPlayer.nuggets get() = inventory.countItem(Items.IRON_NUGGET)

    private val IronGolem.damageTaken get() = (maxHealth - health).toDouble()

    @GameTest(template = ARENA)
    @JvmStatic
    fun coilgunGoesThroughThreeTargets(helper: GameTestHelper) {
        val shooter = helper.placeShooter(3000.0)
        val golems = listOf(10, 7, 4, 1).map { helper.placeGolem(it) }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                checkThat(shooter.shoot()) {
                    "The coilgun does not shoot"
                }

                listOf(1.0, OPTIONS.pierceFactor, OPTIONS.pierceFactor * OPTIONS.pierceFactor, 0.0)
                    .forEachIndexed { index, factor ->
                        checkClose(OPTIONS.damage * factor, golems[index].damageTaken, 0.01, "Damage of target $index")
                    }

                checkClose(1000.0, shooter.energy, 1e-6, "Energy after a shot")
                checkClose(NUGGETS - 1.0, shooter.nuggets.toDouble(), 0.0, "Nuggets after a shot")

                checkThat(shooter.cooldowns.isOnCooldown(GUN)) {
                    "The coilgun can be fired again at once"
                }

                checkThat(!shooter.shoot() && shooter.nuggets == NUGGETS - 1) {
                    "The coilgun shoots without enough energy"
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun coilgunIsStoppedByWallsAndNeedsAmmunition(helper: GameTestHelper) {
        val shooter = helper.placeShooter(12000.0)
        val golem = helper.placeGolem(4)

        for (y in 0..3) {
            helper.setBlock(arenaPosition(LANE, 8).above(y), Blocks.STONE)
        }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                checkThat(shooter.shoot() && golem.damageTaken == 0.0) {
                    "The golem behind the wall took ${golem.damageTaken} damage"
                }

                shooter.inventory.setItem(9, ItemStack.EMPTY)

                checkThat(!shooter.shoot()) {
                    "The coilgun shoots without ammunition"
                }

                checkClose(10000.0, shooter.energy, 1e-6, "Energy")

                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun coilgunChargesFromPowerCellsWhileItIsHeld(helper: GameTestHelper) {
        val shooter = helper.placeShooter(0.0)

        shooter.inventory.setItem(10, POWER_CELL.createStack())
        shooter.inventory.setItem(11, POWER_CELL.createStack())

        val cellsBefore = shooter.energyInCells()

        helper.startSequence()
            .thenExecuteFor(100) { shooter.live() }
            .thenExecute {
                val energy = shooter.energy
                val used = cellsBefore - shooter.energyInCells()

                checkClose(!OPTIONS.chargingPower * 5.0, energy, 250.0, "Energy after 5 seconds")

                checkThat(used >= energy) {
                    "The cells lost $used J, but the coilgun has $energy J"
                }

                shooter.inventory.selected = 1
            }
            .thenExecuteFor(2) { shooter.live() }
            .thenExecute {
                val energy = GUN.getEnergy(shooter.inventory.getItem(0))

                shooter.live()

                checkThat(energy >= !OPTIONS.shotEnergy - 250.0) {
                    "The coilgun lost its charge when it was put away, it has $energy J"
                }
            }
            .thenExecuteFor(40) { shooter.live() }
            .thenExecute {
                checkThat(GUN.getEnergy(shooter.inventory.getItem(0)) < !OPTIONS.chargingPower * 5.5) {
                    "The coilgun charges while it is not held"
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    private fun ServerPlayer.live() {
        PlayerPowerManager.tick(this)
        CoilgunItem.onPlayerTickEnd(this)
    }

    private fun ServerPlayer.energyInCells() = inventory.items.filter { it.item == POWER_CELL }.sumOf {
        !POWER_CELL.getEnergy(it)
    }
}
