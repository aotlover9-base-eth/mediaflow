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
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.prefs.SettingsStore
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
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val permissionState: MediaPermissionState = MediaPermissionState.GRANTED,
    val continueWatching: List<VideoLibraryItem> = emptyList(),
    val recentlyAdded: List<VideoLibraryItem> = emptyList(),
) {
    val hasMedia: Boolean
        get() = continueWatching.isNotEmpty() || recentlyAdded.isNotEmpty()
}

sealed interface HomeEvent {
    data object SearchClicked : HomeEvent
    data object SettingsClicked : HomeEvent
    data object ScanAgainClicked : HomeEvent
    data object AddFolderClicked : HomeEvent
    data class OpenVideo(val item: VideoLibraryItem, val sourceList: List<VideoLibraryItem>) : HomeEvent
}

sealed interface HomeEffect {
    data object NavigateToVideosSearch : HomeEffect
    data object OpenPlayer : HomeEffect
    data class ShowMessage(@StringRes val messageRes: Int) : HomeEffect
}

/**
 * Coordinates S04 Home UI state with live MediaStore rows, S03 permissions, and paused session restore.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val videoRepository: VideoRepository,
    private val thumbnailCache: ThumbnailCache,
    private val settingsStore: SettingsStore,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _isScanning = MutableStateFlow(false)
    private val _permissionState = MutableStateFlow(PermissionHelper.evaluateMediaPermission(appContext))

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        videoRepository.observeAllVideos(),
        _isScanning,
        _permissionState,
    ) { videos, scanning, perm ->
        val continueList = videos
            .filter { it.resumePositionMs > 0L && !it.finished }
            .sortedByDescending { it.lastPlayedMs }
            .take(10)
        val recentList = videos
            .sortedByDescending { it.dateAddedMs }
            .take(6)

        HomeUiState(
            isLoading = scanning && videos.isEmpty(),
            permissionState = perm,
            continueWatching = continueList,
            recentlyAdded = recentList,
        )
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
                HomeEvent.SettingsClicked -> _effects.send(HomeEffect.ShowMessage(R.string.coming_soon_m8))
                HomeEvent.ScanAgainClicked -> scanNow()
                HomeEvent.AddFolderClicked -> _effects.send(HomeEffect.ShowMessage(R.string.coming_soon_m4))
                is HomeEvent.OpenVideo -> {
                    val queueItems = event.sourceList.map { v ->
                        QueueItem(
                            mediaId = v.id,
                            uri = Uri.parse(v.sourceUri),
                            title = v.displayName,
                            mimeType = v.mimeType,
                            durationMs = v.durationMs,
                            width = v.width,
                            height = v.height,
                        )
                    }
                    val idx = event.sourceList.indexOfFirst { it.id == event.item.id }.coerceAtLeast(0)
                    playbackController.openQueue(queueItems, idx)
                    _effects.send(HomeEffect.OpenPlayer)
                }
            }
        }
    }
}
