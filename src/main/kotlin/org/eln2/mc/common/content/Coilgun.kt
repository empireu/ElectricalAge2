@file:Suppress("MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.client.model.HumanoidModel
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientItemExtensions
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Tools
import java.util.UUID
import java.util.function.Consumer
import kotlin.math.ceil
import kotlin.math.min

/**
 * @param maximumTargets How many entities one slug can pass through.
 * @param pierceFactor The fraction of the damage that is left for the next entity.
 * @param cooldown The time between two shots, in ticks.
 * */
data class CoilgunOptions(
    val storeCapacity: Quantity<Energy>,
    val chargingPower: Quantity<Power>,
    val shotEnergy: Quantity<Energy>,
    val damage: Double,
    val reach: Double,
    val maximumTargets: Int,
    val pierceFactor: Double,
    val cooldown: Int
)

/**
 * Charges the capacitors of the coilgun [stack] from the power cells of the player who holds it.
 * */
class CoilgunCharger(val gun: CoilgunItem, val stack: ItemStack) : InventoryPowerConsumer {
    override val priority = InventoryPowerPriority.Normal

    private var receivedEnergy = 0.0

    override fun powerDemand(): Quantity<Power> {
        val missing = !gun.options.storeCapacity - gun.getEnergy(stack) - receivedEnergy

        return Quantity(min(!gun.options.chargingPower, missing / TICK).coerceAtLeast(0.0), WATT)
    }

    override fun receivePower(granted: Quantity<Energy>): Quantity<Energy> {
        receivedEnergy += !granted

        return granted
    }

    fun store() {
        if (receivedEnergy > 0.0) {
            gun.setEnergy(stack, gun.getEnergy(stack) + receivedEnergy)
            receivedEnergy = 0.0
        }
    }

    companion object {
        private const val TICK = 1.0 / 20.0
    }
}

/**
 * Shoots iron nuggets. The energy for the shots is stored in the item, which is charged from power cells while it is held.
 * */
class CoilgunItem(val options: CoilgunOptions) : Item(Properties().stacksTo(1)) {
    fun getEnergy(stack: ItemStack) = stack.tag?.getDouble(ENERGY) ?: 0.0

    fun setEnergy(stack: ItemStack, energy: Double) {
        stack.orCreateTag.putDouble(ENERGY, energy.coerceIn(0.0, !options.storeCapacity))
    }

    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)

        if (pPlayer !is ServerPlayer) {
            return InteractionResultHolder.consume(stack)
        }

        charger(pPlayer)?.store()

        val isFree = pPlayer.abilities.instabuild

        if (!isFree && getEnergy(stack) < !options.shotEnergy) {
            return refuse(pPlayer, stack, "charge")
        }

        if (!isFree && !takeAmmunition(pPlayer)) {
            return refuse(pPlayer, stack, "ammunition")
        }

        if (!isFree) {
            setEnergy(stack, getEnergy(stack) - !options.shotEnergy)
        }

        shoot(pPlayer)
        pPlayer.cooldowns.addCooldown(this, options.cooldown)

        return InteractionResultHolder.consume(stack)
    }

    private fun refuse(player: ServerPlayer, stack: ItemStack, reason: String): InteractionResultHolder<ItemStack> {
        player.displayClientMessage(
            Component.translatable("message.$MODID.coilgun.$reason").withStyle(ChatFormatting.RED), true
        )

        player.level().playSound(
            null, player.x, player.eyeY, player.z, SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5f, 1.4f
        )

        return InteractionResultHolder.fail(stack)
    }

    private fun takeAmmunition(player: ServerPlayer): Boolean {
        val stack = (player.inventory.items + player.inventory.offhand).firstOrNull { it.`is`(Items.IRON_NUGGET) }
            ?: return false

        stack.shrink(1)

        return true
    }

    private fun shoot(player: ServerPlayer) {
        val level = player.serverLevel()
        val start = player.eyePosition
        val direction = player.lookAngle

        val block = level.clip(
            ClipContext(
                start, start.add(direction.scale(options.reach)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            )
        )

        val targets = findTargets(player, start, block.location)
        var damage = options.damage

        targets.forEach { (target, _) ->
            target.hurt(level.damageSources().playerAttack(player), damage.toFloat())
            damage *= options.pierceFactor
        }

        val isStopped = targets.size == options.maximumTargets
        val end = if (isStopped) targets.last().second else block.location

        if (!isStopped && block.type == HitResult.Type.BLOCK) {
            level.sendParticles(
                BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(block.blockPos)),
                end.x, end.y, end.z,
                IMPACT_PARTICLES,
                0.05, 0.05, 0.05,
                0.1
            )
        }

        showTrail(level, player, start, end)

        level.playSound(
            null, player.x, player.eyeY, player.z,
            Eln2Tools.COILGUN_SHOT_SOUND.get(), SoundSource.PLAYERS,
            1.0f, 0.96f + level.random.nextFloat() * 0.08f
        )
    }

    /**
     * Finds the entities between [start] and [end], from the closest to the farthest, and where they are hit.
     * */
    private fun findTargets(player: ServerPlayer, start: Vec3, end: Vec3): List<Pair<Entity, Vec3>> = player.level()
        .getEntities(player, AABB(start, end).inflate(1.0)) {
            it is LivingEntity && it.isAlive && it.isPickable && !it.isSpectator && !it.isPassengerOfSameVehicle(player)
        }
        .mapNotNull { entity ->
            val box = entity.boundingBox.inflate(TARGET_MARGIN)
            val position = if (box.contains(start)) start else box.clip(start, end).orElse(null)

            position?.let { Pair(entity, it) }
        }
        .sortedBy { it.second.distanceToSqr(start) }
        .take(options.maximumTargets)

    private fun showTrail(level: ServerLevel, player: ServerPlayer, start: Vec3, end: Vec3) {
        val side = Vec3.directionFromRotation(0.0f, player.yRot + 90.0f)
        val muzzle = start.add(player.lookAngle.scale(MUZZLE_DISTANCE)).add(side.scale(MUZZLE_SIDE)).add(0.0, -0.2, 0.0)
        val distance = muzzle.distanceTo(end)
        val count = min(MAXIMUM_TRAIL_PARTICLES, ceil(distance / TRAIL_SPACING).toInt())

        for (index in 0..count) {
            val position = muzzle.add(end.subtract(muzzle).normalize().scale(min(distance, index * TRAIL_SPACING)))

            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, position.x, position.y, position.z, 1, 0.0, 0.0, 0.0, 0.0)
        }
    }

    override fun shouldCauseReequipAnimation(oldStack: ItemStack, newStack: ItemStack, slotChanged: Boolean) =
        slotChanged || oldStack.item !== newStack.item

    override fun isBarVisible(pStack: ItemStack) = true

    override fun getBarWidth(pStack: ItemStack) = ceil(BAR_WIDTH * getEnergy(pStack) / !options.storeCapacity).toInt()

    override fun getBarColor(pStack: ItemStack) = if (getEnergy(pStack) >= !options.shotEnergy) {
        BAR_COLOR
    }
    else {
        EMPTY_BAR_COLOR
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        val shots = (getEnergy(pStack) / !options.shotEnergy).toInt()
        val maximumShots = (!options.storeCapacity / !options.shotEnergy).toInt()

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.coilgun.shots", shots, maximumShots).withStyle(ChatFormatting.AQUA)
        )

        listOf(
            Component.translatable("tooltip.$MODID.coilgun.purpose"),
            Component.translatable("tooltip.$MODID.coilgun.power", options.chargingPower.classify())
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    override fun initializeClient(consumer: Consumer<IClientItemExtensions>) {
        consumer.accept(object : IClientItemExtensions {
            override fun getArmPose(
                entityLiving: LivingEntity,
                hand: InteractionHand,
                itemStack: ItemStack
            ) = HumanoidModel.ArmPose.BOW_AND_ARROW
        })
    }

    companion object {
        private const val ENERGY = "energy"
        private const val STORE_INTERVAL = 10
        private const val TARGET_MARGIN = 0.15
        private const val IMPACT_PARTICLES = 12
        private const val MAXIMUM_TRAIL_PARTICLES = 40
        private const val TRAIL_SPACING = 1.6
        private const val MUZZLE_DISTANCE = 1.1
        private const val MUZZLE_SIDE = 0.3
        private const val BAR_WIDTH = 13.0
        private const val BAR_COLOR = 0x60C4E8
        private const val EMPTY_BAR_COLOR = 0xE05040

        private val chargers = HashMap<UUID, CoilgunCharger>()

        private fun charger(player: ServerPlayer) = chargers[player.uuid]

        fun clearAll() = chargers.clear()

        fun clearPlayer(uuid: UUID) {
            chargers.remove(uuid)
        }

        fun onPlayerTickEnd(player: ServerPlayer) {
            val stack = player.mainHandItem
            val previous = chargers[player.uuid]

            if (previous != null && previous.stack !== stack) {
                previous.store()
                chargers.remove(player.uuid)
                PlayerPowerManager.unregisterConsumer(player, previous)
            }

            val gun = stack.item as? CoilgunItem ?: return

            val charger = chargers.getOrPut(player.uuid) {
                CoilgunCharger(gun, stack).also { PlayerPowerManager.registerConsumer(player, it) }
            }

            if (player.tickCount % STORE_INTERVAL == 0) {
                charger.store()
            }
        }
    }
}
