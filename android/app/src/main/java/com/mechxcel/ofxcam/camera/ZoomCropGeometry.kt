package com.mechxcel.ofxcam.camera

import kotlin.math.max
import kotlin.math.min

/** Pixel-space crop for a centred, aspect-ratio-preserving digital zoom. */
data class PixelSize(val width: Int, val height: Int)

data class ZoomCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val requestedZoom: Float,
    val effectiveZoom: Float,
    val requiresUpscale: Boolean
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

object ZoomCropGeometry {
    /**
     * Calculates the source rectangle for the HTML reference's drawImage(sourceRect,
     * outputRect) operation. Zoom 1 fills the requested output aspect ratio without
     * stretching; increasing zoom progressively reduces the source rectangle.
     */
    fun calculate(source: PixelSize, output: PixelSize, zoom: Float): ZoomCropRect {
        require(source.width > 0 && source.height > 0)
        require(output.width > 0 && output.height > 0)
        require(zoom.isFinite() && zoom >= 1f)

        val sourceAspect = source.width.toDouble() / source.height
        val outputAspect = output.width.toDouble() / output.height
        val baseWidth: Double
        val baseHeight: Double
        if (sourceAspect > outputAspect) {
            baseHeight = source.height.toDouble()
            baseWidth = baseHeight * outputAspect
        } else {
            baseWidth = source.width.toDouble()
            baseHeight = baseWidth / outputAspect
        }

        val cropWidth = max(1, (baseWidth / zoom).toInt())
        val cropHeight = max(1, (baseHeight / zoom).toInt())
        val width = min(source.width, cropWidth)
        val height = min(source.height, cropHeight)
        val left = (source.width - width) / 2
        val top = (source.height - height) / 2
        return ZoomCropRect(
            left, top, left + width, top + height,
            output.width, output.height, zoom,
            zoom,
            width < output.width || height < output.height
        )
    }

    /** Maximum crop zoom that still provides at least one source pixel per output pixel. */
    fun maximumLosslessZoom(source: PixelSize, output: PixelSize): Float {
        require(source.width > 0 && source.height > 0)
        require(output.width > 0 && output.height > 0)
        val sourceAspect = source.width.toDouble() / source.height
        val outputAspect = output.width.toDouble() / output.height
        val baseWidth: Double
        val baseHeight: Double
        if (sourceAspect > outputAspect) {
            baseHeight = source.height.toDouble()
            baseWidth = baseHeight * outputAspect
        } else {
            baseWidth = source.width.toDouble()
            baseHeight = baseWidth / outputAspect
        }
        return min(baseWidth / output.width, baseHeight / output.height).toFloat()
    }
}
