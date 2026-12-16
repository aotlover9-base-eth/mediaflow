package com.mediaflow.app.player.gestures

import com.mediaflow.app.data.prefs.GestureSensitivity
import org.junit.Assert.assertEquals
import org.junit.Test

class GestureMathTest {

    @Test
    fun classifyZone_splitsLeftCenterRightAtThirds() {
        assertEquals(ScreenZone.LEFT, GestureMath.classifyZone(100f, 1000f))
        assertEquals(ScreenZone.CENTER, GestureMath.classifyZone(500f, 1000f))
        assertEquals(ScreenZone.RIGHT, GestureMath.classifyZone(900f, 1000f))
    }

    @Test
    fun computeBrightness_clampsWithinValidWindowRange() {
        val brighter = GestureMath.computeBrightness(0.5f, -500f, 1000f, GestureSensitivity.MEDIUM)
        assertEquals(1.0f, brighter, 0.001f)

        val darker = GestureMath.computeBrightness(0.2f, 1000f, 1000f, GestureSensitivity.MEDIUM)
        assertEquals(0.01f, darker, 0.001f)
    }

    @Test
    fun computeVolumePercent_allowsBoostUpTo200Percent() {
        val boosted = GestureMath.computeVolumePercent(100, -500f, 1000f, GestureSensitivity.MEDIUM)
        assertEquals(200, boosted)

        val muted = GestureMath.computeVolumePercent(50, 1000f, 1000f, GestureSensitivity.MEDIUM)
        assertEquals(0, muted)
    }

    @Test
    fun computeSeekTargetMs_scalesWithSensitivityAndClampsMinSpan() {
        // 10-second video: medium sensitivity 10% = 1s, clamped up to 5s minimum span.
        val shortTarget = GestureMath.computeSeekTargetMs(
            startPositionMs = 2_000L,
            durationMs = 10_000L,
            deltaXPx = 500f,
            widthPx = 1000f,
            sensitivity = GestureSensitivity.MEDIUM,
        )
        assertEquals(4_500L, shortTarget)

        // 100-second video: high sensitivity 20% = 20s full-width span.
        val longTarget = GestureMath.computeSeekTargetMs(
            startPositionMs = 10_000L,
            durationMs = 100_000L,
            deltaXPx = 500f,
            widthPx = 1000f,
            sensitivity = GestureSensitivity.HIGH,
        )
        assertEquals(20_000L, longTarget)
    }

    @Test
    fun accumulateDoubleTapDelta_stacksWithinWindowAndResetsOutsideOrOpposite() {
        val first = GestureMath.accumulateDoubleTapDelta(0L, 1_000L, 0, 10, ScreenZone.RIGHT)
        assertEquals(10, first)

        val second = GestureMath.accumulateDoubleTapDelta(1_000L, 2_000L, first, 10, ScreenZone.RIGHT)
        assertEquals(20, second)

        val expired = GestureMath.accumulateDoubleTapDelta(2_000L, 4_000L, second, 10, ScreenZone.RIGHT)
        assertEquals(10, expired)

        val center = GestureMath.accumulateDoubleTapDelta(4_000L, 4_500L, expired, 10, ScreenZone.CENTER)
        assertEquals(0, center)
    }

    @Test
    fun clampZoom_boundsBetween1xAnd4x() {
        assertEquals(1.0f, GestureMath.clampZoom(0.5f), 0.001f)
        assertEquals(4.0f, GestureMath.clampZoom(6.0f), 0.001f)
    }
}
