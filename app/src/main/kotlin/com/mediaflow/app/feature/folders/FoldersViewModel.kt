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
import com.mediaflow.app.data.library.CustomFolder
import com.mediaflow.app.data.library.CustomFolderItem
import com.mediaflow.app.data.library.FolderEntry
import com.mediaflow.app.data.library.FolderGrantState
import com.mediaflow.app.data.library.FolderRepository
import com.mediaflow.app.data.library.StorageSummary
import com.mediaflow.app.data.library.SystemFolderEntry
import com.mediaflow.app.data.library.SystemMediaFile
import com.mediaflow.app.data.library.VideoRepository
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

enum class FoldersBrowserMode {
    SYSTEM,
    CUSTOM,
}

data class BreadcrumbSegment(
    val rootTreeUri: String,
    val directoryUri: String,
    val title: String,
)

data class FoldersUiState(
    val mode: FoldersBrowserMode = FoldersBrowserMode.SYSTEM,
    val grants: List<FolderGrantState> = emptyList(),
    val storageSummary: StorageSummary = StorageSummary(0L, 0L),
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val systemSubfolders: List<SystemFolderEntry> = emptyList(),
    val systemTotalFolderCount: Int = 0,
    val allSystemMedia: List<SystemMediaFile> = emptyList(),
    val customFolders: List<CustomFolder> = emptyList(),
    val visibleCustomFolders: List<CustomFolder> = emptyList(),
    val currentCustomFolderId: String? = null,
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
    val showCreateCustomFolderDialog: Boolean = false,
    val renameCustomFolderTarget: CustomFolder? = null,
    val deleteCustomFolderTarget: CustomFolder? = null,
    val showCustomMediaPicker: Boolean = false,
    val customTargetItems: List<CustomFolderItem>? = null,
) {
    val hasFolders: Boolean
        get() = grants.isNotEmpty() || systemTotalFolderCount > 0

    val isAtRoot: Boolean
        get() = breadcrumbs.isEmpty()

    val isInCustomFolder: Boolean
        get() = mode == FoldersBrowserMode.CUSTOM && currentCustomFolderId != null

    val isInSystemTree: Boolean
        get() = mode == FoldersBrowserMode.SYSTEM &&
            (breadcrumbs.isEmpty() || breadcrumbs.firstOrNull()?.rootTreeUri == FoldersViewModel.SYSTEM_BREADCRUMB_ROOT)

    val currentRevokedGrant: FolderGrantState?
        get() = if (mode == FoldersBrowserMode.CUSTOM) {
            null
        } else if (isAtRoot) {
            grants.firstOrNull { it.isRevoked }
        } else {
            val rootUri = breadcrumbs.firstOrNull()?.rootTreeUri
            if (rootUri == FoldersViewModel.SYSTEM_BREADCRUMB_ROOT) null
            else grants.firstOrNull { it.grant.treeUri == rootUri && it.isRevoked }
        }
}

