package org.kyronflow

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFrameTimingTest {

    @Test
    fun convertsCommonFrameRatesToMilliseconds() {
        assertEquals(41L, VideoFrameTiming.intervalMillis(24))
        assertEquals(33L, VideoFrameTiming.intervalMillis(30))
        assertEquals(16L, VideoFrameTiming.intervalMillis(60))
        assertEquals(8L, VideoFrameTiming.intervalMillis(120))
    }

    @Test
    fun usesThirtyFpsFallbackWhenMetadataIsMissingOrInvalid() {
        assertEquals(33L, VideoFrameTiming.intervalMillis(null))
        assertEquals(33L, VideoFrameTiming.intervalMillis(0))
        assertEquals(33L, VideoFrameTiming.intervalMillis(-24))
        assertEquals(33L, VideoFrameTiming.intervalMillis(2_000))
    }

    @Test
    fun neverReturnsZeroInterval() {
        assertEquals(1L, VideoFrameTiming.intervalMillis(1_000))
    }
}
