package com.mechxcel.ofxcam.effects

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Translation-only registration baseline. Estimates the shift of each moving frame
 * relative to a selected reference using normalized cross-correlation on a small
 * grayscale proxy. It is deterministic and intentionally reports confidence;
 * it does not estimate rotation, scale, perspective or parallax.
 */
data class FrameRegistration(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val rotationDegrees: Float = 0f,
    val scale: Float = 1f,
    val confidence: Float = 0f
)

data class MultiFrameJob(
    val frames: List<Bitmap>,
    val referenceIndex: Int = 0,
    val centre: CreativeEffects.Centre = CreativeEffects.Centre(),
    val lockCentre: Boolean = true,
    val excludeFrameIndices: Set<Int> = emptySet()
)

data class GrayFrame(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0)
        require(pixels.size == width * height)
    }
}

data class TranslationEstimate(
    val dx: Int,
    val dy: Int,
    val confidence: Float,
    val correlation: Float
)

object TranslationEstimator {
    private data class Candidate(val dx: Int, val dy: Int, val score: Float)

    fun estimate(reference: GrayFrame, moving: GrayFrame, searchRadius: Int = 16): TranslationEstimate {
        require(reference.width == moving.width && reference.height == moving.height) {
            "Registration frames must have matching dimensions."
        }
        require(reference.width >= 12 && reference.height >= 12) {
            "Registration proxy must be at least 12×12 pixels."
        }
        val radiusX = min(searchRadius.coerceAtLeast(0), max(1, reference.width / 6))
        val radiusY = min(searchRadius.coerceAtLeast(0), max(1, reference.height / 6))
        var best = Candidate(0, 0, -2f)
        val candidates = ArrayList<Candidate>((radiusX * 2 + 1) * (radiusY * 2 + 1))

        for (dy in -radiusY..radiusY) {
            for (dx in -radiusX..radiusX) {
                val score = correlation(reference, moving, dx, dy)
                val candidate = Candidate(dx, dy, score)
                candidates += candidate
                if (score > best.score) best = candidate
            }
        }

        val second = candidates
            .asSequence()
            .filter { kotlin.math.abs(it.dx - best.dx) > 1 || kotlin.math.abs(it.dy - best.dy) > 1 }
            .maxOfOrNull { it.score } ?: -1f
        val margin = (best.score - second).coerceAtLeast(0f)
        val confidence = (((best.score + 1f) * 0.5f) * (margin / 0.12f).coerceIn(0f, 1f))
            .coerceIn(0f, 1f)
        return TranslationEstimate(best.dx, best.dy, confidence, best.score)
    }

    private fun correlation(a: GrayFrame, b: GrayFrame, dx: Int, dy: Int): Float {
        val xStart = max(0, -dx)
        val xEnd = min(a.width, a.width - dx)
        val yStart = max(0, -dy)
        val yEnd = min(a.height, a.height - dy)
        val count = (xEnd - xStart) * (yEnd - yStart)
        if (count < 64) return -1f

        var sumA = 0.0
        var sumB = 0.0
        var sumAA = 0.0
        var sumBB = 0.0
        var sumAB = 0.0
        for (y in yStart until yEnd) {
            val rowA = y * a.width
            val rowB = (y + dy) * b.width
            for (x in xStart until xEnd) {
                val av = a.pixels[rowA + x].toDouble()
                val bv = b.pixels[rowB + x + dx].toDouble()
                sumA += av
                sumB += bv
                sumAA += av * av
                sumBB += bv * bv
                sumAB += av * bv
            }
        }
        val covariance = sumAB - sumA * sumB / count
        val varianceA = sumAA - sumA * sumA / count
        val varianceB = sumBB - sumB * sumB / count
        if (varianceA <= 1e-9 || varianceB <= 1e-9) return -1f
        return (covariance / sqrt(varianceA * varianceB)).toFloat().coerceIn(-1f, 1f)
    }
}

class TranslationFrameRegistrar : FrameRegistrar {
    override fun register(job: MultiFrameJob): List<FrameRegistration> {
        require(job.frames.isNotEmpty()) { "At least one source frame is required." }
        require(job.referenceIndex in job.frames.indices) { "Reference frame index is outside the sequence." }
        require(job.referenceIndex !in job.excludeFrameIndices) { "Reference frame cannot be excluded." }

        val referenceBitmap = job.frames[job.referenceIndex]
        val proxyWidth = min(128, referenceBitmap.width)
        val proxyHeight = min(96, referenceBitmap.height)
        require(proxyWidth >= 12 && proxyHeight >= 12) { "Source images are too small to register." }
        val reference = toGrayFrame(referenceBitmap, proxyWidth, proxyHeight)

        return job.frames.mapIndexed { index, bitmap ->
            when {
                index == job.referenceIndex -> FrameRegistration(confidence = 1f)
                index in job.excludeFrameIndices -> FrameRegistration()
                bitmap.width != referenceBitmap.width || bitmap.height != referenceBitmap.height ->
                    FrameRegistration()
                else -> {
                    val moving = toGrayFrame(bitmap, proxyWidth, proxyHeight)
                    val estimate = TranslationEstimator.estimate(reference, moving)
                    FrameRegistration(
                        translationX = -estimate.dx * (bitmap.width.toFloat() / proxyWidth),
                        translationY = -estimate.dy * (bitmap.height.toFloat() / proxyHeight),
                        confidence = estimate.confidence
                    )
                }
            }
        }
    }

    private fun toGrayFrame(bitmap: Bitmap, width: Int, height: Int): GrayFrame {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val sourceY = (((y + 0.5f) * bitmap.height) / height).toInt().coerceIn(0, bitmap.height - 1)
            for (x in 0 until width) {
                val sourceX = (((x + 0.5f) * bitmap.width) / width).toInt().coerceIn(0, bitmap.width - 1)
                val color = bitmap.getPixel(sourceX, sourceY)
                pixels[y * width + x] = (
                    Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114
                ) / 1000
            }
        }
        return GrayFrame(width, height, pixels)
    }
}

interface FrameRegistrar {
    /** Estimates transforms into reference-frame coordinates and reports confidence. */
    fun register(job: MultiFrameJob): List<FrameRegistration>
}

/** Retained as an explicit no-op option for diagnostics and comparison tests. */
class PendingFrameRegistrar : FrameRegistrar {
    override fun register(job: MultiFrameJob): List<FrameRegistration> {
        require(job.frames.isNotEmpty()) { "At least one source frame is required." }
        require(job.referenceIndex in job.frames.indices) { "Reference frame index is outside the sequence." }
        return job.frames.mapIndexed { index, _ ->
            if (index == job.referenceIndex) FrameRegistration(confidence = 1f)
            else FrameRegistration(confidence = 0f)
        }
    }
}