sealed interface FoldersEvent {
    data class SwitchMode(val mode: FoldersBrowserMode) : FoldersEvent
    data object AddFolderClicked : FoldersEvent
    data class FolderTreeGranted(val treeUri: Uri) : FoldersEvent
    data class GrantClicked(val grantState: FolderGrantState) : FoldersEvent
    data class SystemFolderClicked(val folder: SystemFolderEntry) : FoldersEvent
    data class PlaySystemFolderVideosClicked(val folder: SystemFolderEntry) : FoldersEvent
    data class SaveSystemFolderToCustomClicked(val folder: SystemFolderEntry) : FoldersEvent
    data class RegrantClicked(val treeUri: String) : FoldersEvent
    data class RemoveGrantClicked(val treeUri: String) : FoldersEvent
    data class BreadcrumbClicked(val index: Int) : FoldersEvent
    data object NavigateUp : FoldersEvent
    data object LoadMoreClicked : FoldersEvent
    data class EntryClicked(val entry: FolderEntry) : FoldersEvent
    data class PlayFolderVideosClicked(val grantState: FolderGrantState) : FoldersEvent
    data class AddToQueueClicked(val entry: FolderEntry) : FoldersEvent
    data class AddToPlaylistClicked(val entry: FolderEntry) : FoldersEvent
    data class SaveFileToCustomClicked(val entry: FolderEntry) : FoldersEvent
    data class ToggleFavoriteClicked(val entry: FolderEntry) : FoldersEvent
    data class InfoClicked(val entry: FolderEntry) : FoldersEvent
    data class RenameClicked(val entry: FolderEntry) : FoldersEvent
    data class ConfirmRename(val newBaseName: String) : FoldersEvent
    data class ShareClicked(val entry: FolderEntry) : FoldersEvent
    data class DeleteClicked(val entry: FolderEntry) : FoldersEvent
    data object ConfirmDelete : FoldersEvent
    data object NewCustomFolderClicked : FoldersEvent
    data class ConfirmCreateCustomFolder(val name: String) : FoldersEvent
    data class CustomFolderClicked(val folder: CustomFolder) : FoldersEvent
    data class PlayCustomFolderVideosClicked(val folder: CustomFolder) : FoldersEvent
    data class RenameCustomFolderClicked(val folder: CustomFolder) : FoldersEvent
    data class ConfirmRenameCustomFolder(val name: String) : FoldersEvent
    data class DeleteCustomFolderClicked(val folder: CustomFolder) : FoldersEvent
    data object ConfirmDeleteCustomFolder : FoldersEvent
    data object OpenCustomMediaPickerClicked : FoldersEvent
    data class ConfirmAddMediaToCurrentCustomFolder(val items: List<CustomFolderItem>) : FoldersEvent
    data class AssignItemsToCustomFolder(val targetFolderId: String?, val newFolderName: String?) : FoldersEvent
    data class RemoveCustomItemClicked(val entry: FolderEntry) : FoldersEvent
    data object DismissDialogs : FoldersEvent
}

sealed interface FoldersEffect {
    data object LaunchTreePicker : FoldersEffect
    data object OpenPlayer : FoldersEffect
    data class OpenImageViewer(val imageId: String, val orderedUris: List<String>) : FoldersEffect
    data class LaunchShare(val intent: Intent) : FoldersEffect
    data class LaunchIntentSender(val intentSender: IntentSender) : FoldersEffect
    data class ShowMessage(@StringRes val messageRes: Int) : FoldersEffect
    data class ShowText(val message: String) : FoldersEffect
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
    private val _systemMedia = MutableStateFlow<List<SystemMediaFile>>(emptyList())
    private val _browserState = MutableStateFlow(BrowserInternalState())

