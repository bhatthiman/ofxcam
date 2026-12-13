package com.mechxcel.ofxcam.effects

import android.graphics.Bitmap

/**
 * Multi-frame path is deliberately separate from single-image effect processors.
 * Registration is a contract only in this initial project version.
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

interface FrameRegistrar {
    /** Returns estimated transforms into reference-frame coordinates. Not implemented yet. */
    fun register(job: MultiFrameJob): List<FrameRegistration>
}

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
