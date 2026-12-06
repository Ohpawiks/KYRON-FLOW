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
     * Returns the nominal frame boundary pair surrounding the requested time.
     * The request is clamped to the clip when duration is known. This is a CFR
     * preview estimate, not a replacement for actual presentation timestamps.
     */
    fun framePair(
        requestedTimeMs: Long,
        durationMs: Long?,
        intervalMs: Long
    ): Pair<Long, Long> {
        require(intervalMs in 1L..1_000L) {
            "Frame interval must be between 1 and 1000 ms"
        }

        val latestSafeTime = Long.MAX_VALUE / 1_000L - intervalMs
        val requested = requestedTimeMs.coerceIn(0L, latestSafeTime)
        val duration = durationMs?.takeIf { it >= 0L }
        val clampedRequest = duration?.let { requested.coerceAtMost(it) } ?: requested

        if (duration != null && duration <= intervalMs) {
            return 0L to duration
        }

        var first = (clampedRequest / intervalMs) * intervalMs
        if (duration != null && first >= duration) {
            first = (duration - intervalMs).coerceAtLeast(0L)
        }
        val second = if (duration != null) {
            (first + intervalMs).coerceAtMost(duration)
        } else {
            first + intervalMs
        }
        return first to second
    }

    /** Returns where the requested time falls between a selected frame pair. */
    fun interpolationFraction(
        requestedTimeMs: Long,
        firstFrameTimeMs: Long,
        secondFrameTimeMs: Long
    ): Float {
        if (secondFrameTimeMs <= firstFrameTimeMs) return 0f
        return ((requestedTimeMs - firstFrameTimeMs).toDouble() /
            (secondFrameTimeMs - firstFrameTimeMs).toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
    }
}
