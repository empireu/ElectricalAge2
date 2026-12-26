import org.ageseries.libage.utils.PausableClock
import org.ageseries.libage.utils.Stopwatch
import org.eln2.mc.common.cells.foundation.KineticInterpolatorClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.function.LongSupplier
import kotlin.math.exp

class KineticInterpolatorTests {
    private class ManualClock : LongSupplier {
        var nanoseconds = 0L

        fun advance(seconds: Double) {
            nanoseconds += (seconds * 1e9).toLong()
        }

        override fun getAsLong() = nanoseconds
    }

    private val clock = ManualClock()
    private val interpolator = KineticInterpolatorClient(clock = clock)

    private fun receive(angle: Double, angularVelocity: Double) =
        interpolator.applyServerState(angle, angularVelocity, clock.nanoseconds)

    private fun checkRotation(expected: Double) {
        interpolator.update()
        assertEquals(expected, interpolator.clientRotation.ln(), 1e-6)
    }

    @Test
    fun correctionsAreSmoothed() {
        receive(0.0, 0.0)
        checkRotation(0.0)
        receive(0.3, 0.0)
        checkRotation(0.0)
        clock.advance(1.0)
        checkRotation(0.3 * (1.0 - exp(-1.0)))
        clock.advance(20.0)
        checkRotation(0.3)
    }

    @Test
    fun firstStateAndLargeCorrectionsAreShownAtOnce() {
        interpolator.update()
        receive(0.3, 0.0)
        checkRotation(0.3)
        receive(2.0, 0.0)
        checkRotation(2.0)
    }

    @Test
    fun rotationCountsFromTheArrivalOfTheState() {
        val arrival = clock.nanoseconds

        clock.advance(0.5)
        interpolator.applyServerState(0.2, 1.5, arrival)
        checkRotation(0.95)
    }

    @Test
    fun matchingStatesDoNotDisturbTheRotation() {
        receive(0.0, 2.0)

        for (frame in 1..100) {
            clock.advance(0.004)

            if (frame % 7 == 0) {
                receive(2.0 * clock.nanoseconds * 1e-9, 2.0)
            }

            clock.advance(0.004)
            checkRotation(2.0 * clock.nanoseconds * 1e-9)
        }
    }

    @Test
    fun clockStandsStillWhilePaused() {
        val pausable = PausableClock(clock)
        val stopwatch = Stopwatch(pausable)

        clock.advance(2.0)
        pausable.setPaused(true)
        clock.advance(30.0)
        pausable.setPaused(true)
        assertEquals(2.0, !stopwatch.sample(), 1e-6)

        clock.advance(30.0)
        assertEquals(0.0, !stopwatch.sample(), 1e-6)

        pausable.setPaused(false)
        clock.advance(1.0)
        assertEquals(1.0, !stopwatch.sample(), 1e-6)
        assertEquals(3.0, !stopwatch.total, 1e-6)
    }
}
