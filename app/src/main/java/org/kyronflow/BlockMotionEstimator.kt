package org.kyronflow

import kotlin.math.abs

/**
 * Estimates coarse, integer-pixel motion between two same-sized ARGB frames.
 *
 * Each source block searches a bounded window in the second frame. Matching uses
 * sum of absolute luminance differences (SAD). Vectors point from the block's
 * source position toward its best match in the second frame.
 *
 * This CPU baseline is not dense optical flow, sub-pixel estimation, or occlusion
 * handling. Callers should consider estimating motion on reduced-resolution frames
 * for long or high-resolution clips.
 */
internal object BlockMotionEstimator {

    data class MotionVector(
        val blockX: Int,
        val blockY: Int,
        val dx: Int,
        val dy: Int,
        val meanAbsoluteError: Float,
        /** Reliability in 0..1 from match uniqueness and photometric fit. */
        val confidence: Float = 1f
    )

    data class MotionField(
        val frameWidth: Int,
        val frameHeight: Int,
        val blockSize: Int,
        val columns: Int,
        val rows: Int,
        val vectors: List<MotionVector>
    )

    fun estimate(
        first: IntArray,
        second: IntArray,
        width: Int,
        height: Int,
        blockSize: Int = 8,
        searchRadius: Int = 4
    ): MotionField {
        require(width > 0 && height > 0) { "Frame dimensions must be positive" }
        val pixelCount = width.toLong() * height.toLong()
        require(pixelCount <= Int.MAX_VALUE &&
            first.size.toLong() == pixelCount &&
            second.size.toLong() == pixelCount
        ) {
            "Each frame must contain width × height pixels"
        }
        require(blockSize > 0) { "Block size must be positive" }
        require(searchRadius >= 0) { "Search radius cannot be negative" }

        // Convert once: SAD searches revisit the same pixels many times.
        // Byte luma keeps the temporary working set smaller than two IntArrays.
        val firstLuma = toLuma(first)
        val secondLuma = toLuma(second)

        val columns = ceilDiv(width, blockSize)
        val rows = ceilDiv(height, blockSize)
        val vectors = ArrayList<MotionVector>(columns * rows)

        for (blockY in 0 until height step blockSize) {
            for (blockX in 0 until width step blockSize) {
                val blockWidth = minOf(blockSize, width - blockX)
                val blockHeight = minOf(blockSize, height - blockY)
                var bestDx = 0
                var bestDy = 0
                var bestSad = Long.MAX_VALUE
                var secondBestSad = Long.MAX_VALUE
                var bestMotionDistance = Long.MAX_VALUE

                val minDx = maxOf(-searchRadius, -blockX)
                val maxDx = minOf(searchRadius, width - blockX - blockWidth)
                val minDy = maxOf(-searchRadius, -blockY)
                val maxDy = minOf(searchRadius, height - blockY - blockHeight)

                for (dy in minDy..maxDy) {
                    for (dx in minDx..maxDx) {
                        val sad = calculateSad(
                            firstLuma, secondLuma, width,
                            blockX, blockY, blockWidth, blockHeight,
                            dx, dy
                        )
                        val motionDistance = dx.toLong() * dx + dy.toLong() * dy
                        if (sad < bestSad) {
                            secondBestSad = bestSad
                            bestSad = sad
                            bestMotionDistance = motionDistance
                            bestDx = dx
                            bestDy = dy
                        } else {
                            // Retain a second-best score even on ties. Equal
                            // candidates mean the block has ambiguous texture.
                            if (sad < secondBestSad) {
                                secondBestSad = sad
                            }
                            if (sad == bestSad && motionDistance < bestMotionDistance) {
                                bestMotionDistance = motionDistance
                                bestDx = dx
                                bestDy = dy
                            }
                        }
                    }
                }

                val pixelCountInBlock = blockWidth * blockHeight
                val meanError = bestSad.toFloat() / pixelCountInBlock
                val uniqueness = if (secondBestSad == Long.MAX_VALUE) {
                    1f
                } else {
                    ((secondBestSad - bestSad).toFloat() /
                        secondBestSad.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                }
                val photometricQuality = (1f - meanError / 255f).coerceIn(0f, 1f)
                vectors += MotionVector(
                    blockX = blockX,
                    blockY = blockY,
                    dx = bestDx,
                    dy = bestDy,
                    meanAbsoluteError = meanError,
                    confidence = uniqueness * photometricQuality
                )
            }
        }

        return MotionField(
            frameWidth = width,
            frameHeight = height,
            blockSize = blockSize,
            columns = columns,
            rows = rows,
            vectors = vectors
        )
    }

    private fun toLuma(frame: IntArray): ByteArray =
        ByteArray(frame.size) { index ->
            val pixel = frame[index]
            val red = (pixel ushr 16) and 0xFF
            val green = (pixel ushr 8) and 0xFF
            val blue = pixel and 0xFF
            ((77 * red + 150 * green + 29 * blue) shr 8).toByte()
        }

    private fun calculateSad(
        first: ByteArray,
        second: ByteArray,
        stride: Int,
        blockX: Int,
        blockY: Int,
        blockWidth: Int,
        blockHeight: Int,
        dx: Int,
        dy: Int
    ): Long {
        var sad = 0L
        for (y in 0 until blockHeight) {
            val firstRow = (blockY + y) * stride + blockX
            val secondRow = (blockY + dy + y) * stride + blockX + dx
            for (x in 0 until blockWidth) {
                val firstValue = first[firstRow + x].toInt() and 0xFF
                val secondValue = second[secondRow + x].toInt() and 0xFF
                sad += abs(firstValue - secondValue)
            }
        }
        return sad
    }

    private fun ceilDiv(value: Int, divisor: Int): Int =
        (value - 1) / divisor + 1
}
