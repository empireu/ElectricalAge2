package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.Item
import net.minecraftforge.common.Tags
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.RegistryObject
import org.eln2.mc.MODID
import org.eln2.mc.common.content.fluid.ChemicalBottleItem
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.items.CreativeTabRegistry
import org.eln2.mc.common.items.ItemCategory

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CreativeTabGameTests {
    @GameTest(template = ARENA)
    @JvmStatic
    fun itemsAreInTheTabWhereAPlayerLooksForThem(helper: GameTestHelper) {
        val entries = CreativeTabRegistry.createEntries()

        val categories = entries
            .flatMap { entry -> entry.stacks.map { it.item to entry.category } }
            .toMap()

        ItemCategory.entries.forEach { category ->
            checkThat(entries.count { it.category == category } >= 10) {
                "The tab $category is almost empty"
            }

            checkThat(categories[category.icon.get()] == category) {
                "The icon of the tab $category is not in the tab"
            }
        }

        fun checkCategory(expected: ItemCategory, name: String, condition: (Item) -> Boolean) {
            val items = categories.keys.filter(condition)
            val misplaced = items.filter { categories[it] != expected }

            checkThat(items.isNotEmpty()) { "There are no items for $name" }
            checkThat(misplaced.isEmpty()) { "$name should be in $expected: $misplaced" }
        }

        val tools = Eln2Tools.javaClass.declaredFields
            .onEach { it.isAccessible = true }
            .mapNotNull { (it.get(Eln2Tools) as? RegistryObject<*>)?.get() as? Item }
            .toSet()

        checkCategory(ItemCategory.Gear, "tools") { tools.contains(it) || it is ArmorItem }
        checkCategory(ItemCategory.Chemicals, "fluids") { it is BucketItem || it is ChemicalBottleItem }

        checkCategory(ItemCategory.Materials, "ores") {
            it is BlockItem && it.block.defaultBlockState().`is`(Tags.Blocks.ORES)
        }

        helper.succeed()
    }
}
