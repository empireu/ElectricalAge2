package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.extensions.itemID
import java.util.function.Supplier

enum class Caliber(val id: String) {
    Rifle("rifle"),
    Heavy("heavy");

    val component get() = Component.translatable("gun.$MODID.caliber.$id")
}

/**
 * A round for firearms with the same [caliber].
 * */
class CartridgeItem(val caliber: Caliber, val ballistics: BallisticOptions) : Item(Properties()) {
    val isSupersonic get() = !ballistics.muzzleSpeed > SPEED_OF_SOUND

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        val sound = if (isSupersonic) {
            Component.translatable("tooltip.$MODID.cartridge.supersonic")
        }
        else {
            Component.translatable("tooltip.$MODID.cartridge.subsonic")
        }

        val fire = if (ballistics.isPyrophoric) {
            Component.translatable("tooltip.$MODID.cartridge.pyrophoric")
        }
        else {
            null
        }

        listOfNotNull(
            Component.translatable(
                "tooltip.$MODID.cartridge.power",
                ballistics.muzzleSpeed.classify(),
                millimeters(ballistics.penetration)
            ),
            sound,
            fire
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }
}

data class FirearmOptions(
    val caliber: Caliber,
    val capacity: Int,
    val reloadTicks: Int,
    val reloadSound: Supplier<SoundEvent>,
    val defaultCartridge: Supplier<CartridgeItem>
)

/**
 * A gun with a magazine for cartridges.
 * */
class FirearmItem(options: GunOptions, val firearm: FirearmOptions) : GunItem(options) {
    fun findLoadedCartridge(stack: ItemStack): CartridgeItem? {
        val name = stack.tag?.getString(CARTRIDGE)
            ?: return null

        return ResourceLocation.tryParse(name)?.let { BuiltInRegistries.ITEM.get(it) } as? CartridgeItem
    }

    override fun countReadyShots(stack: ItemStack) = if (findLoadedCartridge(stack) == null) {
        0
    }
    else {
        stack.tag!!.getInt(ROUNDS).coerceIn(0, firearm.capacity)
    }

    private fun setRounds(stack: ItemStack, cartridge: CartridgeItem, count: Int) {
        val tag = stack.orCreateTag

        tag.putString(CARTRIDGE, cartridge.itemID.toString())
        tag.putInt(ROUNDS, count)
    }

    private fun isCartridge(stack: ItemStack) = (stack.item as? CartridgeItem)?.caliber == firearm.caliber

    /**
     * Finds the cartridge that is loaded next. The off hand goes first, so that the player can choose.
     * */
    fun findNextCartridge(player: Player) =
        player.carriedItems.firstOrNull { isCartridge(it) }?.item as? CartridgeItem

    override fun countAmmunition(player: Player, stack: ItemStack) =
        player.carriedItems.filter { isCartridge(it) }.sumOf { it.count }

    fun canReload(player: Player, stack: ItemStack): Boolean {
        val next = findNextCartridge(player)
            ?: return false

        return countReadyShots(stack) < firearm.capacity || next !== findLoadedCartridge(stack)
    }

    /**
     * Fills the magazine. Rounds of another kind go back to the player first.
     * */
    fun reload(player: ServerPlayer, stack: ItemStack) {
        val cartridge = findNextCartridge(player)
            ?: return

        val loaded = findLoadedCartridge(stack)
        var rounds = countReadyShots(stack)

        if (player.abilities.instabuild) {
            setRounds(stack, cartridge, firearm.capacity)
            return
        }

        if (loaded != null && loaded !== cartridge && rounds > 0) {
            player.inventory.placeItemBackInInventory(ItemStack(loaded, rounds))
            rounds = 0
        }

        for (carried in player.carriedItems) {
            if (carried.`is`(cartridge)) {
                val count = minOf(carried.count, firearm.capacity - rounds)

                carried.shrink(count)
                rounds += count
            }
        }

        setRounds(stack, cartridge, rounds)
    }

    override fun findBallistics(ammunition: Item) =
        (ammunition as? CartridgeItem ?: firearm.defaultCartridge.get()).ballistics

    override fun checkSupply(player: Player, stack: ItemStack) = when {
        countReadyShots(stack) > 0 -> ShotResult.Fired
        findNextCartridge(player) != null -> ShotResult.NeedsReload
        else -> ShotResult.OutOfAmmunition
    }

    override fun takeAmmunition(player: ServerPlayer, stack: ItemStack, isFree: Boolean): Item {
        val cartridge = findLoadedCartridge(stack)
            ?: findNextCartridge(player)
            ?: firearm.defaultCartridge.get()

        if (!isFree) {
            setRounds(stack, cartridge, countReadyShots(stack) - 1)
        }

        return cartridge
    }

    override fun findFreeAmmunition(stack: ItemStack) = findLoadedCartridge(stack) ?: firearm.defaultCartridge.get()

    override fun findAmmunitionName(stack: ItemStack): Component =
        findFreeAmmunition(stack).description

    override fun describeSupply(player: Player, stack: ItemStack): Component = Component.translatable(
        "gui.$MODID.gun_menu.status",
        countReadyShots(stack),
        firearm.capacity,
        countAmmunition(player, stack),
        firearm.caliber.component
    )

    override fun describeShots(stack: ItemStack): Component {
        val rounds = countReadyShots(stack)

        if (rounds == 0) {
            return Component.translatable("tooltip.$MODID.gun.empty", firearm.capacity)
        }

        return Component.translatable(
            "tooltip.$MODID.gun.rounds", rounds, firearm.capacity, findAmmunitionName(stack)
        )
    }

    override fun describeUse() = listOf(
        Component.translatable("tooltip.$MODID.gun.ammunition", firearm.caliber.component),
        Component.translatable("tooltip.$MODID.gun.reload", Component.keybind(RELOAD_KEY))
    )

    companion object {
        private const val CARTRIDGE = "cartridge"
        private const val ROUNDS = "rounds"
    }
}
