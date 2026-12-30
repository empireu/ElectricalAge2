package org.eln2.mc.common.content

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

enum class ScopeCoupling(val translationKey: String) {
    Direct("direct"),
    Alternating("alternating"),
    Ground("ground")
}

enum class ScopeView(val translationKey: String) {
    First("first"),
    Second("second"),
    Both("both"),
    XY("xy")
}

enum class ScopeSlope(val translationKey: String) {
    Rising("rising"),
    Falling("falling")
}

enum class ScopeTriggerMode(val translationKey: String) {
    Auto("auto"),
    Normal("normal")
}

data class ScopeChannelSettings(
    val scale: Int,
    val position: Int,
    val coupling: ScopeCoupling = ScopeCoupling.Direct
) {
    val voltsPerDivision get() = ScopeSettings.VOLTS_PER_DIVISION[scale]
    val offset get() = position * ScopeSettings.POSITION_STEP

    fun sanitized() = copy(
        scale = scale.coerceIn(ScopeSettings.VOLTS_PER_DIVISION.indices),
        position = position.coerceIn(-ScopeSettings.MAX_POSITION, ScopeSettings.MAX_POSITION)
    )
}

data class ScopeSettings(
    val first: ScopeChannelSettings = ScopeChannelSettings(scale = 7, position = -4),
    val second: ScopeChannelSettings = ScopeChannelSettings(scale = 7, position = -16),
    val view: ScopeView = ScopeView.Both,
    val timeBase: Int = 3,
    val brightness: Int = 7,
    val triggerLevel: Int = 6,
    val isTriggeredBySecond: Boolean = false,
    val slope: ScopeSlope = ScopeSlope.Rising,
    val triggerMode: ScopeTriggerMode = ScopeTriggerMode.Auto
) {
    val secondsPerDivision get() = SECONDS_PER_DIVISION[timeBase]
    val sweepDuration get() = secondsPerDivision * HORIZONTAL_DIVISIONS
    val level get() = triggerLevel * POSITION_STEP
    val triggerChannel get() = if (isTriggeredBySecond) {
        second
    }
    else {
        first
    }

    val triggerPotential get() = (level - triggerChannel.offset) * triggerChannel.voltsPerDivision

    val persistence get() = if (view == ScopeView.XY) {
        XY_PERSISTENCE
    }
    else {
        max(MIN_PERSISTENCE, PERSISTENT_SWEEPS * sweepDuration)
    }

    val curveSteps get() = if (view == ScopeView.XY) {
        MAX_CURVE_STEPS
    }
    else {
        ceil(SAMPLE_INTERVAL / secondsPerDivision / CURVE_STEP).toInt().coerceIn(1, MAX_CURVE_STEPS)
    }

    fun sanitized() = copy(
        first = first.sanitized(),
        second = second.sanitized(),
        timeBase = timeBase.coerceIn(SECONDS_PER_DIVISION.indices),
        brightness = brightness.coerceIn(1, MAX_BRIGHTNESS),
        triggerLevel = triggerLevel.coerceIn(-MAX_POSITION, MAX_POSITION)
    )

    fun pack() = byteArrayOf(
        first.scale.toByte(), first.position.toByte(), first.coupling.ordinal.toByte(),
        second.scale.toByte(), second.position.toByte(), second.coupling.ordinal.toByte(),
        view.ordinal.toByte(),
        timeBase.toByte(),
        brightness.toByte(),
        triggerLevel.toByte(),
        if (isTriggeredBySecond) {
            1
        }
        else {
            0
        },
        slope.ordinal.toByte(),
        triggerMode.ordinal.toByte()
    )

    companion object {
        const val HORIZONTAL_DIVISIONS = 10
        const val VERTICAL_DIVISIONS = 8
        const val POSITION_STEP = 0.25
        const val MAX_POSITION = 16
        const val MAX_BRIGHTNESS = 10
        const val PACKED_SIZE = 13

        val VOLTS_PER_DIVISION = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0)
        val SECONDS_PER_DIVISION = listOf(0.02, 0.05, 0.1, 0.2, 0.5, 1.0)

        private const val XY_PERSISTENCE = 2.0
        private const val MIN_PERSISTENCE = 0.5
        private const val PERSISTENT_SWEEPS = 2.5
        private const val SAMPLE_INTERVAL = 0.01
        private const val CURVE_STEP = 0.025
        private const val MAX_CURVE_STEPS = 8

        fun unpack(bytes: ByteArray): ScopeSettings? {
            if (bytes.size != PACKED_SIZE) {
                return null
            }

            fun number(index: Int) = bytes[index].toInt()
            fun <T> choice(values: List<T>, index: Int) = values[number(index).coerceIn(values.indices)]
            fun channel(index: Int) = ScopeChannelSettings(
                number(index), number(index + 1), choice(ScopeCoupling.entries, index + 2)
            )

            return ScopeSettings(
                channel(0), channel(3),
                choice(ScopeView.entries, 6),
                number(7), number(8), number(9),
                number(10) != 0,
                choice(ScopeSlope.entries, 11),
                choice(ScopeTriggerMode.entries, 12)
            ).sanitized()
        }
    }
}

