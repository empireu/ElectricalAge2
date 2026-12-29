package org.eln2.mc.common.content.modules.world

import net.minecraft.tags.BlockTags
import net.minecraft.world.level.block.Block
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.content.FumaroleBlock
import org.eln2.mc.common.content.GypsumCrystalsBlock
import org.eln2.mc.common.content.NativeSulfurBlock
import org.eln2.mc.common.content.SulfurCrystalsBlock
import org.eln2.mc.common.content.SulfurSpringFeature
import org.eln2.mc.common.content.SulfurousRockBlock
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.content.modules.ContentModule
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.worldgen.FeatureRegistry.feature

object Eln2SulfurSprings : ContentModule() {
    val NATIVE_SULFUR = blockAndItem<Block>("native_sulfur") { NativeSulfurBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val SULFUROUS_ROCK = blockAndItem<Block>("sulfurous_rock") { SulfurousRockBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val FUMAROLE = blockAndItem<Block>("fumarole") { FumaroleBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val GYPSUM_CRYSTALS = blockAndItem<Block>("gypsum_crystals") { GypsumCrystalsBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val SULFUR_CRYSTALS = blockAndItem<Block>("sulfur_crystals") { SulfurCrystalsBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val SULFUR_SPRING_FEATURE = feature("sulfur_spring", ::SulfurSpringFeature)

    init {
        assignCategory(
            ItemCategory.Materials,
            NATIVE_SULFUR.item, SULFUROUS_ROCK.item, FUMAROLE.item, GYPSUM_CRYSTALS.item, SULFUR_CRYSTALS.item
        )
    }
}
