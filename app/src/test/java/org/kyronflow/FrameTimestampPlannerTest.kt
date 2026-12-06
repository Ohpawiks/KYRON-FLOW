package org.kyronflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameTimestampPlannerTest {

    @Test
    fun selectsSurroundingFramesForVariableFrameRateTimestamps() {
        val pair = FrameTimestampPlanner.selectPair(
            presentationTimesUs = listOf(0L, 33_000L, 91_000L, 124_000L),
            requestedTimeUs = 70_000L
        )

        assertEquals(33_000L, pair?.firstTimeUs)
        assertEquals(91_000L, pair?.secondTimeUs)
        assertEquals(37f / 58f, pair?.interpolationFraction ?: -1f, 0.0001f)
    }

    @Test
    fun sortsDecodeOrderTimestampsBeforeSelectingPresentationPair() {
        val pair = FrameTimestampPlanner.selectPair(
            presentationTimesUs = listOf(0L, 66_000L, 33_000L, 99_000L),
            requestedTimeUs = 50_000L
        )

        assertEquals(33_000L, pair?.firstTimeUs)
        assertEquals(66_000L, pair?.secondTimeUs)
    }

    @Test
    fun clampsRequestsBeforeAndAfterAvailableFrames() {
        val before = FrameTimestampPlanner.selectPair(listOf(10L, 40L, 80L), 0L)
        val after = FrameTimestampPlanner.selectPair(listOf(10L, 40L, 80L), 100L)

        assertEquals(10L, before?.firstTimeUs)
        assertEquals(0f, before?.interpolationFraction ?: -1f)
        assertEquals(40L, after?.firstTimeUs)
        assertEquals(80L, after?.secondTimeUs)
        assertEquals(1f, after?.interpolationFraction ?: -1f)
    }

    @Test
    fun exactTimestampUsesThatFrameAsTheFirstEndpointWhenPossible() {
        val pair = FrameTimestampPlanner.selectPair(listOf(0L, 40L, 90L), 40L)

        assertEquals(40L, pair?.firstTimeUs)
        assertEquals(90L, pair?.secondTimeUs)
        assertEquals(0f, pair?.interpolationFraction ?: -1f)
    }

    @Test
    fun ignoresNegativeAndDuplicateTimestamps() {
        val pair = FrameTimestampPlanner.selectPair(
            presentationTimesUs = listOf(-1L, 0L, 0L, 50L, 50L, 100L),
            requestedTimeUs = 25L
        )

        assertEquals(0L, pair?.firstTimeUs)
        assertEquals(50L, pair?.secondTimeUs)
    }

    @Test
    fun requiresAtLeastTwoDistinctNonnegativeTimestamps() {
        assertNull(FrameTimestampPlanner.selectPair(emptyList(), 10L))
        assertNull(FrameTimestampPlanner.selectPair(listOf(10L), 10L))
        assertNull(FrameTimestampPlanner.selectPair(listOf(-2L, 10L, 10L), 10L))
    }
}
