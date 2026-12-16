package com.mediaflow.app.player.controller

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayQueueAndResumeTest {

    private fun sampleQueue(index: Int = 0, repeat: RepeatMode = RepeatMode.OFF): PlayQueue {
        val items = listOf(
            QueueItem("1", Uri.parse("content://media/1"), "One"),
            QueueItem("2", Uri.parse("content://media/2"), "Two"),
            QueueItem("3", Uri.parse("content://media/3"), "Three"),
        )
        return PlayQueue(items = items, currentIndex = index, repeatMode = repeat)
    }

    @Test
    fun queueNext_respectsRepeatModes() {
        val lastOff = sampleQueue(index = 2, repeat = RepeatMode.OFF)
        assertFalse(lastOff.hasNext)
        assertNull(lastOff.nextIndex())

        val lastAll = sampleQueue(index = 2, repeat = RepeatMode.ALL)
        assertTrue(lastAll.hasNext)
        assertEquals(0, lastAll.nextIndex())

        val midOne = sampleQueue(index = 1, repeat = RepeatMode.ONE)
        assertEquals(1, midOne.nextIndex())
    }

    @Test
    fun previousIndexOrRestart_restartsAfterThreeSecondsOrAtStart() {
        val q = sampleQueue(index = 1)
        assertEquals(PreviousAction.RestartCurrent, q.previousIndexOrRestart(5_000L))
        assertEquals(PreviousAction.GoToIndex(0), q.previousIndexOrRestart(2_500L))

        val atStart = sampleQueue(index = 0)
        assertEquals(PreviousAction.RestartCurrent, atStart.previousIndexOrRestart(500L))
    }

    @Test
    fun resumePolicy_marksFinishedAtThresholdAndResetsStartPosition() {
        assertFalse(ResumePolicy.isFinished(90_000L, 100_000L, 95))
        assertTrue(ResumePolicy.isFinished(95_000L, 100_000L, 95))

        assertEquals(42_000L, ResumePolicy.resolveStartPosition(42_000L, 100_000L, finished = false))
        assertEquals(0L, ResumePolicy.resolveStartPosition(96_000L, 100_000L, finished = true))
    }
}
