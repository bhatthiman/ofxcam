package com.mechxcel.ofxcam.effects

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class CropWindow(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Pure geometry shared by the bitmap renderer and JVM unit tests. */
object EffectGeometry {
    fun zoomScale(index: Int, steps: Int, strength: Float, outward: Boolean = false): Float {
        require(steps >= 2) { "At least two steps are required." }
        require(index in 0 until steps) { "Step index is outside the sequence." }
        val amount = strength.coerceIn(1.15f, 3f)
        val t = index.toFloat() / (steps - 1)
        val start = if (outward) amount else 1f
        val end = if (outward) 1f else amount
        return (start * Math.pow((end / start).toDouble(), t.toDouble())).toFloat()
    }

    fun zoomCrop(
        width: Int,
        height: Int,
        focusX: Float,
        focusY: Float,
        scale: Float
    ): CropWindow {
        require(width > 0 && height > 0)
        require(scale >= 1f)
        val w = width / scale
        val h = height / scale
        val fx = focusX.coerceIn(0.05f, 0.95f) * width
        val fy = focusY.coerceIn(0.05f, 0.95f) * height
        val left = (fx - fx / scale).coerceIn(0f, width - w)
        val top = (fy - fy / scale).coerceIn(0f, height - h)
        return CropWindow(left, top, left + w, top + h)
    }

    /**
     * Largest uniform scale that keeps every rotated image corner on-canvas.
     * Samples the full rotation interval, not just the first and last frame.
     */
    fun spinFitScale(
        width: Int,
        height: Int,
        pivotX: Float,
        pivotY: Float,
        maxAngleDegrees: Float
    ): Float {
        require(width > 0 && height > 0)
        val px = pivotX.coerceIn(0.15f, 0.85f) * width
        val py = pivotY.coerceIn(0.15f, 0.85f) * height
        val maxRad = Math.toRadians(maxAngleDegrees.toDouble())
        val samples = maxOf(12, ceil(kotlin.math.abs(maxRad) * 180.0 / PI / 2.0).toInt())
        val corners = arrayOf(0f to 0f, width.toFloat() to 0f, 0f to height.toFloat(), width.toFloat() to height.toFloat())
        var fit = 1f
        for (sample in 0..samples) {
            val angle = maxRad * sample / samples
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            for ((x, y) in corners) {
                val dx = x - px
                val dy = y - py
                val rx = dx * c - dy * s
                val ry = dx * s + dy * c
                if (rx > 0f) fit = min(fit, (width - px) / rx)
                if (rx < 0f) fit = min(fit, px / -rx)
                if (ry > 0f) fit = min(fit, (height - py) / ry)
                if (ry < 0f) fit = min(fit, py / -ry)
            }
        }
        return (fit.coerceIn(0f, 1f) * 1.015f).coerceAtMost(1f)
    }
}
