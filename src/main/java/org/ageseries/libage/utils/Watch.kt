package org.ageseries.libage.utils

import org.ageseries.libage.data.NANO
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.SECOND
import org.ageseries.libage.data.Time
import java.util.function.LongSupplier
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract
import kotlin.system.measureNanoTime

/**
 * Simple stopwatch using a [clock] that counts nanoseconds, which is [System.nanoTime] by default.
 * */
class Stopwatch(private val clock: LongSupplier = LongSupplier(System::nanoTime)) {
    var initialTimeStamp = clock.asLong
        private set

    var lastSampleTimeStamp = initialTimeStamp
        private set

    /**
     * Samples the elapsed time and resets the [lastSampleTimeStamp]. This does not affect [initialTimeStamp] and [total].
     * @return The time elapsed since the last call to [sample].
     * */
    fun sample(): Quantity<Time> {
        val current = clock.asLong
        val elapsedNanoseconds = current - lastSampleTimeStamp
        lastSampleTimeStamp = current

        return Quantity(elapsedNanoseconds.toDouble(), NANO * SECOND)
    }

    fun resetTotal() {
        initialTimeStamp = clock.asLong
    }

    /**
     * Gets the time elapsed since the last call to [resetTotal].
     * */
    val total get() = Quantity((clock.asLong - initialTimeStamp).toDouble(), NANO * SECOND)
}

class PausableClock(private val source: LongSupplier) : LongSupplier {
    private class State(val isPaused: Boolean, val time: Long, val sourceTime: Long) {
        fun timeAt(sourceTime: Long) = if (isPaused) {
            time
        }
        else {
            time + (sourceTime - this.sourceTime)
        }
    }

    @Volatile
    private var state = State(false, 0L, source.asLong)

    fun setPaused(isPaused: Boolean) {
        val state = state

        if (state.isPaused == isPaused) {
            return
        }

        val sourceTime = source.asLong

        this.state = State(isPaused, state.timeAt(sourceTime), sourceTime)
    }

    override fun getAsLong() = state.timeAt(source.asLong)
}

/**
 * Measures the time spend executing [block] using [System.nanoTime].
 * */
@OptIn(ExperimentalContracts::class)
inline fun measureDuration(block: () -> Unit) : Quantity<Time> {
    contract {
        callsInPlace(block, InvocationKind.EXACTLY_ONCE)
    }

    val result = measureNanoTime(block)

    return Quantity(result.toDouble(), NANO * SECOND)
}
