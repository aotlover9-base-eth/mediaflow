package com.mediaflow.app.feature.fileinfo

import android.content.Intent
import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.files.ColorMatrixOverride
import com.mediaflow.app.data.files.FileInfoReader
import com.mediaflow.app.data.files.FileOpResult
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.files.FileTarget
import com.mediaflow.app.data.files.PendingRename
import com.mediaflow.app.data.files.VideoFileInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FileInfoUiState(
    val isLoading: Boolean = false,
    val info: VideoFileInfo? = null,
    val showRenameDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val pendingRename: PendingRename? = null,
    val pendingDeleteIds: List<String> = emptyList(),
)

sealed interface FileInfoEffect {
    data class CopyToClipboard(val text: String) : FileInfoEffect
    data class LaunchShare(val intent: Intent) : FileInfoEffect
    data class LaunchIntentSender(val intentSender: IntentSender) : FileInfoEffect
    data class ShowMessage(val messageRes: Int) : FileInfoEffect
    data object DeletedAndClose : FileInfoEffect
}

/**
 * Loads technical file facts, manages color matrix overrides, and executes Rename/Delete/Share for S15.
 */
@HiltViewModel
class FileInfoViewModel @Inject constructor(
    private val fileInfoReader: FileInfoReader,
    private val fileOperations: FileOperations,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FileInfoUiState())
    val uiState: StateFlow<FileInfoUiState> = _uiState.asStateFlow()

    private val _effects = Channel<FileInfoEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var lastArgs: LoadArgs? = null

    fun load(
        mediaId: String,
        fallbackUri: String? = null,
        fallbackTitle: String? = null,
        fallbackMime: String? = null,
        liveAudioTracks: List<String> = emptyList(),
        liveSubtitleTracks: List<String> = emptyList(),
        liveChapterCount: Int? = null,
    ) {
        val args = LoadArgs(
            mediaId = mediaId,
            fallbackUri = fallbackUri,
            fallbackTitle = fallbackTitle,
            fallbackMime = fallbackMime,
            liveAudioTracks = liveAudioTracks,
            liveSubtitleTracks = liveSubtitleTracks,
            liveChapterCount = liveChapterCount,
        )
        lastArgs = args
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val info = fileInfoReader.readVideoInfo(
                mediaId = mediaId,
                fallbackUri = fallbackUri,
                fallbackTitle = fallbackTitle,
                fallbackMime = fallbackMime,
                liveAudioTracks = liveAudioTracks,
                liveSubtitleTracks = liveSubtitleTracks,
                liveChapterCount = liveChapterCount,
            )
            _uiState.update { it.copy(isLoading = false, info = info) }
        }
    }

    fun selectColorMatrixOverride(override: ColorMatrixOverride) {
        val info = _uiState.value.info ?: return
        fileInfoReader.setColorMatrixOverride(info.mediaId, override)
        _uiState.update { state ->
            state.copy(info = state.info?.copy(colorMatrixOverride = override))
        }
    }

    fun copyPath() {
        val info = _uiState.value.info ?: return
        val copyText = if (info.isNetwork) {
            FileOperations.sanitizeUrlForDisplayOrShare(info.sourceUri)
        } else {
            info.displayPath ?: FileOperations.sanitizeUrlForDisplayOrShare(info.sourceUri)
        }
        viewModelScope.launch {
            _effects.send(FileInfoEffect.CopyToClipboard(copyText))
            _effects.send(FileInfoEffect.ShowMessage(R.string.fileinfo_copied))
        }
    }

    fun share() {
        val info = _uiState.value.info ?: return
        val target = FileTarget(
            mediaId = info.mediaId,
            uri = info.sourceUri,
            displayName = info.displayName,
            mimeType = "video/*",
            sourceType = info.sourceType,
            folderName = info.folderName,
        )
        viewModelScope.launch {
            when (val res = fileOperations.buildShareIntent(listOf(target))) {
                is AppResult.Success -> _effects.send(FileInfoEffect.LaunchShare(res.data))
                is AppResult.Failure -> _effects.send(FileInfoEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    fun openRenameDialog() {
        _uiState.update { it.copy(showRenameDialog = true) }
    }

    fun dismissRenameDialog() {
        _uiState.update { it.copy(showRenameDialog = false) }
    }

    fun confirmRename(newBaseName: String) {
        val info = _uiState.value.info ?: return
        _uiState.update { it.copy(showRenameDialog = false) }
        viewModelScope.launch {
            val target = FileTarget(
                mediaId = info.mediaId,
                uri = info.sourceUri,
                displayName = info.displayName,
                mimeType = "video/*",
                sourceType = info.sourceType,
                folderName = info.folderName,
            )
            when (val result = fileOperations.renameFile(target, newBaseName)) {
                FileOpResult.Success -> reload()
                is FileOpResult.NeedsPermission -> {
                    _uiState.update { it.copy(pendingRename = result.pendingRename) }
                    _effects.send(FileInfoEffect.LaunchIntentSender(result.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(FileInfoEffect.ShowMessage(R.string.dialog_rename_failed))
            }
        }
    }

    fun openDeleteDialog() {
        _uiState.update { it.copy(showDeleteDialog = true) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(showDeleteDialog = false) }
    }

    fun confirmDelete() {
        val info = _uiState.value.info ?: return
        _uiState.update { it.copy(showDeleteDialog = false) }
        viewModelScope.launch {
            val target = FileTarget(
                mediaId = info.mediaId,
                uri = info.sourceUri,
                displayName = info.displayName,
                mimeType = "video/*",
                sourceType = info.sourceType,
                folderName = info.folderName,
            )
            when (val result = fileOperations.deleteFiles(listOf(target))) {
                FileOpResult.Success -> _effects.send(FileInfoEffect.DeletedAndClose)
                is FileOpResult.NeedsPermission -> {
                    _uiState.update { it.copy(pendingDeleteIds = result.pendingDeleteIds) }
                    _effects.send(FileInfoEffect.LaunchIntentSender(result.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(FileInfoEffect.ShowMessage(result.error.messageRes))
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        val state = _uiState.value
        val pendingRename = state.pendingRename
        val pendingDelete = state.pendingDeleteIds
        _uiState.update { it.copy(pendingRename = null, pendingDeleteIds = emptyList()) }
        if (!granted) return

        viewModelScope.launch {
            if (pendingRename != null) {
                when (fileOperations.finalizeMediaStoreRename(pendingRename)) {
                    FileOpResult.Success -> reload()
                    is FileOpResult.Failure -> _effects.send(FileInfoEffect.ShowMessage(R.string.dialog_rename_failed))
                    is FileOpResult.NeedsPermission -> Unit
                }
            } else if (pendingDelete.isNotEmpty()) {
                fileOperations.cleanupDeletedMediaIds(pendingDelete)
                _effects.send(FileInfoEffect.DeletedAndClose)
            }
        }
    }

    private fun reload() {
        val args = lastArgs ?: return
        load(
            mediaId = args.mediaId,
            fallbackUri = args.fallbackUri,
            fallbackTitle = args.fallbackTitle,
            fallbackMime = args.fallbackMime,
            liveAudioTracks = args.liveAudioTracks,
            liveSubtitleTracks = args.liveSubtitleTracks,
            liveChapterCount = args.liveChapterCount,
        )
    }

    private data class LoadArgs(
        val mediaId: String,
        val fallbackUri: String?,
        val fallbackTitle: String?,
        val fallbackMime: String?,
        val liveAudioTracks: List<String>,
        val liveSubtitleTracks: List<String>,
        val liveChapterCount: Int?,
    )
}
