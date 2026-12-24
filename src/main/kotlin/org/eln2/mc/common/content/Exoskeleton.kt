@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.ArmorMaterial
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.ForgeMod
import net.minecraftforge.event.entity.living.LivingEvent
import net.minecraftforge.event.entity.living.LivingFallEvent
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Ingredients
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * @param restartEnergy The energy that has to be stored before the exoskeleton starts again after it ran out.
 * @param speedBonus The fraction by which walking gets faster.
 * */
data class ExoskeletonOptions(
    val storeCapacity: Quantity<Energy>,
    val restartEnergy: Quantity<Energy>,
    val chargingPower: Quantity<Power>,
    val walkingPower: Quantity<Power>,
    val sprintingPower: Quantity<Power>,
    val jumpEnergy: Quantity<Energy>,
    val fallEnergyPerMeter: Quantity<Energy>,
    val speedBonus: Double,
    val stepHeightBonus: Double,
    val jumpVelocityBonus: Double
)

object ExoskeletonMaterial : ArmorMaterial {
    override fun getDurabilityForType(type: ArmorItem.Type) = 420

    override fun getDefenseForType(type: ArmorItem.Type) = 5

    override fun getEnchantmentValue() = 9

    override fun getEquipSound(): SoundEvent = SoundEvents.ARMOR_EQUIP_IRON

    override fun getRepairIngredient(): Ingredient = Ingredient.of(Eln2Ingredients.STEEL_PLATE.get())

    override fun getName() = "$MODID:exoskeleton"

    override fun getToughness() = 0.0f

    override fun getKnockbackResistance() = 0.0f
}

/**
 * Charges the store of the exoskeleton from the power cells of the [player].
 * */
class ExoskeletonDrive(val player: ServerPlayer, val options: ExoskeletonOptions) : InventoryPowerConsumer {
    override val priority = InventoryPowerPriority.Normal

    var storedEnergy = 0.0
        private set

    var isRunning = false
        private set

    private var previousPosition: Vec3 = player.position()

    override fun powerDemand(): Quantity<Power> {
        val missing = !options.storeCapacity - storedEnergy

        return Quantity(min(!options.chargingPower, missing / TICK), WATT)
    }

    override fun receivePower(granted: Quantity<Energy>): Quantity<Energy> {
        storedEnergy += !granted

        return granted
    }

    fun use(energy: Double): Double {
        val used = min(energy, storedEnergy)

        storedEnergy -= used

        return used
    }

    fun update() {
        val distance = player.position().subtract(previousPosition).horizontalDistance()

        previousPosition = player.position()

        if (isRunning && player.onGround() && distance in MIN_STEP..MAX_STEP) {
            use(!(if (player.isSprinting) options.sprintingPower else options.walkingPower) * TICK)
        }

        if (isRunning && storedEnergy <= 0.0) {
            isRunning = false
            player.displayClientMessage(Component.translatable("message.$MODID.exoskeleton.empty"), true)
        }
        else if (!isRunning && storedEnergy >= !options.restartEnergy) {
            isRunning = true
            player.displayClientMessage(Component.translatable("message.$MODID.exoskeleton.running"), true)
        }
    }

    companion object {
        private const val TICK = 1.0 / 20.0
        private const val MIN_STEP = 0.01
        private const val MAX_STEP = 2.0
    }
}

