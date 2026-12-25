package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.ArmorMaterial
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.dynamicLight.DynamicLightSource
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2ForgeFluids.requireBottle
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.joml.Vector3f
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin

/**
 * @param halfAngle The angle between the middle and the edge of the light cone, in degrees.
 * */
data class CarbideLampOptions(
    val ticksPerCarbide: Int,
    val ticksPerCreosote: Int,
    val creosoteBrightness: Float,
    val intensity: Float,
    val range: Float,
    val halfAngle: Float,
    val color: Vector3f
) {
    fun ticksFor(fuel: LampFuel) = when (fuel) {
        LampFuel.Carbide -> ticksPerCarbide
        LampFuel.Creosote -> ticksPerCreosote
    }

    fun intensityFor(fuel: LampFuel) = when (fuel) {
        LampFuel.Carbide -> intensity
        LampFuel.Creosote -> intensity * creosoteBrightness
    }
}

enum class LampFuel {
    Carbide,
    Creosote
}

object MinersHelmetMaterial : ArmorMaterial {
    override fun getDurabilityForType(type: ArmorItem.Type) = 165

    override fun getDefenseForType(type: ArmorItem.Type) = 2

    override fun getEnchantmentValue() = 9

    override fun getEquipSound(): SoundEvent = SoundEvents.ARMOR_EQUIP_IRON

    override fun getRepairIngredient(): Ingredient = Ingredient.of(Items.IRON_INGOT)

    override fun getName() = "$MODID:miners_helmet"

    override fun getToughness() = 0.0f

    override fun getKnockbackResistance() = 0.0f
}

/**
 * A helmet with a carbide lamp. The state of the lamp is stored in the item, so that all players around can see the light.
 * */
