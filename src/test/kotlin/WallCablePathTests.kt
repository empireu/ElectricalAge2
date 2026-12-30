import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.common.grids.*
import org.eln2.mc.extensions.vector3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.random.Random

class WallCablePathTests {
    private class World(private val solid: Set<BlockPos>) : WallSurfaces {
        override fun isSupport(position: BlockPos, face: Direction) = position in solid
        override fun isOpen(position: BlockPos) = position !in solid
    }

    private val radius = 1.0 / 16.0
    private val floor = (-8..8).flatMap { x -> (-8..8).map { z -> BlockPos(x, -1, z) } }.toSet()

    private fun up(x: Double, z: Double) = WallPoint(Vector3d(x, 0.0, z), Direction.UP)

    private fun shape(
        world: World,
        corners: List<WallPoint>,
        obstacles: List<WallObstacle> = emptyList(),
        start: Vector3d = outside(corners.first()),
        end: Vector3d = outside(corners.last())
    ) = WallCableRouter.route(world, corners)?.let {
        WallCableShaper(it, radius, { obstacles }, start, end).shape()
    }

    private fun outside(point: WallPoint) = point.position + point.face.vector3d * radius

    private fun box(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double) =
        BoundingBox3d(Vector3d(x0, y0, z0), Vector3d(x1, y1, z1))

    private fun assertVertices(expected: List<Vector3d>, actual: List<Vector3d>?) {
        assertNotNull(actual)
        assertEquals(expected.size, actual!!.size, "$actual")
        expected.zip(actual).forEach { (a, b) -> assertTrue((a - b).norm < 1e-6) { "$b instead of $a in $actual" } }
    }

    private fun length(vertices: List<Vector3d>) = vertices.zipWithNext { a, b -> (b - a).norm }.sum()

    private fun checkFree(vertices: List<Vector3d>, boxes: List<BoundingBox3d>, margin: Double = 1e-4) {
        val size = Vector3d.one * (radius - margin)

        vertices.zipWithNext().forEach { (a, b) ->
            assertEquals(1, listOf(b.x - a.x, b.y - a.y, b.z - a.z).count { abs(it) > 1e-6 }, "Slanted from $a to $b")

            val swept = (BoundingBox3d(a, a) including b).let { BoundingBox3d(it.min - size, it.max + size) }

            boxes.forEach { assertTrue(!(swept intersectsWith it)) { "The cable from $a to $b hits $it" } }
        }
    }

    @Test
    fun runsAlongTheFloorWithOneCorner() {
        val vertices = shape(World(floor), listOf(up(0.5, 0.5), up(3.5, 0.5), up(3.5, 4.5)))

        assertVertices(
            listOf(Vector3d(0.5, radius, 0.5), Vector3d(3.5, radius, 0.5), Vector3d(3.5, radius, 4.5)), vertices
        )
    }

    @Test
    fun climbsAWall() {
        val wall = (0..3).map { BlockPos(4, it, 0) }
        val end = WallPoint(Vector3d(4.0, 2.5, 0.5), Direction.WEST)
        val vertices = shape(World(floor + wall), listOf(up(0.5, 0.5), end))

        assertVertices(
            listOf(
                Vector3d(0.5, radius, 0.5), Vector3d(4.0 - radius, radius, 0.5), Vector3d(4.0 - radius, 2.5, 0.5)
            ),
            vertices
        )
    }

    @Test
    fun goesAroundAnEdge() {
        val block = setOf(BlockPos(0, 0, 0))
        val end = WallPoint(Vector3d(1.0, 0.5, 0.5), Direction.EAST)
        val start = WallPoint(Vector3d(0.5, 1.0, 0.5), Direction.UP)
        val vertices = shape(World(block), listOf(start, end))

        assertVertices(
            listOf(
                Vector3d(0.5, 1.0 + radius, 0.5), Vector3d(1.0 + radius, 1.0 + radius, 0.5),
                Vector3d(1.0 + radius, 0.5, 0.5)
            ),
            vertices
        )
    }

    @Test
    fun needsASurface() {
        val gap = floor - (-8..8).map { BlockPos(2, -1, it) }.toSet()

        assertNull(WallCableRouter.route(World(gap), listOf(up(20.5, 0.5), up(21.5, 0.5))))
        assertNull(shape(World(emptySet()), listOf(up(0.5, 0.5), up(3.5, 0.5))))

        val around = shape(World(gap), listOf(up(0.5, 0.5), up(4.5, 0.5)))

        assertTrue(around == null || length(around) > 5.0) { "The cable crosses the gap: $around" }
    }

    @Test
    fun jumpsOverLowThings() {
        val obstacle = box(1.5, 0.0, 0.0, 2.0, 0.25, 1.0)
        val vertices = shape(World(floor), listOf(up(0.5, 0.5), up(3.5, 0.5)), listOf(WallObstacle(obstacle)))

        assertNotNull(vertices)
        assertEquals(6, vertices!!.size)
        assertEquals(0.25 + radius, vertices.maxOf { it.y }, 1e-6)
        checkFree(vertices, listOf(obstacle))
    }

    @Test
    fun refusesHighThings() {
        val obstacle = WallObstacle(box(1.5, 0.0, 0.0, 2.0, 0.6, 1.0))

        assertNull(shape(World(floor), listOf(up(0.5, 0.5), up(3.5, 0.5)), listOf(obstacle)))
    }

