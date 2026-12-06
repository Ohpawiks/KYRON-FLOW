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

    /** Forward and backward fields for independently inverse-warping both source frames. */
    data class BidirectionalMotionField(
        val forward: MotionField,
        val backward: MotionField
    )

    fun estimate(
        first: IntArray,
        second: IntArray,
        width: Int,
        height: Int,
        blockSize: Int = 8,
        searchRadius: Int = 4
    ): MotionField = estimateWithPrediction(
        first = first,
        second = second,
        width = width,
        height = height,
        blockSize = blockSize,
        searchRadius = searchRadius,
        predictionField = null
    )

    private fun estimateWithPrediction(
        first: IntArray,
        second: IntArray,
        width: Int,
        height: Int,
        blockSize: Int,
        searchRadius: Int,
        predictionField: MotionField?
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

                val allowedMinDx = -blockX
                val allowedMaxDx = width - blockX - blockWidth
                val allowedMinDy = -blockY
                val allowedMaxDy = height - blockY - blockHeight
                val blockCenterX = blockX + (blockWidth - 1) / 2f
                val blockCenterY = blockY + (blockHeight - 1) / 2f
                val prediction = predictionField?.let {
                    sampleMotionPrediction(
                        field = it,
                        targetX = blockCenterX,
                        targetY = blockCenterY,
                        targetWidth = width,
                        targetHeight = height
                    )
                }
                val searchCenterDx = (prediction?.first?.roundToInt() ?: 0)
                    .coerceIn(allowedMinDx, allowedMaxDx)
                val searchCenterDy = (prediction?.second?.roundToInt() ?: 0)
                    .coerceIn(allowedMinDy, allowedMaxDy)
                val minDx = maxOf(allowedMinDx, searchCenterDx - searchRadius)
                val maxDx = minOf(allowedMaxDx, searchCenterDx + searchRadius)
                val minDy = maxOf(allowedMinDy, searchCenterDy - searchRadius)
                val maxDy = minOf(allowedMaxDy, searchCenterDy + searchRadius)

                for (dy in minDy..maxDy) {
                    for (dx in minDx..maxDx) {
                        val sad = calculateSad(
                            firstLuma, secondLuma, width,
                            blockX, blockY, blockWidth, blockHeight,
                            dx, dy,
                            abortAbove = secondBestSad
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


    private data class PyramidFrame(
        val pixels: IntArray,
        val width: Int,
        val height: Int
    )

    /**
     * Estimates motion from coarse to fine, then applies forward/backward
     * consistency. The coarsest level captures large displacement; each finer
     * level scales that estimate and searches a small local window around it.
     *
     * This keeps the CPU cost bounded while extending the useful search range
     * beyond a single fixed-resolution search window.
     */
    fun estimateMultiScaleBidirectional(
        first: IntArray,
        second: IntArray,
        width: Int,
        height: Int,
        blockSize: Int = 8,
        searchRadius: Int = 4,
        pyramidLevels: Int = 4,
        consistencySigma: Float = 1.5f
    ): MotionField = estimateMultiScaleBidirectionalPair(
        first = first,
        second = second,
        width = width,
        height = height,
        blockSize = blockSize,
        searchRadius = searchRadius,
        pyramidLevels = pyramidLevels,
        consistencySigma = consistencySigma
    ).forward

    /**
     * Estimates both temporal directions and scores each against its reverse
     * field. Keeping both corrected fields lets the renderer warp each source
     * frame using motion measured from that frame's own coordinate system.
     */
    fun estimateMultiScaleBidirectionalPair(
        first: IntArray,
        second: IntArray,
        width: Int,
        height: Int,
        blockSize: Int = 8,
        searchRadius: Int = 4,
        pyramidLevels: Int = 4,
        consistencySigma: Float = 1.5f
    ): BidirectionalMotionField {
        require(pyramidLevels in 1..5) {
            "Pyramid levels must be between 1 and 5"
        }
        require(consistencySigma.isFinite() && consistencySigma > 0f) {
            "Consistency sigma must be finite and positive"
        }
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

        val firstPyramid = buildPyramid(first, width, height, blockSize, pyramidLevels)
        val secondPyramid = buildPyramid(second, width, height, blockSize, pyramidLevels)

        val forward = estimatePyramid(
            firstPyramid, secondPyramid, blockSize, searchRadius
        )
        val backward = estimatePyramid(
            secondPyramid, firstPyramid, blockSize, searchRadius
        )
        return BidirectionalMotionField(
            forward = applyForwardBackwardConsistency(forward, backward, consistencySigma),
            backward = applyForwardBackwardConsistency(backward, forward, consistencySigma)
        )
    }

    private fun estimatePyramid(
        firstPyramid: List<PyramidFrame>,
        secondPyramid: List<PyramidFrame>,
        blockSize: Int,
        searchRadius: Int
    ): MotionField {
        require(firstPyramid.size == secondPyramid.size) {
            "Frame pyramids must contain matching levels"
        }
        var prediction: MotionField? = null
        for (levelIndex in firstPyramid.lastIndex downTo 0) {
            val firstLevel = firstPyramid[levelIndex]
            val secondLevel = secondPyramid[levelIndex]
            prediction = estimateWithPrediction(
                first = firstLevel.pixels,
                second = secondLevel.pixels,
                width = firstLevel.width,
                height = firstLevel.height,
                blockSize = blockSize,
                searchRadius = searchRadius,
                predictionField = prediction
            )
        }
        return prediction ?: throw IllegalStateException("Motion pyramid was empty")
    }

    private fun buildPyramid(
        frame: IntArray,
        width: Int,
        height: Int,
        blockSize: Int,
        maxLevels: Int
    ): List<PyramidFrame> {
        val levels = ArrayList<PyramidFrame>(maxLevels)
        levels += PyramidFrame(frame, width, height)
        while (levels.size < maxLevels) {
            val current = levels.last()
            if (current.width <= blockSize * 2 || current.height <= blockSize * 2) {
                break
            }
            levels += downsample(current)
        }
        return levels
    }

    /** A compact 2× box-filter pyramid level with odd edges preserved. */
    private fun downsample(source: PyramidFrame): PyramidFrame {
        val width = (source.width + 1) / 2
        val height = (source.height + 1) / 2
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val sourceY = y * 2
            val nextY = minOf(sourceY + 1, source.height - 1)
            for (x in 0 until width) {
                val sourceX = x * 2
                val nextX = minOf(sourceX + 1, source.width - 1)
                val p0 = source.pixels[sourceY * source.width + sourceX]
                val p1 = source.pixels[sourceY * source.width + nextX]
                val p2 = source.pixels[nextY * source.width + sourceX]
                val p3 = source.pixels[nextY * source.width + nextX]
                fun average(shift: Int): Int =
                    (((p0 ushr shift) and 0xFF) +
                        ((p1 ushr shift) and 0xFF) +
                        ((p2 ushr shift) and 0xFF) +
                        ((p3 ushr shift) and 0xFF) + 2) / 4
                pixels[y * width + x] = (average(24) shl 24) or
                    (average(16) shl 16) or
                    (average(8) shl 8) or average(0)
            }
        }
        return PyramidFrame(pixels, width, height)
    }

    /**
     * Samples the coarser field at a fine-level block center and scales the
     * displacement into the current level's pixel coordinates.
     */
    private fun sampleMotionPrediction(
        field: MotionField,
        targetX: Float,
        targetY: Float,
        targetWidth: Int,
        targetHeight: Int
    ): Pair<Float, Float> {
        val fieldX = (targetX * field.frameWidth / targetWidth)
            .coerceIn(0f, (field.frameWidth - 1).toFloat())
        val fieldY = (targetY * field.frameHeight / targetHeight)
            .coerceIn(0f, (field.frameHeight - 1).toFloat())
        val gridX = ((fieldX - field.blockSize / 2f) / field.blockSize)
            .coerceIn(0f, (field.columns - 1).toFloat())
        val gridY = ((fieldY - field.blockSize / 2f) / field.blockSize)
            .coerceIn(0f, (field.rows - 1).toFloat())
        val left = kotlin.math.floor(gridX).toInt()
        val top = kotlin.math.floor(gridY).toInt()
        val right = minOf(left + 1, field.columns - 1)
        val bottom = minOf(top + 1, field.rows - 1)
        val horizontal = gridX - left
        val vertical = gridY - top
        val topLeft = field.vectors[top * field.columns + left]
        val topRight = field.vectors[top * field.columns + right]
        val bottomLeft = field.vectors[bottom * field.columns + left]
        val bottomRight = field.vectors[bottom * field.columns + right]
        fun interpolate(a: Float, b: Float, amount: Float): Float =
            a + (b - a) * amount
        val topDx = interpolate(topLeft.refinedDx, topRight.refinedDx, horizontal)
        val bottomDx = interpolate(bottomLeft.refinedDx, bottomRight.refinedDx, horizontal)
        val topDy = interpolate(topLeft.refinedDy, topRight.refinedDy, horizontal)
        val bottomDy = interpolate(bottomLeft.refinedDy, bottomRight.refinedDy, horizontal)
        val dx = interpolate(topDx, bottomDx, vertical) *
            targetWidth.toFloat() / field.frameWidth.toFloat()
        val dy = interpolate(topDy, bottomDy, vertical) *
            targetHeight.toFloat() / field.frameHeight.toFloat()
        return dx to dy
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
        dy: Int,
        abortAbove: Long = Long.MAX_VALUE
    ): Long {
        var sad = 0L
        for (y in 0 until blockHeight) {
            val firstRow = (blockY + y) * stride + blockX
            val secondRow = (blockY + dy + y) * stride + blockX + dx
            for (x in 0 until blockWidth) {
                val firstValue = first[firstRow + x].toInt() and 0xFF
                val secondValue = second[secondRow + x].toInt() and 0xFF
                sad += abs(firstValue - secondValue)
                // Once the partial SAD is already worse than the current
                // second-best complete match, this candidate cannot affect
                // either the winner or confidence score. Stop scanning it.
                if (abortAbove < Long.MAX_VALUE && sad > abortAbove) {
                    return abortAbove + 1L
                }
            }
        }
        return sad
    }

    private fun ceilDiv(value: Int, divisor: Int): Int =
        (value - 1) / divisor + 1
}
