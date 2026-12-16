package com.mediaflow.app.player

import android.net.Uri
import com.mediaflow.app.data.markers.SkipMarkerKind
import com.mediaflow.app.data.markers.SkipMarkers
import com.mediaflow.app.player.controller.PlayQueue
import com.mediaflow.app.player.controller.QueueItem
import com.mediaflow.app.player.controller.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class SkipMarkerAndQueueTest {

    private fun makeItems(count: Int): List<QueueItem> = (1..count).map { idx ->
        QueueItem(
            mediaId = "id_$idx",
            uri = Uri.parse("content://media/$idx"),
            title = "Video $idx",
        )
    }

    @Test
    fun skipMarkers_detectIntroAndCreditsAndHideForShortVideos() {
        val markers = SkipMarkers(
            mediaId = "ep1",
            introStartMs = 10_000L,
            introEndMs = 45_000L,
            creditsStartMs = 1_200_000L,
        )
        val normalDuration = 1_400_000L

        assertNull(markers.activeKindAt(5_000L, normalDuration))
        assertEquals(SkipMarkerKind.INTRO, markers.activeKindAt(15_000L, normalDuration))
        assertNull(markers.activeKindAt(45_000L, normalDuration))
        assertEquals(SkipMarkerKind.CREDITS, markers.activeKindAt(1_250_000L, normalDuration))

        // Very short files (< 30s) hide skip markers
        assertNull(markers.activeKindAt(15_000L, 20_000L))
    }

    @Test
    fun queueShuffle_onlyReordersTailAndRestorePreservesOriginalOrder() {
        val items = makeItems(6)
        val queue = PlayQueue(items = items, currentIndex = 1, repeatMode = RepeatMode.OFF)

        val shuffled = queue.withShuffle(true, Random(42))
        assertTrue(shuffled.shuffleEnabled)
        assertEquals(listOf("id_1", "id_2"), shuffled.items.take(2).map { it.mediaId })
        assertEquals("id_2", shuffled.currentItem?.mediaId)

        val unshuffled = shuffled.withShuffle(false)
        assertFalse(unshuffled.shuffleEnabled)
        assertEquals(items.map { it.mediaId }, unshuffled.items.map { it.mediaId })
        assertEquals(1, unshuffled.currentIndex)
    }

    @Test
    fun queueMutations_addPlayNextRemoveAndReorderUpdateCurrentIndex() {
        val items = makeItems(3)
        var q = PlayQueue(items = items, currentIndex = 1) // Playing id_2

        // Play next inserts after id_2
        val nextItem = QueueItem("id_99", Uri.parse("content://media/99"), "Next")
        q = q.playNext(nextItem)
        assertEquals(listOf("id_1", "id_2", "id_99", "id_3"), q.items.map { it.mediaId })
        assertEquals(1, q.currentIndex)

        // Add appends to end
        val tailItem = QueueItem("id_100", Uri.parse("content://media/100"), "Tail")
        q = q.addItems(listOf(tailItem))
        assertEquals("id_100", q.items.last().mediaId)

        // Remove item before current shifts currentIndex down
        q = q.removeAt(0)
        assertEquals(0, q.currentIndex)
        assertEquals("id_2", q.currentItem?.mediaId)

        // Reorder active item from index 0 to index 2
        q = q.reorder(0, 2)
        assertEquals(2, q.currentIndex)
        assertEquals("id_2", q.currentItem?.mediaId)
    }
}
