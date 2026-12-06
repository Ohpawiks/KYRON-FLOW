package org.kyronflow

/**
 * Selects the two decoded presentation timestamps surrounding a requested
 * output time. The input may arrive in decode order; timestamps are sorted
 * and deduplicated before selection so B-frame reordering cannot invert time.
 *
 * This is a pure planning utility for the future MediaCodec pipeline. It does
 * not decode frames or imply that every source frame has been decoded yet.
 */
internal object FrameTimestampPlanner {

    data class Pair(
        val firstTimeUs: Long,
        val secondTimeUs: Long,
        val interpolationFraction: Float
    )

    fun selectPair(
        presentationTimesUs: List<Long>,
        requestedTimeUs: Long
    ): Pair? {
        val timestamps = presentationTimesUs
            .asSequence()
            .filter { it >= 0L }
            .distinct()
            .sorted()
            .toList()

        if (timestamps.size < 2) return null

        val target = requestedTimeUs.coerceAtLeast(0L)
        if (target <= timestamps.first()) {
            return Pair(timestamps[0], timestamps[1], 0f)
        }
        if (target >= timestamps.last()) {
            val lastIndex = timestamps.lastIndex
            return Pair(timestamps[lastIndex - 1], timestamps[lastIndex], 1f)
        }

        var low = 0
        var high = timestamps.lastIndex
        while (low + 1 < high) {
            val middle = (low + high) ushr 1
            if (timestamps[middle] <= target) {
                low = middle
            } else {
                high = middle
            }
        }

        val first = timestamps[low]
        val second = timestamps[high]
        val fraction = ((target - first).toDouble() / (second - first).toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
        return Pair(first, second, fraction)
    }
}
