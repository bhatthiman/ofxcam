package com.mechxcel.ofxcam.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomTrajectoryTest {
    private val base = ZoomTrajectoryConfig(
        start = 1f, end = 3f, legDurationMs = 5_000L,
        pauseAtEndMs = 300L, reverse = true, cycles = 1
    )

    @Test fun linearForwardAndReverseAreTimeDeterministic() {
        assertEquals(1f, ZoomTrajectory.valueAt(base, 0L)!!, 0.001f)
        assertEquals(2f, ZoomTrajectory.valueAt(base, 2_500L)!!, 0.001f)
        assertEquals(3f, ZoomTrajectory.valueAt(base, 5_000L)!!, 0.001f)
        assertEquals(3f, ZoomTrajectory.valueAt(base, 5_150L)!!, 0.001f)
        assertEquals(2f, ZoomTrajectory.valueAt(base, 7_800L)!!, 0.002f)
        assertEquals(1f, ZoomTrajectory.valueAt(base, 10_300L)!!, 0.001f)
        assertNull(ZoomTrajectory.valueAt(base, 10_300L))
    }

    @Test fun easingCurvesKeepEndpoints() {
        for (curve in ZoomCurve.entries) {
            val config = base.copy(curve = curve)
            assertEquals(1f, ZoomTrajectory.valueAt(config, 0L)!!, 0.001f)
            assertEquals(3f, ZoomTrajectory.valueAt(config, 4_999L)!!, 0.01f)
        }
    }

    @Test fun oneWaySequenceDoesNotAddReverseLeg() {
        val config = base.copy(reverse = false)
        assertEquals(5_300L, config.totalDurationMs)
        assertEquals(3f, ZoomTrajectory.valueAt(config, 5_299L)!!, 0.001f)
        assertNull(ZoomTrajectory.valueAt(config, 5_300L))
    }

    @Test fun cyclesAreBoundedAndRepeat() {
        val config = base.copy(cycles = 2)
        assertEquals(20_600L, config.totalDurationMs)
        assertEquals(1f, ZoomTrajectory.valueAt(config, 10_300L)!!, 0.001f)
        assertEquals(1f, ZoomTrajectory.valueAt(config, 10_301L)!!, 0.001f)
    }

    @Test fun invalidConfigurationIsRejected() {
        assertTrue(runCatching { base.copy(cycles = 6) }.isFailure)
        assertTrue(runCatching { base.copy(start = 0f) }.isFailure)
    }
}