data class ScopeSample(val time: Double, val first: Double, val second: Double)

class ScopePoint(val time: Double, val sweep: Int, val x: Double, val y: Double, val isConnected: Boolean)

class ScopeTrace {
    private val points = ArrayDeque<ScopePoint>()

    var firstIndex = 0L
        private set

    val size get() = points.size
    val endIndex get() = firstIndex + points.size

    operator fun get(index: Long) = points[(index - firstIndex).toInt()]

    fun add(time: Double, sweep: Int, x: Double, y: Double) {
        if (points.size == CAPACITY) {
            removeFirst()
        }

        points.addLast(ScopePoint(time, sweep, x, y, points.lastOrNull()?.sweep == sweep))
    }

    fun dropInvisible(oldestTime: Double) {
        val latest = points.lastOrNull() ?: return

        while (points.isNotEmpty()) {
            val first = points.first()
            val isWiped = first.sweep < latest.sweep - 1 || first.sweep < latest.sweep && first.x <= latest.x

            if (first.time >= oldestTime && !isWiped) {
                return
            }

            removeFirst()
        }
    }

    fun clear() {
        firstIndex = endIndex
        points.clear()
    }

    private fun removeFirst() {
        points.removeFirst()
        firstIndex++
    }

    companion object {
        const val CAPACITY = 2048
    }
}

class ScopeBeam {
    private val history = ArrayDeque<ScopeSample>()
    private val averages = doubleArrayOf(Double.NaN, Double.NaN)
    private var previous: ScopeSample? = null
    private var previousDivisions = doubleArrayOf(0.0, 0.0)
    private var sweep = 0
    private var sweepStart = Double.NaN
    private var lastTrigger = Double.NEGATIVE_INFINITY

    var settings = ScopeSettings()
        set(value) {
            val needsNewTrace = value.copy(brightness = field.brightness) != field

            field = value

            if (needsNewTrace) {
                forgetTrace()
                history.forEach(::draw)
            }
        }

    val traces = List(CHANNEL_COUNT) { ScopeTrace() }

    val isSweeping get() = !sweepStart.isNaN()

    fun clear() {
        history.clear()
        forgetTrace()
    }

    private fun forgetTrace() {
        traces.forEach { it.clear() }
        averages.fill(Double.NaN)
        previous = null
        sweepStart = Double.NaN
        lastTrigger = Double.NEGATIVE_INFINITY
    }

    fun accept(sample: ScopeSample) {
        history.addLast(sample)

        if (history.size > MAX_SAMPLES) {
            history.removeFirst()
        }

        draw(sample)
    }

    private fun divisions(index: Int, channel: ScopeChannelSettings, potential: Double, elapsed: Double): Double {
        val average = averages[index].takeIf { !it.isNaN() } ?: potential

        averages[index] = average + (potential - average) * (elapsed / COUPLING_TIME).coerceIn(0.0, 1.0)

        val visible = when (channel.coupling) {
            ScopeCoupling.Direct -> potential
            ScopeCoupling.Alternating -> potential - averages[index]
            ScopeCoupling.Ground -> 0.0
        }

        return visible / channel.voltsPerDivision + channel.offset
    }

