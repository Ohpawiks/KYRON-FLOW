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
}
