package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import org.ageseries.libage.data.Density
import org.ageseries.libage.data.Distance
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import kotlin.math.ceil
import kotlin.math.roundToInt

class PlateKind(val tag: TagKey<Item>, val material: ArmorMaterial, val density: Quantity<Density>)

/**
 * The items that work as armor plates.
 * */
data class PlateOptions(val kinds: List<PlateKind>, val thickness: Quantity<Distance>) {
    fun kindOf(stack: ItemStack) = kinds.firstOrNull { stack.`is`(it.tag) }
}

private const val HITS = "hits"
private const val SHATTERED_STRENGTH = 0.2

/**
 * How often a brittle plate was hit. It stays with the item, so a cracked plate doesn't recover.
 * */
var ItemStack.plateHits: Int
    get() = tag?.getInt(HITS) ?: 0
    set(value) {
        if (value == 0) {
            removeTagKey(HITS)
        }
        else {
            orCreateTag.putInt(HITS, value)
        }
    }

fun ArmorMaterial.isShatteredAfter(hits: Int) = strengthAfter(hits) < SHATTERED_STRENGTH

class CeramicPlateItem(val material: ArmorMaterial) : Item(Properties()) {
    private fun strength(stack: ItemStack) = material.strengthAfter(stack.plateHits)

    override fun isBarVisible(pStack: ItemStack) = pStack.plateHits > 0

    override fun getBarWidth(pStack: ItemStack) = ceil(strength(pStack) * BAR_WIDTH).toInt()

    override fun getBarColor(pStack: ItemStack) = BAR_COLOR

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        if (pStack.plateHits > 0) {
            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.armor_plate.cracked", (strength(pStack) * 100.0).roundToInt())
                    .withStyle(ChatFormatting.GOLD)
            )
        }
    }

    companion object {
        private const val BAR_WIDTH = 13.0
        private const val BAR_COLOR = 0xE0A040
    }
}
