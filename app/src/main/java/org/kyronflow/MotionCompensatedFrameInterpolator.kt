package org.kyronflow

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Builds an approximate in-between ARGB frame from a block motion field.
 *
 * The field vectors point from [first] toward [second]. For each output pixel,
 * the implementation inverse-warps both source images toward the requested
 * timestamp, then blends the two warped samples.
 *
 * This is a compact CPU baseline. Its quality is limited by block boundaries,
 * repeated textures, occlusions, and out-of-frame motion. It is not equivalent
 * to dense optical flow or a trained neural interpolation model.
 */
internal object MotionCompensatedFrameInterpolator {

    /**
     * @param timestamp position between source frames; 0 returns [first], 1 returns [second]
     */
    fun interpolate(
        first: IntArray,
        second: IntArray,
        motionField: BlockMotionEstimator.MotionField,
        timestamp: Float
    ): IntArray {
        require(timestamp.isFinite()) { "Timestamp must be finite" }
        require(first.size == second.size) { "Frames must contain the same number of pixels" }

        val width = motionField.frameWidth
        val height = motionField.frameHeight
        require(width > 0 && height > 0) { "Motion field dimensions must be positive" }
        val expectedPixels = width.toLong() * height.toLong()
        require(expectedPixels <= Int.MAX_VALUE && first.size.toLong() == expectedPixels) {
            "Frame arrays must match the motion field dimensions"
        }
        require(motionField.blockSize > 0) { "Motion field block size must be positive" }

        val expectedColumns = (width - 1) / motionField.blockSize + 1
        val expectedRows = (height - 1) / motionField.blockSize + 1
        require(motionField.columns == expectedColumns && motionField.rows == expectedRows) {
            "Motion field grid dimensions are inconsistent"
        }
        require(motionField.vectors.size == expectedColumns * expectedRows) {
            "Motion field must contain one vector per block"
        }

        val progress = timestamp.coerceIn(0f, 1f)
        if (progress == 0f) return first.copyOf()
        if (progress == 1f) return second.copyOf()

        val output = IntArray(first.size)
        val widthLast = width - 1
        val heightLast = height - 1

        for (y in 0 until height) {
            for (x in 0 until width) {
                val motion = motionAt(motionField, x.toFloat(), y.toFloat())
                val motionX = Float.fromBits((motion shr 32).toInt())
                val motionY = Float.fromBits(motion.toInt())

                // The first image moves forward by progress * motion.
                // The second image is sampled backward by the remaining motion.
                val firstX = x - progress * motionX
                val firstY = y - progress * motionY
                val secondX = x + (1f - progress) * motionX
                val secondY = y + (1f - progress) * motionY

                val firstSample = sampleBilinear(
                    first, width, height, firstX, firstY, widthLast, heightLast
                )
                val secondSample = sampleBilinear(
                    second, width, height, secondX, secondY, widthLast, heightLast
                )
                output[y * width + x] = blend(firstSample, secondSample, progress)
            }
        }
        return output
    }

    private fun motionAt(
        field: BlockMotionEstimator.MotionField,
        x: Float,
        y: Float
    ): Long {
        // Motion vectors are located at block centers; interpolate the grid so
        // adjacent blocks do not produce abrupt full-strength vector steps.
        val gridX = ((x - field.blockSize / 2f) / field.blockSize)
            .coerceIn(0f, (field.columns - 1).toFloat())
        val gridY = ((y - field.blockSize / 2f) / field.blockSize)
            .coerceIn(0f, (field.rows - 1).toFloat())

        val left = floor(gridX).toInt()
        val top = floor(gridY).toInt()
        val right = minOf(left + 1, field.columns - 1)
        val bottom = minOf(top + 1, field.rows - 1)
        val horizontal = gridX - left
        val vertical = gridY - top

        val topLeft = field.vectors[top * field.columns + left]
        val topRight = field.vectors[top * field.columns + right]
        val bottomLeft = field.vectors[bottom * field.columns + left]
        val bottomRight = field.vectors[bottom * field.columns + right]

        // Blend each vector with its own confidence before combining the
        // neighbours. Interpolating motion and confidence separately can let
        // an unreliable vector cancel a trustworthy one at object boundaries.
        val leftWeight = 1f - horizontal
        val rightWeight = horizontal
        val topWeight = 1f - vertical
        val bottomWeight = vertical
        val topLeftWeight = leftWeight * topWeight * topLeft.confidence.coerceIn(0f, 1f)
        val topRightWeight = rightWeight * topWeight * topRight.confidence.coerceIn(0f, 1f)
        val bottomLeftWeight = leftWeight * bottomWeight * bottomLeft.confidence.coerceIn(0f, 1f)
        val bottomRightWeight = rightWeight * bottomWeight * bottomRight.confidence.coerceIn(0f, 1f)

        val confidence = (
            topLeftWeight + topRightWeight + bottomLeftWeight + bottomRightWeight
            ).coerceIn(0f, 1f)
        // The weighted sum is equivalent to confidence-normalized vector
        // interpolation followed by confidence damping, without a division.
        val dx = topLeft.refinedDx * topLeftWeight +
            topRight.refinedDx * topRightWeight +
            bottomLeft.refinedDx * bottomLeftWeight +
            bottomRight.refinedDx * bottomRightWeight
        val dy = topLeft.refinedDy * topLeftWeight +
            topRight.refinedDy * topRightWeight +
            bottomLeft.refinedDy * bottomLeftWeight +
            bottomRight.refinedDy * bottomRightWeight
        return (dx.toRawBits().toLong() shl 32) or (dy.toRawBits().toLong() and 0xFFFFFFFFL)
    }

    private fun sampleBilinear(
        frame: IntArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float,
        widthLast: Int,
        heightLast: Int
    ): Int {
        val safeX = x.coerceIn(0f, widthLast.toFloat())
        val safeY = y.coerceIn(0f, heightLast.toFloat())
        val x0 = floor(safeX).toInt()
        val y0 = floor(safeY).toInt()
        val x1 = minOf(x0 + 1, widthLast)
        val y1 = minOf(y0 + 1, heightLast)
        val tx = safeX - x0
        val ty = safeY - y0

        val top = interpolatePixel(
            frame[y0 * width + x0],
            frame[y0 * width + x1],
            tx
        )
        val bottom = interpolatePixel(
            frame[y1 * width + x0],
            frame[y1 * width + x1],
            tx
        )
        return interpolatePixel(top, bottom, ty)
    }

    private fun interpolatePixel(first: Int, second: Int, amount: Float): Int {
        val inverse = 1f - amount
        fun channel(shift: Int): Int {
            val a = (first ushr shift) and 0xFF
            val b = (second ushr shift) and 0xFF
            return (a * inverse + b * amount).roundToInt().coerceIn(0, 255)
        }
        return (channel(24) shl 24) or
            (channel(16) shl 16) or
            (channel(8) shl 8) or
            channel(0)
    }

    private fun blend(first: Int, second: Int, amount: Float): Int {
        return interpolatePixel(first, second, amount)
    }

    private fun lerp(first: Float, second: Float, amount: Float): Float =
        first + (second - first) * amount
}
