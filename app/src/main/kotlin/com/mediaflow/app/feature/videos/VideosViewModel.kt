package com.mediaflow.app.feature.videos

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.collections.FavoriteRepository
import com.mediaflow.app.data.files.FileOpResult
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.files.FileTarget
import com.mediaflow.app.data.files.PendingRename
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
import kotlinx.coroutines.flow.update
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
    val recentSearches: List<String> = emptyList(),
    val selectedFilter: VideoFilter = VideoFilter.ALL,
    val sortOption: VideoSortOption = VideoSortOption.DATE_ADDED,
    val sortMenuExpanded: Boolean = false,
    val permissionState: MediaPermissionState = MediaPermissionState.GRANTED,
    val totalLibraryCount: Int = 0,
    val videos: List<VideoLibraryItem> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val infoTarget: VideoLibraryItem? = null,
    val renameTarget: VideoLibraryItem? = null,
    val deleteTargets: List<VideoLibraryItem> = emptyList(),
    val playlistTargetIds: List<String>? = null,
)

sealed interface VideosEvent {
    data class SearchChanged(val query: String) : VideosEvent
    data object SearchSubmitted : VideosEvent
    data class RecentSearchClicked(val query: String) : VideosEvent
    data object ClearRecentSearchesClicked : VideosEvent
    data class FilterSelected(val filter: VideoFilter) : VideosEvent
    data object ClearFilterClicked : VideosEvent
    data object ToggleLayoutClicked : VideosEvent
    data class SortMenuExpandedChanged(val expanded: Boolean) : VideosEvent
    data class SortSelected(val sort: VideoSortOption) : VideosEvent
    data object ScanAgainClicked : VideosEvent
    data object SettingsClicked : VideosEvent
    data object AddFolderClicked : VideosEvent
    data class VideoClicked(val index: Int) : VideosEvent
    data class VideoLongPressed(val item: VideoLibraryItem) : VideosEvent
    data object ToggleSelectionModeClicked : VideosEvent
    data object SelectAllClicked : VideosEvent
    data object ClearSelectionClicked : VideosEvent
    data object SelectionPlayClicked : VideosEvent
    data object SelectionQueueClicked : VideosEvent
    data object SelectionPlaylistClicked : VideosEvent
    data object SelectionFavoriteClicked : VideosEvent
    data object SelectionShareClicked : VideosEvent
    data object SelectionDeleteClicked : VideosEvent
    data object SelectionInfoClicked : VideosEvent
    data class ItemQueueClicked(val item: VideoLibraryItem) : VideosEvent
    data class ItemPlaylistClicked(val item: VideoLibraryItem) : VideosEvent
    data class ItemFavoriteClicked(val item: VideoLibraryItem) : VideosEvent
    data class ItemInfoClicked(val item: VideoLibraryItem) : VideosEvent
    data class ItemRenameClicked(val item: VideoLibraryItem) : VideosEvent
    data class ItemShareClicked(val item: VideoLibraryItem) : VideosEvent
    data class ItemDeleteClicked(val item: VideoLibraryItem) : VideosEvent
    data class ConfirmRename(val newBaseName: String) : VideosEvent
    data object ConfirmDelete : VideosEvent
    data object DismissDialogs : VideosEvent
}

sealed interface VideosEffect {
    data object OpenPlayer : VideosEffect
    data object OpenSettings : VideosEffect
    data object NavigateToFolders : VideosEffect
    data class LaunchShare(val intent: Intent) : VideosEffect
    data class LaunchIntentSender(val intentSender: IntentSender) : VideosEffect
    data class ShowMessage(@StringRes val messageRes: Int) : VideosEffect
}

/**
 * Backs S05 Videos screen with live MediaStore scanning, Favorites filter, recent searches,
 * natural sorting, multi-select actions, and file Rename/Delete/Share/Info dialogs.
 */
