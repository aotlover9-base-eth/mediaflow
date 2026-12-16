package com.mediaflow.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.collections.FavoriteRepository
import com.mediaflow.app.data.collections.PlaylistNameError
import com.mediaflow.app.data.collections.PlaylistNameValidation
import com.mediaflow.app.data.collections.PlaylistRepository
import com.mediaflow.app.data.db.MediaFlowDatabase
import com.mediaflow.app.data.db.entities.ContinueHiddenEntity
import com.mediaflow.app.data.db.entities.HistoryEntryEntity
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.history.BookmarkRepository
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.feature.history.HistoryViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CollectionsAndBookmarksTest {

    private lateinit var db: MediaFlowDatabase
    private lateinit var context: Context

    private val syncDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MediaFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleVideo(id: String, name: String) = MediaItemEntity(
        id = id,
        sourceType = "mediastore",
        sourceUri = "content://media/external/video/media/$id",
        displayName = name,
        folderName = "Movies",
        durationMs = 120_000L,
        sizeBytes = 10_000_000L,
        mimeType = "video/mp4",
        width = 1920,
        height = 1080,
        frameRate = 30f,
        videoCodec = "avc",
        audioCodec = "aac",
        hdrType = "",
        dateAddedMs = 1_000L,
        dateModifiedMs = 1_000L,
        lastSeenMs = 1_000L,
        isMissing = false,
    )

    @Test
    fun favoritesAndPlaylists_crudAndReorderPersistCorrectly() = runBlocking {
        val v1 = sampleVideo("v1", "First.mp4")
        val v2 = sampleVideo("v2", "Second.mp4")
        db.mediaItemDao().upsertAll(listOf(v1, v2))

        val favRepo = FavoriteRepository(
            favoriteDao = db.favoriteDao(),
            mediaItemDao = db.mediaItemDao(),
            resumeDao = db.resumeDao(),
            historyDao = db.historyDao(),
            dispatchers = syncDispatchers,
        )
        val toggledOn = favRepo.toggleFavorite("v1")
        assertTrue(toggledOn is AppResult.Success && toggledOn.data)
        assertEquals(setOf("v1"), favRepo.observeFavoriteIds().first())

        val playlistRepo = PlaylistRepository(
            playlistDao = db.playlistDao(),
            mediaItemDao = db.mediaItemDao(),
            resumeDao = db.resumeDao(),
            historyDao = db.historyDao(),
            dispatchers = syncDispatchers,
        )

        assertEquals(
            PlaylistNameValidation.Invalid(PlaylistNameError.EMPTY),
            PlaylistRepository.validateName(" ", emptyList()),
        )
        assertEquals(
            PlaylistNameValidation.Invalid(PlaylistNameError.TOO_LONG),
            PlaylistRepository.validateName("a".repeat(61), emptyList()),
        )

        val created = playlistRepo.createPlaylist("Trips") as AppResult.Success
        val playlistId = created.data
        assertEquals(
            PlaylistNameValidation.Invalid(PlaylistNameError.DUPLICATE),
            PlaylistRepository.validateName("trips", listOf("Trips")),
        )

        playlistRepo.addItems(playlistId, listOf("v1", "v2"))
        assertEquals(listOf("v1", "v2"), playlistRepo.observePlaylistEntries(playlistId).first().map { it.video.id })

        playlistRepo.moveItem(playlistId, fromIndex = 0, toIndex = 1)
        assertEquals(listOf("v2", "v1"), playlistRepo.observePlaylistEntries(playlistId).first().map { it.video.id })

        playlistRepo.renamePlaylist(playlistId, "Road Trips")
        assertEquals("Road Trips", playlistRepo.observePlaylists().first().first().name)

        // Deleting a playlist keeps the underlying media items in library.
        playlistRepo.deletePlaylist(playlistId)
        assertTrue(playlistRepo.observePlaylists().first().isEmpty())
        assertEquals(2, db.mediaItemDao().observeVideos().first().size)
    }

    @Test
    fun bookmarksAndCleanup_persistAndCascadeOnMediaDelete() = runBlocking {
        val v1 = sampleVideo("v1", "Clip.mp4")
        db.mediaItemDao().upsertAll(listOf(v1))

        val bookmarkRepo = BookmarkRepository(
            context = context,
            bookmarkDao = db.bookmarkDao(),
            dispatchers = syncDispatchers,
        )

        val added = bookmarkRepo.addBookmark(mediaId = "v1", positionMs = 95_000L, nowMs = 100L) as AppResult.Success
        assertEquals("01:35", added.data.label)

        bookmarkRepo.renameBookmark(added.data.id, "Sunset peak")
        val list = bookmarkRepo.observeForMedia("v1").first()
        assertEquals(1, list.size)
        assertEquals("Sunset peak", list.first().label)

        db.continueHiddenDao().hide(ContinueHiddenEntity("v1"))
        db.resumeDao().upsert(ResumePositionEntity("v1", 20_000L, 120_000L, 500L, finished = false))
        assertTrue(db.resumeDao().observeContinueWatching().first().isEmpty())

        val fileOps = FileOperations(
            context = context,
            mediaItemDao = db.mediaItemDao(),
            resumeDao = db.resumeDao(),
            historyDao = db.historyDao(),
            bookmarkDao = db.bookmarkDao(),
            favoriteDao = db.favoriteDao(),
            playlistDao = db.playlistDao(),
            skipMarkerDao = db.skipMarkerDao(),
            continueHiddenDao = db.continueHiddenDao(),
            thumbnailCache = ThumbnailCache(context, syncDispatchers),
            dispatchers = syncDispatchers,
        )
        fileOps.cleanupDeletedMediaIds(listOf("v1"))
        assertTrue(db.bookmarkDao().observeForMedia("v1").first().isEmpty())
        assertTrue(db.mediaItemDao().observeVideos().first().isEmpty())
    }

    @Test
    fun historyDayGrouping_groupsEntriesByCalendarDay() {
        val now = 1_700_050_000_000L
        val entries = listOf(
            HistoryEntryEntity(id = 1L, mediaId = "v1", startedMs = now, endedMs = now, lastPositionMs = 5_000L),
            HistoryEntryEntity(
                id = 2L,
                mediaId = "missing",
                startedMs = now - 86_400_000L,
                endedMs = now - 86_400_000L,
                lastPositionMs = 0L,
            ),
        )
        val groups = HistoryViewModel.buildDayGroups(
            entries = entries,
            videos = listOf(sampleVideo("v1", "Clip.mp4")),
            resumes = emptyList(),
        )
        assertEquals(2, groups.size)
        assertFalse(groups.first().items.first().isMissing)
        assertTrue(groups[1].items.first().isMissing)
    }
}
