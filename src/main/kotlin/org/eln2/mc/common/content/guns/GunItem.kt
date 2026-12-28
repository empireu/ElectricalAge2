package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.damagesource.DamageType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.UseAnim
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientItemExtensions
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.client.guns.GunItemExtensions
import org.eln2.mc.common.content.ChargedItem
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.network.Networking
import java.util.function.Consumer
import java.util.function.Supplier
import kotlin.random.Random

data class GunRecoilOptions(
    val pitch: Double,
    val yaw: Double,
    val climb: Double,
    val roll: Double,
    val kickback: Double,
    val push: Double
)

/**
 * The bang of a shot.
 * @param range Distance at which players still hear it.
 * */
data class GunReport(
    val sound: Supplier<SoundEvent>,
    val range: Quantity<Distance>,
    val distantSound: Supplier<SoundEvent>? = null
)

data class GunSounds(
    val shot: GunReport,
    val suppressedShot: GunReport = shot,
    val sequence: Supplier<SoundEvent>? = null,
    val cycle: Supplier<SoundEvent>? = null,
    val passing: Supplier<SoundEvent>? = null
) {
    fun findReport(isSuppressed: Boolean) = if (isSuppressed) {
        suppressedShot
    }
    else {
        shot
    }
}

data class GunOptions(
    val cooldownTicks: Int,
    val aimTime: Quantity<Time>,
    val accuracy: GunAccuracyOptions,
    val damageType: ResourceKey<DamageType>,
    val recoil: GunRecoilOptions,
    val sounds: GunSounds,
    val slots: List<AttachmentSlot>,
    val defaultAttachments: List<Supplier<out Item>>,
    val sequenceTicks: Int = 0,
    val isAutomatic: Boolean = false
)

enum class ShotResult {
    Fired,
    NotCharged,
    OutOfAmmunition,
    NeedsReload,
    CoolingDown,
    NotReady
}

/**
 * What leaves the barrel of a [gun].
 * */
data class GunShot(val gun: GunItem, val ammunition: Item, val isSuppressed: Boolean = false) {
    val ballistics get() = gun.findBallistics(ammunition)

    val report get() = gun.options.sounds.findReport(isSuppressed)
}

abstract class GunItem(val options: GunOptions) : Item(Properties().stacksTo(1)) {
    /**
     * Counts the shots that are left without charging or reloading the gun.
     * */
    abstract fun countReadyShots(stack: ItemStack): Int

    /**
     * Counts the ammunition that the [player] carries for the gun.
     * */
    abstract fun countAmmunition(player: Player, stack: ItemStack): Int

    abstract fun findBallistics(ammunition: Item): BallisticOptions

    /**
     * Describes in a few words how many shots are left.
     * */
    abstract fun describeSupply(player: Player, stack: ItemStack): Component

    protected abstract fun checkSupply(player: Player, stack: ItemStack): ShotResult

    /**
     * Finds the ammunition of the next shot, and uses it up if [isFree] is false.
     * */
    protected abstract fun takeAmmunition(player: ServerPlayer, stack: ItemStack, isFree: Boolean): Item

    /**
     * Finds the ammunition that the gun shoots next when nobody has to pay for it.
     * */
    protected abstract fun findFreeAmmunition(stack: ItemStack): Item

    protected abstract fun findAmmunitionName(stack: ItemStack): Component

    protected abstract fun describeShots(stack: ItemStack): Component

    protected abstract fun describeUse(): List<MutableComponent>

    fun checkReadiness(player: Player, stack: ItemStack): ShotResult = when {
        player.cooldowns.isOnCooldown(this) -> ShotResult.CoolingDown
        !player.isAlive || player.isSpectator || !GunRules.canShoot(player) -> ShotResult.NotReady
        player.abilities.instabuild -> ShotResult.Fired
        else -> checkSupply(player, stack)
    }

    fun shoot(player: ServerPlayer, direction: Vec3, pulse: Double): ShotResult {
        val stack = player.mainHandItem

        if (stack.item !== this) {
            return ShotResult.NotReady
        }

        ChargedItem.storeReceivedEnergy(player)

        val readiness = checkReadiness(player, stack)

        if (readiness != ShotResult.Fired) {
            refuse(player, readiness)
            return readiness
        }

        val shot = createShot(stack, takeAmmunition(player, stack, player.abilities.instabuild))
        val tracker = GunShooters.trackerOf(player)
        val spread = tracker.accuracy.spread(accuracyOptions(stack), pulse)

        GunProjectiles.launch(player, shot, GunAccuracyState.scatter(direction, spread, Random.Default))
        tracker.accuracy.addShot(options.accuracy)
        startCooldown(player, tracker)

        return ShotResult.Fired
    }

