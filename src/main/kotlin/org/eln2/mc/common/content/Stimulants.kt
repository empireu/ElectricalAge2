@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.effect.MobEffectCategory
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemUtils
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.UseAnim
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LayeredCauldronBlock
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.HitResult
import net.minecraftforge.client.event.ComputeFovModifierEvent
import net.minecraftforge.event.TickEvent
import net.minecraftforge.event.entity.player.PlayerEvent
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Agriculture
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class StimulantProfile(
    val speedBonus: Double,
    val miningSpeedBonus: Double,
    val attackDamageBonus: Double,
    val hungerMultiplier: Double,
    val durationTicks: Int,
    val color: Int,
    val speedModifierUuid: UUID,
    val damageModifierUuid: UUID?
)

class StimulantMobEffect(val profile: StimulantProfile) : MobEffect(MobEffectCategory.BENEFICIAL, profile.color) {
    init {
        addAttributeModifier(
            Attributes.MOVEMENT_SPEED,
            profile.speedModifierUuid.toString(),
            profile.speedBonus,
            AttributeModifier.Operation.MULTIPLY_TOTAL
        )

        val damageUuid = profile.damageModifierUuid

        if (damageUuid != null && profile.attackDamageBonus > 0.0) {
            addAttributeModifier(
                Attributes.ATTACK_DAMAGE,
                damageUuid.toString(),
                profile.attackDamageBonus,
                AttributeModifier.Operation.ADDITION
            )
        }
    }
}

object StimulantEvents {
    private val lastExhaustionByPlayer = ConcurrentHashMap<UUID, Float>()

    fun activeStimulant(entity: LivingEntity): StimulantMobEffect? {
        val coffee = Eln2Agriculture.COFFEE_STIMULANT.get()

        if (entity.hasEffect(coffee)) {
            return coffee
        }

        val ephedra = Eln2Agriculture.EPHEDRA_STIMULANT.get()

        if (entity.hasEffect(ephedra)) {
            return ephedra
        }

        return null
    }

    fun hasActiveStimulant(entity: LivingEntity) = activeStimulant(entity) != null

    fun onBreakSpeed(event: PlayerEvent.BreakSpeed) {
        val effect = activeStimulant(event.entity)
            ?: return

        event.newSpeed = event.newSpeed * (1.0 + effect.profile.miningSpeedBonus).toFloat()
    }

    fun onPlayerTick(event: TickEvent.PlayerTickEvent) {
        if (event.phase != TickEvent.Phase.END) {
            return
        }

        val player = event.player

        if (player.level().isClientSide) {
            return
        }

        val effect = activeStimulant(player)

        if (effect == null) {
            lastExhaustionByPlayer.remove(player.uuid)
            return
        }

        val foodData = player.foodData
        val currentExhaustion = foodData.exhaustionLevel
        val previousExhaustion = lastExhaustionByPlayer[player.uuid]

        if (previousExhaustion == null) {
            lastExhaustionByPlayer[player.uuid] = currentExhaustion
            return
        }

        val rawDelta = currentExhaustion - previousExhaustion
        val exhaustionDelta = if (rawDelta >= 0.0f) {
            rawDelta
        }
        else if (rawDelta < -EXHAUSTION_WRAP_THRESHOLD) {
            rawDelta + EXHAUSTION_STEP
        }
        else {
            0.0f
        }

        if (exhaustionDelta > 0.0f) {
            val factor = effect.profile.hungerMultiplier.toFloat()

            if (factor > 1.0f) {
                foodData.addExhaustion(exhaustionDelta * (factor - 1.0f))
            }
            else if (factor < 1.0f) {
                val reduction = exhaustionDelta * (1.0f - factor)
                foodData.setExhaustion((foodData.exhaustionLevel - reduction).coerceAtLeast(0.0f))
            }
        }

        lastExhaustionByPlayer[player.uuid] = foodData.exhaustionLevel
    }

    fun onPlayerLogout(event: PlayerEvent.PlayerLoggedOutEvent) {
        lastExhaustionByPlayer.remove(event.entity.uuid)
    }

    @ClientOnly
    fun onComputeFovModifier(event: ComputeFovModifierEvent) {
        val player = event.player
        val speedAttribute = player.getAttribute(Attributes.MOVEMENT_SPEED)
            ?: return

        var stimulantMultiplier = 1.0

        for (effect in listOf(Eln2Agriculture.COFFEE_STIMULANT.get(), Eln2Agriculture.EPHEDRA_STIMULANT.get())) {
            val modifier = speedAttribute.getModifier(effect.profile.speedModifierUuid)

            if (modifier != null) {
                stimulantMultiplier *= (1.0 + modifier.amount)
            }
        }

        val walkSpeed = player.abilities.walkingSpeed.toDouble()

        if (stimulantMultiplier == 1.0 || walkSpeed <= 0.0) {
            return
        }

        val speed = speedAttribute.value
        val speedWithoutStimulant = speed / stimulantMultiplier
        val modifierWithoutStimulant = event.fovModifier * (speedWithoutStimulant + walkSpeed) / (speed + walkSpeed)
        val effectScale = Minecraft.getInstance().options.fovEffectScale().get()

        event.newFovModifier += ((modifierWithoutStimulant - event.fovModifier) * effectScale).toFloat()
    }

    private const val EXHAUSTION_STEP = 4.0f
    private const val EXHAUSTION_WRAP_THRESHOLD = 2.0f
}

class HeldUseTracker {
    private var lastTick: Int? = null

    fun update(tick: Int): Boolean {
        val ticksSinceLastUse = lastTick?.let { tick - it }

        lastTick = tick

        return ticksSinceLastUse == null || ticksSinceLastUse !in 0..REPEAT_TICKS
    }

