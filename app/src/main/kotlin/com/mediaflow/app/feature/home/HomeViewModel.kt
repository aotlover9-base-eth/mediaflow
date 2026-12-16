package com.mediaflow.app.feature.home

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.collections.FavoriteRepository
import com.mediaflow.app.data.db.daos.ContinueHiddenDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.ContinueHiddenEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.feature.videos.VideoFilter
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val permissionState: MediaPermissionState = MediaPermissionState.GRANTED,
    val continueWatching: List<VideoLibraryItem> = emptyList(),
    val totalContinueCount: Int = 0,
    val recentlyAdded: List<VideoLibraryItem> = emptyList(),
    val favorites: List<VideoLibraryItem> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val infoTarget: VideoLibraryItem? = null,
) {
    val hasMedia: Boolean
        get() = continueWatching.isNotEmpty() || recentlyAdded.isNotEmpty() || favorites.isNotEmpty()
}

sealed interface HomeEvent {
    data object SearchClicked : HomeEvent
    data object SettingsClicked : HomeEvent
    data object HistoryClicked : HomeEvent
    data object PlaylistsClicked : HomeEvent
    data object ScanAgainClicked : HomeEvent
    data object AddFolderClicked : HomeEvent
    data class SeeAllClicked(val filter: VideoFilter) : HomeEvent
    data class OpenVideo(val item: VideoLibraryItem, val sourceList: List<VideoLibraryItem>) : HomeEvent
    data class AddToQueue(val item: VideoLibraryItem) : HomeEvent
    data class ToggleFavorite(val item: VideoLibraryItem) : HomeEvent
    data class OpenInfo(val item: VideoLibraryItem) : HomeEvent
    data class HideFromContinue(val item: VideoLibraryItem) : HomeEvent
    data class MarkAsWatched(val item: VideoLibraryItem) : HomeEvent
    data object DismissInfo : HomeEvent
}

sealed interface HomeEffect {
    data object NavigateToVideosSearch : HomeEffect
    data class NavigateToVideosFilter(val filter: VideoFilter) : HomeEffect
    data object NavigateToFolders : HomeEffect
    data object OpenSettings : HomeEffect
    data object OpenPlaylists : HomeEffect
    data object OpenHistory : HomeEffect
    data object OpenPlayer : HomeEffect
    data class ShowMessage(@StringRes val messageRes: Int) : HomeEffect
}

