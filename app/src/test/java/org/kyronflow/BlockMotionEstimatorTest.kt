package org.kyronflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class BlockMotionEstimatorTest {

    @Test
    fun identicalFramesProduceZeroMotion() {
        val frame = IntArray(16 * 16) { index ->
            val x = index % 16
            val y = index / 16
            if ((x + y) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        }

        val field = BlockMotionEstimator.estimate(
            first = frame,
            second = frame.copyOf(),
            width = 16,
            height = 16,
            blockSize = 8,
            searchRadius = 3
        )

        assertEquals(4, field.vectors.size)
        assertTrue(field.vectors.all { it.dx == 0 && it.dy == 0 })
        assertTrue(field.vectors.all { it.meanAbsoluteError == 0f })
    }

    @Test
    fun createsPartialEdgeBlocksForNonDivisibleDimensions() {
        val frame = IntArray(10 * 9) { 0xFF808080.toInt() }

        val field = BlockMotionEstimator.estimate(
            first = frame,
            second = frame.copyOf(),
            width = 10,
            height = 9,
            blockSize = 8,
            searchRadius = 2
        )

        assertEquals(2, field.columns)
        assertEquals(2, field.rows)
        assertEquals(4, field.vectors.size)
        assertEquals(8, field.vectors[0].blockX)
        assertEquals(8, field.vectors[2].blockY)
    }

    @Test
    fun rejectsFrameArraysWithIncorrectPixelCount() {
        assertThrows(IllegalArgumentException::class.java) {
            BlockMotionEstimator.estimate(
                first = intArrayOf(0, 1),
                second = intArrayOf(0, 1),
                width = 2,
                height = 2
            )
        }
    }

    @Test
    fun rejectsInvalidSearchRadius() {
        val frame = IntArray(4) { 0xFF000000.toInt() }
        assertThrows(IllegalArgumentException::class.java) {
            BlockMotionEstimator.estimate(
                first = frame,
                second = frame,
                width = 2,
                height = 2,
                searchRadius = -1
            )
        }
    }
}
