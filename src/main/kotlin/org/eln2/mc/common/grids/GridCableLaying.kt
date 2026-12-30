package org.eln2.mc.common.grids

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.world.item.ItemStack
import org.eln2.mc.extensions.forEachCompound
import org.eln2.mc.extensions.getDirection
import org.eln2.mc.extensions.getListTag
import org.eln2.mc.extensions.getVector3d
import org.eln2.mc.extensions.putDirection
import org.eln2.mc.extensions.putVector3d

data class GridCableLaying(val start: CompoundTag, val corners: List<WallPoint> = emptyList()) {
    fun saveTo(stack: ItemStack) {
        val tag = CompoundTag()
        val list = ListTag()

        corners.forEach { corner ->
            list.add(
                CompoundTag().also {
                    it.putVector3d(POSITION, corner.position)
                    it.putDirection(FACE, corner.face)
                }
            )
        }

        tag.put(START, start)
        tag.put(CORNERS, list)
        stack.tag = tag
    }

    companion object {
        const val MAX_CORNERS = 32
        private const val START = "start"
        private const val CORNERS = "corners"
        private const val POSITION = "position"
        private const val FACE = "face"

        fun load(stack: ItemStack): GridCableLaying? {
            val tag = stack.tag?.takeIf { it.contains(START) && it.contains(CORNERS) } ?: return null
            val corners = ArrayList<WallPoint>()

            tag.getListTag(CORNERS).forEachCompound {
                corners.add(WallPoint(it.getVector3d(POSITION), it.getDirection(FACE)))
            }

            return GridCableLaying(tag.getCompound(START), corners)
        }
    }
}