    private fun draw(sample: ScopeSample) {
        val before = previous
        val elapsed = sample.time - (before?.time ?: sample.time)

        val divisions = doubleArrayOf(
            divisions(0, settings.first, sample.first, elapsed),
            divisions(1, settings.second, sample.second, elapsed)
        )

        if (settings.view == ScopeView.XY) {
            val x = ScopeSettings.HORIZONTAL_DIVISIONS / 2.0 + divisions[0]

            traces[0].add(sample.time, sweep, x, divisions[1])
        }
        else {
            drawSweep(sample, before, divisions)
        }

        previous = sample
        previousDivisions = divisions
        traces.forEach { it.dropInvisible(sample.time - settings.persistence) }
    }

    private fun drawSweep(sample: ScopeSample, before: ScopeSample?, divisions: DoubleArray) {
        val crossing = before?.let { findCrossing(it.time, sample.time, divisions) }

        if (crossing != null) {
            lastTrigger = crossing
        }

        if (isSweeping && sample.time - sweepStart > settings.sweepDuration) {
            addPoints(sample.time, divisions)
            sweepStart = Double.NaN
        }

        if (!isSweeping) {
            val isWaiting = settings.triggerMode == ScopeTriggerMode.Normal ||
                sample.time - lastTrigger < TRIGGER_PATIENCE

            if (crossing != null) {
                sweepStart = crossing
            }
            else if (!isWaiting) {
                sweepStart = before?.time ?: sample.time
            }
            else {
                return
            }

            sweep++

            if (before != null) {
                addPoints(before.time, previousDivisions)
            }
        }

        addPoints(sample.time, divisions)
    }

    private fun findCrossing(startTime: Double, endTime: Double, divisions: DoubleArray): Double? {
        val source = if (settings.isTriggeredBySecond) {
            1
        }
        else {
            0
        }

        val start = previousDivisions[source] - settings.level
        val end = divisions[source] - settings.level

        val isCrossing = when (settings.slope) {
            ScopeSlope.Rising -> start < 0.0 && end >= 0.0
            ScopeSlope.Falling -> start > 0.0 && end <= 0.0
        }

        if (!isCrossing) {
            return null
        }

        return startTime + (endTime - startTime) * start / (start - end)
    }

    private fun addPoints(time: Double, divisions: DoubleArray) {
        val x = (time - sweepStart) / settings.secondsPerDivision

        if (settings.view != ScopeView.Second) {
            traces[0].add(time, sweep, x, divisions[0])
        }

        if (settings.view != ScopeView.First) {
            traces[1].add(time, sweep, x, divisions[1])
        }
    }

    companion object {
        const val CHANNEL_COUNT = 2
        const val MAX_SAMPLES = 1200
        private const val COUPLING_TIME = 1.0
        private const val TRIGGER_PATIENCE = 2.0
    }
}

class ScopePlayback(private val beam: ScopeBeam) {
    private val waiting = ArrayDeque<ScopeSample>()
    private var newest = Double.NaN

    var time = Double.NaN
        private set

    fun enqueue(sample: ScopeSample) {
        if (sample.time <= newest) {
            waiting.clear()
            beam.clear()
            time = Double.NaN
        }

        newest = sample.time
        waiting.addLast(sample)

        if (waiting.size > ScopeBeam.MAX_SAMPLES) {
            waiting.removeFirst()
        }
    }

    fun advance(elapsed: Double) {
        if (newest.isNaN()) {
            return
        }

        val error = newest - DELAY - time

        time = if (time.isNaN() || abs(error) > MAX_ERROR) {
            newest - DELAY
        }
        else {
            (time + elapsed * (1.0 + (error * CATCH_UP).coerceIn(-MAX_CATCH_UP, MAX_CATCH_UP))).coerceAtMost(newest)
        }

        while (waiting.isNotEmpty() && waiting.first().time <= time) {
            beam.accept(waiting.removeFirst())
        }
    }

    companion object {
        private const val DELAY = 0.15
        private const val MAX_ERROR = 0.75
        private const val CATCH_UP = 2.0
        private const val MAX_CATCH_UP = 0.2
    }
}
