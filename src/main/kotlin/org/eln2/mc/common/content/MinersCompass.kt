package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec3
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.resource
import kotlin.math.hypot

enum class CompassNeedleState {
    North,
    Ore,
    OreBelow
}

class MinersCompassItem(val range: Double) : Item(Properties().stacksTo(1)) {
    fun findOre(level: Level, origin: Vec3) = OreSearch.findNearest(level, origin, range, MAGNETIC_ORES)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        listOf(
            Component.translatable("tooltip.$MODID.miners_compass.purpose", range.toInt()),
            Component.translatable("tooltip.$MODID.miners_compass.dip")
        ).forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    companion object {
        val MAGNETIC_ORES: TagKey<Block> = TagKey.create(
            ForgeRegistries.BLOCKS.registryKey, resource("magnetic_ores")
        )

        fun getNeedleState(origin: Vec3, ore: BlockPos?): CompassNeedleState {
            if (ore == null) {
                return CompassNeedleState.North
            }

            val offset = Vec3.atCenterOf(ore).subtract(origin)

            return if (-offset.y > hypot(offset.x, offset.z)) {
                CompassNeedleState.OreBelow
            } else {
                CompassNeedleState.Ore
            }
        }
    }
}
