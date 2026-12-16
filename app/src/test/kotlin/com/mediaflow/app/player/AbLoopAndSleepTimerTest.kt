package com.mediaflow.app.player

import com.mediaflow.app.player.controller.AbLoopState
import com.mediaflow.app.player.controller.SleepTimerMode
import com.mediaflow.app.player.controller.SleepTimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbLoopAndSleepTimerTest {

    @Test
    fun abLoop_requiresBothPointsAndSwapsIfBIsBeforeA() {
        val initial = AbLoopState()
        assertFalse(initial.canEnable)
        assertFalse(initial.withEnabled(true).enabled)

        val withA = initial.withPointA(30_000L)
        assertFalse(withA.canEnable)

        // Setting B before A swaps them cleanly
        val swapped = withA.withPointB(10_000L)
        assertEquals(10_000L, swapped.pointAMs)
        assertEquals(30_000L, swapped.pointBMs)
        assertTrue(swapped.canEnable)

        val active = swapped.withEnabled(true)
        assertTrue(active.enabled)
        assertNull(active.loopTargetFor(20_000L))
        assertEquals(10_000L, active.loopTargetFor(30_000L))
        assertEquals(10_000L, active.loopTargetFor(31_500L))

        val cleared = active.clear()
        assertFalse(cleared.enabled)
        assertNull(cleared.pointAMs)
        assertNull(cleared.pointBMs)
    }

    @Test
    fun sleepTimer_clampsMinutesAndFadesLastTenSeconds() {
        val (tooHigh, clampedHigh) = SleepTimerState.forDuration(999, fadeOutEnabled = true)
        assertTrue(clampedHigh.wasClamped)
        assertEquals(720, clampedHigh.minutes)
        assertEquals(720 * 60_000L, tooHigh.remainingMs)

        val (tooLow, clampedLow) = SleepTimerState.forDuration(0, fadeOutEnabled = true)
        assertTrue(clampedLow.wasClamped)
        assertEquals(1, clampedLow.minutes)
        assertEquals(60_000L, tooLow.remainingMs)

        val fading = SleepTimerState(
            mode = SleepTimerMode.DURATION,
            totalMs = 60_000L,
            remainingMs = 5_000L,
            fadeOutEnabled = true,
        )
        assertEquals(0.5f, fading.fadeVolumeFactor, 0.01f)

        val ticked = fading.tickOneSecond()
        assertEquals(4_000L, ticked.remainingMs)
        assertEquals(0.4f, ticked.fadeVolumeFactor, 0.01f)

        val noFade = fading.copy(fadeOutEnabled = false)
        assertEquals(1.0f, noFade.fadeVolumeFactor, 0.001f)

        val endOfVideo = SleepTimerState.forEndOfVideo(fadeOutEnabled = true)
        assertEquals(SleepTimerMode.END_OF_VIDEO, endOfVideo.mode)
        assertTrue(endOfVideo.isActive)
    }
}
