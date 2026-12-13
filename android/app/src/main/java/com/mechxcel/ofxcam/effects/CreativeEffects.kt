package com.mechxcel.ofxcam.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * CPU bitmap processors ported from the original Creative Camera HTML single-frame path.
 * The implementations intentionally remain independent from multi-frame registration.
 */
object CreativeEffects {
    data class Centre(val x: Float = 0.5f, val y: Float = 0.5f)

    fun zoomBurst(
        source: Bitmap,
        centre: Centre = Centre(),
        strength: Float = 0.55f,
        iterations: Int = 24
    ): Bitmap {
        val input = source.copy(Bitmap.Config.ARGB_8888, false)
        val output = Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        val cx = centre.x.coerceIn(0f, 1f) * input.width
        val cy = centre.y.coerceIn(0f, 1f) * input.height
        val count = iterations.coerceIn(2, 120)
        val amount = strength.coerceIn(0f, 1f)
        for (i in count downTo 0) {
            val t = i.toFloat() / count
            val scale = 1f + amount * t
            val halfW = input.width / scale / 2f
            val halfH = input.height / scale / 2f
            val src = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            val dst = RectF(0f, 0f, input.width.toFloat(), input.height.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.alpha = (255f / (i + 1f)).toInt().coerceIn(1, 255)
            canvas.drawBitmap(input, src, dst, paint)
        }
        val highlight = Paint().apply {
            color = Color.WHITE
            alpha = 31
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
        }
        canvas.drawBitmap(input, 0f, 0f, highlight)
        input.recycle()
        return output
    }

    fun spin(
        source: Bitmap,
        centre: Centre = Centre(),
        angleDegrees: Float = 18f,
        iterations: Int = 24,
        clockwise: Boolean = true
    ): Bitmap {
        val input = source.copy(Bitmap.Config.ARGB_8888, false)
        val output = Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        val cx = centre.x.coerceIn(0f, 1f) * input.width
        val cy = centre.y.coerceIn(0f, 1f) * input.height
        val count = iterations.coerceIn(2, 120)
        val direction = if (clockwise) 1f else -1f
        for (i in count downTo 0) {
            val t = i.toFloat() / count
            val degrees = direction * angleDegrees.coerceIn(0f, 360f) * t
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (255f / (i + 1f)).toInt().coerceIn(1, 255)
            }
            canvas.save()
            canvas.rotate(degrees, cx, cy)
            canvas.drawBitmap(input, 0f, 0f, paint)
            canvas.restore()
        }
        val highlight = Paint().apply {
            color = Color.WHITE
            alpha = 26
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
        }
        canvas.drawBitmap(input, 0f, 0f, highlight)
        input.recycle()
        return output
    }

    fun spiralZoomBurst(
        source: Bitmap,
        centre: Centre = Centre(),
        zoomStrength: Float = 0.55f,
        rotationDegrees: Float = 24f,
        iterations: Int = 30
    ): Bitmap {
        val input = source.copy(Bitmap.Config.ARGB_8888, false)
        val output = Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        val cx = centre.x.coerceIn(0f, 1f) * input.width
        val cy = centre.y.coerceIn(0f, 1f) * input.height
        val count = iterations.coerceIn(2, 120)
        for (i in count downTo 0) {
            val t = i.toFloat() / count
            val scale = 1f + zoomStrength.coerceIn(0f, 1f) * t
            val halfW = input.width / scale / 2f
            val halfH = input.height / scale / 2f
            val src = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (255f / (i + 1f)).toInt().coerceIn(1, 255)
            }
            canvas.save()
            canvas.rotate(rotationDegrees.coerceIn(-180f, 180f) * t, cx, cy)
            canvas.drawBitmap(input, src, RectF(0f, 0f, input.width.toFloat(), input.height.toFloat()), paint)
            canvas.restore()
        }
        input.recycle()
        return output
    }
}