    @Test
    fun passesUnderHighThings() {
        val obstacle = box(1.5, 0.3, 0.0, 2.0, 1.0, 1.0)
        val vertices = shape(World(floor), listOf(up(0.5, 0.5), up(3.5, 0.5)), listOf(WallObstacle(obstacle)))

        assertEquals(2, vertices!!.size)
    }

    @Test
    fun jumpsAtACornerAndDoesNotDipBetweenTwoCables() {
        val atCorner = box(3.3, 0.0, 0.3, 3.7, 0.125, 0.7)
        val cables = listOf(box(1.0, 0.0, 0.0, 1.125, 0.125, 1.0), box(1.25, 0.0, 0.0, 1.375, 0.125, 1.0))
        val boxes = cables + atCorner
        val vertices = shape(
            World(floor), listOf(up(0.5, 0.5), up(3.5, 0.5), up(3.5, 4.5)), boxes.map { WallObstacle(it) }
        )

        checkFree(vertices!!, boxes)
        assertEquals(1, vertices.zipWithNext().count { (a, b) -> b.y > a.y + 1e-6 && a.x < 2.0 })
    }

    @Test
    fun climbsOverAThingOnTheWallNextToTheFloor() {
        val wall = (0..3).map { BlockPos(4, it, 0) }
        val end = WallPoint(Vector3d(4.0, 2.5, 0.5), Direction.WEST)
        val obstacle = box(3.875, 0.1, 0.0, 4.0, 0.9, 1.0)
        val vertices = shape(World(floor + wall), listOf(up(0.5, 0.5), end), listOf(WallObstacle(obstacle)))

        checkFree(vertices!!, listOf(obstacle))
        assertEquals(4.0 - 0.125 - radius, vertices[1].x, 1e-6)
    }

    @Test
    fun leavesADeviceAtTheHeightOfItsTerminal() {
        val device = box(0.2, 0.0, 0.2, 0.8, 0.5, 0.8)
        val terminal = Vector3d(0.7, 0.3, 0.5)
        val vertices = shape(
            World(floor), listOf(up(0.7, 0.5), up(3.5, 0.5)), listOf(WallObstacle(device, terminal)), terminal
        )!!

        assertEquals(0.0, vertices.first() distanceTo terminal, 1e-9)
        assertTrue(vertices[1].x > 0.8 + radius && abs(vertices[1].y - 0.3) < 1e-6)
        assertEquals(radius, vertices.last().y, 1e-6)
    }

    @Test
    fun terminalsOnTheSurfaceDoNotPullTheCableIntoIt() {
        val corners = listOf(up(0.5, 0.5), up(3.5, 0.5))
        val vertices = shape(
            World(floor), corners, start = corners.first().position, end = corners.last().position
        )!!

        assertTrue(vertices.all { it.y >= radius - 1e-9 })
    }

    @Test
    fun climbsOverAWallOfTwoBlocksButNotOverThree() {
        fun wall(height: Int) = (-8..8).flatMap { z -> (0 until height).map { y -> BlockPos(2, y, z) } }

        assertNotNull(shape(World(floor + wall(2)), listOf(up(0.5, 0.5), up(4.5, 0.5))))
        assertNull(shape(World(floor + wall(3)), listOf(up(0.5, 0.5), up(4.5, 0.5))))
    }

    @Test
    fun refusesToTurnBackOnItself() {
        assertNull(WallCableRouter.route(World(floor), listOf(up(0.5, 0.5), up(3.5, 0.5), up(1.5, 0.5))))
    }

    @Test
    fun randomPathsStayOnSurfaces() {
        val random = Random(5)
        var found = 0

        repeat(400) {
            val bumps = List(12) { BlockPos(random.nextInt(-3, 4), random.nextInt(0, 2), random.nextInt(-3, 4)) }
            val solid = floor + bumps
            val world = World(solid)

            fun randomPoint(): WallPoint {
                while (true) {
                    val block = solid.random(random)
                    val face = Direction.entries.random(random)

                    val isInside = abs(block.x) < 6 && abs(block.z) < 6

                    if (isInside && face != Direction.DOWN && world.isOpen(block.relative(face))) {
                        fun coordinate(step: Int) = 0.5 + 0.5 * step + if (step == 0) {
                            random.nextInt(-6, 7) / 16.0
                        }
                        else {
                            0.0
                        }

                        return WallPoint(
                            Vector3d(
                                block.x + coordinate(face.stepX),
                                block.y + coordinate(face.stepY),
                                block.z + coordinate(face.stepZ)
                            ),
                            face
                        )
                    }
                }
            }

            val start = randomPoint()
            val end = randomPoint()
            val vertices = shape(world, listOf(start, end)) ?: return@repeat

            found++
            checkFree(vertices, solid.map { block ->
                box(
                    block.x.toDouble(), block.y.toDouble(), block.z.toDouble(),
                    block.x + 1.0, block.y + 1.0, block.z + 1.0
                )
            })

            assertTrue((vertices.first() - outside(start)).norm < 1e-6)
            assertTrue((vertices.last() - outside(end)).norm < 1e-6)

            val reversed = shape(world, listOf(end, start))

            assertNotNull(reversed)
            assertEquals(length(vertices), length(reversed!!), 0.3)
        }

        assertTrue(found > 200) { "Only $found paths were found" }
    }
}
