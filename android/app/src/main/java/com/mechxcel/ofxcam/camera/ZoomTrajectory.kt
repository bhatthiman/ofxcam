package com.mechxcel.ofxcam.camera

import kotlin.math.pow

/** Deterministic time-based zoom trajectory, independent of Android camera APIs. */
enum class ZoomCurve {
    LINEAR, EASE_IN_OUT, EASE_IN, EASE_OUT, OPTICAL_LOG
}

data class ZoomTrajectoryConfig(
    val start: Float,
    val end: Float,
    val legDurationMs: Long = 5_000L,
    val pauseAtEndMs: Long = 300L,
    val reverse: Boolean = true,
    val cycles: Int = 1,
    val curve: ZoomCurve = ZoomCurve.LINEAR
) {
    init {
        require(start.isFinite() && end.isFinite() && start > 0f && end > 0f)
        require(legDurationMs >= 200L)
        require(pauseAtEndMs in 0L..30_000L)
        require(cycles in 1..5)
    }

    val cycleDurationMs: Long
        get() = legDurationMs + pauseAtEndMs + if (reverse) legDurationMs else 0L

    val totalDurationMs: Long
        get() = cycleDurationMs * cycles
}

/**
 * Evaluates the requested zoom at elapsed time. Returns null after completion.
 * Reverse cycles finish at the starting zoom; one-way cycles finish at the end.
 */
object ZoomTrajectory {
    fun valueAt(config: ZoomTrajectoryConfig, elapsedMs: Long): Float? {
        if (elapsedMs < 0L || elapsedMs >= config.totalDurationMs) return null
        val within = elapsedMs % config.cycleDurationMs
        val leg = config.legDurationMs
        val progress = when {
            within < leg -> interpolate(config.start, config.end, within.toFloat() / leg, config.curve)
            within < leg + config.pauseAtEndMs -> config.end
            config.reverse -> interpolate(
                config.end,
                config.start,
                (within - leg - config.pauseAtEndMs).toFloat() / leg,
                config.curve
            )
            else -> config.end
        }
        return progress
    }

    private fun interpolate(from: Float, to: Float, raw: Float, curve: ZoomCurve): Float {
        val t = raw.coerceIn(0f, 1f)
        val shaped = when (curve) {
            ZoomCurve.LINEAR -> t
            ZoomCurve.EASE_IN_OUT -> t * t * (3f - 2f * t)
            ZoomCurve.EASE_IN -> t * t
            ZoomCurve.EASE_OUT -> 1f - (1f - t) * (1f - t)
            ZoomCurve.OPTICAL_LOG -> return from * (to / from).pow(t)
        }
        return from + (to - from) * shaped
    }
}
