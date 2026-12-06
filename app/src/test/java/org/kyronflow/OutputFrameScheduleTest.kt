package org.kyronflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class OutputFrameScheduleTest {

    @Test
    fun createsExpectedFrameCountForIntegerFrameRate() {
        val schedule = OutputFrameSchedule.create(
            durationUs = 2_000_000L,
            frameRateNumerator = 30
        )

        assertEquals(60L, schedule.frameCount)
        assertEquals(0L, schedule.presentationTimeUs(0L))
        assertEquals(33_333L, schedule.presentationTimeUs(1L))
        assertEquals(1_966_666L, schedule.presentationTimeUs(59L))
    }

    @Test
    fun usesRationalTimestampsWithoutCumulativeRoundingDrift() {
        val schedule = OutputFrameSchedule.create(
            durationUs = 2_000_000L,
            frameRateNumerator = 30_000,
            frameRateDenominator = 1_001
        )

        assertEquals(60L, schedule.frameCount)
        assertEquals(33_366L, schedule.presentationTimeUs(1L))
        assertEquals(66_733L, schedule.presentationTimeUs(2L))
        assertEquals(967_633L, schedule.presentationTimeUs(29L))
    }

    @Test
    fun roundsUpFrameCountWhenDurationEndsBetweenOutputFrames() {
        val schedule = OutputFrameSchedule.create(
            durationUs = 1_000_001L,
            frameRateNumerator = 24
        )

        assertEquals(25L, schedule.frameCount)
        assertEquals(1_000_000L, schedule.presentationTimeUs(24L))
    }

    @Test
    fun emptyClipProducesNoOutputFrames() {
        val schedule = OutputFrameSchedule.create(
            durationUs = 0L,
            frameRateNumerator = 60
        )

        assertEquals(0L, schedule.frameCount)
        assertThrows(IllegalArgumentException::class.java) {
            schedule.presentationTimeUs(0L)
        }
    }

    @Test
    fun rejectsFrameIndicesOutsideTheSchedule() {
        val schedule = OutputFrameSchedule.create(1_000_000L, 30)

        assertThrows(IllegalArgumentException::class.java) {
            schedule.presentationTimeUs(-1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            schedule.presentationTimeUs(schedule.frameCount)
        }
    }

    @Test
    fun rejectsInvalidDurationAndFrameRates() {
        assertThrows(IllegalArgumentException::class.java) {
            OutputFrameSchedule.create(-1L, 30)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OutputFrameSchedule.create(1_000_000L, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OutputFrameSchedule.create(1_000_000L, 60, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OutputFrameSchedule.create(1_000_000L, 241)
        }
    }

    @Test
    fun mapsOutputFramesToVariableFrameRateSourcePairs() {
        val schedule = OutputFrameSchedule.create(
            durationUs = 200_000L,
            frameRateNumerator = 30
        )

        val pair = schedule.sourcePairForFrame(
            frameIndex = 2L,
            sourcePresentationTimesUs = listOf(0L, 40_000L, 100_000L, 160_000L)
        )

        assertEquals(40_000L, pair?.firstTimeUs)
        assertEquals(100_000L, pair?.secondTimeUs)
        assertEquals(1f / 3f, pair?.interpolationFraction ?: -1f, 0.0001f)
    }

    @Test
    fun sourcePairIsUnavailableWhenFewerThanTwoSourceFramesExist() {
        val schedule = OutputFrameSchedule.create(100_000L, 30)

        assertNull(schedule.sourcePairForFrame(0L, emptyList()))
        assertNull(schedule.sourcePairForFrame(0L, listOf(0L)))
    }
}
