package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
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

data class GunSounds(
    val shot: Supplier<SoundEvent>,
    val charging: Supplier<SoundEvent>,
    val sequence: Supplier<SoundEvent>? = null
)

data class GunOptions(
    val storeCapacity: Quantity<Energy>,
    val chargingPower: Quantity<Power>,
    val shotEnergy: Quantity<Energy>,
    val ammunition: Supplier<out Item>,
    val sequenceTicks: Int,
    val cooldownTicks: Int,
    val aimTime: Quantity<Time>,
    val accuracy: GunAccuracyOptions,
    val ballistics: BallisticOptions,
    val damageType: ResourceKey<DamageType>,
    val recoil: GunRecoilOptions,
    val sounds: GunSounds,
    val slots: List<AttachmentSlot>,
    val defaultAttachments: List<Supplier<out Item>>
)

enum class ShotResult {
    Fired,
    NotCharged,
    OutOfAmmunition,
    CoolingDown,
    NotReady
}

class GunItem(val options: GunOptions) :
    ChargedItem(options.storeCapacity, options.chargingPower, options.shotEnergy)
{
    fun countAmmunition(player: Player) = (player.inventory.items + player.inventory.offhand)
        .filter { it.`is`(options.ammunition.get()) }
        .sumOf { it.count }

    fun checkReadiness(player: Player, stack: ItemStack): ShotResult = when {
        player.cooldowns.isOnCooldown(this) -> ShotResult.CoolingDown
        !player.isAlive || player.isSpectator || !GunRules.canShoot(player) -> ShotResult.NotReady
        player.abilities.instabuild -> ShotResult.Fired
        !isUsable(stack) -> ShotResult.NotCharged
        countAmmunition(player) == 0 -> ShotResult.OutOfAmmunition
        else -> ShotResult.Fired
    }

    fun shoot(player: ServerPlayer, direction: Vec3, pulse: Double): ShotResult {
        val stack = player.mainHandItem

        if (stack.item !== this) {
            return ShotResult.NotReady
        }

        storeReceivedEnergy(player)

        val readiness = checkReadiness(player, stack)

        if (readiness != ShotResult.Fired) {
            refuse(player, readiness)
            return readiness
        }

        if (!player.abilities.instabuild) {
            takeAmmunition(player)
            setEnergy(stack, getEnergy(stack) - !options.shotEnergy)
        }

        val accuracy = GunShooters.trackerOf(player).accuracy
        val spread = accuracy.spread(accuracyOptions(stack), pulse)

        GunProjectiles.launch(player, this, GunAccuracyState.scatter(direction, spread, Random.Default))
        accuracy.addShot(options.accuracy)
        player.cooldowns.addCooldown(this, options.cooldownTicks)

        return ShotResult.Fired
    }

    fun accuracyOptions(stack: ItemStack): GunAccuracyOptions {
        val laser = GunAttachments.laser(stack)
            ?: return options.accuracy

        return options.accuracy.copy(hipSpread = options.accuracy.hipSpread * laser.hipSpreadFactor)
    }

    private fun takeAmmunition(player: ServerPlayer) {
        (player.inventory.items + player.inventory.offhand)
            .first { it.`is`(options.ammunition.get()) }
            .shrink(1)
    }

    fun refuse(player: Player, result: ShotResult) {
        val reason = when (result) {
            ShotResult.NotCharged -> Component.translatable("message.$MODID.gun.charge")
            ShotResult.OutOfAmmunition -> Component.translatable(
                "message.$MODID.gun.ammunition", options.ammunition.get().description
            )
            else -> return
        }

        player.displayClientMessage(reason.withStyle(ChatFormatting.RED), true)

        player.level().playSound(
            null, player.x, player.eyeY, player.z, SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5f, 1.4f
        )
    }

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
        val shots = (getEnergy(pStack) / !options.shotEnergy).toInt()
        val maximumShots = (!options.storeCapacity / !options.shotEnergy).toInt()

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.gun.shots", shots, maximumShots).withStyle(ChatFormatting.AQUA)
        )

        GunAttachments.all(pStack).values.forEach {
            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.gun.attachment", it.hoverName).withStyle(ChatFormatting.BLUE)
            )
        }

        listOf(
            Component.translatable("$descriptionId.purpose"),
            Component.translatable("tooltip.$MODID.gun.ammunition", options.ammunition.get().description),
            Component.translatable("tooltip.$MODID.gun.power", options.chargingPower.classify()),
            Component.translatable(
                "tooltip.$MODID.gun.controls",
                Component.keybind("key.attack"),
                Component.keybind("key.use"),
                Component.keybind(MENU_KEY)
            )
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    override fun initializeClient(consumer: Consumer<IClientItemExtensions>) {
        consumer.accept(GunItemExtensions(this))
    }

    companion object {
        const val MENU_KEY = "key.$MODID.gun_menu"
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

fun ServerPlayer.sendGunMessage(message: Any) = Networking.sendToTrackingAndSelf(message, this)
