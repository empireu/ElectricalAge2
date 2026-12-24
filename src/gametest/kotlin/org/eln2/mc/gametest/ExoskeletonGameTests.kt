package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraftforge.common.ForgeMod
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ExoskeletonDrive
import org.eln2.mc.common.content.ExoskeletonItem
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ExoskeletonGameTests {
    private const val TICKS_TO_FILL_STORE = 1020
    private val OPTIONS get() = Eln2Tools.EXOSKELETON_OPTIONS
    private val POWER_CELL get() = Eln2InventoryPower.LEAD_ACID_POWER_CELL.get()

    private fun GameTestHelper.placeWearer(powerCellCount: Int): ServerPlayer {
        val player = placeServerPlayer(arenaPosition(8, 8))

        player.setGameMode(GameType.SURVIVAL)
        player.setItemSlot(EquipmentSlot.LEGS, ItemStack(Eln2Tools.EXOSKELETON.get()))

        repeat(powerCellCount) {
            player.inventory.setItem(it, POWER_CELL.createStack())
        }

        return player
    }

    private fun ServerPlayer.live() {
        PlayerPowerManager.tick(this)
        ExoskeletonItem.onPlayerTickEnd(this)
    }

    private fun ServerPlayer.drive(): ExoskeletonDrive = ExoskeletonItem.getDrive(this)
        ?: gameTestFail("The exoskeleton is not worn")

    private fun ServerPlayer.energyInCells() = inventory.items.filter { it.item == POWER_CELL }.sumOf {
        !POWER_CELL.getEnergy(it)
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun exoskeletonNeedsPowerCells(helper: GameTestHelper) {
        val player = helper.placeWearer(0)

        helper.startSequence()
            .thenExecuteFor(100) { player.live() }
            .thenExecute {
                checkThat(!ExoskeletonItem.isRunning(player) && !player.drive().isRunning) {
                    "The exoskeleton works without power cells"
                }

                player.inventory.setItem(3, POWER_CELL.createStack())
            }
            .thenExecuteFor(300) { player.live() }
            .thenExecute {
                checkThat(ExoskeletonItem.isRunning(player)) {
                    "The exoskeleton does not start, it stores ${player.drive().storedEnergy} J"
                }

                checkClose(
                    0.1 * (1.0 + OPTIONS.speedBonus),
                    player.getAttributeValue(Attributes.MOVEMENT_SPEED),
                    1e-6,
                    "Walking speed"
                )

                checkThat(player.stepHeight > 1.0f) {
                    "The player can only climb ${player.stepHeight} blocks"
                }

                player.isShiftKeyDown = true
                player.live()

                checkClose(
                    0.0, player.getAttributeValue(ForgeMod.STEP_HEIGHT_ADDITION.get()), 1e-6, "Step while sneaking"
                )

                player.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY)
                player.live()

                checkThat(!ExoskeletonItem.isRunning(player) && ExoskeletonItem.getDrive(player) == null) {
                    "The exoskeleton still works after taking it off"
                }

                player.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1500, batch = LONG_BATCH)
    @JvmStatic
    fun exoskeletonPaysForWalkingFromThePowerCells(helper: GameTestHelper) {
        val player = helper.placeWearer(2)
        val start = player.position()
        var before = 0.0
        var step = 0

        helper.startSequence()
            .thenExecuteFor(TICKS_TO_FILL_STORE) { player.live() }
            .thenExecute {
                checkClose(!OPTIONS.storeCapacity, player.drive().storedEnergy, 1.0, "Full store")
                before = player.energyInCells()
            }
            .thenExecuteFor(20) {
                player.setOnGround(true)
                player.live()
            }
            .thenExecute {
                checkClose(before, player.energyInCells(), 1.0, "Energy of the cells while standing still")
                before = player.energyInCells()
            }
            .thenExecuteFor(200) {
                step++
                player.setPos(start.x + 0.02 * step, start.y, start.z)
                player.setOnGround(true)
                player.live()
            }
            .thenExecuteFor(20) { player.live() }
            .thenExecute {
                val delivered = (before - player.energyInCells()) * POWER_CELL.powerCellModel.efficiency

                checkClose(!OPTIONS.walkingPower * step / 20.0, delivered, 15.0, "Energy for walking $step ticks")
                player.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1500, batch = LONG_BATCH)
    @JvmStatic
    fun exoskeletonSoftensFallsWhileItHasEnergy(helper: GameTestHelper) {
        val player = helper.placeWearer(2)

        helper.startSequence()
            .thenExecuteFor(TICKS_TO_FILL_STORE) { player.live() }
            .thenExecute {
                val fall = player.damageSources().fall()
                val stored = player.drive().storedEnergy

                player.causeFallDamage(13.0f, 1.0f, fall)

                checkClose(20.0, player.health.toDouble(), 1e-6, "Health after falling 13 blocks")

                checkClose(
                    10.0 * !OPTIONS.fallEnergyPerMeter, stored - player.drive().storedEnergy, 1.0, "Energy for landing"
                )

                player.causeFallDamage(28.0f, 1.0f, fall)

                checkClose(0.0, player.drive().storedEnergy, 1e-6, "Energy after falling 28 blocks")

                checkThat(player.health < 20.0f && player.health > 0.0f) {
                    "The player has ${player.health} health after falling 28 blocks"
                }

                player.inventory.clearContent()
                player.live()

                checkThat(!ExoskeletonItem.isRunning(player)) {
                    "The exoskeleton works without energy"
                }

                player.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun exoskeletonJumpsHigherUnlessSneaking(helper: GameTestHelper) {
        val player = helper.placeWearer(1)

        fun jump(): Double {
            player.setDeltaMovement(0.0, 0.0, 0.0)
            player.jumpFromGround()

            return player.deltaMovement.y
        }

        helper.startSequence()
            .thenExecuteFor(300) { player.live() }
            .thenExecute {
                val stored = player.drive().storedEnergy

                checkClose(0.42 + OPTIONS.jumpVelocityBonus, jump(), 1e-6, "Speed of a powered jump")
                checkClose(!OPTIONS.jumpEnergy, stored - player.drive().storedEnergy, 1e-6, "Energy of a jump")

                player.isShiftKeyDown = true

                checkClose(0.42, jump(), 1e-6, "Speed of a jump while sneaking")
                player.leave()
            }
            .thenSucceed()
    }
}
