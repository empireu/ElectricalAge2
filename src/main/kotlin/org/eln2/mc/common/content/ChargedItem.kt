package org.eln2.mc.common.content

import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import org.ageseries.libage.data.*
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.min

/**
 * An item that stores energy, which it takes from the power cells of the player while it is held in the main hand.
 * @param useEnergy The energy that has to be stored to use the item once.
 * */
abstract class ChargedItem(
    val storeCapacity: Quantity<Energy>,
    val chargingPower: Quantity<Power>,
    val useEnergy: Quantity<Energy>
) : Item(Properties().stacksTo(1)) {
    fun getEnergy(stack: ItemStack) = stack.tag?.getDouble(ENERGY) ?: 0.0

    fun setEnergy(stack: ItemStack, energy: Double) {
        stack.orCreateTag.putDouble(ENERGY, energy.coerceIn(0.0, !storeCapacity))
    }

    fun isUsable(stack: ItemStack) = getEnergy(stack) >= !useEnergy

    override fun shouldCauseReequipAnimation(oldStack: ItemStack, newStack: ItemStack, slotChanged: Boolean) =
        slotChanged || oldStack.item !== newStack.item

    override fun shouldCauseBlockBreakReset(oldStack: ItemStack, newStack: ItemStack) =
        oldStack.item !== newStack.item

    override fun isBarVisible(pStack: ItemStack) = true

    override fun getBarWidth(pStack: ItemStack) = ceil(BAR_WIDTH * getEnergy(pStack) / !storeCapacity).toInt()

    override fun getBarColor(pStack: ItemStack) = if (isUsable(pStack)) {
        BAR_COLOR
    }
    else {
        EMPTY_BAR_COLOR
    }

    companion object {
        private const val ENERGY = "energy"
        private const val STORE_INTERVAL = 10
        private const val BAR_WIDTH = 13.0
        private const val BAR_COLOR = 0x60C4E8
        private const val EMPTY_BAR_COLOR = 0xE05040

        private val chargers = HashMap<UUID, ItemCharger>()

        fun clearAll() = chargers.clear()

        fun clearPlayer(uuid: UUID) {
            chargers.remove(uuid)
        }

        /**
         * Moves the energy that the held item of the [player] received since the last time into its store.
         * */
        fun storeReceivedEnergy(player: ServerPlayer) {
            chargers[player.uuid]?.store()
        }

        fun onPlayerTickEnd(player: ServerPlayer) {
            val stack = player.mainHandItem
            val previous = chargers[player.uuid]

            if (previous != null && previous.stack !== stack) {
                previous.store()
                chargers.remove(player.uuid)
                PlayerPowerManager.unregisterConsumer(player, previous)
            }

            val item = stack.item as? ChargedItem ?: return

            val charger = chargers.getOrPut(player.uuid) {
                ItemCharger(item, stack).also { PlayerPowerManager.registerConsumer(player, it) }
            }

            if (player.tickCount % STORE_INTERVAL == 0) {
                charger.store()
            }
        }
    }
}

/**
 * Charges the [stack] from the power cells of the player who holds it.
 * */
class ItemCharger(val item: ChargedItem, val stack: ItemStack) : InventoryPowerConsumer {
    override val priority = InventoryPowerPriority.Normal

    private var receivedEnergy = 0.0

    override fun powerDemand(): Quantity<Power> {
        val missing = !item.storeCapacity - item.getEnergy(stack) - receivedEnergy

        return Quantity(min(!item.chargingPower, missing / TICK).coerceAtLeast(0.0), WATT)
    }

    override fun receivePower(granted: Quantity<Energy>): Quantity<Energy> {
        receivedEnergy += !granted

        return granted
    }

    fun store() {
        if (receivedEnergy > 0.0) {
            item.setEnergy(stack, item.getEnergy(stack) + receivedEnergy)
            receivedEnergy = 0.0
        }
    }

    companion object {
        private const val TICK = 1.0 / 20.0
    }
}
