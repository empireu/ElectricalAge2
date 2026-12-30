import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.common.grids.Cable3dA
import org.eln2.mc.common.grids.CableQuad3d
import org.eln2.mc.common.grids.WallCable
import org.eln2.mc.mathematics.floorBlockPos
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.roundToLong

class WallCableTests {
    private val radius = 1.0 / 16.0
    private val vertices = listOf(
        Vector3d(0.5, 0.3, 0.5),
        Vector3d(0.5, radius, 0.5),
        Vector3d(3.9375, radius, 0.5),
        Vector3d(3.9375, 1.5, 0.5),
        Vector3d(3.9375, 1.5, -2.25)
    )

    private val cable = WallCable(vertices, setOf(BlockPos(0, -1, 0), BlockPos(4, 1, -3)), radius)

    private fun CableQuad3d.normalFromWinding() = vertices.map { it.position }.let { (a, b, c, d) ->
        (c - a) cross (d - b)
    }

    @Test
    fun lengthAndSplineFollowTheCorners() {
        assertEquals(vertices.zipWithNext { a, b -> a distanceTo b }.sum(), cable.arcLength, 1e-9)
        assertEquals(0.0, cable.spline.evaluate(0.0) distanceTo vertices.first(), 1e-9)
        assertEquals(0.0, cable.spline.evaluate(1.0) distanceTo vertices.last(), 1e-9)

        val corner = (vertices[0] distanceTo vertices[1]) / cable.arcLength

        assertEquals(0.0, cable.spline.evaluate(corner) distanceTo vertices[1], 1e-9)
    }

    @Test
    fun occupiesTheBlocksInFrontOfTheWall() {
        val expected = (0..3).map { BlockPos(it, 0, 0) } + (-3..0).map { BlockPos(3, 1, it) }

        assertEquals(expected.toSet(), cable.blocks)
        assertEquals(cable.blocks, cable.chunks.keys.flatMapTo(HashSet()) { cable.chunks[it] })
    }

    @Test
    fun meshIsClosedAndFacesOutwards() {
        val quads = cable.mesh().quads
        val edges = HashMap<Set<Triple<Long, Long, Long>>, Int>()

        fun key(position: Vector3d) = Triple(
            (position.x * 1e6).roundToLong(), (position.y * 1e6).roundToLong(), (position.z * 1e6).roundToLong()
        )

        quads.forEach { quad ->
            quad.vertices.forEach { vertex ->
                assertTrue(vertex.normal dot quad.normalFromWinding() > 0.0) { "A face looks inwards: $quad" }
                assertTrue(vertex.u in 0.0..1.0 && vertex.v in 0.0..1.0)
                assertTrue(vertex.position.y > 0.0) { "The cable is inside the floor" }
            }

            (quad.vertices + quad.vertices.first()).zipWithNext { a, b ->
                edges.merge(setOf(key(a.position), key(b.position)), 1, Int::plus)
            }
        }

        assertEquals(setOf(2), edges.values.toSet())
    }

    @Test
    fun everyQuadIsInOneBlock() {
        cable.mesh().quads.forEach { quad ->
            val center = quad.vertices.fold(Vector3d.zero) { sum, vertex -> sum + vertex.position } / 4.0

            assertEquals(center.floorBlockPos(), quad.principal)
        }
    }

    @Test
    fun survivesSaving() {
        val tag: CompoundTag = cable.toNbt()
        val loaded = Cable3dA.fromNbt(tag) as WallCable

        assertEquals(cable.vertices, loaded.vertices)
        assertEquals(cable.supportBlocks, loaded.supportBlocks)
        assertEquals(cable.radius, loaded.radius)
        assertEquals(cable.arcLength, loaded.arcLength)
    }
}
