package org.kyronflow

import kotlin.math.roundToLong

/**
 * Converts a video's nominal frame rate into a practical interval for preview
 * sampling. This is a nominal CFR estimate; variable-frame-rate clips still
 * require timestamp-driven decoding for exact adjacent-frame selection.
 */
internal object VideoFrameTiming {
    const val FALLBACK_FRAME_RATE = 30

    fun intervalMillis(frameRate: Int?): Long {
        val safeRate = frameRate
            ?.takeIf { it in 1..1_000 }
            ?: FALLBACK_FRAME_RATE
        return (1_000.0 / safeRate).roundToLong().coerceAtLeast(1L)
    }

    /**
     * Returns a safe pair of millisecond timestamps around the requested time.
     * A known duration clamps the pair to the clip; unknown duration uses a
     * bounded timestamp so conversion to microseconds cannot overflow.
     */
    fun framePair(
        requestedTimeMs: Long,
        durationMs: Long?,
        intervalMs: Long
    ): Pair<Long, Long> {
        require(intervalMs in 1L..1_000L) {
            "Frame interval must be between 1 and 1000 ms"
        }

        val latestSafeStart = Long.MAX_VALUE / 1_000L - intervalMs
        val requestedStart = requestedTimeMs.coerceIn(0L, latestSafeStart)
        val knownDuration = durationMs?.takeIf { it > 0L }

        val first = if (knownDuration != null) {
            requestedStart.coerceAtMost((knownDuration - intervalMs).coerceAtLeast(0L))
        } else {
            requestedStart
        }
        val second = if (knownDuration != null) {
            (first + intervalMs).coerceAtMost(knownDuration)
        } else {
            first + intervalMs
        }
        return first to second
    }
}