@HiltViewModel
class VideosViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val videoRepository: VideoRepository,
    private val favoriteRepository: FavoriteRepository,
    private val fileOperations: FileOperations,
    private val thumbnailCache: ThumbnailCache,
    private val settingsStore: SettingsStore,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _isScanning = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val _selectedFilter = MutableStateFlow(VideoFilter.ALL)
    private val _sortMenuExpanded = MutableStateFlow(false)
    private val _permissionState = MutableStateFlow(PermissionHelper.evaluateMediaPermission(appContext))
    private val _selectionState = MutableStateFlow(SelectionUiPart())
    private val _dialogState = MutableStateFlow(DialogUiPart())

    private var pendingRename: PendingRename? = null
    private var pendingDeleteIds: List<String> = emptyList()

    private val _effects = Channel<VideosEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<VideosUiState> = combine(
        videoRepository.observeAllVideos(),
        favoriteRepository.observeFavoriteIds(),
        settingsStore.settings,
        _isScanning,
        _searchQuery,
    ) { allVideos, favIds, settings, scanning, query ->
        BaseVideosData(allVideos, favIds, settings, scanning, query)
    }.combine(_selectedFilter) { base, filter ->
        val filteredInput = if (filter == VideoFilter.FAVORITES) {
            base.allVideos.filter { it.id in base.favIds }
        } else {
            base.allVideos
        }
        val effectiveFilter = if (filter == VideoFilter.FAVORITES) VideoFilter.ALL else filter
        val visible = VideoRepository.applyFilterAndSort(
            items = filteredInput,
            query = base.query,
            filter = effectiveFilter,
            sort = base.settings.defaultSort,
        )
        VideosUiState(
            isScanning = base.scanning,
            isGridView = base.settings.isGridLayout,
            showThumbnails = base.settings.showThumbnails,
            searchQuery = base.query,
            recentSearches = base.settings.recentSearches,
            selectedFilter = filter,
            sortOption = base.settings.defaultSort,
            totalLibraryCount = base.allVideos.size,
            videos = visible,
            favoriteIds = base.favIds,
        )
    }.combine(_sortMenuExpanded) { state, expanded ->
        state.copy(sortMenuExpanded = expanded)
    }.combine(_permissionState) { state, perm ->
        state.copy(permissionState = perm)
    }.combine(_selectionState) { state, sel ->
        val validIds = state.videos.mapTo(HashSet()) { it.id }
        val filteredSel = sel.selectedIds.intersect(validIds)
        state.copy(
            isSelectionMode = sel.isSelectionMode,
            selectedIds = filteredSel,
        )
    }.combine(_dialogState) { state, dialogs ->
        state.copy(
            infoTarget = dialogs.infoTarget,
            renameTarget = dialogs.renameTarget,
            deleteTargets = dialogs.deleteTargets,
            playlistTargetIds = dialogs.playlistTargetIds,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VideosUiState(),
    )

    fun setInitialFilter(filter: VideoFilter?) {
        if (filter != null) {
            _selectedFilter.value = filter
        }
    }

    fun refreshPermissions(activity: Activity?, hasRequestedBefore: Boolean) {
        val state = PermissionHelper.evaluateMediaPermission(appContext, activity, hasRequestedBefore)
        val prev = _permissionState.value
        _permissionState.value = state
        if (PermissionHelper.canScanVideos(state) && (prev != state || uiState.value.totalLibraryCount == 0)) {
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

    fun onPermissionResult(granted: Boolean) {
        val rename = pendingRename
        val deleteIds = pendingDeleteIds
        pendingRename = null
        pendingDeleteIds = emptyList()
        if (!granted) return

        viewModelScope.launch {
            if (rename != null) {
                when (fileOperations.finalizeMediaStoreRename(rename)) {
                    FileOpResult.Success -> scanNow()
                    is FileOpResult.Failure -> _effects.send(VideosEffect.ShowMessage(R.string.dialog_rename_failed))
                    is FileOpResult.NeedsPermission -> Unit
                }
            } else if (deleteIds.isNotEmpty()) {
                fileOperations.cleanupDeletedMediaIds(deleteIds)
                clearSelection()
            }
        }
    }

    suspend fun loadThumbnail(item: VideoLibraryItem): Bitmap? =
        thumbnailCache.loadThumbnail(item.id, item.sourceUri)

    fun onEvent(event: VideosEvent) {
        when (event) {
            is VideosEvent.SearchChanged -> _searchQuery.value = event.query
            VideosEvent.SearchSubmitted -> commitSearch(_searchQuery.value)
            is VideosEvent.RecentSearchClicked -> {
                _searchQuery.value = event.query
                commitSearch(event.query)
            }
            VideosEvent.ClearRecentSearchesClicked -> viewModelScope.launch {
                settingsStore.clearRecentSearches()
            }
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
            VideosEvent.SettingsClicked -> emitEffect(VideosEffect.OpenSettings)
            VideosEvent.AddFolderClicked -> emitEffect(VideosEffect.NavigateToFolders)
            is VideosEvent.VideoClicked -> handleVideoClick(event.index)
            is VideosEvent.VideoLongPressed -> toggleSelectItem(event.item.id, enterSelectionMode = true)
            VideosEvent.ToggleSelectionModeClicked -> {
                val active = _selectionState.value.isSelectionMode
                _selectionState.value = if (active) SelectionUiPart() else SelectionUiPart(isSelectionMode = true)
            }
            VideosEvent.SelectAllClicked -> {
                val allIds = uiState.value.videos.mapTo(HashSet()) { it.id }
                _selectionState.value = SelectionUiPart(isSelectionMode = true, selectedIds = allIds)
            }
            VideosEvent.ClearSelectionClicked -> clearSelection()
            VideosEvent.SelectionPlayClicked -> playItems(selectedVideos(), 0)
            VideosEvent.SelectionQueueClicked -> appendToQueue(selectedVideos())
            VideosEvent.SelectionPlaylistClicked -> {
                val ids = selectedVideos().map { it.id }
                if (ids.isNotEmpty()) {
                    _dialogState.update { it.copy(playlistTargetIds = ids) }
                }
            }
            VideosEvent.SelectionFavoriteClicked -> toggleFavoriteBatch(selectedVideos())
            VideosEvent.SelectionShareClicked -> shareItems(selectedVideos())
            VideosEvent.SelectionDeleteClicked -> {
                val targets = selectedVideos()
                if (targets.isNotEmpty()) {
                    _dialogState.update { it.copy(deleteTargets = targets) }
                }
            }
            VideosEvent.SelectionInfoClicked -> {
                val selected = selectedVideos()
                if (selected.size == 1) {
                    _dialogState.update { it.copy(infoTarget = selected.first()) }
                } else {
                    emitMessage(R.string.videos_info_single_only)
                }
            }
            is VideosEvent.ItemQueueClicked -> appendToQueue(listOf(event.item))
            is VideosEvent.ItemPlaylistClicked -> _dialogState.update {
                it.copy(playlistTargetIds = listOf(event.item.id))
            }
            is VideosEvent.ItemFavoriteClicked -> viewModelScope.launch {
                favoriteRepository.toggleFavorite(event.item.id)
                _effects.send(VideosEffect.ShowMessage(R.string.videos_favorite_updated))
            }
            is VideosEvent.ItemInfoClicked -> _dialogState.update { it.copy(infoTarget = event.item) }
            is VideosEvent.ItemRenameClicked -> _dialogState.update { it.copy(renameTarget = event.item) }
            is VideosEvent.ItemShareClicked -> shareItems(listOf(event.item))
            is VideosEvent.ItemDeleteClicked -> _dialogState.update { it.copy(deleteTargets = listOf(event.item)) }
            is VideosEvent.ConfirmRename -> performRename(event.newBaseName)
            VideosEvent.ConfirmDelete -> performDelete()
            VideosEvent.DismissDialogs -> _dialogState.value = DialogUiPart()
        }
    }

    private fun handleVideoClick(index: Int) {
        val state = uiState.value
        val item = state.videos.getOrNull(index) ?: return
        if (state.isSelectionMode) {
            toggleSelectItem(item.id, enterSelectionMode = true)
            return
        }
        commitSearch(_searchQuery.value)
        playItems(state.videos, index)
    }

    private fun toggleSelectItem(id: String, enterSelectionMode: Boolean) {
        _selectionState.update { current ->
            val nextIds = current.selectedIds.toMutableSet()
            if (id in nextIds) nextIds.remove(id) else nextIds.add(id)
            SelectionUiPart(
                isSelectionMode = enterSelectionMode && (nextIds.isNotEmpty() || current.isSelectionMode),
                selectedIds = nextIds,
            )
        }
    }

    private fun clearSelection() {
        _selectionState.value = SelectionUiPart()
    }

    private fun selectedVideos(): List<VideoLibraryItem> {
        val sel = uiState.value.selectedIds
        return uiState.value.videos.filter { it.id in sel }
    }

    private fun commitSearch(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            settingsStore.addRecentSearch(query)
        }
    }

    private fun playItems(items: List<VideoLibraryItem>, startIndex: Int) {
        if (items.isEmpty()) return
        val queueItems = items.map { it.toQueueItem() }
        playbackController.openQueue(queueItems, startIndex.coerceIn(0, queueItems.lastIndex))
        clearSelection()
        emitEffect(VideosEffect.OpenPlayer)
    }

    private fun appendToQueue(items: List<VideoLibraryItem>) {
        if (items.isEmpty()) return
        val currentQueue = playbackController.state.value.queue
        val newItems = items.map { it.toQueueItem() }
        if (currentQueue.items.isEmpty()) {
            playbackController.openQueue(newItems, 0)
            emitEffect(VideosEffect.OpenPlayer)
        } else {
            val combined = currentQueue.items + newItems
            val idx = currentQueue.currentIndex.coerceAtLeast(0)
            playbackController.openQueue(combined, idx)
            emitMessage(R.string.videos_added_to_queue)
        }
        clearSelection()
    }

    private fun toggleFavoriteBatch(items: List<VideoLibraryItem>) {
        if (items.isEmpty()) return
        val favIds = uiState.value.favoriteIds
        val allAlreadyFav = items.all { it.id in favIds }
        viewModelScope.launch {
            favoriteRepository.setFavorites(items.map { it.id }, isFavorite = !allAlreadyFav)
            _effects.send(VideosEffect.ShowMessage(R.string.videos_favorite_updated))
            clearSelection()
        }
    }

    private fun shareItems(items: List<VideoLibraryItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            when (val res = fileOperations.buildShareIntent(items.map { it.toFileTarget() })) {
                is AppResult.Success -> {
                    _effects.send(VideosEffect.LaunchShare(res.data))
                    clearSelection()
                }
                is AppResult.Failure -> _effects.send(VideosEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    private fun performRename(newBaseName: String) {
        val target = _dialogState.value.renameTarget ?: return
        val siblings = uiState.value.videos
            .filter { it.folderName.equals(target.folderName, ignoreCase = true) }
            .map { it.displayName }
        _dialogState.update { it.copy(renameTarget = null) }

        viewModelScope.launch {
            when (val res = fileOperations.renameFile(target.toFileTarget(), newBaseName, siblings)) {
                FileOpResult.Success -> scanNow()
                is FileOpResult.NeedsPermission -> {
                    pendingRename = res.pendingRename
                    _effects.send(VideosEffect.LaunchIntentSender(res.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(VideosEffect.ShowMessage(R.string.dialog_rename_failed))
            }
        }
    }

    private fun performDelete() {
        val targets = _dialogState.value.deleteTargets
        _dialogState.update { it.copy(deleteTargets = emptyList()) }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            when (val res = fileOperations.deleteFiles(targets.map { it.toFileTarget() })) {
                FileOpResult.Success -> {
                    clearSelection()
                    scanNow()
                }
                is FileOpResult.NeedsPermission -> {
                    pendingDeleteIds = res.pendingDeleteIds
                    _effects.send(VideosEffect.LaunchIntentSender(res.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(VideosEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    private fun emitMessage(@StringRes messageRes: Int) {
        viewModelScope.launch { _effects.send(VideosEffect.ShowMessage(messageRes)) }
    }

    private fun emitEffect(effect: VideosEffect) {
        viewModelScope.launch { _effects.send(effect) }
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

    private fun VideoLibraryItem.toFileTarget(): FileTarget = FileTarget(
        mediaId = id,
        uri = sourceUri,
        displayName = displayName,
        mimeType = mimeType,
        folderName = folderName,
    )

    private data class BaseVideosData(
        val allVideos: List<VideoLibraryItem>,
        val favIds: Set<String>,
        val settings: com.mediaflow.app.data.prefs.AppSettings,
        val scanning: Boolean,
        val query: String,
    )

    private data class SelectionUiPart(
        val isSelectionMode: Boolean = false,
        val selectedIds: Set<String> = emptySet(),
    )

    private data class DialogUiPart(
        val infoTarget: VideoLibraryItem? = null,
        val renameTarget: VideoLibraryItem? = null,
        val deleteTargets: List<VideoLibraryItem> = emptyList(),
        val playlistTargetIds: List<String>? = null,
    )
}
