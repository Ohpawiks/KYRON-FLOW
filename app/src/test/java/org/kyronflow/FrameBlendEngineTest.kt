package org.kyronflow

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FrameBlendEngineTest {
    @Test
    fun midpointUsesEqualContributionFromBothFrames() {
        val first = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        val second = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())

        val result = FrameBlendEngine.blendArgb(first, second, 0.5f)

        assertArrayEquals(
            intArrayOf(0xFF808080.toInt(), 0xFF808080.toInt()),
            result
        )
    }

    @Test
    fun zeroWeightReturnsFirstFrame() {
        val first = intArrayOf(0xFF123456.toInt())
        val second = intArrayOf(0xFFABCDEF.toInt())

        assertArrayEquals(first, FrameBlendEngine.blendArgb(first, second, 0f))
    }

    @Test
    fun fullWeightReturnsSecondFrame() {
        val first = intArrayOf(0xFF123456.toInt())
        val second = intArrayOf(0xFFABCDEF.toInt())

        assertArrayEquals(second, FrameBlendEngine.blendArgb(first, second, 1f))
    }

    @Test
    fun weightIsClampedToValidRange() {
        val first = intArrayOf(0xFF123456.toInt())
        val second = intArrayOf(0xFFABCDEF.toInt())

        assertArrayEquals(first, FrameBlendEngine.blendArgb(first, second, -1f))
        assertArrayEquals(second, FrameBlendEngine.blendArgb(first, second, 2f))
    }

    @Test
    fun rejectsFramesWithDifferentPixelCounts() {
        assertThrows(IllegalArgumentException::class.java) {
            FrameBlendEngine.blendArgb(intArrayOf(0), intArrayOf(0, 1), 0.5f)
        }
    }

    @Test
    fun blendsAlphaChannelToo() {
        val first = intArrayOf(0x00112233)
        val second = intArrayOf(0xFF112233.toInt())

        val result = FrameBlendEngine.blendArgb(first, second, 0.5f)

        assertEquals(0x80, (result[0] ushr 24) and 0xFF)
    }
}
