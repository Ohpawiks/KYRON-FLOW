package org.kyronflow

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Estimates block motion between two same-sized ARGB frames.
 *
 * Each source block searches a bounded integer-pixel window using sum of absolute
 * luminance differences (SAD), then fits a small parabola around the best match
 * to estimate a fractional-pixel offset. Vectors point from the source block toward
 * its best match in the second frame.
 *
 * This CPU baseline is not dense optical flow or a complete occlusion model.
 * Callers should estimate motion on reduced-resolution frames for long or
 * high-resolution clips.
 */
internal object BlockMotionEstimator {

    data class MotionVector(
        val blockX: Int,
        val blockY: Int,
        val dx: Int,
        val dy: Int,
        val meanAbsoluteError: Float,
        /** Reliability in 0..1 from match uniqueness, photometric fit, and consistency. */
        val confidence: Float = 1f,
        /** Fractional-pixel horizontal displacement after local SAD curve fitting. */
        val refinedDx: Float = dx.toFloat(),
        /** Fractional-pixel vertical displacement after local SAD curve fitting. */
        val refinedDy: Float = dy.toFloat()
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

                // Refine each axis independently with a parabolic fit to the
                // SAD costs immediately around the integer best match. The
                // offset is bounded to half a pixel so it cannot jump to a
                // neighbouring integer candidate.
                val refinedDx = if (bestDx > minDx && bestDx < maxDx) {
                    val minus = calculateSad(
                        firstLuma, secondLuma, width,
                        blockX, blockY, blockWidth, blockHeight,
                        bestDx - 1, bestDy
                    )
                    val plus = calculateSad(
                        firstLuma, secondLuma, width,
                        blockX, blockY, blockWidth, blockHeight,
                        bestDx + 1, bestDy
                    )
                    bestDx + parabolicOffset(minus, bestSad, plus)
                } else {
                    bestDx.toFloat()
                }
                val refinedDy = if (bestDy > minDy && bestDy < maxDy) {
                    val minus = calculateSad(
                        firstLuma, secondLuma, width,
                        blockX, blockY, blockWidth, blockHeight,
                        bestDx, bestDy - 1
                    )
                    val plus = calculateSad(
                        firstLuma, secondLuma, width,
                        blockX, blockY, blockWidth, blockHeight,
                        bestDx, bestDy + 1
                    )
                    bestDy + parabolicOffset(minus, bestSad, plus)
                } else {
                    bestDy.toFloat()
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
                    confidence = uniqueness * photometricQuality,
                    refinedDx = refinedDx,
                    refinedDy = refinedDy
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


    /**
     * Estimates motion in both directions and reduces confidence where the two
     * fields disagree. A forward vector is trusted only when the reverse field
     * near its destination points approximately back to its source.
     *
     * This is a consistency check, not a complete occlusion model: block matches
     * can still be wrong in repeated textures or when multiple surfaces overlap.
     */
    fun estimateBidirectional(
        first: IntArray,
        second: IntArray,
        width: Int,
        height: Int,
        blockSize: Int = 8,
        searchRadius: Int = 4,
        consistencySigma: Float = 1.5f
    ): MotionField {
        require(consistencySigma.isFinite() && consistencySigma > 0f) {
            "Consistency sigma must be finite and positive"
        }
        val forward = estimate(first, second, width, height, blockSize, searchRadius)
        val backward = estimate(second, first, width, height, blockSize, searchRadius)
        return applyForwardBackwardConsistency(forward, backward, consistencySigma)
    }

    /**
     * Applies a Gaussian penalty to forward vectors whose reverse match does not
     * return close to the original block center.
     *
     * Kept separate from estimation so tests and future decoders can validate or
     * reuse consistency scoring with precomputed motion fields.
     */
    fun applyForwardBackwardConsistency(
        forward: MotionField,
        backward: MotionField,
        consistencySigma: Float = 1.5f
    ): MotionField {
        require(consistencySigma.isFinite() && consistencySigma > 0f) {
            "Consistency sigma must be finite and positive"
        }
        require(
            forward.frameWidth == backward.frameWidth &&
                forward.frameHeight == backward.frameHeight &&
                forward.blockSize == backward.blockSize &&
                forward.columns == backward.columns &&
                forward.rows == backward.rows &&
                forward.vectors.size == backward.vectors.size
        ) {
            "Forward and backward motion fields must have matching geometry"
        }

        val width = forward.frameWidth
        val height = forward.frameHeight
        val blockSize = forward.blockSize
        val sigmaSquaredTwice = 2f * consistencySigma * consistencySigma

        val correctedVectors = forward.vectors.map { vector ->
            val blockCenterX = vector.blockX +
                minOf(blockSize - 1, width - vector.blockX - 1) / 2f
            val blockCenterY = vector.blockY +
                minOf(blockSize - 1, height - vector.blockY - 1) / 2f
            val destinationX = (blockCenterX + vector.refinedDx)
                .roundToInt().coerceIn(0, width - 1)
            val destinationY = (blockCenterY + vector.refinedDy)
                .roundToInt().coerceIn(0, height - 1)

            val reverseColumn = (destinationX / blockSize).coerceIn(0, backward.columns - 1)
            val reverseRow = (destinationY / blockSize).coerceIn(0, backward.rows - 1)
            val reverse = backward.vectors[reverseRow * backward.columns + reverseColumn]

            val residualX = vector.refinedDx + reverse.refinedDx
            val residualY = vector.refinedDy + reverse.refinedDy
            val residualSquared = residualX * residualX + residualY * residualY
            val consistencyWeight = exp(
                -residualSquared.toFloat() / sigmaSquaredTwice
            )
            vector.copy(
                confidence = (vector.confidence.coerceIn(0f, 1f) * consistencyWeight)
                    .coerceIn(0f, 1f)
            )
        }

        return forward.copy(vectors = correctedVectors)
    }

    /**
     * Fits the minimum of three neighbouring SAD samples. A non-convex or flat
     * curve provides no useful sub-pixel evidence, so the integer estimate wins.
     */
    private fun parabolicOffset(minus: Long, center: Long, plus: Long): Float {
        val curvature = minus.toDouble() - 2.0 * center.toDouble() + plus.toDouble()
        if (curvature <= 0.0) return 0f
        val offset = 0.5 * (minus.toDouble() - plus.toDouble()) / curvature
        return offset.coerceIn(-0.5, 0.5).toFloat()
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
