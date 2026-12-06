package org.kyronflow

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFrameTimingTest {

    @Test
    fun convertsCommonFrameRatesToMilliseconds() {
        assertEquals(42L, VideoFrameTiming.intervalMillis(24))
        assertEquals(33L, VideoFrameTiming.intervalMillis(30))
        assertEquals(17L, VideoFrameTiming.intervalMillis(60))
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
    fun framePairBracketsRequestedTimeOnNominalFrameBoundaries() {
        assertEquals(1_023L to 1_056L, VideoFrameTiming.framePair(1_040L, 10_000L, 33L))
    }

    @Test
    fun framePairClampsAtEndOfKnownDuration() {
        assertEquals(990L to 1_000L, VideoFrameTiming.framePair(990L, 1_000L, 33L))
    }

    @Test
    fun framePairHandlesClipsShorterThanOneInterval() {
        assertEquals(0L to 12L, VideoFrameTiming.framePair(8L, 12L, 33L))
    }

    @Test
    fun framePairClampsNegativeAndOverflowingRequests() {
        assertEquals(0L to 33L, VideoFrameTiming.framePair(-50L, null, 33L))
        val pair = VideoFrameTiming.framePair(Long.MAX_VALUE, null, 33L)
        assertEquals(((Long.MAX_VALUE / 1_000L - 33L) / 33L) * 33L, pair.first)
        assertEquals(pair.first + 33L, pair.second)
    }

    @Test
    fun interpolationFractionTracksRequestedPositionBetweenFrames() {
        assertEquals(
            17f / 33f,
            VideoFrameTiming.interpolationFraction(1_040L, 1_023L, 1_056L),
            0.0001f
        )
        assertEquals(0f, VideoFrameTiming.interpolationFraction(10L, 10L, 20L), 0f)
        assertEquals(1f, VideoFrameTiming.interpolationFraction(30L, 10L, 20L), 0f)
    }

    @Test
    fun interpolationFractionHandlesDegeneratePair() {
        assertEquals(0f, VideoFrameTiming.interpolationFraction(10L, 10L, 10L), 0f)
    }

    @Test
    fun framePairClampsRequestsPastClipDuration() {
        assertEquals(990L to 1_000L, VideoFrameTiming.framePair(5_000L, 1_000L, 33L))
        assertEquals(0L to 0L, VideoFrameTiming.framePair(5_000L, 0L, 33L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun framePairRejectsInvalidIntervals() {
        VideoFrameTiming.framePair(0L, null, 0L)
    }

    @Test
    fun neverReturnsZeroInterval() {
        assertEquals(1L, VideoFrameTiming.intervalMillis(1_000))
    }
}