class MinersHelmetItem(val options: CarbideLampOptions) :
    ArmorItem(MinersHelmetMaterial, Type.HELMET, Properties().stacksTo(1))
{
    fun getFuelTicks(stack: ItemStack) = stack.tag?.getInt(FUEL_TICKS) ?: 0

    override fun isBarVisible(pStack: ItemStack) = getFuelTicks(pStack) > 0 || super.isBarVisible(pStack)

    override fun getBarWidth(pStack: ItemStack) = if (getFuelTicks(pStack) > 0) {
        ceil(BAR_WIDTH * getFuelTicks(pStack) / options.ticksFor(getFuel(pStack))).toInt()
    }
    else {
        super.getBarWidth(pStack)
    }

    override fun getBarColor(pStack: ItemStack) = if (getFuelTicks(pStack) > 0) {
        BAR_COLOR
    }
    else {
        super.getBarColor(pStack)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        listOf(
            Component.translatable("tooltip.$MODID.miners_helmet.purpose"),
            Component.translatable(
                "tooltip.$MODID.miners_helmet.fuel", options.ticksPerCarbide / TICKS_PER_MINUTE
            ),
            Component.translatable(
                "tooltip.$MODID.miners_helmet.creosote", options.ticksPerCreosote / TICKS_PER_MINUTE
            )
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    private fun updateLamp(player: ServerPlayer, stack: ItemStack) {
        val wasLit = isLit(stack)
        var fuelTicks = getFuelTicks(stack)
        var isLit = isLightNeeded(player, wasLit)

        if (isLit && fuelTicks <= 0) {
            val fuel = takeFuel(player)

            if (fuel != null) {
                fuelTicks = options.ticksFor(fuel)
                stack.orCreateTag.putInt(FUEL, fuel.ordinal)
            }
            else {
                isLit = false

                if (wasLit) {
                    player.displayClientMessage(
                        Component.translatable("message.$MODID.miners_helmet.empty").withStyle(ChatFormatting.RED), true
                    )
                }
            }
        }

        if (isLit) {
            fuelTicks = max(0, fuelTicks - UPDATE_INTERVAL)
        }

        if (isLit == wasLit && fuelTicks == getFuelTicks(stack)) {
            return
        }

        stack.orCreateTag.putBoolean(LIT, isLit)
        stack.orCreateTag.putInt(FUEL_TICKS, fuelTicks)

        if (isLit != wasLit) {
            val sound = if (isLit) {
                SoundEvents.FLINTANDSTEEL_USE
            }
            else {
                SoundEvents.FIRE_EXTINGUISH
            }

            player.level().playSound(null, player.x, player.eyeY, player.z, sound, SoundSource.PLAYERS, 0.15f, 1.4f)
        }
    }

    private fun isLightNeeded(player: ServerPlayer, isLit: Boolean): Boolean {
        if (player.isSpectator || player.isUnderWater) {
            return false
        }

        val brightness = player.level().getMaxLocalRawBrightness(BlockPos.containing(player.eyePosition))

        return if (isLit) {
            brightness < OFF_BRIGHTNESS
        }
        else {
            brightness < ON_BRIGHTNESS
        }
    }

    private fun takeFuel(player: ServerPlayer): LampFuel? {
        if (player.abilities.instabuild || takeItem(player, Eln2Ingredients.CALCIUM_CARBIDE.get())) {
            return LampFuel.Carbide
        }

        if (!takeItem(player, Eln2ForgeFluids.CREOSOTE.requireBottle().bottleItem.get())) {
            return null
        }

        val emptyBottle = ItemStack(Items.GLASS_BOTTLE)

        if (!player.inventory.add(emptyBottle)) {
            player.drop(emptyBottle, false)
        }

        return LampFuel.Creosote
    }

    private fun takeItem(player: ServerPlayer, item: Item): Boolean {
        val stack = player.inventory.items.firstOrNull { it.`is`(item) }
            ?: return false

        stack.shrink(1)

        return true
    }

    companion object {
        private const val LIT = "lit"
        private const val FUEL_TICKS = "fuelTicks"
        private const val FUEL = "fuel"
        private const val UPDATE_INTERVAL = 20
        private const val ON_BRIGHTNESS = 7
        private const val OFF_BRIGHTNESS = 10
        private const val TICKS_PER_MINUTE = 1200
        private const val BAR_WIDTH = 13.0
        private const val BAR_COLOR = 0xFFC95C
        private const val LAMP_DEPTH = 0.2
        private const val LAMP_HEIGHT = 0.2

        fun isLit(stack: ItemStack) = stack.item is MinersHelmetItem && stack.tag?.getBoolean(LIT) == true

        fun getFuel(stack: ItemStack) = LampFuel.entries.getOrNull(stack.tag?.getInt(FUEL) ?: 0) ?: LampFuel.Carbide

        fun onPlayerTickEnd(player: ServerPlayer) {
            if (player.tickCount % UPDATE_INTERVAL != 0) {
                return
            }

            val stack = player.getItemBySlot(EquipmentSlot.HEAD)

            (stack.item as? MinersHelmetItem)?.updateLamp(player, stack)
        }

        @ClientOnly
        private val lights = HashMap<UUID, DynamicLightSource>()

        /**
         * Called once during client setup.
         * */
        @ClientOnly
        fun registerClient() = DynamicLightManager.addUpdateCallback(::updateLights)

        @ClientOnly
        fun clearClient() {
            lights.values.forEach { DynamicLightManager.removeLightSource(it) }
            lights.clear()
        }

        @ClientOnly
        private fun updateLights(level: ClientLevel, partialTick: Float) {
            val wearers = level.players().filter { isLit(it.getItemBySlot(EquipmentSlot.HEAD)) }.associateBy { it.uuid }

            lights.entries.removeIf { (id, light) ->
                val isRemoved = light.ownerEntity !== wearers[id]

                if (isRemoved) {
                    DynamicLightManager.removeLightSource(light)
                }

                isRemoved
            }

            wearers.forEach { (id, player) ->
                val helmet = player.getItemBySlot(EquipmentSlot.HEAD)
                val options = (helmet.item as MinersHelmetItem).options
                val light = lights.getOrPut(id) { createLight(player, options) }

                light.intensity = options.intensityFor(getFuel(helmet)) * flicker(level.gameTime + partialTick.toDouble())
            }
        }

        @ClientOnly
        private fun createLight(player: AbstractClientPlayer, options: CarbideLampOptions) =
            DynamicLightManager.createLightSource(
                poseUpdater = { lampPose(player, it) },
                color = options.color,
                intensity = options.intensity,
                range = options.range,
                halfAngleDeg = options.halfAngle,
                ownerEntity = player
            )

        @ClientOnly
        private fun lampPose(player: Player, partialTick: Float): Pair<Vec3, Vec3> {
            val direction = player.getViewVector(partialTick)

            return Pair(
                player.getEyePosition(partialTick).add(direction.scale(LAMP_DEPTH)).add(0.0, LAMP_HEIGHT, 0.0),
                direction
            )
        }

        private fun flicker(time: Double) = (1.0 + 0.04 * sin(time * 0.9) + 0.03 * sin(time * 2.3)).toFloat()
    }
}
