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
        assertEquals(8, field.vectors[1].blockX)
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
    @Test
    fun findsKnownOnePixelHorizontalTranslationInTexturedBlock() {
        val width = 16
        val height = 16
        val first = IntArray(width * height)
        val second = IntArray(width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val intensity = (x * 73 + y * 151 + x * y * 19) and 0xFF
                first[y * width + x] = (0xFF shl 24) or
                    (intensity shl 16) or (intensity shl 8) or intensity
            }
        }
        for (y in 0 until height) {
            for (x in 1 until width) {
                second[y * width + x] = first[y * width + x - 1]
            }
        }

        val field = BlockMotionEstimator.estimate(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = 4,
            searchRadius = 2
        )
        val vector = field.vectors.first { it.blockX == 4 && it.blockY == 4 }

        assertEquals(1, vector.dx)
        assertEquals(0, vector.dy)
        assertEquals(0f, vector.meanAbsoluteError)
        assertTrue(vector.confidence > 0.99f)
    }

    @Test
    fun uniformTextureHasLowConfidenceBecauseEveryOffsetMatchesEqually() {
        val first = IntArray(16 * 16) { 0xFF777777.toInt() }
        val second = first.copyOf()

        val field = BlockMotionEstimator.estimate(
            first = first,
            second = second,
            width = 16,
            height = 16,
            blockSize = 8,
            searchRadius = 3
        )

        assertTrue(field.vectors.all { it.dx == 0 && it.dy == 0 })
        assertTrue(field.vectors.all { it.confidence == 0f })
    }


    @Test
    fun bidirectionalEstimatorRetainsConfidenceForConsistentTranslation() {
        val width = 32
        val height = 24
        val first = IntArray(width * height)
        val second = IntArray(width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val intensity = (x * 73 + y * 151 + x * y * 19) and 0xFF
                first[y * width + x] = (0xFF shl 24) or
                    (intensity shl 16) or (intensity shl 8) or intensity
            }
        }
        // Shift the image one pixel to the right; the left edge is intentionally
        // left empty, so the assertion samples an interior block.
        for (y in 0 until height) {
            for (x in 1 until width) {
                second[y * width + x] = first[y * width + x - 1]
            }
        }

        val field = BlockMotionEstimator.estimateBidirectional(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = 4,
            searchRadius = 2
        )
        val interior = field.vectors.first { it.blockX == 12 && it.blockY == 8 }

        assertEquals(1, interior.dx)
        assertTrue("Consistent forward/reverse motion should remain trusted", interior.confidence > 0.8f)
    }

    @Test
    fun forwardBackwardDisagreementStronglyReducesConfidence() {
        val forward = BlockMotionEstimator.MotionField(
            frameWidth = 16,
            frameHeight = 8,
            blockSize = 8,
            columns = 2,
            rows = 1,
            vectors = listOf(
                BlockMotionEstimator.MotionVector(0, 0, 2, 0, 0f, 1f),
                BlockMotionEstimator.MotionVector(8, 0, 2, 0, 0f, 1f)
            )
        )
        val backward = forward.copy(
            vectors = listOf(
                BlockMotionEstimator.MotionVector(0, 0, 2, 0, 0f, 1f),
                BlockMotionEstimator.MotionVector(8, 0, 2, 0, 0f, 1f)
            )
        )

        val corrected = BlockMotionEstimator.applyForwardBackwardConsistency(
            forward = forward,
            backward = backward
        )

        assertTrue(corrected.vectors.all { it.confidence < 0.05f })
        assertTrue(corrected.vectors.all { it.confidence >= 0f })
    }

    @Test
    fun forwardBackwardConsistencyRejectsMismatchedFieldGeometry() {
        val forward = BlockMotionEstimator.MotionField(
            frameWidth = 8,
            frameHeight = 8,
            blockSize = 8,
            columns = 1,
            rows = 1,
            vectors = listOf(BlockMotionEstimator.MotionVector(0, 0, 0, 0, 0f, 1f))
        )
        val backward = forward.copy(frameWidth = 16, columns = 2)

        assertThrows(IllegalArgumentException::class.java) {
            BlockMotionEstimator.applyForwardBackwardConsistency(forward, backward)
        }
    }

    @Test
    fun subpixelRefinementRecoversFractionalHorizontalTranslation() {
        val width = 32
        val height = 24
        val first = IntArray(width * height)
        val second = IntArray(width * height)
        fun valueAt(x: Int, y: Int): Int {
            // A deterministic, non-repeating texture gives the matcher a clear
            // spatial signal without relying on a random seed.
            var hash = (x * 73856093) xor (y * 19349663) xor -1640531527
            hash = (hash xor (hash ushr 13)) * 1274126177
            hash = hash xor (hash ushr 16)
            return 32 + (hash and 0xBF)
        }

        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = valueAt(x, y)
                first[y * width + x] = (0xFF shl 24) or
                    (value shl 16) or (value shl 8) or value
            }
        }
        val shift = 1.35f
        for (y in 0 until height) {
            for (x in 0 until width) {
                val sourceX = (x - shift).coerceIn(0f, (width - 1).toFloat())
                val left = kotlin.math.floor(sourceX).toInt()
                val right = minOf(left + 1, width - 1)
                val fraction = sourceX - left
                val value = (
                    valueAt(left, y) * (1f - fraction) +
                        valueAt(right, y) * fraction
                    ).toInt().coerceIn(0, 255)
                second[y * width + x] = (0xFF shl 24) or
                    (value shl 16) or (value shl 8) or value
            }
        }

        val field = BlockMotionEstimator.estimate(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = 8,
            searchRadius = 3
        )
        val vector = field.vectors.first { it.blockX == 8 && it.blockY == 8 }

        assertEquals(1, vector.dx)
        assertTrue("Sub-pixel estimate should improve on the integer match", vector.refinedDx > 1.05f)
        assertTrue("Refinement must remain within half a pixel of the integer match", vector.refinedDx < 1.5f)
    }



    @Test
    fun multiScaleEstimationRecoversMotionBeyondSingleScaleSearchWindow() {
        val width = 128
        val height = 96
        val shiftX = 12
        val first = IntArray(width * height)
        val second = IntArray(width * height)

        fun textureAt(x: Int, y: Int): Int {
            var hash = (x * 73856093) xor (y * 19349663) xor -1640531527
            hash = (hash xor (hash ushr 13)) * 1274126177
            hash = hash xor (hash ushr 16)
            return 32 + (hash and 0xBF)
        }

        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = textureAt(x, y)
                first[y * width + x] = (0xFF shl 24) or
                    (value shl 16) or (value shl 8) or value
                val shifted = if (x >= shiftX) textureAt(x - shiftX, y) else 0
                second[y * width + x] = (0xFF shl 24) or
                    (shifted shl 16) or (shifted shl 8) or shifted
            }
        }

        val field = BlockMotionEstimator.estimateMultiScaleBidirectional(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = 8,
            searchRadius = 4,
            pyramidLevels = 3
        )
        val interior = field.vectors.first { it.blockX == 56 && it.blockY == 32 }

        assertTrue(
            "Coarse-to-fine search should recover motion larger than the local window",
            kotlin.math.abs(interior.refinedDx - shiftX) < 1f
        )
    }

    @Test
    fun multiScaleEstimatorRejectsInvalidPyramidDepth() {
        val frame = IntArray(16 * 16) { 0xFF808080.toInt() }
        assertThrows(IllegalArgumentException::class.java) {
            BlockMotionEstimator.estimateMultiScaleBidirectional(
                first = frame,
                second = frame,
                width = 16,
                height = 16,
                pyramidLevels = 0
            )
        }
    }


    @Test
    fun earlyTerminatedSearchMatchesExhaustiveBestAndSecondBestScores() {
        val width = 40
        val height = 32
        val blockX = 16
        val blockY = 16
        val blockSize = 8
        val radius = 5
        val first = IntArray(width * height)
        val second = IntArray(width * height)

        fun textureAt(x: Int, y: Int): Int {
            var hash = (x * 73856093) xor (y * 19349663) xor -1640531527
            hash = (hash xor (hash ushr 13)) * 1274126177
            hash = hash xor (hash ushr 16)
            return 32 + (hash and 0xBF)
        }

        for (y in 0 until height) {
            for (x in 0 until width) {
                first[y * width + x] = argbGray(textureAt(x, y))
            }
        }
        // Translate the textured source by (+3, -2), leaving borders unused.
        for (y in 2 until height) {
            for (x in 0 until width - 3) {
                second[(y - 2) * width + x + 3] = first[y * width + x]
            }
        }

        val candidates = ArrayList<Triple<Long, Int, Int>>()
        for (dy in -radius..radius) {
            for (dx in -radius..radius) {
                var sad = 0L
                for (y in 0 until blockSize) {
                    for (x in 0 until blockSize) {
                        val a = first[(blockY + y) * width + blockX + x] and 0xFF
                        val b = second[(blockY + dy + y) * width + blockX + dx + x] and 0xFF
                        sad += kotlin.math.abs(a - b)
                    }
                }
                candidates += Triple(sad, dx, dy)
            }
        }
        val ranked = candidates.sortedWith(
            compareBy<Triple<Long, Int, Int>> { it.first }
                .thenBy { it.second.toLong() * it.second + it.third.toLong() * it.third }
        )
        val best = ranked[0]
        val secondBestSad = ranked[1].first
        val expectedMeanError = best.first.toFloat() / (blockSize * blockSize)
        val uniqueness = (
            (secondBestSad - best.first).toFloat() /
                secondBestSad.coerceAtLeast(1L).toFloat()
            ).coerceIn(0f, 1f)
        val expectedConfidence = uniqueness * (1f - expectedMeanError / 255f)
            .coerceIn(0f, 1f)

        val field = BlockMotionEstimator.estimate(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = blockSize,
            searchRadius = radius
        )
        val actual = field.vectors.first { it.blockX == blockX && it.blockY == blockY }

        assertEquals(best.second, actual.dx)
        assertEquals(best.third, actual.dy)
        assertEquals(expectedMeanError, actual.meanAbsoluteError, 0.0001f)
        assertEquals(expectedConfidence, actual.confidence, 0.0001f)
    }


    @Test
    fun multiScaleBidirectionalPairKeepsOpposingForwardAndBackwardDirections() {
        val width = 64
        val height = 48
        val shiftX = 4
        val first = IntArray(width * height)
        val second = IntArray(width * height)

        fun textureAt(x: Int, y: Int): Int {
            var hash = (x * 73856093) xor (y * 19349663) xor -1640531527
            hash = (hash xor (hash ushr 13)) * 1274126177
            hash = hash xor (hash ushr 16)
            return 32 + (hash and 0xBF)
        }

        for (y in 0 until height) {
            for (x in 0 until width) {
                first[y * width + x] = argbGray(textureAt(x, y))
                val value = if (x >= shiftX) textureAt(x - shiftX, y) else 0
                second[y * width + x] = argbGray(value)
            }
        }

        val pair = BlockMotionEstimator.estimateMultiScaleBidirectionalPair(
            first = first,
            second = second,
            width = width,
            height = height,
            blockSize = 8,
            searchRadius = 3,
            pyramidLevels = 3
        )
        val forward = pair.forward.vectors.first { it.blockX == 24 && it.blockY == 16 }
        val backward = pair.backward.vectors.first { it.blockX == 24 && it.blockY == 16 }

        assertTrue("Forward flow should point into the second frame", forward.refinedDx > 3f)
        assertTrue("Backward flow should point back into the first frame", backward.refinedDx < -3f)
        assertTrue(forward.confidence > 0f)
        assertTrue(backward.confidence > 0f)
    }

    private fun argbGray(value: Int): Int =
        (0xFF shl 24) or (value shl 16) or (value shl 8) or value

}
