import net.minecraft.world.phys.AABB
import org.eln2.mc.client.render.foundation.MeshBuilder
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.client.render.foundation.Quads
import org.eln2.mc.extensions.rotatedAround
import org.eln2.mc.extensions.transformed
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RenderUtilitiesTests {
    private fun buildTriangularPrism() = MeshBuilder<Int, Quads>().also { mesh ->
        repeat(6) { mesh.addVertex(it) }

        for (index in 0 until 3) {
            mesh.addEdge(index, (index + 1) % 3)
            mesh.addEdge(index + 3, (index + 1) % 3 + 3)
            mesh.addEdge(index, index + 3)
        }
    }

    @Test
    fun cycleScanFindsEveryQuadAroundAVertex() {
        val mesh = buildTriangularPrism()

        val expected = setOf(
            0 to setOf(setOf(0, 1, 4, 3), setOf(0, 2, 5, 3)),
            1 to setOf(setOf(1, 0, 3, 4), setOf(1, 2, 5, 4)),
            2 to setOf(setOf(2, 0, 3, 5), setOf(2, 1, 4, 5))
        )

        expected.forEach { (vertex, quads) ->
            val found = mesh.cycleScan(vertex, 4).map { it.toSet() + vertex }.toSet()

            assertEquals(quads, found) { "Quads around the vertex $vertex" }
        }
    }

    @Test
    fun colorsAcceptTheWholeByteRange() {
        val opaque = MyColor(200.toByte(), 150.toByte(), 100.toByte())
        val translucent = MyColor(180.toByte(), 255.toByte(), 0.toByte(), 129.toByte())

        assertEquals(listOf(255, 200, 150, 100), listOf(opaque.a, opaque.r, opaque.g, opaque.b))
        assertEquals(listOf(180, 255, 0, 129), listOf(translucent.a, translucent.r, translucent.g, translucent.b))
    }

    @Test
    fun boxesWithNegativeCoordinatesKeepTheirSize() {
        val box = AABB(-3.0, -5.0, -7.0, -2.0, -4.0, -6.0)

        assertEquals(box, box.transformed(Quaternionf()))
        assertEquals(box, box.rotatedAround(Vector3f(), Quaternionf()))
    }
}