    fun createFreeShot(stack: ItemStack) = createShot(stack, findFreeAmmunition(stack))

    private fun createShot(stack: ItemStack, ammunition: Item) =
        GunShot(this, ammunition, GunAttachments.hasSuppressor(stack))

    /**
     * The pause between automatic shots is too short for the cooldown of items, which is also drawn on the item.
     * */
    fun startCooldown(player: Player, tracker: ShooterTracker) {
        if (options.isAutomatic) {
            tracker.cadence.addShot(options.cooldownTicks)
        }
        else {
            player.cooldowns.addCooldown(this, options.cooldownTicks)
        }
    }

    fun accuracyOptions(stack: ItemStack): GunAccuracyOptions {
        val laser = GunAttachments.laser(stack)
            ?: return options.accuracy

        return options.accuracy.copy(hipSpread = options.accuracy.hipSpread * laser.hipSpreadFactor)
    }

    fun refuse(player: Player, result: ShotResult) {
        val reason = when (result) {
            ShotResult.NotCharged -> Component.translatable("message.$MODID.gun.charge")
            ShotResult.OutOfAmmunition -> Component.translatable(
                "message.$MODID.gun.ammunition", findAmmunitionName(player.mainHandItem)
            )
            ShotResult.NeedsReload -> null
            else -> return
        }

        reason?.let { player.displayClientMessage(it.withStyle(ChatFormatting.RED), true) }

        player.level().playSound(
            null, player.x, player.eyeY, player.z, SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5f, 1.4f
        )
    }

    override fun shouldCauseReequipAnimation(oldStack: ItemStack, newStack: ItemStack, slotChanged: Boolean) =
        slotChanged || oldStack.item !== newStack.item

    override fun shouldCauseBlockBreakReset(oldStack: ItemStack, newStack: ItemStack) =
        oldStack.item !== newStack.item

    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)

        if (pUsedHand != InteractionHand.MAIN_HAND || GunAttachments.sight(stack) == null) {
            return InteractionResultHolder.pass(stack)
        }

        pPlayer.startUsingItem(pUsedHand)

        return InteractionResultHolder.consume(stack)
    }

    override fun getUseDuration(pStack: ItemStack) = MAXIMUM_AIM_TICKS

    override fun getUseAnimation(pStack: ItemStack) = UseAnim.NONE

    override fun canAttackBlock(pState: BlockState, pLevel: Level, pPos: BlockPos, pPlayer: Player) = false

    override fun onLeftClickEntity(stack: ItemStack, player: Player, entity: Entity) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        pTooltipComponents.add(describeShots(pStack).copy().withStyle(ChatFormatting.AQUA))

        GunAttachments.all(pStack).values.forEach {
            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.gun.attachment", it.hoverName).withStyle(ChatFormatting.BLUE)
            )
        }

        val controls = Component.translatable(
            "tooltip.$MODID.gun.controls",
            Component.keybind("key.attack"),
            Component.keybind("key.use"),
            Component.keybind(MENU_KEY)
        )

        (listOf(Component.translatable("$descriptionId.purpose")) + describeUse() + controls).forEach {
            pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY))
        }
    }

    override fun initializeClient(consumer: Consumer<IClientItemExtensions>) {
        consumer.accept(GunItemExtensions(this))
    }

    companion object {
        const val MENU_KEY = "key.$MODID.gun_menu"
        const val RELOAD_KEY = "key.$MODID.gun_reload"
        private const val MAXIMUM_AIM_TICKS = 72000
    }
}

object GunRules {
    fun canShoot(player: Player): Boolean {
        val vehicle = player.vehicle

        return if (vehicle is VehicleEntity) {
            vehicle.canShoot(player)
        }
        else {
            vehicle?.controllingPassenger !== player
        }
    }
}

/**
 * The off hand comes first.
 * */
val Player.carriedItems: List<ItemStack> get() = inventory.offhand + inventory.items

fun ServerPlayer.sendGunMessage(message: Any) = Networking.sendToTrackingAndSelf(message, this)