    companion object {
        const val REPEAT_TICKS = 6
    }
}

class ThermosItem : Item(Properties().stacksTo(16)) {
    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)
        val hit = getPlayerPOVHitResult(pLevel, pPlayer, ClipContext.Fluid.SOURCE_ONLY)

        if (hit.type != HitResult.Type.BLOCK) {
            return InteractionResultHolder.pass(stack)
        }

        val pos = hit.blockPos

        if (!pLevel.mayInteract(pPlayer, pos)) {
            return InteractionResultHolder.pass(stack)
        }

        val state = pLevel.getBlockState(pos)

        if (pLevel.getFluidState(pos).`is`(FluidTags.WATER)) {
            pLevel.playSound(pPlayer, pPlayer.x, pPlayer.y, pPlayer.z, SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 1.0f, 1.0f)
            pLevel.gameEvent(pPlayer, GameEvent.FLUID_PICKUP, pos)
            return InteractionResultHolder.sidedSuccess(
                ItemUtils.createFilledResult(stack, pPlayer, ItemStack(Eln2Agriculture.WATER_THERMOS.get())),
                pLevel.isClientSide
            )
        }

        if (state.`is`(Blocks.WATER_CAULDRON) && state.getValue(LayeredCauldronBlock.LEVEL) > 0) {
            if (!pLevel.isClientSide) {
                LayeredCauldronBlock.lowerFillLevel(state, pLevel, pos)
            }

            pLevel.playSound(pPlayer, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0f, 1.0f)
            pLevel.gameEvent(pPlayer, GameEvent.FLUID_PICKUP, pos)

            return InteractionResultHolder.sidedSuccess(
                ItemUtils.createFilledResult(stack, pPlayer, ItemStack(Eln2Agriculture.WATER_THERMOS.get())),
                pLevel.isClientSide
            )
        }

        return InteractionResultHolder.pass(stack)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.thermos.empty").withStyle(ChatFormatting.GRAY))
    }
}

class WaterThermosItem : Item(Properties().stacksTo(1)) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.thermos.water").withStyle(ChatFormatting.GRAY))
    }
}

class UnbrewedThermosItem(private val tooltipKey: String) : Item(Properties().stacksTo(1)) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable(tooltipKey).withStyle(ChatFormatting.GRAY))
    }
}

class BrewedThermosItem(
    private val effectSupplier: () -> StimulantMobEffect,
    val maxSips: Int,
    private val barColor: Int,
    private val effectTooltipKey: String
) : Item(Properties().durability(maxSips).setNoRepair()) {
    fun sipsRemaining(stack: ItemStack) = (maxSips - stack.damageValue).coerceIn(0, maxSips)

    override fun getUseDuration(pStack: ItemStack) = DRINK_TICKS

    override fun getUseAnimation(pStack: ItemStack) = UseAnim.DRINK

    override fun getDrinkingSound() = SoundEvents.GENERIC_DRINK

    override fun getEatingSound() = SoundEvents.GENERIC_DRINK

    override fun isEnchantable(pStack: ItemStack) = false

    override fun isBookEnchantable(stack: ItemStack, book: ItemStack) = false

    override fun isBarVisible(pStack: ItemStack) = sipsRemaining(pStack) < maxSips

    override fun getBarWidth(pStack: ItemStack) =
        Mth.ceil(sipsRemaining(pStack).toDouble() / maxSips.toDouble() * 13.0).coerceIn(1, 13)

    override fun getBarColor(pStack: ItemStack) = barColor

    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)
        val isNewPress = pLevel.isClientSide && CLIENT_USE_TRACKER.update(pPlayer.tickCount)

        if (StimulantEvents.hasActiveStimulant(pPlayer)) {
            if (isNewPress) {
                pPlayer.displayClientMessage(
                    Component.translatable("message.$MODID.thermos.already_active").withStyle(ChatFormatting.YELLOW),
                    true
                )
            }

            return InteractionResultHolder.fail(stack)
        }

        return ItemUtils.startUsingInstantly(pLevel, pPlayer, pUsedHand)
    }

    private fun continuePress(entity: LivingEntity) {
        if (entity is Player && entity.isLocalPlayer) {
            CLIENT_USE_TRACKER.update(entity.tickCount)
        }
    }

    override fun onUseTick(pLevel: Level, pLivingEntity: LivingEntity, pStack: ItemStack, pRemainingUseDuration: Int) {
        continuePress(pLivingEntity)
    }

    override fun finishUsingItem(pStack: ItemStack, pLevel: Level, pLivingEntity: LivingEntity): ItemStack {
        continuePress(pLivingEntity)

        if (StimulantEvents.hasActiveStimulant(pLivingEntity)) {
            return pStack
        }

        val effect = effectSupplier()

        if (!pLevel.isClientSide) {
            pLivingEntity.addEffect(
                MobEffectInstance(
                    effect,
                    effect.profile.durationTicks,
                    0,
                    false,
                    false,
                    true
                )
            )
        }

        val player = pLivingEntity as? Player

        if (player != null && player.abilities.instabuild) {
            return pStack
        }

        val nextDamage = pStack.damageValue + 1

        if (nextDamage >= maxSips) {
            return ItemStack(Eln2Agriculture.THERMOS.get())
        }

        pStack.damageValue = nextDamage
        return pStack
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(
            Component.translatable("tooltip.$MODID.thermos.sips", sipsRemaining(pStack), maxSips)
                .withStyle(ChatFormatting.AQUA)
        )
        pTooltip.add(Component.translatable(effectTooltipKey).withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.thermos.reusable").withStyle(ChatFormatting.DARK_GRAY))
    }

    companion object {
        private const val DRINK_TICKS = 32
        private val CLIENT_USE_TRACKER = HeldUseTracker()
    }
}
