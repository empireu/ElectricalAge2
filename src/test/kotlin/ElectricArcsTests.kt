import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ElectricArcsTests {
    private fun arc(startTime: Long) = ElectricArc(emptyList(), 0.01, startTime, 2)

    @Test
    fun activeArcsStayTheSameWhileTheyAreDrawn() {
        val arcs = ElectricArcs()

        repeat(3) { arcs.add(arc(0)) }

        var drawnCount = 0

        for (arc in arcs.active) {
            arcs.add(arc(10))
            arcs.removeExpired(10)
            drawnCount++
        }

        assertEquals(3, drawnCount)
        assertEquals(3, arcs.active.size)
        assert(arcs.active.all { it.startTime == 10L })
    }

    @Test
    fun oldestArcsMakeRoomForNewOnes() {
        val arcs = ElectricArcs()

        repeat(40) { arcs.add(arc(it.toLong())) }

        assertEquals(32, arcs.active.size)
        assertEquals(8L, arcs.active.first().startTime)
    }
}
