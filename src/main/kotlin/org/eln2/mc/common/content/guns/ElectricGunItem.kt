package org.eln2.mc.common.content.guns

import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ChargedItem
import java.util.function.Supplier

data class ElectricGunOptions(
    val storeCapacity: Quantity<Energy>,
    val chargingPower: Quantity<Power>,
    val shotEnergy: Quantity<Energy>,
    val ammunition: Supplier<out Item>,
    val ballistics: BallisticOptions,
    val chargingSound: Supplier<SoundEvent>
)

/**
 * A gun that accelerates its ammunition with energy from the power cells of the player.
 * */
class ElectricGunItem(options: GunOptions, val electric: ElectricGunOptions) : GunItem(options), ChargedItem {
    override val storeCapacity get() = electric.storeCapacity

    override val chargingPower get() = electric.chargingPower

    override val useEnergy get() = electric.shotEnergy

    val maximumShots get() = (!storeCapacity / !electric.shotEnergy).toInt()

    fun createShot() = GunShot(this, electric.ammunition.get())

    override fun countReadyShots(stack: ItemStack) = (getEnergy(stack) / !electric.shotEnergy).toInt()

    override fun countAmmunition(player: Player, stack: ItemStack) =
        player.carriedItems.filter { it.`is`(electric.ammunition.get()) }.sumOf { it.count }

    override fun findBallistics(ammunition: Item) = electric.ballistics

    override fun checkSupply(player: Player, stack: ItemStack) = when {
        !isUsable(stack) -> ShotResult.NotCharged
        countAmmunition(player, stack) == 0 -> ShotResult.OutOfAmmunition
        else -> ShotResult.Fired
    }

    override fun takeAmmunition(player: ServerPlayer, stack: ItemStack, isFree: Boolean): Item {
        val ammunition = electric.ammunition.get()

        if (!isFree) {
            player.carriedItems.first { it.`is`(ammunition) }.shrink(1)
            setEnergy(stack, getEnergy(stack) - !electric.shotEnergy)
        }

        return ammunition
    }

    override fun findFreeAmmunition(stack: ItemStack) = electric.ammunition.get()

    override fun findAmmunitionName(stack: ItemStack): Component = electric.ammunition.get().description

    override fun describeSupply(player: Player, stack: ItemStack): Component = Component.translatable(
        "gui.$MODID.gun_menu.status",
        Quantity(getEnergy(stack), JOULE).classify(),
        storeCapacity.classify(),
        countAmmunition(player, stack),
        findAmmunitionName(stack)
    )

    override fun describeShots(stack: ItemStack): Component =
        Component.translatable("tooltip.$MODID.gun.shots", countReadyShots(stack), maximumShots)

    override fun describeUse() = listOf(
        Component.translatable("tooltip.$MODID.gun.ammunition", electric.ammunition.get().description),
        Component.translatable("tooltip.$MODID.gun.power", chargingPower.classify())
    )

    override fun isBarVisible(pStack: ItemStack) = true

    override fun getBarWidth(pStack: ItemStack) = getChargeBarWidth(pStack)

    override fun getBarColor(pStack: ItemStack) = getChargeBarColor(pStack)
}
