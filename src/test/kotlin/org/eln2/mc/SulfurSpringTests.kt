package org.eln2.mc

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.RandomSource
import org.eln2.mc.common.content.SulfurCave
import org.eln2.mc.common.content.SulfurLake
import org.eln2.mc.common.content.SulfurSpringCell
import org.eln2.mc.common.content.SulfurSpringFeature
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs

class SulfurSpringTests {
    private class Spring(val seed: Int, val lake: SulfurLake, val cave: SulfurCave) {
        fun cells(cell: SulfurSpringCell) = cave.cells.long2ObjectEntrySet()
            .filter { it.value == cell }
            .map { BlockPos.of(it.longKey) }

        fun at(position: BlockPos) = cave[position.x, position.y, position.z]
    }

    private val springs = (0 until SPRINGS).map { seed ->
        val random = RandomSource.create(seed.toLong())

        fun sample(range: IntRange) = random.nextIntBetweenInclusive(range.first, range.last)

        val lake = SulfurLake(random, sample(SulfurLake.RADIUS))
        val cave = SulfurCave(
            random,
            lake,
            sample(SulfurCave.RADIUS),
            sample(SulfurCave.DEPTH),
            random.nextDouble() * 2.0 * PI,
            sample(ENTRANCE_HEIGHT)
        )

        Spring(seed, lake, cave)
    }

    private fun forEachSpring(action: (Spring) -> Unit) = springs.forEach(action)

    @Test
    fun springsStayInTheChunksTheyMayChange() = forEachSpring { spring ->
        spring.cave.cells.keys.forEach { key ->
            val position = BlockPos.of(key)

            assertTrue(abs(position.x) <= SulfurSpringFeature.REACH && abs(position.z) <= SulfurSpringFeature.REACH) {
                "Spring ${spring.seed} reaches $position"
            }
        }
    }

    @Test
    fun acidCanNotFlowAway() = forEachSpring { spring ->
        spring.cells(SulfurSpringCell.Acid).forEach { position ->
            Direction.entries.filter { it != Direction.UP }.forEach { direction ->
                val neighbor = spring.at(position.relative(direction))

                assertTrue(neighbor == SulfurSpringCell.Acid || neighbor == SulfurSpringCell.Basin) {
                    "Spring ${spring.seed} has $neighbor $direction of the acid at $position"
                }
            }
        }
    }

    @Test
    fun everySpringHasALakeAndMostHaveAPool() {
        var pools = 0

        forEachSpring { spring ->
            val acid = spring.cells(SulfurSpringCell.Acid)

            assertTrue(acid.count { it.y == 0 } > 50) { "The lake of spring ${spring.seed} is too small" }

            if (acid.count { it.y == spring.cave.floor - 1 } > 40) {
                pools++
            }
        }

        assertTrue(pools > SPRINGS * 3 / 4) { "Only $pools of $SPRINGS caves have a pool" }
    }

    @Test
    fun theTunnelCanBeWalkedFromTheEntranceToTheCave() = forEachSpring { spring ->
        fun canStand(position: BlockPos) =
            spring.at(position) == SulfurSpringCell.Air &&
            spring.at(position.above()) == SulfurSpringCell.Air &&
            spring.at(position.below()) != SulfurSpringCell.Air

        fun ground(start: BlockPos): BlockPos {
            var position = start

            while (spring.at(position.below()) == SulfurSpringCell.Air) {
                position = position.below()
            }

            return position
        }

        val start = ground(spring.cave.path.first())
        val end = ground(spring.cave.path.last())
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

        assertTrue(end in visited) { "Spring ${spring.seed} has no way from $start to $end" }
    }

    @Test
    fun theTunnelDoesNotOpenIntoTheLake() = forEachSpring { spring ->
        spring.cells(SulfurSpringCell.Air).filter { it.y in -SulfurLake.MAX_DEPTH..0 }.forEach { position ->
            assertTrue(spring.lake.distanceFromShore(position.x, position.z) > 1.0) {
                "The tunnel of spring ${spring.seed} is open to the lake at $position"
            }
        }
    }

    companion object {
        private const val SPRINGS = 60
        private val ENTRANCE_HEIGHT = -2..8
    }
}
