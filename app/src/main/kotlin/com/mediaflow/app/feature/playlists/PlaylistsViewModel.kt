package com.mediaflow.app.feature.playlists

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.collections.FavoriteRepository
import com.mediaflow.app.data.collections.PlaylistEntry
import com.mediaflow.app.data.collections.PlaylistRepository
import com.mediaflow.app.data.collections.PlaylistSummary
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class CollectionsTab(@StringRes val labelRes: Int) {
    FAVORITES(R.string.playlists_tab_favorites),
    PLAYLISTS(R.string.playlists_tab_playlists),
}

data class PlaylistsUiState(
    val selectedTab: CollectionsTab = CollectionsTab.FAVORITES,
    val favorites: List<VideoLibraryItem> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val activePlaylist: PlaylistSummary? = null,
    val detailEntries: List<PlaylistEntry> = emptyList(),
)

sealed interface PlaylistsEffect {
    data object OpenPlayer : PlaylistsEffect
    data class OpenPlaylistDetail(val playlistId: Long) : PlaylistsEffect
    data class ShowMessage(@StringRes val messageRes: Int) : PlaylistsEffect
}

/**
 * Coordinates S16 Favorites and Playlists screens, reordering, creation, rename, and deletion.
 */
@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val favoriteRepository: FavoriteRepository,
    private val playlistRepository: PlaylistRepository,
    private val thumbnailCache: ThumbnailCache,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(CollectionsTab.FAVORITES)
    private val _activePlaylistId = MutableStateFlow<Long?>(null)

    private val _effects = Channel<PlaylistsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val detailEntriesFlow = _activePlaylistId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else playlistRepository.observePlaylistEntries(id)
    }

    val uiState: StateFlow<PlaylistsUiState> = combine(
        _selectedTab,
        favoriteRepository.observeFavoriteVideos(),
        playlistRepository.observePlaylists(),
        _activePlaylistId,
        detailEntriesFlow,
    ) { tab, favorites, playlists, activeId, detailEntries ->
        PlaylistsUiState(
            selectedTab = tab,
            favorites = favorites,
            playlists = playlists,
            activePlaylist = playlists.firstOrNull { it.id == activeId },
            detailEntries = detailEntries,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlaylistsUiState(),
    )

    fun selectTab(tab: CollectionsTab) {
        _selectedTab.value = tab
    }

    fun bindPlaylistId(playlistId: Long) {
        if (_activePlaylistId.value != playlistId) {
            _activePlaylistId.value = playlistId
        }
    }

    fun openPlaylistDetail(playlistId: Long) {
        _activePlaylistId.value = playlistId
        viewModelScope.launch {
            _effects.send(PlaylistsEffect.OpenPlaylistDetail(playlistId))
        }
    }

    fun createPlaylist(name: String, pendingMediaIds: List<String> = emptyList()) {
        viewModelScope.launch {
            when (val res = playlistRepository.createPlaylist(name)) {
                is AppResult.Success -> {
                    if (pendingMediaIds.isNotEmpty()) {
                        playlistRepository.addItems(res.data, pendingMediaIds)
                    }
                }
                is AppResult.Failure -> _effects.send(PlaylistsEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            when (val res = playlistRepository.renamePlaylist(playlistId, newName)) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> _effects.send(PlaylistsEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
        }
    }

    fun addMediaToPlaylist(playlistId: Long, mediaIds: List<String>) {
        viewModelScope.launch {
            playlistRepository.addItems(playlistId, mediaIds)
        }
    }

    fun removeFromFavorites(mediaId: String) {
        viewModelScope.launch {
            favoriteRepository.setFavorites(listOf(mediaId), isFavorite = false)
        }
    }

    fun removeFromPlaylist(playlistId: Long, mediaId: String) {
        viewModelScope.launch {
            playlistRepository.removeItem(playlistId, mediaId)
        }
    }

    fun movePlaylistItem(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            playlistRepository.moveItem(playlistId, fromIndex, toIndex)
        }
    }

    fun playVideos(items: List<VideoLibraryItem>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (items.isEmpty()) return
        val ordered = if (shuffle) items.shuffled() else items
        val targetIndex = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        val queueItems = ordered.map { item ->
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
        playbackController.openQueue(queueItems, targetIndex)
        viewModelScope.launch {
            _effects.send(PlaylistsEffect.OpenPlayer)
        }
    }

    suspend fun loadThumbnail(item: VideoLibraryItem): Bitmap? =
        thumbnailCache.loadThumbnail(item.id, item.sourceUri)
}