class ExoskeletonItem(val options: ExoskeletonOptions) :
    ArmorItem(ExoskeletonMaterial, Type.LEGGINGS, Properties().stacksTo(1))
{
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.exoskeleton.purpose").withStyle(ChatFormatting.GRAY)
        )

        pTooltipComponents.add(
            Component.translatable(
                "tooltip.$MODID.exoskeleton.power",
                options.walkingPower.classify(),
                options.sprintingPower.classify()
            ).withStyle(ChatFormatting.GRAY)
        )
    }

    companion object {
        val SPEED_MODIFIER_ID: UUID = UUID.fromString("6a5f7f0e-6d0c-4a53-9d1b-2f6f1f1a7c01")
        val STEP_MODIFIER_ID: UUID = UUID.fromString("6a5f7f0e-6d0c-4a53-9d1b-2f6f1f1a7c02")

        private const val SAFE_FALL_DISTANCE = 3.0

        private val drives = HashMap<UUID, ExoskeletonDrive>()

        fun getDrive(player: ServerPlayer) = drives[player.uuid]

        fun clearAll() = drives.clear()

        fun clearPlayer(uuid: UUID) {
            drives.remove(uuid)
        }

        fun onPlayerTickEnd(player: ServerPlayer) {
            val exoskeleton = findWorn(player)

            if (exoskeleton == null) {
                drives.remove(player.uuid)?.also {
                    PlayerPowerManager.unregisterConsumer(player, it)
                    applyModifiers(player, it.options, isRunning = false)
                }

                return
            }

            val drive = drives.getOrPut(player.uuid) {
                ExoskeletonDrive(player, exoskeleton.options).also {
                    PlayerPowerManager.registerConsumer(player, it)
                }
            }

            drive.update()
            applyModifiers(player, exoskeleton.options, drive.isRunning)
        }

        fun onLivingJump(event: LivingEvent.LivingJumpEvent) {
            val player = event.entity as? Player ?: return
            val exoskeleton = findWorn(player) ?: return

            if (!isRunning(player) || player.isShiftKeyDown) {
                return
            }

            player.deltaMovement = player.deltaMovement.add(0.0, exoskeleton.options.jumpVelocityBonus, 0.0)

            if (player is ServerPlayer) {
                drives[player.uuid]?.use(!exoskeleton.options.jumpEnergy)
            }
        }

        fun onLivingFall(event: LivingFallEvent) {
            val player = event.entity as? Player ?: return
            val exoskeleton = findWorn(player) ?: return

            if (!isRunning(player)) {
                return
            }

            val energyPerMeter = !exoskeleton.options.fallEnergyPerMeter
            val required = max(0.0, event.distance - SAFE_FALL_DISTANCE) * energyPerMeter

            val used = if (player is ServerPlayer) {
                drives[player.uuid]?.use(required) ?: 0.0
            }
            else {
                min(required, !exoskeleton.options.storeCapacity)
            }

            event.distance -= (used / energyPerMeter).toFloat()
        }

        /**
         * Works on both sides, because attribute modifiers are sent to the client.
         * */
        fun isRunning(player: Player) =
            player.getAttribute(Attributes.MOVEMENT_SPEED)?.getModifier(SPEED_MODIFIER_ID) != null

        private fun findWorn(player: Player) = player.getItemBySlot(EquipmentSlot.LEGS).item as? ExoskeletonItem

        private fun applyModifiers(player: ServerPlayer, options: ExoskeletonOptions, isRunning: Boolean) {
            setModifier(
                player, Attributes.MOVEMENT_SPEED, isRunning,
                AttributeModifier(
                    SPEED_MODIFIER_ID, "Exoskeleton speed",
                    options.speedBonus, AttributeModifier.Operation.MULTIPLY_TOTAL
                )
            )

            setModifier(
                player, ForgeMod.STEP_HEIGHT_ADDITION.get(), isRunning && !player.isShiftKeyDown,
                AttributeModifier(
                    STEP_MODIFIER_ID, "Exoskeleton step height",
                    options.stepHeightBonus, AttributeModifier.Operation.ADDITION
                )
            )
        }

        private fun setModifier(
            entity: LivingEntity,
            attribute: Attribute,
            isPresent: Boolean,
            modifier: AttributeModifier
        ) {
            val instance = entity.getAttribute(attribute) ?: return

            if ((instance.getModifier(modifier.id) != null) == isPresent) {
                return
            }

            if (isPresent) {
                instance.addTransientModifier(modifier)
            }
            else {
                instance.removeModifier(modifier.id)
            }
        }
    }
}
