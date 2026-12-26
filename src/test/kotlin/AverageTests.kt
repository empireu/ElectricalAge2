import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.Average
import org.eln2.mc.Average3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AverageTests {
    private fun averageOf(vararg values: Double) = Average().also { average -> values.forEach { average.add(it) } }

    private fun averageOf(vararg values: Vector3d) = Average3d().also { average -> values.forEach { average.add(it) } }

    @Test
    fun combinedAverageMatchesTheAverageOfAllValues() {
        val expected = averageOf(1.0, 2.0, 6.0, 11.0)
        val actual = Average.combine(averageOf(1.0, 2.0, 6.0), averageOf(11.0))

        assertEquals(expected.count, actual.count)
        assertEquals(expected.value, actual.value, 1e-12)
    }

    @Test
    fun combinedVectorAverageMatchesTheAverageOfAllVectors() {
        val first = Vector3d(1.0, -2.0, 3.0)
        val second = Vector3d(5.0, 6.0, -7.0)
        val third = Vector3d(0.0, 2.0, 4.0)
        val expected = averageOf(first, second, third)
        val actual = Average3d.combine(averageOf(first), averageOf(second, third))

        assertEquals(expected.count, actual.count)
        assertEquals(expected.averageX, actual.averageX, 1e-12)
        assertEquals(expected.averageY, actual.averageY, 1e-12)
        assertEquals(expected.averageZ, actual.averageZ, 1e-12)
    }

    @Test
    fun emptyAveragesCanBeCombined() {
        assertEquals(0, Average.combine(Average(), Average()).count)
        assertEquals(0.0, Average.combine(Average(), Average()).value)
        assertEquals(0, Average3d.combine(Average3d(), Average3d()).count)
        assertEquals(2.5, Average.combine(Average(), averageOf(2.0, 3.0)).value, 1e-12)
    }
}
