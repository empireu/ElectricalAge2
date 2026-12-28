package org.eln2.mc.common.content

import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.tags.TagKey
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.chunk.ChunkAccess
import net.minecraft.world.level.chunk.ChunkStatus
import net.minecraft.world.phys.Vec3
import kotlin.math.max

object OreSearch {
    private const val SECTION_SIZE = 16

    private class Candidate(val section: SectionPos, val distanceSquared: Double)

    fun findNearest(level: Level, origin: Vec3, range: Double, ores: TagKey<Block>): BlockPos? {
        val low = SectionPos.of(BlockPos.containing(origin.subtract(range, range, range)))
        val high = SectionPos.of(BlockPos.containing(origin.add(range, range, range)))
        val candidates = ArrayList<Candidate>()

        for (x in low.x()..high.x()) {
            for (y in max(low.y(), level.minSection)..minOf(high.y(), level.maxSection - 1)) {
                for (z in low.z()..high.z()) {
                    val section = SectionPos.of(x, y, z)

                    candidates.add(Candidate(section, distanceSquared(section, origin)))
                }
            }
        }

        candidates.sortBy { it.distanceSquared }

        var nearest: BlockPos? = null
        var nearestDistance = range * range

        for (candidate in candidates) {
            if (candidate.distanceSquared >= nearestDistance) {
                break
            }

            val chunk = level.getChunk(
                candidate.section.x(), candidate.section.z(), ChunkStatus.FULL, false
            ) ?: continue

            forEachOre(chunk, candidate.section, ores) { position ->
                val distance = Vec3.atCenterOf(position).distanceToSqr(origin)

                if (distance < nearestDistance) {
                    nearest = position
                    nearestDistance = distance
                }
            }
        }

        return nearest
    }

    private inline fun forEachOre(
        chunk: ChunkAccess,
        sectionPosition: SectionPos,
        ores: TagKey<Block>,
        action: (BlockPos) -> Unit
    ) {
        val section = chunk.getSection(chunk.getSectionIndexFromSectionY(sectionPosition.y()))

        if (section.hasOnlyAir() || !section.maybeHas { it.`is`(ores) }) {
            return
        }

        for (y in 0 until SECTION_SIZE) {
            for (z in 0 until SECTION_SIZE) {
                for (x in 0 until SECTION_SIZE) {
                    if (section.getBlockState(x, y, z).`is`(ores)) {
                        action(sectionPosition.origin().offset(x, y, z))
                    }
                }
            }
        }
    }

    private fun distanceSquared(section: SectionPos, origin: Vec3): Double {
        fun outside(low: Int, value: Double) = max(0.0, max(low - value, value - (low + SECTION_SIZE)))

        val x = outside(section.minBlockX(), origin.x)
        val y = outside(section.minBlockY(), origin.y)
        val z = outside(section.minBlockZ(), origin.z)

        return x * x + y * y + z * z
    }
}
