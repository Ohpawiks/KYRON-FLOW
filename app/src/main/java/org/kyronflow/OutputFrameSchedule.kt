package org.kyronflow

import java.math.BigInteger

/**
 * Deterministic constant-frame-rate output timeline for a future full-clip
 * renderer. Frame timestamps are derived from the frame index and rational
 * frame rate, so fractional rates such as 30000/1001 do not accumulate
 * per-frame rounding drift.
 *
 * This class plans output timestamps only. It does not decode, interpolate,
 * encode, or mux video.
 */
internal class OutputFrameSchedule private constructor(
    val durationUs: Long,
    val frameRateNumerator: Int,
    val frameRateDenominator: Int,
    val frameCount: Long
) {

    /**
     * Returns the presentation timestamp for [frameIndex] in microseconds.
     *
     * Integer division deliberately rounds down to the nearest microsecond.
     * Each timestamp is computed from the absolute frame index rather than by
     * repeatedly adding a rounded frame interval.
     */
    fun presentationTimeUs(frameIndex: Long): Long {
        require(frameIndex in 0 until frameCount) {
            "Output frame index is outside the schedule"
        }

        val numerator = BigInteger.valueOf(frameIndex)
            .multiply(MICROSECONDS_PER_SECOND)
            .multiply(BigInteger.valueOf(frameRateDenominator.toLong()))
        return numerator.divide(BigInteger.valueOf(frameRateNumerator.toLong()))
            .longValueExact()
    }

    /**
     * Finds the source frames needed to synthesize this output frame.
     * Source timestamps are actual presentation timestamps and may be VFR.
     */
    fun sourcePairForFrame(
        frameIndex: Long,
        sourcePresentationTimesUs: List<Long>
    ): FrameTimestampPlanner.Pair? {
        return FrameTimestampPlanner.selectPair(
            presentationTimesUs = sourcePresentationTimesUs,
            requestedTimeUs = presentationTimeUs(frameIndex)
        )
    }

    companion object {
        private val MICROSECONDS_PER_SECOND = BigInteger.valueOf(1_000_000L)

        /**
         * Creates an output schedule for [durationUs] and a rational frame rate.
         *
         * Supported rates are 1 through 240 frames per second. Examples:
         * 30/1 for 30 FPS, 60/1 for 60 FPS, and 30000/1001 for NTSC-style 29.97.
         * A frame is scheduled only when its presentation timestamp is strictly
         * before the clip duration.
         */
        fun create(
            durationUs: Long,
            frameRateNumerator: Int,
            frameRateDenominator: Int = 1
        ): OutputFrameSchedule {
            require(durationUs >= 0L) { "Clip duration cannot be negative" }
            require(frameRateNumerator > 0 && frameRateDenominator > 0) {
                "Frame-rate numerator and denominator must be positive"
            }
            require(
                frameRateNumerator.toLong() >= frameRateDenominator.toLong() &&
                    frameRateNumerator.toLong() <= frameRateDenominator.toLong() * 240L
            ) {
                "Output frame rate must be between 1 and 240 FPS"
            }

            val scaledDuration = BigInteger.valueOf(durationUs)
                .multiply(BigInteger.valueOf(frameRateNumerator.toLong()))
            val frameIntervalScale = MICROSECONDS_PER_SECOND
                .multiply(BigInteger.valueOf(frameRateDenominator.toLong()))
            val division = scaledDuration.divideAndRemainder(frameIntervalScale)
            val count = division[0].add(
                if (division[1] == BigInteger.ZERO) BigInteger.ZERO else BigInteger.ONE
            )

            require(count <= LONG_MAX) { "Output frame count exceeds supported limits" }

            return OutputFrameSchedule(
                durationUs = durationUs,
                frameRateNumerator = frameRateNumerator,
                frameRateDenominator = frameRateDenominator,
                frameCount = count.longValueExact()
            )
        }

        private val LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE)
    }
}