    private val _effects = Channel<FoldersEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<FoldersUiState> = combine(
        _grantStates,
        _storageSummary,
        _systemMedia,
        folderRepository.observeCustomFolders(),
        _browserState,
        settingsStore.settings,
        favoriteRepository.observeFavoriteIds(),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val grants = values[0] as List<FolderGrantState>
        val storage = values[1] as StorageSummary
        @Suppress("UNCHECKED_CAST")
        val systemMedia = values[2] as List<SystemMediaFile>
        @Suppress("UNCHECKED_CAST")
        val customFolders = values[3] as List<CustomFolder>
        val browser = values[4] as BrowserInternalState
        val settings = values[5] as com.mediaflow.app.data.prefs.AppSettings
        @Suppress("UNCHECKED_CAST")
        val favIds = values[6] as Set<String>

        val rootSystemPage = folderRepository.listSystemDirectory(systemMedia, "")
        val systemFolderCount = systemMedia
            .mapNotNull { it.relativePath.trimEnd('/').substringBefore('/').takeIf(String::isNotBlank) }
            .distinct()
            .size

        if (browser.mode == FoldersBrowserMode.CUSTOM) {
            val currentFolderId = browser.customBreadcrumbs.lastOrNull()?.directoryUri
            val visibleCustom = customFolders
                .filter { it.parentId == currentFolderId }
                .sortedWith { a, b -> VideoRepository.compareNatural(a.name, b.name) }
            val currentCustomFolder = customFolders.firstOrNull { it.id == currentFolderId }
            val customEntries = currentCustomFolder?.items
                ?.map { it.toFolderEntry() }
                ?.sortedWith { a, b -> VideoRepository.compareNatural(a.name, b.name) }
                .orEmpty()

            FoldersUiState(
                mode = FoldersBrowserMode.CUSTOM,
                grants = grants,
                storageSummary = storage,
                breadcrumbs = browser.customBreadcrumbs,
                systemSubfolders = emptyList(),
                systemTotalFolderCount = systemFolderCount,
                allSystemMedia = systemMedia,
                customFolders = customFolders,
                visibleCustomFolders = visibleCustom,
                currentCustomFolderId = currentFolderId,
                entries = customEntries,
                totalCount = customEntries.size,
                showAllFiles = settings.showAllFiles,
                favoriteIds = favIds,
                infoTarget = browser.infoTarget,
                renameTarget = browser.renameTarget,
                deleteTarget = browser.deleteTarget,
                playlistTargetIds = browser.playlistTargetIds,
                pendingRename = browser.pendingRename,
                pendingDeleteIds = browser.pendingDeleteIds,
                showCreateCustomFolderDialog = browser.showCreateCustomFolderDialog,
                renameCustomFolderTarget = browser.renameCustomFolderTarget,
                deleteCustomFolderTarget = browser.deleteCustomFolderTarget,
                showCustomMediaPicker = browser.showCustomMediaPicker,
                customTargetItems = browser.customTargetItems,
            )
        } else {
            val firstRoot = browser.breadcrumbs.firstOrNull()?.rootTreeUri
            val inSafGrant = firstRoot != null && firstRoot != SYSTEM_BREADCRUMB_ROOT
            val systemRelPath = if (!inSafGrant) {
                browser.breadcrumbs.lastOrNull()?.directoryUri.orEmpty()
            } else {
                ""
            }
            val sysPage = if (!inSafGrant) {
                folderRepository.listSystemDirectory(systemMedia, systemRelPath)
            } else {
                null
            }
            val activeEntries = if (inSafGrant) browser.entries else sysPage?.files.orEmpty()

            FoldersUiState(
                mode = FoldersBrowserMode.SYSTEM,
                grants = grants,
                storageSummary = storage,
                breadcrumbs = browser.breadcrumbs,
                systemSubfolders = sysPage?.subfolders ?: rootSystemPage.subfolders,
                systemTotalFolderCount = systemFolderCount,
                allSystemMedia = systemMedia,
                customFolders = customFolders,
                visibleCustomFolders = emptyList(),
                currentCustomFolderId = null,
                entries = activeEntries,
                totalCount = if (inSafGrant) browser.totalCount else activeEntries.size,
                pageIndex = if (inSafGrant) browser.pageIndex else 0,
                hasMore = if (inSafGrant) browser.hasMore else false,
                isLoading = browser.isLoading || browser.isSystemScanning,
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
                showCreateCustomFolderDialog = browser.showCreateCustomFolderDialog,
                renameCustomFolderTarget = browser.renameCustomFolderTarget,
                deleteCustomFolderTarget = browser.deleteCustomFolderTarget,
                showCustomMediaPicker = browser.showCustomMediaPicker,
                customTargetItems = browser.customTargetItems,
            )
        }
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
            _browserState.update { it.copy(isSystemScanning = true) }
            try {
                _storageSummary.value = folderRepository.getStorageSummary()
                val excluded = settingsStore.settings.first().excludedFolders
                _systemMedia.value = folderRepository.scanAllSystemMedia(excluded)
                val current = _grantStates.value
                if (current.isNotEmpty()) {
                    _grantStates.value = current.map { gs ->
                        gs.copy(isRevoked = folderRepository.isGrantRevoked(gs.grant.treeUri))
                    }
                }
            } finally {
                _browserState.update { it.copy(isSystemScanning = false) }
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
            is FoldersEvent.SwitchMode -> _browserState.update { it.copy(mode = event.mode) }
            FoldersEvent.AddFolderClicked -> emitEffect(FoldersEffect.LaunchTreePicker)
            is FoldersEvent.RegrantClicked -> emitEffect(FoldersEffect.LaunchTreePicker)
            is FoldersEvent.FolderTreeGranted -> handleTreeGranted(event.treeUri)
            is FoldersEvent.GrantClicked -> openRootGrant(event.grantState)
            is FoldersEvent.SystemFolderClicked -> openSystemFolder(event.folder)
            is FoldersEvent.PlaySystemFolderVideosClicked -> playSystemFolderVideos(event.folder)
            is FoldersEvent.SaveSystemFolderToCustomClicked -> {
                val items = _systemMedia.value
                    .filter { it.relativePath.startsWith(event.folder.relativePath) }
                    .map { it.toCustomFolderItem() }
                if (items.isNotEmpty()) {
                    _browserState.update { it.copy(customTargetItems = items) }
                }
            }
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
            is FoldersEvent.SaveFileToCustomClicked -> {
                val item = CustomFolderItem(
                    id = event.entry.id,
                    uri = event.entry.uri,
                    name = event.entry.name,
                    mimeType = event.entry.mimeType,
                    sizeBytes = event.entry.sizeBytes,
                    addedMs = System.currentTimeMillis(),
                )
                _browserState.update { it.copy(customTargetItems = listOf(item)) }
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
            FoldersEvent.NewCustomFolderClicked -> _browserState.update {
                it.copy(showCreateCustomFolderDialog = true)
            }
            is FoldersEvent.ConfirmCreateCustomFolder -> createCustomFolder(event.name)
            is FoldersEvent.CustomFolderClicked -> openCustomFolder(event.folder)
            is FoldersEvent.PlayCustomFolderVideosClicked -> playCustomFolderVideos(event.folder)
            is FoldersEvent.RenameCustomFolderClicked -> _browserState.update {
                it.copy(renameCustomFolderTarget = event.folder)
            }
            is FoldersEvent.ConfirmRenameCustomFolder -> renameCustomFolder(event.name)
            is FoldersEvent.DeleteCustomFolderClicked -> _browserState.update {
                it.copy(deleteCustomFolderTarget = event.folder)
            }
            FoldersEvent.ConfirmDeleteCustomFolder -> deleteCustomFolder()
            FoldersEvent.OpenCustomMediaPickerClicked -> _browserState.update {
                it.copy(showCustomMediaPicker = true)
            }
            is FoldersEvent.ConfirmAddMediaToCurrentCustomFolder -> addMediaToCurrentCustomFolder(event.items)
            is FoldersEvent.AssignItemsToCustomFolder -> assignItemsToCustomFolder(event.targetFolderId, event.newFolderName)
            is FoldersEvent.RemoveCustomItemClicked -> removeCustomItem(event.entry)
            FoldersEvent.DismissDialogs -> _browserState.update {
                it.copy(
                    infoTarget = null,
                    renameTarget = null,
                    deleteTarget = null,
                    playlistTargetIds = null,
                    showCreateCustomFolderDialog = false,
                    renameCustomFolderTarget = null,
                    deleteCustomFolderTarget = null,
                    showCustomMediaPicker = false,
                    customTargetItems = null,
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

    private fun openSystemFolder(folder: SystemFolderEntry) {
        val segment = BreadcrumbSegment(
            rootTreeUri = SYSTEM_BREADCRUMB_ROOT,
            directoryUri = folder.relativePath,
            title = folder.name,
        )
        _browserState.update {
            it.copy(
                breadcrumbs = it.breadcrumbs + segment,
                entries = emptyList(),
                pageIndex = 0,
                isCurrentGrantRevoked = false,
            )
        }
    }

    private fun openCustomFolder(folder: CustomFolder) {
        val segment = BreadcrumbSegment(
            rootTreeUri = CUSTOM_BREADCRUMB_ROOT,
            directoryUri = folder.id,
            title = folder.name,
        )
        _browserState.update {
            it.copy(customBreadcrumbs = it.customBreadcrumbs + segment)
        }
    }

    private fun playSystemFolderVideos(folder: SystemFolderEntry) {
        val page = folderRepository.listSystemDirectory(_systemMedia.value, folder.relativePath)
        if (page.branchVideos.isEmpty()) {
            emitEffect(FoldersEffect.ShowMessage(R.string.folders_empty_folder_body))
            return
        }
        playbackController.openQueue(page.branchVideos.map { it.toQueueItem() }, 0)
        emitEffect(FoldersEffect.OpenPlayer)
    }

    private fun playCustomFolderVideos(folder: CustomFolder) {
        val videos = folderRepository.collectCustomBranchVideos(uiState.value.customFolders, folder.id)
        if (videos.isEmpty()) {
            emitEffect(FoldersEffect.ShowMessage(R.string.folders_empty_folder_body))
            return
        }
        playbackController.openQueue(videos.map { it.toFolderEntry().toQueueItem() }, 0)
        emitEffect(FoldersEffect.OpenPlayer)
    }

    private fun createCustomFolder(name: String) {
        val parentId = _browserState.value.customBreadcrumbs.lastOrNull()?.directoryUri
        _browserState.update { it.copy(showCreateCustomFolderDialog = false) }
        viewModelScope.launch {
            folderRepository.createCustomFolder(name = name, parentId = parentId)
        }
    }

    private fun renameCustomFolder(name: String) {
        val target = _browserState.value.renameCustomFolderTarget ?: return
        _browserState.update { it.copy(renameCustomFolderTarget = null) }
        viewModelScope.launch {
            folderRepository.renameCustomFolder(target.id, name)
        }
    }

    private fun deleteCustomFolder() {
        val target = _browserState.value.deleteCustomFolderTarget ?: return
        _browserState.update { state ->
            val prunedBreadcrumbs = if (state.customBreadcrumbs.any { it.directoryUri == target.id }) {
                state.customBreadcrumbs.takeWhile { it.directoryUri != target.id }
            } else {
                state.customBreadcrumbs
            }
            state.copy(
                deleteCustomFolderTarget = null,
                customBreadcrumbs = prunedBreadcrumbs,
            )
        }
        viewModelScope.launch {
            folderRepository.deleteCustomFolder(target.id)
            _effects.send(FoldersEffect.ShowMessage(R.string.folders_custom_deleted_msg))
        }
    }

    private fun addMediaToCurrentCustomFolder(items: List<CustomFolderItem>) {
        val folderId = _browserState.value.customBreadcrumbs.lastOrNull()?.directoryUri
        val folderName = _browserState.value.customBreadcrumbs.lastOrNull()?.title.orEmpty()
        _browserState.update { it.copy(showCustomMediaPicker = false) }
        if (folderId == null || items.isEmpty()) return
        viewModelScope.launch {
            val added = folderRepository.addItemsToCustomFolder(folderId, items)
            if (added > 0) {
                val msg = "${added} path(s) added to $folderName"
                _effects.send(FoldersEffect.ShowText(msg))
            }
        }
    }

    private fun assignItemsToCustomFolder(targetFolderId: String?, newFolderName: String?) {
        val items = _browserState.value.customTargetItems.orEmpty()
        _browserState.update { it.copy(customTargetItems = null) }
        if (items.isEmpty()) return
        viewModelScope.launch {
            val targetId = when {
                !newFolderName.isNullOrBlank() -> folderRepository.createCustomFolder(newFolderName, null)?.id
                else -> targetFolderId
            } ?: return@launch
            val added = folderRepository.addItemsToCustomFolder(targetId, items)
            val targetName = uiState.value.customFolders.firstOrNull { it.id == targetId }?.name
                ?: newFolderName.orEmpty()
            if (added > 0) {
                _effects.send(FoldersEffect.ShowText("Added $added path(s) to $targetName"))
            } else {
                _effects.send(FoldersEffect.ShowMessage(R.string.folders_already_added))
            }
        }
    }

    private fun removeCustomItem(entry: FolderEntry) {
        val folderId = _browserState.value.customBreadcrumbs.lastOrNull()?.directoryUri ?: return
        viewModelScope.launch {
            folderRepository.removeItemFromCustomFolder(folderId, entry.uri)
            _effects.send(FoldersEffect.ShowMessage(R.string.folders_custom_removed_msg))
        }
    }

    private fun removeGrant(treeUri: String) {
        viewModelScope.launch {
            folderRepository.removeGrant(treeUri)
            if (_browserState.value.breadcrumbs.firstOrNull()?.rootTreeUri == treeUri) {
                _browserState.update { it.copy(breadcrumbs = emptyList(), entries = emptyList(), pageIndex = 0, hasMore = false) }
            }
        }
    }

    private fun jumpToBreadcrumb(index: Int) {
        if (_browserState.value.mode == FoldersBrowserMode.CUSTOM) {
            if (index < 0) {
                _browserState.update { it.copy(customBreadcrumbs = emptyList()) }
                return
            }
            val current = _browserState.value.customBreadcrumbs
            if (index !in current.indices) return
            _browserState.update { it.copy(customBreadcrumbs = current.take(index + 1)) }
            return
        }

        if (index < 0) {
            _browserState.update {
                it.copy(
                    breadcrumbs = emptyList(),
                    entries = emptyList(),
                    totalCount = 0,
                    pageIndex = 0,
                    hasMore = false,
                    isCurrentGrantRevoked = false,
                )
            }
            return
        }
        val current = _browserState.value.breadcrumbs
        if (index !in current.indices) return
        val next = current.take(index + 1)
        val target = next.last()
        _browserState.update { it.copy(breadcrumbs = next, pageIndex = 0) }
        if (target.rootTreeUri != SYSTEM_BREADCRUMB_ROOT) {
            loadDirectory(target.rootTreeUri, target.directoryUri, pageIndex = 0)
        }
    }

    private fun navigateUp() {
        if (_browserState.value.mode == FoldersBrowserMode.CUSTOM) {
            val current = _browserState.value.customBreadcrumbs
            if (current.isNotEmpty()) {
                _browserState.update { it.copy(customBreadcrumbs = current.dropLast(1)) }
            }
            return
        }

        val current = _browserState.value.breadcrumbs
        if (current.size <= 1) {
            _browserState.update {
                it.copy(
                    breadcrumbs = emptyList(),
                    entries = emptyList(),
                    totalCount = 0,
                    pageIndex = 0,
                    hasMore = false,
                    isCurrentGrantRevoked = false,
                )
            }
        } else {
            val next = current.dropLast(1)
            val target = next.last()
            _browserState.update { it.copy(breadcrumbs = next, pageIndex = 0) }
            if (target.rootTreeUri != SYSTEM_BREADCRUMB_ROOT) {
                loadDirectory(target.rootTreeUri, target.directoryUri, pageIndex = 0)
            }
        }
    }

    private fun loadNextPage() {
        val state = _browserState.value
        val current = state.breadcrumbs.lastOrNull() ?: return
        if (current.rootTreeUri == SYSTEM_BREADCRUMB_ROOT || !state.hasMore || state.isLoading) return
        loadDirectory(current.rootTreeUri, current.directoryUri, pageIndex = state.pageIndex + 1)
    }

    private fun reloadCurrentDirectory() {
        val current = _browserState.value.breadcrumbs.lastOrNull()
        if (current == null || current.rootTreeUri == SYSTEM_BREADCRUMB_ROOT) {
            refreshStorageAndGrants()
        } else {
            loadDirectory(current.rootTreeUri, current.directoryUri, pageIndex = _browserState.value.pageIndex)
        }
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
            if (rootUri != SYSTEM_BREADCRUMB_ROOT) {
                loadDirectory(rootUri, entry.uri, pageIndex = 0)
            }
            return
        }

        val currentEntries = uiState.value.entries
        if (entry.isImage) {
            val imageUris = currentEntries.filter { it.isImage }.map { it.uri }
            emitEffect(FoldersEffect.OpenImageViewer(entry.id, imageUris.ifEmpty { listOf(entry.uri) }))
            return
        }

        val videos = currentEntries.filter { it.isVideo }.ifEmpty { listOf(entry) }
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
            playbackController.addToQueue(listOf(newItem))
            emitEffect(FoldersEffect.ShowMessage(R.string.videos_added_to_queue))
        }
    }

    private fun performRename(newBaseName: String) {
        val target = _browserState.value.renameTarget ?: return
        val siblings = uiState.value.entries.map { it.name }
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
        sourceType = if (uri.startsWith("content://media/")) "mediastore" else "saf",
    )

    private data class BrowserInternalState(
        val mode: FoldersBrowserMode = FoldersBrowserMode.SYSTEM,
        val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
        val customBreadcrumbs: List<BreadcrumbSegment> = emptyList(),
        val entries: List<FolderEntry> = emptyList(),
        val totalCount: Int = 0,
        val pageIndex: Int = 0,
        val hasMore: Boolean = false,
        val isLoading: Boolean = false,
        val isSystemScanning: Boolean = false,
        val isCurrentGrantRevoked: Boolean = false,
        val isCurrentReadOnly: Boolean = false,
        val infoTarget: FolderEntry? = null,
        val renameTarget: FolderEntry? = null,
        val deleteTarget: FolderEntry? = null,
        val playlistTargetIds: List<String>? = null,
        val pendingRename: PendingRename? = null,
        val pendingDeleteIds: List<String> = emptyList(),
        val showCreateCustomFolderDialog: Boolean = false,
        val renameCustomFolderTarget: CustomFolder? = null,
        val deleteCustomFolderTarget: CustomFolder? = null,
        val showCustomMediaPicker: Boolean = false,
        val customTargetItems: List<CustomFolderItem>? = null,
    )

    companion object {
        const val SYSTEM_BREADCRUMB_ROOT = "__system__"
        const val CUSTOM_BREADCRUMB_ROOT = "__custom__"
    }
}
