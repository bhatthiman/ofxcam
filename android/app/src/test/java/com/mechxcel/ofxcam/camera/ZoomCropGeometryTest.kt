package com.mechxcel.ofxcam.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomCropGeometryTest {
    @Test fun landscapeCropPreservesOutputAspectRatio() {
        val crop = ZoomCropGeometry.calculate(PixelSize(3840, 2160), PixelSize(1920, 1080), 2f)
        assertEquals(1920, crop.width)
        assertEquals(1080, crop.height)
        assertEquals(960, crop.left)
        assertEquals(540, crop.top)
        assertFalse(crop.requiresUpscale)
    }

    @Test fun portraitCropUsesPortraitOutputAspectRatio() {
        val crop = ZoomCropGeometry.calculate(PixelSize(2160, 3840), PixelSize(1080, 1920), 2f)
        assertEquals(1080, crop.width)
        assertEquals(1920, crop.height)
        assertEquals(540, crop.left)
        assertEquals(960, crop.top)
    }

    @Test fun beyondSourcePixelLimitIsMarkedForUpscaling() {
        val crop = ZoomCropGeometry.calculate(PixelSize(1920, 1080), PixelSize(1920, 1080), 2f)
        assertTrue(crop.requiresUpscale)
    }

    @Test fun losslessLimitAccountsForAspectRatioCrop() {
        assertEquals(2f, ZoomCropGeometry.maximumLosslessZoom(PixelSize(3840, 2160), PixelSize(1920, 1080)), 0.001f)
        assertEquals(2f, ZoomCropGeometry.maximumLosslessZoom(PixelSize(2160, 3840), PixelSize(1080, 1920)), 0.001f)
    }
}
