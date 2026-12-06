package org.kyronflow

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationFormatterTest {
    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("1:05", formatDuration(65_000L))
    }

    @Test
    fun formatsHoursMinutesAndSeconds() {
        assertEquals("1:01:01", formatDuration(3_661_000L))
    }

    @Test
    fun clampsNegativeDurationsToZero() {
        assertEquals("0:00", formatDuration(-5_000L))
    }

    @Test
    fun clampsSeekPositionsToClipBoundaries() {
        assertEquals(0L, clampSeekPosition(-500L, 10_000L))
        assertEquals(10_000L, clampSeekPosition(12_000L, 10_000L))
        assertEquals(0L, clampSeekPosition(500L, 0L))
    }

    @Test
    fun preservesSeekPositionsInsideClip() {
        assertEquals(4_500L, clampSeekPosition(4_500L, 10_000L))
    }
}
