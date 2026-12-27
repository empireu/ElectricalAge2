package org.eln2.mc.common.content

import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.tags.BlockTags
import net.minecraft.tags.ItemTags
import net.minecraft.tags.TagKey
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.ArmorMaterial
import net.minecraft.world.item.Item
import net.minecraft.world.item.Tier
import net.minecraft.world.item.crafting.Ingredient
import net.minecraftforge.common.ForgeTier
import net.minecraftforge.common.Tags
import org.eln2.mc.MODID
import java.util.function.Supplier

data class MetalToolOptions(
    val durability: Int,
    val speed: Float,
    val damageBonus: Float,
    val enchantmentValue: Int,
    val axeDamage: Float = 8.0f
) {
    fun createTier(ingot: TagKey<Item>): Tier = ForgeTier(
        IRON_LEVEL,
        durability,
        speed,
        damageBonus,
        enchantmentValue,
        BlockTags.NEEDS_IRON_TOOL
    ) { Ingredient.of(ingot) }

    companion object {
        private const val IRON_LEVEL = 2
    }
}

data class MetalArmorOptions(
    val durabilityFactor: Int,
    val helmetDefense: Int,
    val chestplateDefense: Int,
    val leggingsDefense: Int,
    val bootsDefense: Int,
    val toughness: Float,
    val enchantmentValue: Int
)

class MetalArmorMaterial(
    private val metal: String,
    private val ingot: TagKey<Item>,
    private val options: MetalArmorOptions
) : ArmorMaterial {
    override fun getDurabilityForType(type: ArmorItem.Type) = options.durabilityFactor * when (type) {
        ArmorItem.Type.HELMET -> 11
        ArmorItem.Type.CHESTPLATE -> 16
        ArmorItem.Type.LEGGINGS -> 15
        ArmorItem.Type.BOOTS -> 13
    }

    override fun getDefenseForType(type: ArmorItem.Type) = when (type) {
        ArmorItem.Type.HELMET -> options.helmetDefense
        ArmorItem.Type.CHESTPLATE -> options.chestplateDefense
        ArmorItem.Type.LEGGINGS -> options.leggingsDefense
        ArmorItem.Type.BOOTS -> options.bootsDefense
    }

    override fun getEnchantmentValue() = options.enchantmentValue

    override fun getEquipSound(): SoundEvent = SoundEvents.ARMOR_EQUIP_IRON

    override fun getRepairIngredient(): Ingredient = Ingredient.of(ingot)

    override fun getName() = "$MODID:$metal"

    override fun getToughness() = options.toughness

    override fun getKnockbackResistance() = 0.0f
}

class MetalEquipment(
    val ingot: TagKey<Item>,
    val sword: Supplier<out Item>,
    val pickaxe: Supplier<out Item>,
    val axe: Supplier<out Item>,
    val shovel: Supplier<out Item>,
    val hoe: Supplier<out Item>,
    val helmet: Supplier<out Item>,
    val chestplate: Supplier<out Item>,
    val leggings: Supplier<out Item>,
    val boots: Supplier<out Item>
) {
    val tools = listOf(pickaxe, axe, shovel, hoe)

    val handheldItems = listOf(sword) + tools

    val armor = listOf(helmet, chestplate, leggings, boots)

    val items = handheldItems + armor

    val textureNames = mapOf(
        sword to "sword",
        pickaxe to "pickaxe",
        axe to "axe",
        shovel to "shovel",
        hoe to "hoe",
        helmet to "helmet",
        chestplate to "chestplate",
        leggings to "leggings",
        boots to "boots"
    )

    val recipePatterns = mapOf(
        sword to listOf("I", "I", "S"),
        pickaxe to listOf("III", " S ", " S "),
        axe to listOf("II", "IS", " S"),
        shovel to listOf("I", "S", "S"),
        hoe to listOf("II", " S", " S"),
        helmet to listOf("III", "I I"),
        chestplate to listOf("I I", "III", "III"),
        leggings to listOf("III", "I I", "I I"),
        boots to listOf("I I", "I I")
    )

    val tags = listOf(
        ItemTags.SWORDS to sword,
        ItemTags.PICKAXES to pickaxe,
        ItemTags.CLUSTER_MAX_HARVESTABLES to pickaxe,
        ItemTags.AXES to axe,
        ItemTags.SHOVELS to shovel,
        ItemTags.HOES to hoe,
        Tags.Items.ARMORS_HELMETS to helmet,
        Tags.Items.ARMORS_CHESTPLATES to chestplate,
        Tags.Items.ARMORS_LEGGINGS to leggings,
        Tags.Items.ARMORS_BOOTS to boots
    )

    companion object {
        const val TOOL_METAL_LAYER = 1
    }
}
