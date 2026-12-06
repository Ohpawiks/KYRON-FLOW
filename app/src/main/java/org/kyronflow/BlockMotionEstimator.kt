package org.kyronflow

import kotlin.math.abs

/**
 * Estimates coarse, integer-pixel motion between two same-sized ARGB frames.
 *
 * This is a deliberately small, CPU-only block-matching baseline:
 * - each block in the first frame searches a bounded window in the second;
 * - matching uses sum of absolute luminance differences (SAD);
 * - vectors point from a block's source position to its best matching position.
 *
 * It is not dense optical flow, sub-pixel motion estimation, or occlusion handling.
 * It provides a testable motion-estimation stage for the later frame-warping pipeline.
 */
internal object BlockMotionEstimator {

    data class MotionVector(
        val blockX: Int,
        val blockY: Int,
        val dx: Int,
        val dy: Int,
        val meanAbsoluteError: Float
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
        require(first.size == width * height && second.size == width * height) {
            "Each frame must contain width × height pixels"
        }
        require(blockSize > 0) { "Block size must be positive" }
        require(searchRadius >= 0) { "Search radius cannot be negative" }

        val columns = (width + blockSize - 1) / blockSize
        val rows = (height + blockSize - 1) / blockSize
        val vectors = ArrayList<MotionVector>(columns * rows)

        for (blockY in 0 until height step blockSize) {
            for (blockX in 0 until width step blockSize) {
                val blockWidth = minOf(blockSize, width - blockX)
                val blockHeight = minOf(blockSize, height - blockY)
                var bestDx = 0
                var bestDy = 0
                var bestSad = Long.MAX_VALUE

                val minDx = maxOf(-searchRadius, -blockX)
                val maxDx = minOf(searchRadius, width - blockX - blockWidth)
                val minDy = maxOf(-searchRadius, -blockY)
                val maxDy = minOf(searchRadius, height - blockY - blockHeight)

                for (dy in minDy..maxDy) {
                    for (dx in minDx..maxDx) {
                        val sad = calculateSad(
                            first, second, width,
                            blockX, blockY, blockWidth, blockHeight,
                            dx, dy
                        )
                        if (sad < bestSad) {
                            bestSad = sad
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }

                val pixelCount = blockWidth * blockHeight
                vectors += MotionVector(
                    blockX = blockX,
                    blockY = blockY,
                    dx = bestDx,
                    dy = bestDy,
                    meanAbsoluteError = bestSad.toFloat() / pixelCount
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

    private fun calculateSad(
        first: IntArray,
        second: IntArray,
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
                sad += abs(luma(first[firstRow + x]) - luma(second[secondRow + x]))
            }
        }
        return sad
    }

    private fun luma(argb: Int): Int {
        val red = (argb ushr 16) and 0xFF
        val green = (argb ushr 8) and 0xFF
        val blue = argb and 0xFF
        return (77 * red + 150 * green + 29 * blue) shr 8
    }
}
