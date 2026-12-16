package com.mediaflow.app.feature.folders

import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.collections.FavoriteRepository
import com.mediaflow.app.data.files.FileOpResult
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.files.FileTarget
import com.mediaflow.app.data.files.PendingRename
import com.mediaflow.app.data.library.FolderEntry
import com.mediaflow.app.data.library.FolderGrantState
import com.mediaflow.app.data.library.FolderRepository
import com.mediaflow.app.data.library.StorageSummary
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import dagger.hilt.android.lifecycle.HiltViewModel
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
import javax.inject.Inject

data class BreadcrumbSegment(
    val rootTreeUri: String,
    val directoryUri: String,
    val title: String,
)

data class FoldersUiState(
    val grants: List<FolderGrantState> = emptyList(),
    val storageSummary: StorageSummary = StorageSummary(0L, 0L),
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val entries: List<FolderEntry> = emptyList(),
    val totalCount: Int = 0,
    val pageIndex: Int = 0,
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val isCurrentGrantRevoked: Boolean = false,
    val isCurrentReadOnly: Boolean = false,
    val showAllFiles: Boolean = false,
    val favoriteIds: Set<String> = emptySet(),
    val infoTarget: FolderEntry? = null,
    val renameTarget: FolderEntry? = null,
    val deleteTarget: FolderEntry? = null,
    val playlistTargetIds: List<String>? = null,
    val pendingRename: PendingRename? = null,
    val pendingDeleteIds: List<String> = emptyList(),
) {
    val hasFolders: Boolean
        get() = grants.isNotEmpty()

    val isAtRoot: Boolean
        get() = breadcrumbs.isEmpty()

    val currentRevokedGrant: FolderGrantState?
        get() = if (isAtRoot) {
            grants.firstOrNull { it.isRevoked }
        } else {
            val rootUri = breadcrumbs.firstOrNull()?.rootTreeUri
            grants.firstOrNull { it.grant.treeUri == rootUri && it.isRevoked }
        }
}

sealed interface FoldersEvent {
    data object AddFolderClicked : FoldersEvent
    data class FolderTreeGranted(val treeUri: Uri) : FoldersEvent
    data class GrantClicked(val grantState: FolderGrantState) : FoldersEvent
    data class RegrantClicked(val treeUri: String) : FoldersEvent
    data class RemoveGrantClicked(val treeUri: String) : FoldersEvent
    data class BreadcrumbClicked(val index: Int) : FoldersEvent
    data object NavigateUp : FoldersEvent
    data object LoadMoreClicked : FoldersEvent
    data class EntryClicked(val entry: FolderEntry) : FoldersEvent
    data class PlayFolderVideosClicked(val grantState: FolderGrantState) : FoldersEvent
    data class AddToQueueClicked(val entry: FolderEntry) : FoldersEvent
    data class AddToPlaylistClicked(val entry: FolderEntry) : FoldersEvent
    data class ToggleFavoriteClicked(val entry: FolderEntry) : FoldersEvent
    data class InfoClicked(val entry: FolderEntry) : FoldersEvent
    data class RenameClicked(val entry: FolderEntry) : FoldersEvent
    data class ConfirmRename(val newBaseName: String) : FoldersEvent
    data class ShareClicked(val entry: FolderEntry) : FoldersEvent
    data class DeleteClicked(val entry: FolderEntry) : FoldersEvent
    data object ConfirmDelete : FoldersEvent
    data object DismissDialogs : FoldersEvent
}

sealed interface FoldersEffect {
    data object LaunchTreePicker : FoldersEffect
    data object OpenPlayer : FoldersEffect
    data class OpenImageViewer(val imageId: String, val orderedUris: List<String>) : FoldersEffect
    data class LaunchShare(val intent: Intent) : FoldersEffect
    data class LaunchIntentSender(val intentSender: IntentSender) : FoldersEffect
    data class ShowMessage(@StringRes val messageRes: Int) : FoldersEffect
}

/**
 * Coordinates S06 Folders tab: SAF tree grants, revocation checks, breadcrumbs, 200-entry paging,
 * and file actions (Play, Queue, Playlist, Favorite, Info, Rename, Share, Delete).
 */
