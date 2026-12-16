package com.mediaflow.app.navigation

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mediaflow.app.R
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.core.security.PinHasher
import com.mediaflow.app.core.security.SecretCipher
import com.mediaflow.app.data.collections.FavoriteRepository
import com.mediaflow.app.data.db.MediaFlowDatabase
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.history.HistoryRepository
import com.mediaflow.app.data.library.FolderRepository
import com.mediaflow.app.data.library.ImageGrouping
import com.mediaflow.app.data.library.ImageRepository
import com.mediaflow.app.data.library.MediaStoreScanner
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.markers.SkipMarkerRepository
import com.mediaflow.app.data.network.LinkKind
import com.mediaflow.app.data.network.LinkRepository
import com.mediaflow.app.data.network.ShareRepository
import com.mediaflow.app.data.network.SmbNfsSource
import com.mediaflow.app.data.prefs.PlayerStyle
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.feature.folders.FoldersEffect
import com.mediaflow.app.feature.folders.FoldersEvent
import com.mediaflow.app.feature.folders.FoldersViewModel
import com.mediaflow.app.feature.home.HomeEffect
import com.mediaflow.app.feature.home.HomeEvent
import com.mediaflow.app.feature.home.HomeViewModel
import com.mediaflow.app.feature.images.ImagesEffect
import com.mediaflow.app.feature.images.ImagesEvent
import com.mediaflow.app.feature.images.ImagesViewModel
import com.mediaflow.app.feature.lock.LockEffect
import com.mediaflow.app.feature.lock.LockEvent
import com.mediaflow.app.feature.lock.LockViewModel
import com.mediaflow.app.feature.network.NetworkEvent
import com.mediaflow.app.feature.network.NetworkTab
import com.mediaflow.app.feature.network.NetworkViewModel
import com.mediaflow.app.feature.onboarding.OnboardingEffect
import com.mediaflow.app.feature.onboarding.OnboardingEvent
import com.mediaflow.app.feature.onboarding.OnboardingViewModel
import com.mediaflow.app.feature.videos.VideoFilter
import com.mediaflow.app.feature.videos.VideosEvent
import com.mediaflow.app.feature.videos.VideosViewModel
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.engine.EngineFactory
import com.mediaflow.app.player.engine.libvlc.LibVlcEngine
import com.mediaflow.app.player.engine.mpv.LibMpvEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShellNavigationAndViewModelsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: MediaFlowDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var settingsStore: SettingsStore
    private lateinit var thumbnailCache: ThumbnailCache
    private lateinit var playbackController: PlaybackController

    private val syncDispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MediaFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dataStoreScope = CoroutineScope(syncDispatchers.io + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("test_settings.preferences_pb") },
        )
        settingsStore = SettingsStore(dataStore)
        thumbnailCache = ThumbnailCache(context, syncDispatchers)

        val scanner = MediaStoreScanner(context, db.mediaItemDao(), settingsStore, syncDispatchers)
        val videoRepo = VideoRepository(db.mediaItemDao(), db.resumeDao(), db.historyDao(), scanner)
        val resumeRepo = com.mediaflow.app.data.history.ResumeRepository(db.resumeDao(), syncDispatchers)
        val historyRepo = HistoryRepository(db.historyDao(), syncDispatchers)
        val skipMarkerRepo = SkipMarkerRepository(db.skipMarkerDao(), syncDispatchers)
        val engineFactory = EngineFactory(
            libVlcProvider = { LibVlcEngine(context, syncDispatchers) },
            libMpvProvider = { LibMpvEngine(context, syncDispatchers) },
        )
        playbackController = PlaybackController(
            context = context,
            engineFactory = engineFactory,
            settingsStore = settingsStore,
            resumeRepository = resumeRepo,
            historyRepository = historyRepo,
            videoRepository = videoRepo,
            skipMarkerRepository = skipMarkerRepo,
            dispatchers = syncDispatchers,
        )
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
        Dispatchers.resetMain()
    }

    private fun sampleVideoEntity(
        id: String,
        name: String,
        folder: String = "Movies",
        dateAddedMs: Long = 1_000L,
    ) = MediaItemEntity(
        id = id,
        sourceType = "mediastore",
        sourceUri = "content://media/external/video/media/$id",
        displayName = name,
        folderName = folder,
        durationMs = 120_000L,
        sizeBytes = 10_000_000L,
        mimeType = "video/mp4",
        width = 1920,
        height = 1080,
        frameRate = 30f,
        videoCodec = "avc",
        audioCodec = "aac",
        hdrType = "",
        dateAddedMs = dateAddedMs,
        dateModifiedMs = dateAddedMs,
        lastSeenMs = dateAddedMs,
        isMissing = false,
    )

    private fun buildFavoriteRepository() = FavoriteRepository(
        favoriteDao = db.favoriteDao(),
        mediaItemDao = db.mediaItemDao(),
        resumeDao = db.resumeDao(),
        historyDao = db.historyDao(),
        dispatchers = syncDispatchers,
    )

    private fun buildVideoRepository() = VideoRepository(
        mediaItemDao = db.mediaItemDao(),
        resumeDao = db.resumeDao(),
        historyDao = db.historyDao(),
        scanner = MediaStoreScanner(context, db.mediaItemDao(), settingsStore, syncDispatchers),
    )

    private fun buildFileOperations() = FileOperations(
        context = context,
        mediaItemDao = db.mediaItemDao(),
        resumeDao = db.resumeDao(),
        historyDao = db.historyDao(),
        bookmarkDao = db.bookmarkDao(),
        favoriteDao = db.favoriteDao(),
        playlistDao = db.playlistDao(),
        skipMarkerDao = db.skipMarkerDao(),
        continueHiddenDao = db.continueHiddenDao(),
        thumbnailCache = thumbnailCache,
        dispatchers = syncDispatchers,
    )

    @Test
    fun topLevelTabs_hasFiveTabsInSpecOrder() {
        assertEquals(
            listOf("home", "videos", "images", "folders", "network"),
            TopLevelRoute.tabs.map { it.route },
        )
    }

    @Test
    fun foldersViewModel_addFolderEmitsTreePicker() = runBlocking {
        val folderRepo = FolderRepository(context, db.folderGrantDao(), syncDispatchers)
        val foldersVm = FoldersViewModel(
            folderRepository = folderRepo,
            favoriteRepository = buildFavoriteRepository(),
            fileOperations = buildFileOperations(),
            settingsStore = settingsStore,
            playbackController = playbackController,
        )

        val collector = launch { foldersVm.uiState.collect {} }
        assertFalse(foldersVm.uiState.value.hasFolders)
        assertTrue(foldersVm.uiState.value.isAtRoot)

        foldersVm.onEvent(FoldersEvent.AddFolderClicked)
        val effect = withTimeout(2_000L) { foldersVm.effects.first() }
        assertEquals(FoldersEffect.LaunchTreePicker, effect)
        collector.cancel()
    }

    @Test
    fun networkViewModel_sheetsTabsAndLinkDetectionWork() = runBlocking {
        val smbNfs = SmbNfsSource(context, syncDispatchers)
        val shareRepo = ShareRepository(
            networkShareDao = db.networkShareDao(),
            secretCipher = SecretCipher(),
            smbNfsSource = smbNfs,
            settingsStore = settingsStore,
            dispatchers = syncDispatchers,
        )
        val linkRepo = LinkRepository(context, db.networkLinkDao(), settingsStore, syncDispatchers)
        val networkVm = NetworkViewModel(
            shareRepository = shareRepo,
            linkRepository = linkRepo,
            smbNfsSource = smbNfs,
            settingsStore = settingsStore,
            playbackController = playbackController,
        )

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { networkVm.uiState.collect {} }

        networkVm.onEvent(NetworkEvent.AddShareClicked)
        val withShareSheet = withTimeout(2_000L) { networkVm.uiState.first { it.shareSheet != null } }
        assertNotNull(withShareSheet.shareSheet)
        networkVm.onEvent(NetworkEvent.DismissShareSheet)
        val withoutShareSheet = withTimeout(2_000L) { networkVm.uiState.first { it.shareSheet == null } }
        assertNull(withoutShareSheet.shareSheet)

        networkVm.onEvent(NetworkEvent.SelectTab(NetworkTab.LINKS))
        val linksTab = withTimeout(2_000L) { networkVm.uiState.first { it.activeTab == NetworkTab.LINKS } }
        assertEquals(NetworkTab.LINKS, linksTab.activeTab)

        networkVm.onEvent(NetworkEvent.AddLinkClicked)
        networkVm.onEvent(NetworkEvent.PasteLinkUrl("https://cdn.example.com/live/master.m3u8"))
        val linkSheetState = withTimeout(2_000L) {
            networkVm.uiState.first { it.linkSheet?.detectedKind == LinkKind.HLS }
        }
        assertNotNull(linkSheetState.linkSheet)
        assertEquals(LinkKind.HLS, linkSheetState.linkSheet?.detectedKind)
        collector.cancel()
    }

    @Test
    fun homeViewModel_navigationEffectsAndHideFromContinueWork() = runBlocking {
        db.mediaItemDao().upsertAll(listOf(sampleVideoEntity("v1", "Drone.mp4")))
        db.resumeDao().upsert(
            ResumePositionEntity(
                mediaId = "v1",
                positionMs = 30_000L,
                durationMs = 120_000L,
                updatedMs = 5_000L,
                finished = false,
            ),
        )

        val homeVm = HomeViewModel(
            appContext = context,
            videoRepository = buildVideoRepository(),
            favoriteRepository = buildFavoriteRepository(),
            continueHiddenDao = db.continueHiddenDao(),
            resumeDao = db.resumeDao(),
            thumbnailCache = thumbnailCache,
            settingsStore = settingsStore,
            playbackController = playbackController,
            dispatchers = syncDispatchers,
        )

        val collector = launch { homeVm.uiState.collect {} }
        val populated = withTimeout(2_000L) {
            homeVm.uiState.first { it.continueWatching.isNotEmpty() }
        }
        assertEquals(1, populated.continueWatching.size)

        homeVm.onEvent(HomeEvent.SearchClicked)
        assertEquals(HomeEffect.NavigateToVideosSearch, withTimeout(2_000L) { homeVm.effects.first() })

        homeVm.onEvent(HomeEvent.SeeAllClicked(VideoFilter.IN_PROGRESS))
        assertEquals(
            HomeEffect.NavigateToVideosFilter(VideoFilter.IN_PROGRESS),
            withTimeout(2_000L) { homeVm.effects.first() },
        )

        homeVm.onEvent(HomeEvent.HideFromContinue(populated.continueWatching.first()))
        val msgEffect = withTimeout(2_000L) { homeVm.effects.first() }
        assertEquals(HomeEffect.ShowMessage(R.string.home_hidden_from_continue), msgEffect)
        val afterHide = withTimeout(2_000L) {
            homeVm.uiState.first { it.continueWatching.isEmpty() }
        }
        assertTrue(afterHide.continueWatching.isEmpty())
        collector.cancel()
    }

    @Test
    fun videosViewModel_searchFilterLayoutAndSelectionModeWork() = runBlocking {
        val v1 = sampleVideoEntity("v1", "Alpine.mp4", folder = "Drone", dateAddedMs = 2_000L)
        val v2 = sampleVideoEntity("v2", "City.mkv", folder = "Trips", dateAddedMs = 1_000L)
        db.mediaItemDao().upsertAll(listOf(v1, v2))

        val videosVm = VideosViewModel(
            appContext = context,
            videoRepository = buildVideoRepository(),
            favoriteRepository = buildFavoriteRepository(),
            fileOperations = buildFileOperations(),
            thumbnailCache = thumbnailCache,
            settingsStore = settingsStore,
            playbackController = playbackController,
        )

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { videosVm.uiState.collect {} }
        val initial = withTimeout(2_000L) { videosVm.uiState.first { it.videos.size == 2 } }
        assertTrue(initial.isGridView)

        videosVm.onEvent(VideosEvent.ToggleLayoutClicked)
        val listMode = withTimeout(2_000L) { videosVm.uiState.first { !it.isGridView } }
        assertFalse(listMode.isGridView)

        videosVm.onEvent(VideosEvent.SearchChanged("drone"))
        val searched = withTimeout(2_000L) { videosVm.uiState.first { it.videos.size == 1 } }
        assertEquals("v1", searched.videos.first().id)

        videosVm.onEvent(VideosEvent.VideoLongPressed(searched.videos.first()))
        val selected = withTimeout(2_000L) { videosVm.uiState.first { it.isSelectionMode } }
        assertTrue(selected.isSelectionMode)
        assertEquals(setOf("v1"), selected.selectedIds)

        videosVm.onEvent(VideosEvent.ClearSelectionClicked)
        val cleared = withTimeout(2_000L) { videosVm.uiState.first { !it.isSelectionMode } }
        assertFalse(cleared.isSelectionMode)
        collector.cancel()
    }

    @Test
    fun imagesViewModel_groupingAndEmptySlideshowEmitExpectedState() = runBlocking {
        val imageRepo = ImageRepository(context, db.mediaItemDao(), thumbnailCache, syncDispatchers)
        val imagesVm = ImagesViewModel(context, imageRepo)

        val collector = launch(start = CoroutineStart.UNDISPATCHED) { imagesVm.uiState.collect {} }
        imagesVm.onEvent(ImagesEvent.GroupingSelected(ImageGrouping.MONTH))
        val monthState = withTimeout(2_000L) { imagesVm.uiState.first { it.grouping == ImageGrouping.MONTH } }
        assertEquals(ImageGrouping.MONTH, monthState.grouping)

        imagesVm.onEvent(ImagesEvent.AddFolderClicked)
        assertEquals(ImagesEffect.NavigateToFolders, withTimeout(2_000L) { imagesVm.effects.first() })

        imagesVm.onEvent(ImagesEvent.SlideshowClicked)
        assertEquals(
            ImagesEffect.ShowMessage(R.string.images_empty_title),
            withTimeout(2_000L) { imagesVm.effects.first() },
        )
        collector.cancel()
    }

    @Test
    fun onboardingViewModel_persistsLookAndCompletes() = runBlocking {
        val onboardingVm = OnboardingViewModel(settingsStore)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { onboardingVm.uiState.collect {} }

        onboardingVm.onEvent(OnboardingEvent.NextClicked)
        val page1 = withTimeout(2_000L) { onboardingVm.uiState.first { it.currentPage == 1 } }
        assertEquals(1, page1.currentPage)

        onboardingVm.onEvent(OnboardingEvent.SelectThemeMode(ThemeMode.DARK))
        onboardingVm.onEvent(OnboardingEvent.SelectPalette(BrandPalette.LAGOON))
        onboardingVm.onEvent(OnboardingEvent.SelectPlayerStyle(PlayerStyle.MINI_PLAYER))
        onboardingVm.onEvent(OnboardingEvent.SkipClicked)

        val effect = withTimeout(2_000L) { onboardingVm.effects.first() }
        assertEquals(OnboardingEffect.Completed, effect)

        val saved = settingsStore.settings.first { it.onboardingDone }
        assertEquals(ThemeMode.DARK, saved.themeMode)
        assertEquals(BrandPalette.LAGOON, saved.brandPalette)
        assertEquals(PlayerStyle.MINI_PLAYER, saved.playerStyle)
        collector.cancel()
    }

    @Test
    fun lockViewModel_wrongPinLockoutAndValidPinUnlock() = runBlocking {
        val hasher = PinHasher()
        val hashed = hasher.hashPin("2580")
        settingsStore.update { prefs ->
            prefs[SettingKeys.APP_LOCK_ENABLED] = true
            prefs[SettingKeys.PIN_HASH] = hashed.hashBase64
            prefs[SettingKeys.PIN_SALT] = hashed.saltBase64
            prefs[SettingKeys.PIN_ITERATIONS] = hashed.iterations
            prefs[SettingKeys.PIN_FAILED_COUNT] = 0
            prefs[SettingKeys.PIN_LOCKOUT_UNTIL_MS] = 0L
        }

        val lockVm = LockViewModel(settingsStore, hasher)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { lockVm.uiState.collect {} }

        repeat(5) { attempt ->
            listOf(1, 2, 3, 4).forEach { d -> lockVm.onEvent(LockEvent.DigitPressed(d)) }
            lockVm.onEvent(LockEvent.SubmitPressed)
            val expectedRemaining = 4 - attempt
            withTimeout(2_000L) {
                lockVm.uiState.first {
                    if (expectedRemaining > 0) {
                        it.triesRemainingBeforeLockout == expectedRemaining
                    } else {
                        it.isLockedOut
                    }
                }
            }
        }
        val lockedState = withTimeout(2_000L) { lockVm.uiState.first { it.isLockedOut } }
        assertTrue(lockedState.lockoutRemainingSeconds > 0)

        // Simulate lockout expiry and submit valid PIN
        settingsStore.update { prefs ->
            prefs[SettingKeys.PIN_LOCKOUT_UNTIL_MS] = 0L
            prefs[SettingKeys.PIN_FAILED_COUNT] = 0
        }
        withTimeout(2_000L) { lockVm.uiState.first { !it.isLockedOut } }

        listOf(2, 5, 8, 0).forEach { d -> lockVm.onEvent(LockEvent.DigitPressed(d)) }
        lockVm.onEvent(LockEvent.SubmitPressed)
        assertEquals(LockEffect.Unlocked, withTimeout(2_000L) { lockVm.effects.first() })
        collector.cancel()
    }

    @Test
    fun whatsNewParser_stopsAtNextVersionHeading() {
        val sample = """
            # MediaFlow 0.2.0
            - Added HDR tone mapping selector.
            * Fixed player scrub auto-hide.

            ## 0.1.3
            - Old release bullet that must not appear.
        """.trimIndent().lineSequence()

        val bullets = com.mediaflow.app.feature.whatsnew.parseLatestChangelogBullets(sample)
        assertEquals(
            listOf("Added HDR tone mapping selector.", "Fixed player scrub auto-hide."),
            bullets,
        )
    }
}
