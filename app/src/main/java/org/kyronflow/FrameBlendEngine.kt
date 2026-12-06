package org.kyronflow

import kotlin.math.roundToInt

/**
 * Creates a temporal cross-fade between two decoded video frames.
 *
 * This is a baseline frame-blending operation, not motion-compensated optical flow.
 * Moving objects may appear doubled; the optical-flow implementation is a later step.
 */
internal object FrameBlendEngine {
    /**
     * Blends two equally-sized ARGB frames.
     *
     * @param first first frame's ARGB pixels
     * @param second second frame's ARGB pixels
     * @param secondFrameWeight contribution of [second], clamped to 0..1
     */
    fun blendArgb(
        first: IntArray,
        second: IntArray,
        secondFrameWeight: Float
    ): IntArray {
        require(first.size == second.size) {
            "Frames must contain the same number of pixels"
        }

        val weight = secondFrameWeight.coerceIn(0f, 1f)
        val firstWeight = 1f - weight

        return IntArray(first.size) { index ->
            val a = first[index]
            val b = second[index]

            val alpha = channel(a, 24, b, 24, firstWeight, weight)
            val red = channel(a, 16, b, 16, firstWeight, weight)
            val green = channel(a, 8, b, 8, firstWeight, weight)
            val blue = channel(a, 0, b, 0, firstWeight, weight)

            (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }

    private fun channel(
        first: Int,
        shift: Int,
        second: Int,
        secondShift: Int,
        firstWeight: Float,
        secondWeight: Float
    ): Int {
        val firstValue = (first ushr shift) and 0xFF
        val secondValue = (second ushr secondShift) and 0xFF
        return (firstValue * firstWeight + secondValue * secondWeight)
            .roundToInt()
            .coerceIn(0, 255)
    }
}
