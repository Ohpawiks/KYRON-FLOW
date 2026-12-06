package org.kyronflow

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionCompensatedFrameInterpolatorTest {

    @Test
    fun halfwayFrameFollowsMotionInsteadOfDoubleExposingMovingPixel() {
        val first = grayscale(0, 0, 200, 0, 0)
        // A bright pixel translated two places to the right.
        val second = grayscale(0, 0, 0, 0, 200)
        val field = constantField(width = 5, height = 1, blockSize = 5, dx = 2, dy = 0)

        val middle = MotionCompensatedFrameInterpolator.interpolate(
            first, second, field, timestamp = 0.5f
        )

        // At output x=3, both motion-compensated source samples land on value 200.
        assertEquals(0xFFC8C8C8.toInt(), middle[3])
    }

    @Test
    fun timestampZeroReturnsAnIndependentCopyOfFirstFrame() {
        val first = grayscale(10, 20, 30)
        val second = grayscale(90, 80, 70)
        val field = constantField(width = 3, height = 1, blockSize = 3, dx = 1, dy = 0)

        val output = MotionCompensatedFrameInterpolator.interpolate(first, second, field, 0f)

        assertArrayEquals(first, output)
        assertNotSame(first, output)
    }

    @Test
    fun timestampOneReturnsSecondFrame() {
        val first = grayscale(10, 20, 30)
        val second = grayscale(90, 80, 70)
        val field = constantField(width = 3, height = 1, blockSize = 3, dx = 1, dy = 0)

        val output = MotionCompensatedFrameInterpolator.interpolate(first, second, field, 1f)

        assertArrayEquals(second, output)
    }

    @Test
    fun timestampIsClampedToTheSourceInterval() {
        val first = grayscale(10, 20)
        val second = grayscale(90, 80)
        val field = constantField(width = 2, height = 1, blockSize = 2, dx = 0, dy = 0)

        assertArrayEquals(
            first,
            MotionCompensatedFrameInterpolator.interpolate(first, second, field, -1f)
        )
        assertArrayEquals(
            second,
            MotionCompensatedFrameInterpolator.interpolate(first, second, field, 2f)
        )
    }

    @Test
    fun rejectsNonFiniteTimestamp() {
        val frame = grayscale(0, 0)
        val field = constantField(width = 2, height = 1, blockSize = 2, dx = 0, dy = 0)

        assertThrows(IllegalArgumentException::class.java) {
            MotionCompensatedFrameInterpolator.interpolate(frame, frame, field, Float.NaN)
        }
    }

    @Test
    fun rejectsMotionFieldThatDoesNotMatchFrameDimensions() {
        val frame = grayscale(0, 0, 0, 0)
        val field = constantField(width = 2, height = 3, blockSize = 2, dx = 0, dy = 0)

        assertThrows(IllegalArgumentException::class.java) {
            MotionCompensatedFrameInterpolator.interpolate(frame, frame, field, 0.5f)
        }
    }

    @Test
    fun zeroMotionProducesSameFrameForIdenticalInputs() {
        val frame = grayscale(5, 80, 190, 30, 240, 110)
        val field = constantField(width = 3, height = 2, blockSize = 3, dx = 0, dy = 0)

        val output = MotionCompensatedFrameInterpolator.interpolate(
            frame, frame.copyOf(), field, 0.35f
        )

        assertArrayEquals(frame, output)
        assertTrue(output.all { ((it ushr 24) and 0xFF) == 0xFF })
    }


    @Test
    fun unreliableNeighbourCannotCancelTrustedMotionAtBlockBoundary() {
        val first = IntArray(16) { index ->
            val value = if (index == 8) 200 else 0
            (0xFF shl 24) or (value shl 16) or (value shl 8) or value
        }
        val second = first.copyOf()
        val baseField = constantField(
            width = 16,
            height = 1,
            blockSize = 8,
            dx = 0,
            dy = 0
        )
        val mixedConfidenceField = baseField.copy(
            vectors = listOf(
                baseField.vectors[0].copy(dx = 2, refinedDx = 2f, confidence = 1f),
                baseField.vectors[1].copy(dx = -2, refinedDx = -2f, confidence = 0f)
            )
        )

        val output = MotionCompensatedFrameInterpolator.interpolate(
            first,
            second,
            mixedConfidenceField,
            timestamp = 0.5f
        )

        // At the boundary, the trusted +2px vector contributes half its
        // displacement. The zero-confidence -2px neighbour contributes none.
        assertEquals(0xFF646464.toInt(), output[8])
    }


    @Test
    fun usesIndependentBackwardMotionWhenWarpingSecondSourceFrame() {
        val first = grayscale(0, 0, 200, 0, 0)
        val second = grayscale(0, 0, 0, 0, 200)
        val forward = constantField(
            width = 5, height = 1, blockSize = 5, dx = 2, dy = 0
        )
        val stationaryBackward = constantField(
            width = 5, height = 1, blockSize = 5, dx = 0, dy = 0
        )

        val output = MotionCompensatedFrameInterpolator.interpolate(
            first = first,
            second = second,
            motionField = forward,
            timestamp = 0.5f,
            backwardMotionField = stationaryBackward
        )

        // The first warp samples the moving bright pixel, while the independently
        // measured stationary backward field samples a dark pixel in frame two.
        assertEquals(0xFF646464.toInt(), output[3])
    }

    @Test
    fun rejectsBackwardMotionFieldWithDifferentGeometry() {
        val first = grayscale(0, 0, 0, 0)
        val forward = constantField(width = 2, height = 2, blockSize = 2, dx = 0, dy = 0)
        val backward = constantField(width = 4, height = 1, blockSize = 2, dx = 0, dy = 0)

        assertThrows(IllegalArgumentException::class.java) {
            MotionCompensatedFrameInterpolator.interpolate(
                first = first,
                second = first,
                motionField = forward,
                timestamp = 0.5f,
                backwardMotionField = backward
            )
        }
    }


    @Test
    fun reliableBackwardSampleOutweighsUnreliableForwardSample() {
        val first = grayscale(0, 0, 200, 0, 0)
        val second = grayscale(0, 0, 0, 0, 200)
        val forward = constantField(
            width = 5,
            height = 1,
            blockSize = 5,
            dx = 2,
            dy = 0,
            confidence = 0f
        )
        val backward = constantField(
            width = 5,
            height = 1,
            blockSize = 5,
            dx = -2,
            dy = 0,
            confidence = 1f
        )

        val output = MotionCompensatedFrameInterpolator.interpolate(
            first = first,
            second = second,
            motionField = forward,
            timestamp = 0.5f,
            backwardMotionField = backward
        )

        // The trusted backward warp lands on the bright pixel; the unreliable
        // forward field contributes no weight and cannot create a ghosted blend.
        assertEquals(0xFFC8C8C8.toInt(), output[3])
    }


    @Test
    fun edgeAwareMotionSamplingPrefersNearbyBlockWithDistinctFlow() {
        val width = 16
        val height = 16
        val first = IntArray(width * height) { index ->
            argbGray((index % width) * 10)
        }
        val second = IntArray(width * height) { 0xFF000000.toInt() }
        val base = constantField(
            width = width,
            height = height,
            blockSize = 8,
            dx = 0,
            dy = 0
        )
        val field = base.copy(
            vectors = listOf(
                base.vectors[0].copy(dx = 4, refinedDx = 4f),
                base.vectors[1].copy(dx = -4, refinedDx = -4f),
                base.vectors[2].copy(dx = 4, refinedDx = 4f),
                base.vectors[3].copy(dx = -4, refinedDx = -4f)
            )
        )

        val output = MotionCompensatedFrameInterpolator.interpolate(
            first = first,
            second = second,
            motionField = field,
            timestamp = 0.5f
        )

        // Pixel x=9 is nearer to the right-hand block. Its -4px motion should
        // dominate instead of being averaged almost to zero by the +4px block.
        assertTrue(output[8 * width + 9] > 49)
    }

    private fun grayscale(vararg values: Int): IntArray =
        IntArray(values.size) { index ->
            val value = values[index]
            (0xFF shl 24) or (value shl 16) or (value shl 8) or value
        }

    private fun constantField(
        width: Int,
        height: Int,
        blockSize: Int,
        dx: Int,
        dy: Int,
        confidence: Float = 1f
    ): BlockMotionEstimator.MotionField {
        val columns = (width + blockSize - 1) / blockSize
        val rows = (height + blockSize - 1) / blockSize
        val vectors = buildList {
            for (blockY in 0 until height step blockSize) {
                for (blockX in 0 until width step blockSize) {
                    add(
                        BlockMotionEstimator.MotionVector(
                            blockX = blockX,
                            blockY = blockY,
                            dx = dx,
                            dy = dy,
                            meanAbsoluteError = 0f,
                            confidence = confidence
                        )
                    )
                }
            }
        }
        return BlockMotionEstimator.MotionField(
            frameWidth = width,
            frameHeight = height,
            blockSize = blockSize,
            columns = columns,
            rows = rows,
            vectors = vectors
        )
    }
    @Test
    fun lowConfidenceMotionFallsBackToUnwarpedBlend() {
        val first = grayscale(0, 0, 200, 0, 0)
        val second = grayscale(0, 0, 0, 0, 200)
        val field = constantField(
            width = 5,
            height = 1,
            blockSize = 5,
            dx = 2,
            dy = 0,
            confidence = 0f
        )

        val actual = MotionCompensatedFrameInterpolator.interpolate(
            first, second, field, timestamp = 0.5f
        )
        val expected = FrameBlendEngine.blendArgb(first, second, 0.5f)

        assertArrayEquals(expected, actual)
    }

    @Test
    fun estimatorAndInterpolatorTogetherReconstructTranslatedTextureAtMidpoint() {
        val width = 24
        val height = 16
        val first = IntArray(width * height)
        val second = IntArray(width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = (x * 61 + y * 97 + x * y * 23) and 0xFF
                first[y * width + x] = argbGray(value)
            }
        }
        for (y in 0 until height) {
            for (x in 2 until width) {
                second[y * width + x] = first[y * width + x - 2]
            }
        }

        val motion = BlockMotionEstimator.estimate(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = 4,
            searchRadius = 3
        )
        val midpoint = MotionCompensatedFrameInterpolator.interpolate(
            first = first,
            second = second,
            motionField = motion,
            timestamp = 0.5f
        )

        // In the textured interior, a two-pixel translation should land one
        // pixel forward at the temporal midpoint.
        assertEquals(first[8 * width + 9], midpoint[8 * width + 10])
    }

    private fun argbGray(value: Int): Int =
        (0xFF shl 24) or (value shl 16) or (value shl 8) or value

    @Test
    fun interpolatorUsesFractionalMotionDisplacement() {
        val first = grayscale(0, 0, 200, 0, 0)
        val second = grayscale(0, 0, 0, 0, 200)
        val integerField = constantField(
            width = 5, height = 1, blockSize = 5, dx = 2, dy = 0
        )
        val fractionalField = integerField.copy(
            vectors = integerField.vectors.map { it.copy(refinedDx = 2.5f) }
        )

        val integerOutput = MotionCompensatedFrameInterpolator.interpolate(
            first, second, integerField, 0.5f
        )
        val fractionalOutput = MotionCompensatedFrameInterpolator.interpolate(
            first, second, fractionalField, 0.5f
        )

        assertEquals(0xFFC8C8C8.toInt(), integerOutput[3])
        assertEquals(0xFFAFAFAF.toInt(), fractionalOutput[3])
        assertTrue(fractionalOutput[3] != integerOutput[3])
    }


}
