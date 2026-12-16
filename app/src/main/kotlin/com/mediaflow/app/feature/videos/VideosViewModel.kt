package com.mediaflow.app.feature.videos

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
import com.mediaflow.app.data.prefs.VideoSortOption
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class VideoFilter(@StringRes val labelRes: Int) {
    ALL(R.string.videos_filter_all),
    UNWATCHED(R.string.videos_filter_unwatched),
    IN_PROGRESS(R.string.videos_filter_in_progress),
    FAVORITES(R.string.videos_filter_favorites),
}

data class VideosUiState(
    val isScanning: Boolean = false,
    val isGridView: Boolean = true,
    val showThumbnails: Boolean = true,
    val searchQuery: String = "",
    val selectedFilter: VideoFilter = VideoFilter.ALL,
    val sortOption: VideoSortOption = VideoSortOption.DATE_ADDED,
    val sortMenuExpanded: Boolean = false,
    val permissionState: MediaPermissionState = MediaPermissionState.GRANTED,
    val totalLibraryCount: Int = 0,
    val videos: List<VideoLibraryItem> = emptyList(),
)

sealed interface VideosEvent {
    data class SearchChanged(val query: String) : VideosEvent
    data class FilterSelected(val filter: VideoFilter) : VideosEvent
    data object ClearFilterClicked : VideosEvent
    data object ToggleLayoutClicked : VideosEvent
    data class SortMenuExpandedChanged(val expanded: Boolean) : VideosEvent
    data class SortSelected(val sort: VideoSortOption) : VideosEvent
    data object ScanAgainClicked : VideosEvent
    data object SettingsClicked : VideosEvent
    data object AddFolderClicked : VideosEvent
    data class VideoClicked(val index: Int) : VideosEvent
}

sealed interface VideosEffect {
    data object OpenPlayer : VideosEffect
    data class ShowMessage(@StringRes val messageRes: Int) : VideosEffect
}

/**
 * Backs S05 Videos screen with live MediaStore scanning, filtering, natural sorting,
 * thumbnails, and playback queue launching.
 */
@HiltViewModel
class VideosViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val videoRepository: VideoRepository,
    private val thumbnailCache: ThumbnailCache,
    private val settingsStore: SettingsStore,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _isScanning = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val _selectedFilter = MutableStateFlow(VideoFilter.ALL)
    private val _sortMenuExpanded = MutableStateFlow(false)
    private val _permissionState = MutableStateFlow(PermissionHelper.evaluateMediaPermission(appContext))

    private val _effects = Channel<VideosEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<VideosUiState> = combine(
        videoRepository.observeAllVideos(),
        settingsStore.settings,
        _isScanning,
        _searchQuery,
        _selectedFilter,
    ) { allVideos, settings, scanning, query, filter ->
        VideosUiState(
            isScanning = scanning,
            isGridView = settings.isGridLayout,
            showThumbnails = settings.showThumbnails,
            searchQuery = query,
            selectedFilter = filter,
            sortOption = settings.defaultSort,
            totalLibraryCount = allVideos.size,
            videos = VideoRepository.applyFilterAndSort(
                items = allVideos,
                query = query,
                filter = filter,
                sort = settings.defaultSort,
            ),
        )
    }.combine(_sortMenuExpanded) { state, expanded ->
        state.copy(sortMenuExpanded = expanded)
    }.combine(_permissionState) { state, perm ->
        state.copy(permissionState = perm)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VideosUiState(),
    )

    fun refreshPermissions(activity: Activity?, hasRequestedBefore: Boolean) {
        val state = PermissionHelper.evaluateMediaPermission(appContext, activity, hasRequestedBefore)
        _permissionState.value = state
        if (PermissionHelper.canScanVideos(state)) {
            scanNow()
        }
    }

    fun scanNow() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            when (val res = videoRepository.scanDeviceVideos()) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> _effects.send(VideosEffect.ShowMessage(res.error.messageRes))
            }
            _isScanning.value = false
        }
    }

    suspend fun loadThumbnail(item: VideoLibraryItem): Bitmap? =
        thumbnailCache.loadThumbnail(item.id, item.sourceUri)

    fun onEvent(event: VideosEvent) {
        when (event) {
            is VideosEvent.SearchChanged -> _searchQuery.value = event.query
            is VideosEvent.FilterSelected -> _selectedFilter.value = event.filter
            VideosEvent.ClearFilterClicked -> {
                _selectedFilter.value = VideoFilter.ALL
                _searchQuery.value = ""
            }
            VideosEvent.ToggleLayoutClicked -> {
                val nextGrid = !uiState.value.isGridView
                viewModelScope.launch { settingsStore.setGridLayout(nextGrid) }
            }
            is VideosEvent.SortMenuExpandedChanged -> _sortMenuExpanded.value = event.expanded
            is VideosEvent.SortSelected -> {
                _sortMenuExpanded.value = false
                viewModelScope.launch { settingsStore.setDefaultSort(event.sort) }
            }
            VideosEvent.ScanAgainClicked -> scanNow()
            VideosEvent.SettingsClicked -> emitMessage(R.string.coming_soon_m8)
            VideosEvent.AddFolderClicked -> emitMessage(R.string.coming_soon_m4)
            is VideosEvent.VideoClicked -> {
                val list = uiState.value.videos
                if (event.index in list.indices) {
                    val queueItems = list.map { item ->
                        QueueItem(
                            mediaId = item.id,
                            uri = Uri.parse(item.sourceUri),
                            title = item.displayName,
                            mimeType = item.mimeType,
                            durationMs = item.durationMs,
                            width = item.width,
                            height = item.height,
                        )
                    }
                    playbackController.openQueue(queueItems, event.index)
                    viewModelScope.launch { _effects.send(VideosEffect.OpenPlayer) }
                }
            }
        }
    }

    private fun emitMessage(@StringRes messageRes: Int) {
        viewModelScope.launch {
            _effects.send(VideosEffect.ShowMessage(messageRes))
        }
    }
}
