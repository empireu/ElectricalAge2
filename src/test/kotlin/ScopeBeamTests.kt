import org.eln2.mc.common.content.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ScopeBeamTests {
    private class Segment(val startX: Double, val startY: Double, val endX: Double, val endY: Double, val age: Double)

    private val dt = 0.01
    private val channel = ScopeChannelSettings(scale = 7, position = 0)
    private val settings = ScopeSettings(
        first = channel, second = channel, view = ScopeView.First, timeBase = 0, triggerLevel = 4
    )

    private fun ScopeBeam.run(
        duration: Double,
        second: (Double) -> Double = { 0.0 },
        first: (Double) -> Double
    ): Double {
        val count = (duration / dt).toInt()

        for (index in 1..count) {
            accept(ScopeSample(index * dt, first(index * dt), second(index * dt)))
        }

        return count * dt
    }

    private fun ScopeTrace.points() = (firstIndex until endIndex).map { get(it) }

    private fun ScopeBeam.segments(time: Double) = traces.flatMap { trace ->
        trace.points().zipWithNext()
            .filter { (_, end) -> end.isConnected }
            .map { (start, end) -> Segment(start.x, start.y, end.x, end.y, time - end.time) }
    }

    @Test
    fun repeatingSignalStandsStill() {
        val beam = ScopeBeam().also { it.settings = settings }
        val frequency = 3.7
        val time = beam.run(5.0) { 40.0 * sin(2.0 * PI * frequency * it) }
        val segments = beam.segments(time).filter { it.startX in 0.0..10.0 }

        assertTrue(segments.size >= 18) { "Only ${segments.size} segments" }

        val phase = kotlin.math.asin(0.5)

        segments.forEach {
            val expected = 2.0 * sin(2.0 * PI * frequency * it.startX * 0.02 + phase)

            assertEquals(expected, it.startY, 0.12, "Height at ${it.startX}")
        }
    }

    @Test
    fun fallingSlopeStartsOnTheWayDown() {
        val beam = ScopeBeam().also { it.settings = settings.copy(slope = ScopeSlope.Falling) }
        val time = beam.run(5.0) { 40.0 * sin(2.0 * PI * 2.0 * it) }
        val start = beam.segments(time).first { it.startX in 0.0..0.3 }

        assertTrue(start.endY < start.startY)
    }

    @Test
    fun steadySignalIsOnlyDrawnInAutoMode() {
        val automatic = ScopeBeam().also { it.settings = settings }
        val normal = ScopeBeam().also { it.settings = settings.copy(triggerMode = ScopeTriggerMode.Normal) }

        val segments = automatic.segments(automatic.run(3.0) { 50.0 })

        assertTrue(segments.isNotEmpty())
        segments.forEach { assertEquals(2.5, it.startY, 1e-9) }
        assertTrue(normal.segments(normal.run(3.0) { 50.0 }).isEmpty())
    }

    @Test
    fun alternatingCouplingTakesTheAverageAway() {
        val beam = ScopeBeam()

        beam.settings = settings.copy(first = ScopeChannelSettings(scale = 3, position = 0, ScopeCoupling.Alternating))

        val time = beam.run(10.0) { 80.0 + sin(2.0 * PI * 5.0 * it) }
        val heights = beam.segments(time).map { it.startY }

        assertEquals(1.0, heights.max(), 0.1)
        assertEquals(-1.0, heights.min(), 0.1)
    }

    @Test
    fun twoWavesDrawACircle() {
        val beam = ScopeBeam().also { it.settings = settings.copy(view = ScopeView.XY) }
        val time = beam.run(3.0, second = { 40.0 * cos(2.0 * PI * it) }) { 40.0 * sin(2.0 * PI * it) }
        val segments = beam.segments(time)

        assertTrue(segments.isNotEmpty())
        segments.forEach { assertEquals(2.0, hypot(it.startX - 5.0, it.startY), 0.01) }
    }

    @Test
    fun theWholeSweepIsVisibleAtItsEnd() {
        val beam = ScopeBeam().also { it.settings = settings.copy(timeBase = 5) }
        val segments = beam.segments(beam.run(11.9) { 30.0 })

        assertTrue(segments.minOf { it.startX } < 0.1 && segments.maxOf { it.endX } > 9.8)
        assertTrue(segments.maxOf { it.age } < 0.5 * beam.settings.persistence)
    }

    @Test
    fun aNewSweepWipesTheOldTrace() {
        val beam = ScopeBeam().also { it.settings = settings.copy(timeBase = 3) }
        val segments = beam.segments(beam.run(7.0) { if (it < 4.5) 40.0 else 80.0 })
        val columns = segments.groupBy { (it.startX * 10.0).toInt() }

        assertTrue(columns.isNotEmpty())

        columns.values.forEach { column ->
            assertTrue(column.maxOf { it.startY } - column.minOf { it.startY } < 2.5)
        }

        assertEquals(segments.size, segments.distinctBy { it.startX }.size)
    }

    @Test
    fun newSettingsRedrawTheLastSignal() {
        val beam = ScopeBeam().also { it.settings = settings }
        val time = beam.run(3.0) { 40.0 }

        beam.settings = settings.copy(first = channel.copy(scale = 8))
        beam.segments(time).forEach { assertEquals(0.8, it.startY, 1e-9) }
        assertTrue(beam.segments(time).isNotEmpty())
    }

    @Test
    fun indicesOfATraceNeverGoBack() {
        val beam = ScopeBeam().also { it.settings = settings }
        val trace = beam.traces.first()
        var time = beam.run(3.0) { 40.0 * sin(2.0 * PI * it) }
        var end = trace.endIndex

        for (timeBase in listOf(5, 0, 3)) {
            beam.settings = beam.settings.copy(timeBase = timeBase)
            assertTrue(trace.firstIndex >= end && trace.size <= ScopeTrace.CAPACITY)
            end = trace.endIndex

            repeat(1500) {
                time += dt
                beam.accept(ScopeSample(time, 40.0 * sin(2.0 * PI * time), 0.0))
                assertTrue(trace.endIndex >= end && trace.size <= ScopeTrace.CAPACITY)
                end = trace.endIndex
            }
        }
    }

    @Test
    fun settingsSurvivePacking() {
        val changed = ScopeSettings(
            ScopeChannelSettings(2, -9, ScopeCoupling.Alternating), ScopeChannelSettings(8, 16, ScopeCoupling.Ground),
            ScopeView.XY, 5, 10, -16, true, ScopeSlope.Falling, ScopeTriggerMode.Normal
        )

        assertEquals(changed, ScopeSettings.unpack(changed.pack()))
        assertNull(ScopeSettings.unpack(ByteArray(4)))

        val broken = ScopeSettings.unpack(ByteArray(ScopeSettings.PACKED_SIZE) { 127 })!!

        assertEquals(broken.sanitized(), broken)
        assertTrue(broken.voltsPerDivision() > 0.0 && broken.secondsPerDivision > 0.0)
    }

    private fun ScopeSettings.voltsPerDivision() = first.voltsPerDivision

    @Test
    fun playbackIsSmoothAndStopsWithTheSimulation() {
        val beam = ScopeBeam().also { it.settings = settings }
        val playback = ScopePlayback(beam)
        var sent = 0
        var largestStep = 0.0
        var previous = Double.NaN

        for (frame in 0 until 300) {
            if (frame % 3 == 0) {
                repeat(5) { playback.enqueue(ScopeSample(++sent * dt, 40.0, 0.0)) }
            }

            playback.advance(1.0 / 60.0)

            if (frame > 60) {
                largestStep = maxOf(largestStep, abs(playback.time - previous - 1.0 / 60.0))
            }

            previous = playback.time
        }

        assertTrue(largestStep < 0.004) { "The time jumps by $largestStep s" }
        repeat(200) { playback.advance(1.0 / 60.0) }
        assertTrue(playback.time <= sent * dt)

        playback.enqueue(ScopeSample(dt, 1.0, 1.0))
        playback.advance(1.0 / 60.0)
        assertTrue(playback.time < 1.0)
    }
}
