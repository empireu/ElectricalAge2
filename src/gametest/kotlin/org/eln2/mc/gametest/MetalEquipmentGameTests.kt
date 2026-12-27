package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TieredItem
import net.minecraft.world.item.crafting.CraftingRecipe
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.common.content.MetalEquipment
import org.eln2.mc.common.content.modules.ContentManager
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.resource
import java.util.function.Supplier

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MetalEquipmentGameTests {
    private val ARMOR_SLOTS = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)

    private val INGOTS
        get() = mapOf(
            Eln2Tools.BRONZE_EQUIPMENT to Eln2Ingredients.BRONZE_INGOT.item.get(),
            Eln2Tools.STEEL_EQUIPMENT to Eln2Ingredients.STEEL_INGOT.item.get()
        )

    @GameTest(template = ARENA)
    @JvmStatic
    fun toolsMineWhatIronMines(helper: GameTestHelper) {
        fun check(tool: Supplier<out Item>, ironTool: Item, blocks: List<Block>) {
            blocks.forEach { block ->
                val state = block.defaultBlockState()
                val expected = ItemStack(ironTool).isCorrectToolForDrops(state)

                checkThat(ItemStack(tool.get()).isCorrectToolForDrops(state) == expected) {
                    "${tool.get()} and $ironTool do not mine $block in the same way"
                }
            }

            checkThat(ItemStack(tool.get()).getDestroySpeed(blocks.first().defaultBlockState()) >= 6.0f) {
                "${tool.get()} is slow on ${blocks.first()}"
            }
        }

        Eln2Tools.METAL_EQUIPMENT.forEach {
            check(it.pickaxe, Items.IRON_PICKAXE, listOf(Blocks.DIAMOND_ORE, Blocks.STONE, Blocks.OBSIDIAN))
            check(it.axe, Items.IRON_AXE, listOf(Blocks.OAK_LOG, Blocks.STONE))
            check(it.shovel, Items.IRON_SHOVEL, listOf(Blocks.SNOW_BLOCK, Blocks.DIRT, Blocks.STONE))
            check(it.hoe, Items.IRON_HOE, listOf(Blocks.HAY_BLOCK, Blocks.STONE))
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun steelIsBetweenIronAndDiamond(helper: GameTestHelper) {
        val iron = listOf(
            Items.IRON_SWORD, Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.IRON_HOE,
            Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS
        )
        val diamond = listOf(
            Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, Items.DIAMOND_SHOVEL, Items.DIAMOND_HOE,
            Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS
        )

        fun durability(item: Item) = ItemStack(item).maxDamage

        Eln2Tools.STEEL_EQUIPMENT.items.map { it.get() }.forEachIndexed { index, item ->
            checkThat(durability(item) in durability(iron[index])..durability(diamond[index])) {
                "$item lasts for ${durability(item)}"
            }
        }

        Eln2Tools.BRONZE_EQUIPMENT.items.map { it.get() }.forEachIndexed { index, item ->
            val expected = durability(iron[index]).toDouble()

            checkClose(expected, durability(item).toDouble(), 0.1 * expected, "Durability of $item")
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun armorProtectsAsMuchAsItsMetalShould(helper: GameTestHelper) {
        fun armorValue(equipment: MetalEquipment): Int {
            val armor = equipment.armor.map { it.get() as ArmorItem }

            checkThat(armor.map { it.equipmentSlot } == ARMOR_SLOTS) { "$armor does not fit in $ARMOR_SLOTS" }

            return armor.sumOf { it.defense }
        }

        val bronze = armorValue(Eln2Tools.BRONZE_EQUIPMENT)
        val steel = armorValue(Eln2Tools.STEEL_EQUIPMENT)

        checkThat(bronze == 15) { "Bronze armor protects with $bronze" }
        checkThat(steel == 18) { "Steel armor protects with $steel" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyMetalTintsTheSharedTextures(helper: GameTestHelper) {
        val tints = Eln2Tools.METAL_EQUIPMENT.map { equipment ->
            val layers = equipment.items.associateWith { ContentManager.ITEM_TINT_FOR_REGISTRATION.map[it]?.singleOrNull() }

            equipment.handheldItems.forEach {
                checkThat(layers.getValue(it)?.first == MetalEquipment.TOOL_METAL_LAYER) { "The metal of ${it.get()} has no tint" }
            }

            equipment.armor.forEach {
                checkThat(layers.getValue(it)?.first == 0) { "${it.get()} has no tint" }
            }

            layers.values.map { it!!.second }.toSet().singleOrNull()
                ?: gameTestFail("The pieces of ${equipment.ingot.location()} have different tints")
        }

        checkThat(tints.toSet().size == tints.size) { "Two metals have the same tint" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyPieceIsMadeAndRepairedWithItsMetal(helper: GameTestHelper) {
        checkThat(INGOTS.keys == Eln2Tools.METAL_EQUIPMENT) { "There is equipment of a metal that is not tested" }

        INGOTS.forEach { (equipment, ingot) ->
            equipment.items.map { it.get() }.forEach { item ->
                val name = ForgeRegistries.ITEMS.getKey(item)!!.path
                val recipe = helper.level.recipeManager.byKey(resource("crafting/$name")).orElse(null)

                checkThat(recipe is CraftingRecipe) { "There is no recipe for $name" }
                checkThat(recipe.getResultItem(helper.level.registryAccess()).`is`(item)) { "Wrong recipe for $name" }

                val used = recipe.ingredients.filter { !it.isEmpty }

                checkThat(used.any { it.test(ItemStack(ingot)) }) { "$name is not made of $ingot" }
                checkThat(used.none { it.test(ItemStack(Items.IRON_INGOT)) }) { "$name is made of iron" }

                checkThat(item.isValidRepairItem(ItemStack(item), ItemStack(ingot))) {
                    "$ingot does not repair $name"
                }

                checkThat(item is ArmorItem || item is TieredItem) { "$name is not a tool or armor" }
            }

            equipment.tags.forEach { (tag, item) ->
                checkThat(ItemStack(item.get()).`is`(tag)) { "${item.get()} is not in $tag" }
            }
        }

        helper.succeed()
    }
}
