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
        val field = constantField(width = 2, height = 2, blockSize = 2, dx = 0, dy = 0)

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
        dy: Int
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
                            meanAbsoluteError = 0f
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
}
