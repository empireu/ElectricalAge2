package org.eln2.mc

import org.eln2.mc.common.content.HeldUseTracker
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HeldUseTrackerTests {
    @Test
    fun theFirstUseIsANewPress() {
        assertTrue(HeldUseTracker().update(0))
    }

    @Test
    fun usesRepeatedByAHeldButtonAreNotNewPresses() {
        val tracker = HeldUseTracker()

        tracker.update(100)

        for (tick in 104..160 step REPEAT_DELAY) {
            assertFalse(tracker.update(tick)) { "The use in tick $tick counts as a new press" }
        }
    }

    @Test
    fun aUseAfterAPauseIsANewPress() {
        val tracker = HeldUseTracker()

        tracker.update(100)
        tracker.update(104)

        assertTrue(tracker.update(104 + HeldUseTracker.REPEAT_TICKS + 1))
    }

    @Test
    fun aUseAfterRespawningIsANewPress() {
        val tracker = HeldUseTracker()

        tracker.update(5000)

        assertTrue(tracker.update(3))
    }

    companion object {
        private const val REPEAT_DELAY = 4
    }
}
