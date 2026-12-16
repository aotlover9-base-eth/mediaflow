package com.mediaflow.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.db.entities.HistoryEntryEntity
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.history.ResumeRepository
import com.mediaflow.app.data.library.MediaStoreScanner
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.data.prefs.VideoSortOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaFlowDatabaseAndPrefsTest {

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
        runBlocking {
            SettingsStore(context).update { it.clear() }
        }
        db.close()
    }

    @Test
    fun roomDaos_persistMediaResumeAndHistory() = runBlocking {
        val item = MediaItemEntity(
            id = "sha256-video-1",
            sourceType = "mediastore",
            sourceUri = "content://media/external/video/media/1",
            displayName = "Drone.mp4",
            folderName = "Movies",
            durationMs = 100_000L,
            sizeBytes = 5_000_000L,
            mimeType = "video/mp4",
            width = 3840,
            height = 2160,
            frameRate = 60f,
            videoCodec = "hevc",
            audioCodec = "aac",
            hdrType = "HDR10",
            dateAddedMs = 1_000L,
            dateModifiedMs = 2_000L,
            lastSeenMs = 3_000L,
            isMissing = false,
        )
        db.mediaItemDao().upsertAll(listOf(item))
        assertEquals(1, db.mediaItemDao().observeVideos().first().size)

        val resumeRepo = ResumeRepository(db.resumeDao(), syncDispatchers)
        resumeRepo.savePosition("sha256-video-1", 40_000L, 100_000L, finishedPercent = 95, nowMs = 5_000L)
        val savedResume = resumeRepo.getResume("sha256-video-1")
        assertNotNull(savedResume)
        assertEquals(40_000L, savedResume!!.positionMs)
        assertFalse(savedResume.finished)

        resumeRepo.savePosition("sha256-video-1", 96_000L, 100_000L, finishedPercent = 95, nowMs = 6_000L)
        val finishedResume = resumeRepo.getResume("sha256-video-1")
        assertTrue(finishedResume!!.finished)
        assertEquals(0L, finishedResume.positionMs)

        val historyId = db.historyDao().insert(
            HistoryEntryEntity(
                mediaId = "sha256-video-1",
                startedMs = 1_000L,
                endedMs = 1_000L,
                lastPositionMs = 5_000L,
            ),
        )
        db.historyDao().updateEnd(historyId, endedMs = 2_000L, lastPositionMs = 25_000L)
        val entries = db.historyDao().observeAll().first()
        assertEquals(1, entries.size)
        assertEquals(25_000L, entries.first().lastPositionMs)
    }

    @Test
    fun settingsStore_exposesDefaultsAndPersistsChanges() = runBlocking {
        val store = SettingsStore(context)
        val initial = store.settings.first()
        assertEquals("libvlc", initial.engineDefault)
        assertTrue(initial.isGridLayout)
        assertEquals(95, initial.finishedPercent)

        store.setGridLayout(false)
        store.setDefaultSort(VideoSortOption.DURATION)
        store.setLastPlayedMediaId("sha256-video-1")

        val updated = store.settings.first()
        assertFalse(updated.isGridLayout)
        assertEquals(VideoSortOption.DURATION, updated.defaultSort)
        assertEquals("sha256-video-1", updated.lastPlayedMediaId)
    }

    @Test
    fun settingsReset_preservesAppLockAndLastSeenVersion() = runBlocking {
        val store = SettingsStore(context)
        store.update { prefs ->
            prefs[SettingKeys.ONBOARDING_DONE] = true
            prefs[SettingKeys.LAST_SEEN_VERSION] = "0.1.3"
            prefs[SettingKeys.PIN_HASH] = "hash"
            prefs[SettingKeys.PIN_SALT] = "salt"
            prefs[SettingKeys.PIN_ITERATIONS] = 100_000
            prefs[SettingKeys.APP_LOCK_ENABLED] = true
            prefs[SettingKeys.BIOMETRIC_ENABLED] = false
            prefs[SettingKeys.LOCK_AFTER_SECONDS] = 300
            prefs[SettingKeys.CONTROLS_TIMEOUT_S] = 8
        }

        store.resetAllToDefaults()

        val afterReset = store.settings.first()
        assertTrue(afterReset.onboardingDone)
        assertEquals("0.1.3", afterReset.lastSeenVersion)
        assertTrue(afterReset.appLockEnabled)
        assertFalse(afterReset.biometricEnabled)
        assertEquals(300, afterReset.lockAfterSeconds)
        assertEquals(3, afterReset.controlsTimeoutSeconds)
    }

    @Test
    fun mediaStoreScanner_excludedFoldersMatchesSafAndRelativePaths() {
        val excluded = setOf(
            "content://com.android.externalstorage.documents/tree/primary%3AMovies%2FPrivate",
            "/storage/emulated/0/DCIM/Camera",
        )

        assertEquals(
            "movies/private",
            MediaStoreScanner.extractRelativeFolderPrefix(excluded.first()),
        )
        assertTrue(MediaStoreScanner.isExcludedRelativePath("Movies/Private/", excluded))
        assertTrue(MediaStoreScanner.isExcludedRelativePath("Movies/Private/2026/", excluded))
        assertTrue(MediaStoreScanner.isExcludedRelativePath("dcim/camera/", excluded))
        assertFalse(MediaStoreScanner.isExcludedRelativePath("Movies/Public/", excluded))
        assertFalse(MediaStoreScanner.isExcludedRelativePath("Movies/Private2/", excluded))
    }
}
