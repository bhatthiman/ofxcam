package com.mechxcel.ofxcam.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * CPU bitmap processors following the original Creative Camera HTML effect path.
 * Input bitmaps are never modified; callers own and release returned bitmaps.
 */
object CreativeEffects {
    data class Centre(val x: Float = 0.5f, val y: Float = 0.5f)

    fun zoomBurst(
        source: Bitmap,
        centre: Centre = Centre(),
        strength: Float = 1.6f,
        iterations: Int = 72,
        outward: Boolean = false
    ): Bitmap {
        val steps = iterations.coerceIn(24, 120)
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val destination = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        val focusX = centre.x.coerceIn(0.05f, 0.95f)
        val focusY = centre.y.coerceIn(0.05f, 0.95f)

        for (i in 0 until steps) {
            val scale = EffectGeometry.zoomScale(i, steps, strength, outward)
            val crop = EffectGeometry.zoomCrop(source.width, source.height, focusX, focusY, scale)
            val src = Rect(
                floor(crop.left).toInt().coerceIn(0, source.width - 1),
                floor(crop.top).toInt().coerceIn(0, source.height - 1),
                ceil(crop.right).toInt().coerceIn(1, source.width),
                ceil(crop.bottom).toInt().coerceIn(1, source.height)
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (255f / (i + 1f)).roundToInt().coerceIn(1, 255)
            }
            canvas.drawBitmap(source, src, destination, paint)
        }
        canvas.drawBitmap(source, 0f, 0f, screenPaint(31))
        return output
    }

    fun spin(
        source: Bitmap,
        centre: Centre = Centre(),
        angleDegrees: Float = 25f,
        iterations: Int = 24,
        clockwise: Boolean = true
    ): Bitmap {
        val frames = iterations.coerceIn(4, 120)
        val angle = angleDegrees.coerceIn(5f, 180f)
        val px = centre.x.coerceIn(0.15f, 0.85f)
        val py = centre.y.coerceIn(0.15f, 0.85f)
        val cx = px * source.width
        val cy = py * source.height
        val direction = if (clockwise) 1f else -1f
        val fitScale = EffectGeometry.spinFitScale(source.width, source.height, px, py, angle * direction)
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        for (i in 0 until frames) {
            val t = i.toFloat() / (frames - 1)
            val degrees = angle * t * direction
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (255f / (i + 1f)).roundToInt().coerceIn(1, 255)
            }
            canvas.save()
            canvas.rotate(degrees, cx, cy)
            canvas.scale(fitScale, fitScale, cx, cy)
            canvas.drawBitmap(source, 0f, 0f, paint)
            canvas.restore()
        }
        canvas.drawBitmap(source, 0f, 0f, screenPaint(26))
        return output
    }

    fun spiralZoomBurst(
        source: Bitmap,
        centre: Centre = Centre(),
        zoomStrength: Float = 1.6f,
        rotationDegrees: Float = 24f,
        iterations: Int = 30,
        outward: Boolean = false
    ): Bitmap {
        val steps = iterations.coerceIn(24, 120)
        val px = centre.x.coerceIn(0.05f, 0.95f)
        val py = centre.y.coerceIn(0.05f, 0.95f)
        val cx = px * source.width
        val cy = py * source.height
        val destination = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        for (i in 0 until steps) {
            val t = i.toFloat() / (steps - 1)
            val scale = EffectGeometry.zoomScale(i, steps, zoomStrength, outward)
            val crop = EffectGeometry.zoomCrop(source.width, source.height, px, py, scale)
            val src = Rect(
                floor(crop.left).toInt().coerceIn(0, source.width - 1),
                floor(crop.top).toInt().coerceIn(0, source.height - 1),
                ceil(crop.right).toInt().coerceIn(1, source.width),
                ceil(crop.bottom).toInt().coerceIn(1, source.height)
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (255f / (i + 1f)).roundToInt().coerceIn(1, 255)
            }
            canvas.save()
            canvas.rotate(rotationDegrees.coerceIn(-180f, 180f) * t, cx, cy)
            canvas.drawBitmap(source, src, destination, paint)
            canvas.restore()
        }
        return output
    }

    private fun screenPaint(alpha: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        this.alpha = alpha
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
}