/**
 * Coordinates S04 Home UI state with live MediaStore rows, Continue Watching hide/mark-watched,
 * Favorites row, Playlists/History shortcuts, S03 permissions, and paused session restore.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val videoRepository: VideoRepository,
    private val favoriteRepository: FavoriteRepository,
    private val continueHiddenDao: ContinueHiddenDao,
    private val resumeDao: ResumeDao,
    private val thumbnailCache: ThumbnailCache,
    private val settingsStore: SettingsStore,
    private val playbackController: PlaybackController,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _isScanning = MutableStateFlow(false)
    private val _permissionState = MutableStateFlow(PermissionHelper.evaluateMediaPermission(appContext))
    private val _infoTarget = MutableStateFlow<VideoLibraryItem?>(null)

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        videoRepository.observeAllVideos(),
        favoriteRepository.observeFavoriteVideos(),
        continueHiddenDao.observeHiddenIds(),
        _isScanning,
        _permissionState,
    ) { videos, favVideos, hiddenIds, scanning, perm ->
        val hiddenSet = hiddenIds.toSet()
        val allContinue = videos
            .filter { it.resumePositionMs > 0L && !it.finished && it.id !in hiddenSet }
            .sortedByDescending { it.lastPlayedMs }
        val recentList = videos
            .sortedByDescending { it.dateAddedMs }
            .take(6)

        HomeUiState(
            isLoading = scanning && videos.isEmpty(),
            permissionState = perm,
            continueWatching = allContinue.take(10),
            totalContinueCount = allContinue.size,
            recentlyAdded = recentList,
            favorites = favVideos.take(4),
            favoriteIds = favVideos.mapTo(HashSet()) { it.id },
        )
    }.combine(_infoTarget) { state, info ->
        state.copy(infoTarget = info)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    init {
        playbackController.restoreLastSessionIfIdle()
        viewModelScope.launch {
            val settings = settingsStore.settings.first()
            if (settings.scanOnStart && PermissionHelper.canScanVideos(_permissionState.value)) {
                scanNow()
            }
        }
    }

    fun refreshPermissions(activity: Activity?, hasRequestedBefore: Boolean) {
        val state = PermissionHelper.evaluateMediaPermission(appContext, activity, hasRequestedBefore)
        val prev = _permissionState.value
        _permissionState.value = state
        if (PermissionHelper.canScanVideos(state) && prev != state) {
            scanNow()
        }
    }

    fun scanNow() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            when (val res = videoRepository.scanDeviceVideos()) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> _effects.send(HomeEffect.ShowMessage(res.error.messageRes))
            }
            _isScanning.value = false
        }
    }

    suspend fun loadThumbnail(item: VideoLibraryItem): Bitmap? =
        thumbnailCache.loadThumbnail(item.id, item.sourceUri)

    fun onEvent(event: HomeEvent) {
        viewModelScope.launch {
            when (event) {
                HomeEvent.SearchClicked -> _effects.send(HomeEffect.NavigateToVideosSearch)
                HomeEvent.SettingsClicked -> _effects.send(HomeEffect.OpenSettings)
                HomeEvent.HistoryClicked -> _effects.send(HomeEffect.OpenHistory)
                HomeEvent.PlaylistsClicked -> _effects.send(HomeEffect.OpenPlaylists)
                HomeEvent.ScanAgainClicked -> scanNow()
                HomeEvent.AddFolderClicked -> _effects.send(HomeEffect.NavigateToFolders)
                is HomeEvent.SeeAllClicked -> _effects.send(HomeEffect.NavigateToVideosFilter(event.filter))
                is HomeEvent.OpenVideo -> {
                    val queueItems = event.sourceList.map { it.toQueueItem() }
                    val idx = event.sourceList.indexOfFirst { it.id == event.item.id }.coerceAtLeast(0)
                    playbackController.openQueue(queueItems, idx)
                    _effects.send(HomeEffect.OpenPlayer)
                }
                is HomeEvent.AddToQueue -> {
                    val currentQueue = playbackController.state.value.queue
                    val newItem = event.item.toQueueItem()
                    if (currentQueue.items.isEmpty()) {
                        playbackController.openQueue(listOf(newItem), 0)
                        _effects.send(HomeEffect.OpenPlayer)
                    } else {
                        playbackController.openQueue(
                            currentQueue.items + newItem,
                            currentQueue.currentIndex.coerceAtLeast(0),
                        )
                        _effects.send(HomeEffect.ShowMessage(R.string.videos_added_to_queue))
                    }
                }
                is HomeEvent.ToggleFavorite -> {
                    favoriteRepository.toggleFavorite(event.item.id)
                    _effects.send(HomeEffect.ShowMessage(R.string.videos_favorite_updated))
                }
                is HomeEvent.OpenInfo -> _infoTarget.update { event.item }
                is HomeEvent.HideFromContinue -> {
                    withContext(dispatchers.io) {
                        continueHiddenDao.hide(ContinueHiddenEntity(mediaId = event.item.id))
                    }
                    _effects.send(HomeEffect.ShowMessage(R.string.home_hidden_from_continue))
                }
                is HomeEvent.MarkAsWatched -> {
                    withContext(dispatchers.io) {
                        resumeDao.upsert(
                            ResumePositionEntity(
                                mediaId = event.item.id,
                                positionMs = 0L,
                                durationMs = event.item.durationMs,
                                updatedMs = System.currentTimeMillis(),
                                finished = true,
                            ),
                        )
                    }
                    _effects.send(HomeEffect.ShowMessage(R.string.home_marked_watched))
                }
                HomeEvent.DismissInfo -> _infoTarget.value = null
            }
        }
    }

    private fun VideoLibraryItem.toQueueItem(): QueueItem = QueueItem(
        mediaId = id,
        uri = Uri.parse(sourceUri),
        title = displayName,
        mimeType = mimeType,
        durationMs = durationMs,
        width = width,
        height = height,
    )
}
