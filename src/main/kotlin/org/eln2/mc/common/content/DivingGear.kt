package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.ArmorMaterial
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.Level
import net.minecraftforge.common.capabilities.ICapabilityProvider
import net.minecraftforge.event.entity.living.LivingBreatheEvent
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.templates.FluidHandlerItemStack
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * @param ticksPerMillibucket How long one millibucket of oxygen lasts under water.
 * */
data class OxygenTankOptions(val capacity: Int, val ticksPerMillibucket: Int)

enum class DivingGearMaterial(
    private val id: String,
    private val durability: Int,
    private val defense: Int,
    private val repairItem: () -> Ingredient
) : ArmorMaterial {
    Helmet("diving_helmet", 165, 2, { Ingredient.of(Eln2Ingredients.COPPER_PLATE.get()) }),
    Tank("oxygen_tank", 240, 3, { Ingredient.of(Eln2Ingredients.STEEL_PLATE.get()) });

    override fun getDurabilityForType(type: ArmorItem.Type) = durability

    override fun getDefenseForType(type: ArmorItem.Type) = defense

    override fun getEnchantmentValue() = 9

    override fun getEquipSound(): SoundEvent = SoundEvents.ARMOR_EQUIP_IRON

    override fun getRepairIngredient() = repairItem()

    override fun getName() = "$MODID:$id"

    override fun getToughness() = 0.0f

    override fun getKnockbackResistance() = 0.0f
}

class DivingHelmetItem : ArmorItem(DivingGearMaterial.Helmet, Type.HELMET, Properties().stacksTo(1)) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)
        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.diving_helmet.purpose").withStyle(ChatFormatting.GRAY)
        )
    }
}

class OxygenTankItem(val options: OxygenTankOptions) :
    ArmorItem(DivingGearMaterial.Tank, Type.CHESTPLATE, Properties().stacksTo(1))
{
    private class OxygenHandler(stack: ItemStack, capacity: Int) : FluidHandlerItemStack(stack, capacity) {
        override fun isFluidValid(tank: Int, stack: FluidStack) = canFillFluidType(stack)

        override fun canFillFluidType(fluid: FluidStack) = fluid.fluid.isSame(Eln2ForgeFluids.OXYGEN.get())
    }

    override fun initCapabilities(stack: ItemStack, nbt: CompoundTag?): ICapabilityProvider =
        OxygenHandler(stack, options.capacity)

    fun getOxygen(stack: ItemStack): Int = stack.getTagElement(FluidHandlerItemStack.FLUID_NBT_KEY)
        ?.let { FluidStack.loadFluidStackFromNBT(it).amount }
        ?: 0

    fun setOxygen(stack: ItemStack, amount: Int) {
        if (amount <= 0) {
            stack.removeTagKey(FluidHandlerItemStack.FLUID_NBT_KEY)
            return
        }

        val oxygen = FluidStack(Eln2ForgeFluids.OXYGEN.get(), amount)

        stack.orCreateTag.put(FluidHandlerItemStack.FLUID_NBT_KEY, oxygen.writeToNBT(CompoundTag()))
    }

    private fun getFillLevel(stack: ItemStack) = getOxygen(stack) / options.capacity.toDouble()

    override fun isBarVisible(pStack: ItemStack) = true

    override fun getBarWidth(pStack: ItemStack) = ceil(getFillLevel(pStack) * BAR_WIDTH).toInt()

    override fun getBarColor(pStack: ItemStack) = BAR_COLOR

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        val minutes = options.capacity * options.ticksPerMillibucket / TICKS_PER_MINUTE

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.oxygen_tank.content", getOxygen(pStack), options.capacity)
                .withStyle(ChatFormatting.AQUA)
        )

        listOf(
            Component.translatable("tooltip.$MODID.oxygen_tank.purpose", minutes),
            Component.translatable("tooltip.$MODID.oxygen_tank.fill")
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    companion object {
        private const val BAR_WIDTH = 13.0
        private const val BAR_COLOR = 0x6FC4E8
        private const val TICKS_PER_MINUTE = 1200
        private const val MESSAGE_INTERVAL = 40
        private const val LOW_LEVEL = 0.1

        /**
         * Lets players breathe under water while they wear both the helmet and a tank with oxygen.
         * Runs on both sides, but only the server uses up oxygen.
         * */
        fun onLivingBreathe(event: LivingBreatheEvent) {
            val player = event.entity as? Player ?: return

            if (event.canBreathe() || player.getItemBySlot(EquipmentSlot.HEAD).item !is DivingHelmetItem) {
                return
            }

            val stack = player.getItemBySlot(EquipmentSlot.CHEST)
            val tank = stack.item as? OxygenTankItem ?: return
            val oxygen = tank.getOxygen(stack)

            if (oxygen <= 0) {
                return
            }

            event.setCanBreathe(true)
            event.setCanRefillAir(true)

            if (player !is ServerPlayer) {
                return
            }

            if (!player.abilities.instabuild && player.tickCount % tank.options.ticksPerMillibucket == 0) {
                tank.setOxygen(stack, max(0, oxygen - 1))
            }

            if (player.tickCount % MESSAGE_INTERVAL == 0) {
                player.displayClientMessage(tank.createMessage(stack), true)
            }
        }
    }

    private fun createMessage(stack: ItemStack): Component {
        val fillLevel = getFillLevel(stack)

        return Component.translatable("message.$MODID.oxygen_tank.level", (fillLevel * 100.0).roundToInt()).withStyle(
            if (fillLevel < LOW_LEVEL) {
                ChatFormatting.RED
            }
            else {
                ChatFormatting.AQUA
            }
        )
    }
}
