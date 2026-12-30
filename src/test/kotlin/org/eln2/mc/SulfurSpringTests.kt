package org.eln2.mc

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.RandomSource
import org.eln2.mc.common.content.SulfurCave
import org.eln2.mc.common.content.SulfurCaveShape
import org.eln2.mc.common.content.SulfurDescent
import org.eln2.mc.common.content.SulfurGround
import org.eln2.mc.common.content.SulfurMound
import org.eln2.mc.common.content.SulfurSpringCell
import org.eln2.mc.common.content.SulfurSpringLayout
import org.eln2.mc.common.content.SulfurSurfaceKind
import org.eln2.mc.common.content.SulfurSurfaces
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

class SulfurSpringTests {
    private class Spring(val seed: Int, val layout: SulfurSpringLayout) {
        val cave get() = layout.cave
        val surface get() = layout.surface

        fun cells(cell: SulfurSpringCell) = cave.cells.long2ObjectEntrySet()
            .filter { it.value == cell }
            .map { BlockPos.of(it.longKey) }

        fun at(position: BlockPos) = cave[position.x, position.y, position.z]

        override fun toString() = "Spring $seed, $layout,"
    }

    private fun createLayout(seed: Int): SulfurSpringLayout? {
        val random = RandomSource.create(seed.toLong())
        val steepness = random.nextDouble() * MAX_STEEPNESS

        fun sample(range: IntRange) = random.nextIntBetweenInclusive(range.first, range.last)

        val ground = SulfurGround { x, z ->
            (steepness * (x + HILLS * sin(z / HILLS))).roundToInt()
        }

        return SulfurSpringLayout.create(
            random,
            ground,
            sample(SulfurSurfaces.LAKE_RADIUS),
            sample(SulfurCave.RADIUS),
            sample(SulfurCave.DEPTH)
        )
    }

    private val springs = (0 until SPRINGS).mapNotNull { seed ->
        createLayout(seed)?.let { Spring(seed, it) }
    }

    private fun forEachSpring(action: (Spring) -> Unit) = assertAll(springs.map { spring -> { action(spring) } })

    @Test
    fun everyKindOfSpringIsBuilt() {
        assertTrue(springs.size > SPRINGS * 3 / 4) { "Only ${springs.size} of $SPRINGS springs fit" }

        SulfurSurfaceKind.entries.forEach { kind ->
            SulfurCaveShape.entries.forEach { shape ->
                assertTrue(springs.any { it.surface.kind == kind && it.cave.shape == shape }) { "$kind with $shape" }
            }
        }

        SulfurDescent.entries.forEach { descent ->
            assertTrue(springs.any { it.cave.descent == descent }) { "No spring with $descent" }
        }
    }

    @Test
    fun theSameSeedGivesTheSameSpring() = forEachSpring { spring ->
        assertEquals(spring.cave.cells, createLayout(spring.seed)?.cave?.cells) { "$spring is different" }
    }

    @Test
    fun springsStayInTheChunksTheyMayChange() = forEachSpring { spring ->
        spring.cave.cells.keys.forEach { key ->
            val position = BlockPos.of(key)

            assertTrue(abs(position.x) <= SulfurSpringLayout.REACH && abs(position.z) <= SulfurSpringLayout.REACH) {
                "$spring reaches $position"
            }
        }
    }

    @Test
    fun acidCanNotFlowAway() = forEachSpring { spring ->
        spring.cells(SulfurSpringCell.Acid).forEach { position ->
            Direction.entries.filter { it != Direction.UP }.forEach { direction ->
                val neighbor = spring.at(position.relative(direction))

                assertTrue(neighbor == SulfurSpringCell.Acid || neighbor == SulfurSpringCell.Basin) {
                    "$spring has $neighbor $direction of the acid at $position"
                }
            }
        }
    }

    @Test
    fun acidIsOnTheSurfaceOrInMostCaves() {
        var caves = 0

        forEachSpring { spring ->
            val acid = spring.cells(SulfurSpringCell.Acid)
            val pools = spring.surface.pools.filter { !it.isDry }

            assertEquals(spring.surface.kind == SulfurSurfaceKind.Vents, pools.isEmpty()) { "$spring" }

            pools.forEach { pool ->
                assertTrue(acid.any { it.y == pool.level }) { "$spring has an empty pool" }
            }

            if (acid.any { it.y < spring.cave.floor + 4 }) {
                caves++
            }
        }

        assertTrue(caves > springs.size * 3 / 4) { "Only $caves of ${springs.size} caves have a pool" }
    }

    private fun findWays(spring: Spring): Set<BlockPos> {
        fun isFree(position: BlockPos) = spring.at(position) == SulfurSpringCell.Air

        fun canStand(position: BlockPos) =
            isFree(position) && isFree(position.above()) && !isFree(position.below()) &&
                spring.at(position.below()) != SulfurSpringCell.Acid

        var start = spring.cave.path.first().position

        while (isFree(start.below())) {
            start = start.below()
        }

        val visited = hashSetOf(start)
        val queue = ArrayDeque(listOf(start))

        while (queue.isNotEmpty()) {
            val position = queue.removeFirst()

            Direction.Plane.HORIZONTAL.forEach { direction ->
                (-1..1).map { position.relative(direction).above(it) }
                    .filter { canStand(it) && visited.add(it) }
                    .forEach { queue.add(it) }
            }
        }

        return visited
    }

    @Test
    fun everyPartOfTheCaveCanBeReachedOnFoot() = forEachSpring { spring ->
        val ways = findWays(spring)

        spring.cave.chambers.forEach { chamber ->
            val isReached = ways.any {
                it.y in chamber.floor..chamber.floor + 1 &&
                    hypot(it.x - chamber.centerX, it.z - chamber.centerZ) < chamber.radius
            }

            assertTrue(isReached) {
                "$spring has no way to the chamber at ${chamber.centerX}, ${chamber.floor}, ${chamber.centerZ}, " +
                    "the way ends at ${ways.minByOrNull { it.y }}"
            }
        }
    }

    @Test
    fun cavesDoNotOpenIntoThePoolsOnTheSurface() = forEachSpring { spring ->
        val air = spring.cells(SulfurSpringCell.Air)

        spring.surface.pools.filter { !it.isDry }.forEach { pool ->
            air.filter { it.y in pool.level - pool.maxDepth..pool.level }.forEach { position ->
                assertTrue(pool.outline.distanceFromShore(position.x, position.z) > 1.0) {
                    "$spring has an opening to the acid at $position"
                }
            }
        }
    }

    @Test
    fun moundsAreHighestInTheMiddleAndEndWithinTheirReach() {
        repeat(SPRINGS) { seed ->
            val random = RandomSource.create(seed.toLong())
            val height = 1.0 + 6.0 * random.nextDouble()
            val mound = SulfurMound(random, 1.0 + 3.0 * random.nextDouble(), height)
            val edge = mound.reach + 1

            assertTrue(mound.height(0, 0) == height.roundToInt()) { "Mound $seed is ${mound.height(0, 0)} high" }

            for (offset in -edge..edge) {
                listOf(offset to edge, offset to -edge, edge to offset, -edge to offset).forEach { (x, z) ->
                    assertTrue(mound.height(x, z) == 0) { "Mound $seed reaches $x, $z" }
                }
            }

            mound.forEachColumn { x, z, column ->
                assertTrue(column in 1..height.roundToInt()) { "Mound $seed is $column high at $x, $z" }
            }
        }
    }

    companion object {
        private const val SPRINGS = 200
        private const val MAX_STEEPNESS = 0.2
        private const val HILLS = 6.0
    }
}
