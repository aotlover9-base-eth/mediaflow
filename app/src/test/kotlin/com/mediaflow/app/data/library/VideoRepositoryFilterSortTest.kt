package com.mediaflow.app.data.library

import com.mediaflow.app.data.prefs.VideoSortOption
import com.mediaflow.app.feature.videos.VideoFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoRepositoryFilterSortTest {

    private fun item(
        id: String,
        name: String,
        folder: String = "Movies",
        durationMs: Long = 10_000L,
        sizeBytes: Long = 1_000L,
        resumeMs: Long = 0L,
        finished: Boolean = false,
        lastPlayedMs: Long = 0L,
    ) = VideoLibraryItem(
        id = id,
        sourceUri = "content://media/$id",
        displayName = name,
        folderName = folder,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        mimeType = "video/mp4",
        width = 1920,
        height = 1080,
        dateAddedMs = 1_000L,
        dateModifiedMs = 1_000L,
        resumePositionMs = resumeMs,
        finished = finished,
        lastPlayedMs = lastPlayedMs,
        hasDuplicateName = false,
    )

    @Test
    fun naturalSort_ordersEpisode2BeforeEpisode10() {
        val list = listOf(
            item("1", "Episode 10.mkv"),
            item("2", "Episode 2.mkv"),
            item("3", "Episode 1.mkv"),
        )
        val sorted = VideoRepository.applyFilterAndSort(
            items = list,
            query = "",
            filter = VideoFilter.ALL,
            sort = VideoSortOption.NAME,
        )
        assertEquals(listOf("Episode 1.mkv", "Episode 2.mkv", "Episode 10.mkv"), sorted.map { it.displayName })
    }

    @Test
    fun filters_separateUnwatchedAndInProgressAndSearchMatchesFolder() {
        val list = listOf(
            item("1", "Alpha.mp4", folder = "Drone", resumeMs = 0L, lastPlayedMs = 0L),
            item("2", "Beta.mp4", folder = "Trips", resumeMs = 4_000L, finished = false, lastPlayedMs = 500L),
            item("3", "Gamma.mp4", folder = "Trips", resumeMs = 0L, finished = true, lastPlayedMs = 900L),
        )

        val unwatched = VideoRepository.applyFilterAndSort(list, "", VideoFilter.UNWATCHED, VideoSortOption.NAME)
        assertEquals(listOf("1"), unwatched.map { it.id })

        val inProgress = VideoRepository.applyFilterAndSort(list, "", VideoFilter.IN_PROGRESS, VideoSortOption.NAME)
        assertEquals(listOf("2"), inProgress.map { it.id })

        val byFolder = VideoRepository.applyFilterAndSort(list, "drone", VideoFilter.ALL, VideoSortOption.NAME)
        assertEquals(listOf("1"), byFolder.map { it.id })
    }
}