@HiltViewModel
class FoldersViewModel @Inject constructor(
    private val folderRepository: FolderRepository,
    private val favoriteRepository: FavoriteRepository,
    private val fileOperations: FileOperations,
    private val settingsStore: SettingsStore,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val _grantStates = MutableStateFlow<List<FolderGrantState>>(emptyList())
    private val _storageSummary = MutableStateFlow(StorageSummary(0L, 0L))
    private val _browserState = MutableStateFlow(BrowserInternalState())

    private val _effects = Channel<FoldersEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<FoldersUiState> = combine(
        _grantStates,
        _storageSummary,
        _browserState,
        settingsStore.settings,
        favoriteRepository.observeFavoriteIds(),
    ) { grants, storage, browser, settings, favIds ->
        FoldersUiState(
            grants = grants,
            storageSummary = storage,
            breadcrumbs = browser.breadcrumbs,
            entries = browser.entries,
            totalCount = browser.totalCount,
            pageIndex = browser.pageIndex,
            hasMore = browser.hasMore,
            isLoading = browser.isLoading,
            isCurrentGrantRevoked = browser.isCurrentGrantRevoked,
            isCurrentReadOnly = browser.isCurrentReadOnly,
            showAllFiles = settings.showAllFiles,
            favoriteIds = favIds,
            infoTarget = browser.infoTarget,
            renameTarget = browser.renameTarget,
            deleteTarget = browser.deleteTarget,
            playlistTargetIds = browser.playlistTargetIds,
            pendingRename = browser.pendingRename,
            pendingDeleteIds = browser.pendingDeleteIds,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FoldersUiState(),
    )

    init {
        refreshStorageAndGrants()
        viewModelScope.launch {
            folderRepository.observeGrants().collect { grants ->
                val checked = grants.map { grant ->
                    FolderGrantState(
                        grant = grant,
                        isRevoked = folderRepository.isGrantRevoked(grant.treeUri),
                    )
                }
                _grantStates.value = checked
            }
        }
    }

    fun refreshStorageAndGrants() {
        viewModelScope.launch {
            _storageSummary.value = folderRepository.getStorageSummary()
            val current = _grantStates.value
            if (current.isNotEmpty()) {
                _grantStates.value = current.map { gs ->
                    gs.copy(isRevoked = folderRepository.isGrantRevoked(gs.grant.treeUri))
                }
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        val pending = _browserState.value
        val rename = pending.pendingRename
        val deleteIds = pending.pendingDeleteIds
        _browserState.update { it.copy(pendingRename = null, pendingDeleteIds = emptyList()) }
        if (!granted) return

        viewModelScope.launch {
            if (rename != null) {
                fileOperations.finalizeMediaStoreRename(rename)
                reloadCurrentDirectory()
            } else if (deleteIds.isNotEmpty()) {
                fileOperations.cleanupDeletedMediaIds(deleteIds)
                reloadCurrentDirectory()
            }
        }
    }

    fun onEvent(event: FoldersEvent) {
        when (event) {
            FoldersEvent.AddFolderClicked -> emitEffect(FoldersEffect.LaunchTreePicker)
            is FoldersEvent.RegrantClicked -> emitEffect(FoldersEffect.LaunchTreePicker)
            is FoldersEvent.FolderTreeGranted -> handleTreeGranted(event.treeUri)
            is FoldersEvent.GrantClicked -> openRootGrant(event.grantState)
            is FoldersEvent.RemoveGrantClicked -> removeGrant(event.treeUri)
            is FoldersEvent.BreadcrumbClicked -> jumpToBreadcrumb(event.index)
            FoldersEvent.NavigateUp -> navigateUp()
            FoldersEvent.LoadMoreClicked -> loadNextPage()
            is FoldersEvent.EntryClicked -> handleEntryClick(event.entry)
            is FoldersEvent.PlayFolderVideosClicked -> playFolderVideos(event.grantState)
            is FoldersEvent.AddToQueueClicked -> addToQueue(event.entry)
            is FoldersEvent.AddToPlaylistClicked -> _browserState.update {
                it.copy(playlistTargetIds = listOf(event.entry.id))
            }
            is FoldersEvent.ToggleFavoriteClicked -> viewModelScope.launch {
                favoriteRepository.toggleFavorite(event.entry.id)
                _effects.send(FoldersEffect.ShowMessage(R.string.videos_favorite_updated))
            }
            is FoldersEvent.InfoClicked -> _browserState.update { it.copy(infoTarget = event.entry) }
            is FoldersEvent.RenameClicked -> _browserState.update { it.copy(renameTarget = event.entry) }
            is FoldersEvent.ConfirmRename -> performRename(event.newBaseName)
            is FoldersEvent.ShareClicked -> shareEntry(event.entry)
            is FoldersEvent.DeleteClicked -> _browserState.update { it.copy(deleteTarget = event.entry) }
            FoldersEvent.ConfirmDelete -> performDelete()
            FoldersEvent.DismissDialogs -> _browserState.update {
                it.copy(
                    infoTarget = null,
                    renameTarget = null,
                    deleteTarget = null,
                    playlistTargetIds = null,
                )
            }
        }
    }

    private fun handleTreeGranted(treeUri: Uri) {
        viewModelScope.launch {
            when (val res = folderRepository.addGrant(treeUri)) {
                is AppResult.Success -> {
                    refreshStorageAndGrants()
                    val currentRoot = _browserState.value.breadcrumbs.firstOrNull()?.rootTreeUri
                    if (currentRoot == res.data.treeUri) {
                        reloadCurrentDirectory()
                    }
                }
                is AppResult.Failure -> _effects.send(FoldersEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    private fun openRootGrant(grantState: FolderGrantState) {
        val segment = BreadcrumbSegment(
            rootTreeUri = grantState.grant.treeUri,
            directoryUri = grantState.grant.treeUri,
            title = grantState.grant.displayName,
        )
        _browserState.update {
            it.copy(
                breadcrumbs = listOf(segment),
                entries = emptyList(),
                pageIndex = 0,
                isCurrentGrantRevoked = grantState.isRevoked,
            )
        }
        if (!grantState.isRevoked) {
            loadDirectory(segment.rootTreeUri, segment.directoryUri, pageIndex = 0)
        }
    }

    private fun removeGrant(treeUri: String) {
        viewModelScope.launch {
            folderRepository.removeGrant(treeUri)
            if (_browserState.value.breadcrumbs.firstOrNull()?.rootTreeUri == treeUri) {
                _browserState.update { BrowserInternalState() }
            }
        }
    }

    private fun jumpToBreadcrumb(index: Int) {
        if (index < 0) {
            _browserState.update { BrowserInternalState() }
            return
        }
        val current = _browserState.value.breadcrumbs
        if (index !in current.indices) return
        val next = current.take(index + 1)
        val target = next.last()
        _browserState.update { it.copy(breadcrumbs = next, pageIndex = 0) }
        loadDirectory(target.rootTreeUri, target.directoryUri, pageIndex = 0)
    }

    private fun navigateUp() {
        val current = _browserState.value.breadcrumbs
        if (current.size <= 1) {
            _browserState.update { BrowserInternalState() }
        } else {
            val next = current.dropLast(1)
            val target = next.last()
            _browserState.update { it.copy(breadcrumbs = next, pageIndex = 0) }
            loadDirectory(target.rootTreeUri, target.directoryUri, pageIndex = 0)
        }
    }

    private fun loadNextPage() {
        val state = _browserState.value
        val current = state.breadcrumbs.lastOrNull() ?: return
        if (!state.hasMore || state.isLoading) return
        loadDirectory(current.rootTreeUri, current.directoryUri, pageIndex = state.pageIndex + 1)
    }

    private fun reloadCurrentDirectory() {
        val current = _browserState.value.breadcrumbs.lastOrNull() ?: return
        loadDirectory(current.rootTreeUri, current.directoryUri, pageIndex = _browserState.value.pageIndex)
    }

    private fun loadDirectory(rootTreeUri: String, directoryUri: String, pageIndex: Int) {
        viewModelScope.launch {
            _browserState.update { it.copy(isLoading = true, isCurrentGrantRevoked = false) }
            val showAll = settingsStore.settings.first().showAllFiles
            when (
                val res = folderRepository.listChildrenPage(
                    rootTreeUri = rootTreeUri,
                    directoryUri = directoryUri,
                    showAllFiles = showAll,
                    pageIndex = pageIndex,
                )
            ) {
                is AppResult.Success -> {
                    val page = res.data
                    _browserState.update {
                        it.copy(
                            entries = page.entries,
                            totalCount = page.totalCount,
                            pageIndex = page.pageIndex,
                            hasMore = page.hasMore,
                            isLoading = false,
                            isCurrentGrantRevoked = false,
                            isCurrentReadOnly = page.isReadOnly,
                        )
                    }
                }
                is AppResult.Failure -> {
                    val isRevoked = folderRepository.isGrantRevoked(rootTreeUri)
                    _browserState.update {
                        it.copy(
                            isLoading = false,
                            isCurrentGrantRevoked = isRevoked,
                        )
                    }
                    if (!isRevoked) {
                        _effects.send(FoldersEffect.ShowMessage(res.error.messageRes))
                    }
                }
            }
        }
    }

    private fun handleEntryClick(entry: FolderEntry) {
        if (entry.isDirectory) {
            val rootUri = _browserState.value.breadcrumbs.firstOrNull()?.rootTreeUri ?: return
            val nextSegment = BreadcrumbSegment(
                rootTreeUri = rootUri,
                directoryUri = entry.uri,
                title = entry.name,
            )
            _browserState.update { it.copy(breadcrumbs = it.breadcrumbs + nextSegment, pageIndex = 0) }
            loadDirectory(rootUri, entry.uri, pageIndex = 0)
            return
        }

        if (entry.isImage) {
            val imageUris = _browserState.value.entries.filter { it.isImage }.map { it.uri }
            emitEffect(FoldersEffect.OpenImageViewer(entry.id, imageUris.ifEmpty { listOf(entry.uri) }))
            return
        }

        val videos = _browserState.value.entries.filter { it.isVideo }.ifEmpty { listOf(entry) }
        val queueItems = videos.map { it.toQueueItem() }
        val idx = videos.indexOfFirst { it.id == entry.id }.coerceAtLeast(0)
        playbackController.openQueue(queueItems, idx)
        emitEffect(FoldersEffect.OpenPlayer)
    }

    private fun playFolderVideos(grantState: FolderGrantState) {
        if (grantState.isRevoked) {
            emitEffect(FoldersEffect.LaunchTreePicker)
            return
        }
        viewModelScope.launch {
            when (
                val res = folderRepository.listChildrenPage(
                    rootTreeUri = grantState.grant.treeUri,
                    directoryUri = grantState.grant.treeUri,
                    showAllFiles = false,
                    pageIndex = 0,
                )
            ) {
                is AppResult.Success -> {
                    val videos = res.data.entries.filter { it.isVideo }
                    if (videos.isEmpty()) {
                        _effects.send(FoldersEffect.ShowMessage(R.string.folders_empty_folder_body))
                    } else {
                        playbackController.openQueue(videos.map { it.toQueueItem() }, 0)
                        _effects.send(FoldersEffect.OpenPlayer)
                    }
                }
                is AppResult.Failure -> _effects.send(FoldersEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    private fun addToQueue(entry: FolderEntry) {
        if (!entry.isVideo) return
        val currentQueue = playbackController.state.value.queue
        val newItem = entry.toQueueItem()
        if (currentQueue.items.isEmpty()) {
            playbackController.openQueue(listOf(newItem), 0)
            emitEffect(FoldersEffect.OpenPlayer)
        } else {
            // Append via PlayQueue helper or notify user if playback is not loaded
            val combined = currentQueue.items + newItem
            val currentIdx = currentQueue.currentIndex.coerceAtLeast(0)
            playbackController.openQueue(combined, currentIdx)
            emitEffect(FoldersEffect.ShowMessage(R.string.videos_added_to_queue))
        }
    }

    private fun performRename(newBaseName: String) {
        val target = _browserState.value.renameTarget ?: return
        val siblings = _browserState.value.entries.map { it.name }
        _browserState.update { it.copy(renameTarget = null) }
        viewModelScope.launch {
            when (val res = fileOperations.renameFile(target.toFileTarget(), newBaseName, siblings)) {
                FileOpResult.Success -> reloadCurrentDirectory()
                is FileOpResult.NeedsPermission -> {
                    _browserState.update { it.copy(pendingRename = res.pendingRename) }
                    _effects.send(FoldersEffect.LaunchIntentSender(res.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(FoldersEffect.ShowMessage(R.string.dialog_rename_failed))
            }
        }
    }

    private fun shareEntry(entry: FolderEntry) {
        viewModelScope.launch {
            when (val res = fileOperations.buildShareIntent(listOf(entry.toFileTarget()))) {
                is AppResult.Success -> _effects.send(FoldersEffect.LaunchShare(res.data))
                is AppResult.Failure -> _effects.send(FoldersEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    private fun performDelete() {
        val target = _browserState.value.deleteTarget ?: return
        _browserState.update { it.copy(deleteTarget = null) }
        viewModelScope.launch {
            when (val res = fileOperations.deleteFiles(listOf(target.toFileTarget()))) {
                FileOpResult.Success -> reloadCurrentDirectory()
                is FileOpResult.NeedsPermission -> {
                    _browserState.update { it.copy(pendingDeleteIds = res.pendingDeleteIds) }
                    _effects.send(FoldersEffect.LaunchIntentSender(res.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(FoldersEffect.ShowMessage(R.string.folders_read_only))
            }
        }
    }

    private fun emitEffect(effect: FoldersEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    private fun FolderEntry.toQueueItem(): QueueItem = QueueItem(
        mediaId = id,
        uri = Uri.parse(uri),
        title = name,
        mimeType = mimeType.ifBlank { "video/*" },
    )

    private fun FolderEntry.toFileTarget(): FileTarget = FileTarget(
        mediaId = id,
        uri = uri,
        displayName = name,
        mimeType = mimeType.ifBlank { if (isImage) "image/*" else "video/*" },
        sourceType = "saf",
    )

    private data class BrowserInternalState(
        val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
        val entries: List<FolderEntry> = emptyList(),
        val totalCount: Int = 0,
        val pageIndex: Int = 0,
        val hasMore: Boolean = false,
        val isLoading: Boolean = false,
        val isCurrentGrantRevoked: Boolean = false,
        val isCurrentReadOnly: Boolean = false,
        val infoTarget: FolderEntry? = null,
        val renameTarget: FolderEntry? = null,
        val deleteTarget: FolderEntry? = null,
        val playlistTargetIds: List<String>? = null,
        val pendingRename: PendingRename? = null,
        val pendingDeleteIds: List<String> = emptyList(),
    )
}
