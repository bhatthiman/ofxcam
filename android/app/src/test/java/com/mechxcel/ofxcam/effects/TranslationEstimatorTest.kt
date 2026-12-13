package com.mechxcel.ofxcam.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationEstimatorTest {
    @Test
    fun findsKnownTranslationIntoReferenceCoordinates() {
        val width = 72
        val height = 56
        val reference = texturedFrame(width, height)
        val moving = shiftedRightAndDown(reference, width, height, dx = 5, dy = 3)

        val estimate = TranslationEstimator.estimate(
            GrayFrame(width, height, reference),
            GrayFrame(width, height, moving),
            searchRadius = 10
        )

        assertEquals(5, estimate.dx)
        assertEquals(3, estimate.dy)
        assertTrue(estimate.confidence > 0.8f)
    }

    @Test
    fun identicalFramesReturnZeroShiftWithHighConfidence() {
        val pixels = texturedFrame(64, 48)
        val estimate = TranslationEstimator.estimate(
            GrayFrame(64, 48, pixels),
            GrayFrame(64, 48, pixels.copyOf())
        )

        assertEquals(0, estimate.dx)
        assertEquals(0, estimate.dy)
        assertTrue(estimate.confidence > 0.8f)
    }

    @Test
    fun texturelessFramesAreMarkedLowConfidence() {
        val pixels = IntArray(64 * 48) { 128 }
        val estimate = TranslationEstimator.estimate(
            GrayFrame(64, 48, pixels),
            GrayFrame(64, 48, pixels.copyOf())
        )

        assertEquals(0f, estimate.confidence, 0.0001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMismatchedFrameDimensions() {
        TranslationEstimator.estimate(
            GrayFrame(64, 48, IntArray(64 * 48)),
            GrayFrame(63, 48, IntArray(63 * 48))
        )
    }

    private fun texturedFrame(width: Int, height: Int): IntArray =
        IntArray(width * height) { index ->
            var value = index * 1_103_515_245 + 12_345
            value = value xor (value ushr 16)
            value = value * 1_664_525 + 1_013_904_223
            (value ushr 16) and 0xff
        }

    private fun shiftedRightAndDown(
        source: IntArray,
        width: Int,
        height: Int,
        dx: Int,
        dy: Int
    ): IntArray {
        val result = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val sourceX = x - dx
                val sourceY = y - dy
                result[y * width + x] = if (sourceX in 0 until width && sourceY in 0 until height) {
                    source[sourceY * width + sourceX]
                } else {
                    ((x * 37 + y * 19) and 0xff)
                }
            }
        }
        return result
    }
}
