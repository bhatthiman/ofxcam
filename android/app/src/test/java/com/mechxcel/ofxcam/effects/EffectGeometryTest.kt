package com.mechxcel.ofxcam.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectGeometryTest {
    @Test fun zoomBurstUsesGeometricScaleProgression() {
        val scales = (0 until 5).map { EffectGeometry.zoomScale(it, 5, 2f) }
        assertEquals(1f, scales.first(), 0.0001f)
        assertEquals(2f, scales.last(), 0.0001f)
        assertTrue(scales.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun outwardZoomReversesTheScaleProgression() {
        val first = EffectGeometry.zoomScale(0, 10, 2.4f, outward = true)
        val last = EffectGeometry.zoomScale(9, 10, 2.4f, outward = true)
        assertEquals(2.4f, first, 0.0001f)
        assertEquals(1f, last, 0.0001f)
    }

    @Test fun zoomCropKeepsTheSelectedFocalPointInTheCrop() {
        val crop = EffectGeometry.zoomCrop(1000, 600, 0.7f, 0.4f, 2f)
        assertEquals(500f, crop.width, 0.001f)
        assertEquals(300f, crop.height, 0.001f)
        assertTrue(crop.left >= 0f && crop.right <= 1000f)
        assertTrue(crop.top >= 0f && crop.bottom <= 600f)
        assertTrue(700f in crop.left..crop.right)
        assertTrue(240f in crop.top..crop.bottom)
    }

    @Test fun zoomCropClampsNearEdgeFocalPoints() {
        val crop = EffectGeometry.zoomCrop(400, 300, 0f, 1f, 3f)
        assertTrue(crop.left >= 0f && crop.right <= 400f)
        assertTrue(crop.top >= 0f && crop.bottom <= 300f)
        assertTrue(20f in crop.left..crop.right)
        assertTrue(285f in crop.top..crop.bottom)
    }

    @Test fun zeroAngleSpinNeedsNoAdditionalFit() {
        assertEquals(1f, EffectGeometry.spinFitScale(1000, 700, 0.5f, 0.5f, 0f), 0.0001f)
    }

    @Test fun spinFitScaleIsPositiveAndNeverExceedsOne() {
        val scale = EffectGeometry.spinFitScale(1000, 700, 0.5f, 0.5f, 45f)
        assertTrue(scale > 0f)
        assertTrue(scale <= 1f)
    }
}
