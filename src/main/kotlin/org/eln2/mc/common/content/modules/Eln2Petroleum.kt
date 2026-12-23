@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.tags.BlockTags
import net.minecraft.world.level.block.Block
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.content.OilBearingRockBlock
import org.eln2.mc.common.content.OilDepositFeature
import org.eln2.mc.common.content.OilSeepBlock
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.worldgen.FeatureRegistry.feature

object Eln2Petroleum : ContentModule() {
    //#region Deposits

    val OIL_BEARING_ROCK = blockAndItem<Block>("oil_bearing_rock") { OilBearingRockBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val OIL_SEEP = blockAndItem<Block>("oil_seep") { OilSeepBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_SHOVEL)
        .withSelfDrop()

    val OIL_DEPOSIT_FEATURE = feature("oil_deposit", ::OilDepositFeature)

    //#endregion
}
