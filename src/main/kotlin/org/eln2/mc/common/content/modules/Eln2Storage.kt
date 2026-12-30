@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.tags.BlockTags
import net.minecraft.world.level.block.Block
import org.eln2.mc.client.screens.StorageCrateScreen
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.StorageCrateBlock
import org.eln2.mc.common.content.StorageCrateBlockEntity
import org.eln2.mc.common.content.StorageCrateBlockItem
import org.eln2.mc.common.content.StorageCrateMenu
import org.eln2.mc.common.content.StorageCrateOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.items.ItemCategory
import java.util.function.Supplier

object Eln2Storage : ContentModule() {
    override fun setupScreens() {
        MenuScreens.register(STORAGE_CRATE_MENU.get(), ::StorageCrateScreen)
    }

    val BRONZE_CRATE_OPTIONS = StorageCrateOptions(
        rows = 4,
        blastResistant = false,
        destroyTime = 3.0f,
        explosionResistance = 6.0f
    )

    val STEEL_CABINET_OPTIONS = StorageCrateOptions(
        rows = 6,
        blastResistant = true,
        destroyTime = 4.5f,
        explosionResistance = 1200.0f
    )

    val BRONZE_CRATE_BLOCK = blockOnly("bronze_crate") {
        StorageCrateBlock(BRONZE_CRATE_OPTIONS)
    }.withSelfDrop()

    val BRONZE_CRATE_ITEM = blockItemOnly("bronze_crate") {
        StorageCrateBlockItem(BRONZE_CRATE_BLOCK.get())
    }

    val STEEL_CABINET_BLOCK = blockOnly("steel_cabinet") {
        StorageCrateBlock(STEEL_CABINET_OPTIONS)
    }.withSelfDrop()

    val STEEL_CABINET_ITEM = blockItemOnly("steel_cabinet") {
        StorageCrateBlockItem(STEEL_CABINET_BLOCK.get())
    }

    val STORAGE_CRATE_BLOCK_ENTITY = blockEntityOnly(
        "storage_crate",
        ::StorageCrateBlockEntity,
        { BRONZE_CRATE_BLOCK.get() },
        { STEEL_CABINET_BLOCK.get() }
    )

    val STORAGE_CRATE_MENU = menu("storage_crate", StorageCrateMenu::read)

    init {
        Supplier<Block> { BRONZE_CRATE_BLOCK.get() }.withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        Supplier<Block> { STEEL_CABINET_BLOCK.get() }.withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        assignCategory(ItemCategory.Machines, BRONZE_CRATE_ITEM, STEEL_CABINET_ITEM)
    }
}
