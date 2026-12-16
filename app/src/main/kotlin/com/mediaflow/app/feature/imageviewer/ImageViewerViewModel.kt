package com.mediaflow.app.feature.imageviewer

import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.files.FileOpResult
import com.mediaflow.app.data.files.FileOperations
import com.mediaflow.app.data.files.FileTarget
import com.mediaflow.app.data.library.ImageLibraryItem
import com.mediaflow.app.data.library.ImageRepository
import com.mediaflow.app.data.library.LoadedImage
import com.mediaflow.app.data.library.MediaStoreScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SlideshowTransition(@StringRes val labelRes: Int) {
    FADE(R.string.slideshow_transition_fade),
    SLIDE(R.string.slideshow_transition_slide),
    NONE(R.string.slideshow_transition_none),
}

data class SlideshowConfig(
    val intervalSeconds: Int = 3,
    val transition: SlideshowTransition = SlideshowTransition.FADE,
    val shuffle: Boolean = false,
)

data class ViewerImageEntry(
    val id: String,
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedMs: Long,
)

data class ImageViewerUiState(
    val images: List<ViewerImageEntry> = emptyList(),
    val currentIndex: Int = 0,
    val isDecoding: Boolean = false,
    val loadedImage: LoadedImage? = null,
    val decodeErrorRes: Int? = null,
    val rotationDegrees: Int = 0,
    val barsVisible: Boolean = true,
    val showDetailsCard: Boolean = false,
    val showMoreMenu: Boolean = false,
    val showSlideshowSheet: Boolean = false,
    val showSaveRotationDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val slideshowConfig: SlideshowConfig = SlideshowConfig(),
    val isSlideshowRunning: Boolean = false,
    val pendingDeleteIds: List<String> = emptyList(),
    val pendingRotationSave: Boolean = false,
) {
    val currentImage: ViewerImageEntry?
        get() = images.getOrNull(currentIndex)
}

sealed interface ImageViewerEffect {
    data object CloseViewer : ImageViewerEffect
    data class LaunchShare(val intent: Intent) : ImageViewerEffect
    data class LaunchIntentSender(val intentSender: IntentSender) : ImageViewerEffect
    data class ShowMessage(@StringRes val messageRes: Int) : ImageViewerEffect
}

/**
 * Coordinates S08 Image Viewer state: paging, ImageDecoder static/animated decoding, 90° rotation
 * + JPEG/PNG re-encode confirmation, slideshow, details, share, and delete.
 */
@HiltViewModel
class ImageViewerViewModel @Inject constructor(
    private val imageRepository: ImageRepository,
    private val fileOperations: FileOperations,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImageViewerUiState())
    val uiState: StateFlow<ImageViewerUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ImageViewerEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var initializedKey: String? = null

    fun initialize(
        startIdOrUri: String,
        orderedIdsOrUris: List<String>,
        startSlideshow: Boolean = false,
    ) {
        val key = "$startIdOrUri|${orderedIdsOrUris.size}|$startSlideshow"
        if (initializedKey == key) return
        initializedKey = key

        viewModelScope.launch {
            val allDbImages = imageRepository.observeImages().first()
            val byId = allDbImages.associateBy { it.id }
            val byUri = allDbImages.associateBy { it.sourceUri }

            val entries = if (orderedIdsOrUris.isNotEmpty()) {
                orderedIdsOrUris.map { token ->
                    val match = byId[token] ?: byUri[token]
                    match?.toEntry() ?: ViewerImageEntry(
                        id = MediaStoreScanner.sha256(token),
                        uri = token,
                        displayName = Uri.parse(token).lastPathSegment?.substringAfterLast('/') ?: "Image",
                        mimeType = guessMimeFromName(token),
                        sizeBytes = 0L,
                        width = 0,
                        height = 0,
                        dateAddedMs = System.currentTimeMillis(),
                    )
                }
            } else {
                val single = byId[startIdOrUri] ?: byUri[startIdOrUri]
                if (single != null) {
                    listOf(single.toEntry())
                } else {
                    listOf(
                        ViewerImageEntry(
                            id = MediaStoreScanner.sha256(startIdOrUri),
                            uri = startIdOrUri,
                            displayName = Uri.parse(startIdOrUri).lastPathSegment?.substringAfterLast('/') ?: "Image",
                            mimeType = guessMimeFromName(startIdOrUri),
                            sizeBytes = 0L,
                            width = 0,
                            height = 0,
                            dateAddedMs = System.currentTimeMillis(),
                        ),
                    )
                }
            }

            val startIdx = entries.indexOfFirst { it.id == startIdOrUri || it.uri == startIdOrUri }
                .coerceAtLeast(0)

            _uiState.update {
                it.copy(
                    images = entries,
                    currentIndex = startIdx,
                    rotationDegrees = 0,
                    isSlideshowRunning = startSlideshow && entries.isNotEmpty(),
                    barsVisible = !startSlideshow,
                )
            }
            loadCurrentImage()
        }
    }

    fun selectIndex(index: Int) {
        val images = _uiState.value.images
        if (index !in images.indices || index == _uiState.value.currentIndex) return
        _uiState.update {
            it.copy(
                currentIndex = index,
                rotationDegrees = 0,
                loadedImage = null,
                decodeErrorRes = null,
                showDetailsCard = false,
            )
        }
        loadCurrentImage()
    }

    fun retryLoad() {
        loadCurrentImage()
    }

    fun toggleBars() {
        if (_uiState.value.isSlideshowRunning) return
        _uiState.update { it.copy(barsVisible = !it.barsVisible) }
    }

    fun hideBars() {
        _uiState.update { it.copy(barsVisible = false, showMoreMenu = false) }
    }

    fun showBars() {
        if (_uiState.value.isSlideshowRunning) return
        _uiState.update { it.copy(barsVisible = true) }
    }

    fun rotate90() {
        _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
    }

    fun setMoreMenuExpanded(expanded: Boolean) {
        _uiState.update { it.copy(showMoreMenu = expanded) }
    }

    fun toggleDetailsCard() {
        _uiState.update { it.copy(showDetailsCard = !it.showDetailsCard, showMoreMenu = false) }
    }

    fun openSlideshowSheet() {
        _uiState.update { it.copy(showSlideshowSheet = true, showMoreMenu = false) }
    }

    fun dismissSlideshowSheet() {
        _uiState.update { it.copy(showSlideshowSheet = false) }
    }

    fun updateSlideshowConfig(config: SlideshowConfig) {
        _uiState.update { it.copy(slideshowConfig = config) }
    }

    fun startSlideshow() {
        _uiState.update {
            it.copy(
                showSlideshowSheet = false,
                isSlideshowRunning = true,
                barsVisible = false,
                showDetailsCard = false,
            )
        }
    }

    fun stopSlideshow() {
        _uiState.update { it.copy(isSlideshowRunning = false, barsVisible = true) }
    }

    fun advanceSlideshow(): Int {
        val state = _uiState.value
        if (state.images.size <= 1) return state.currentIndex
        val next = if (state.slideshowConfig.shuffle) {
            val candidates = state.images.indices.filter { it != state.currentIndex }
            candidates.random()
        } else {
            (state.currentIndex + 1) % state.images.size
        }
        selectIndex(next)
        return next
    }

    fun requestSaveRotation() {
        val entry = _uiState.value.currentImage ?: return
        _uiState.update { it.copy(showMoreMenu = false) }
        if (!ImageRepository.canSaveRotation(entry.mimeType)) {
            emitMessage(R.string.viewer_save_rotation_unsupported)
            return
        }
        if (_uiState.value.rotationDegrees % 360 == 0) {
            emitMessage(R.string.viewer_save_rotation_saved)
            return
        }
        _uiState.update { it.copy(showSaveRotationDialog = true) }
    }

    fun dismissSaveRotationDialog() {
        _uiState.update { it.copy(showSaveRotationDialog = false) }
    }

    fun confirmSaveRotation() {
        val state = _uiState.value
        val entry = state.currentImage ?: return
        val degrees = state.rotationDegrees
        _uiState.update { it.copy(showSaveRotationDialog = false) }
        performSaveRotation(entry, degrees)
    }

    fun shareCurrent() {
        val entry = _uiState.value.currentImage ?: return
        val target = FileTarget(
            mediaId = entry.id,
            uri = entry.uri,
            displayName = entry.displayName,
            mimeType = entry.mimeType,
        )
        viewModelScope.launch {
            when (val res = fileOperations.buildShareIntent(listOf(target))) {
                is AppResult.Success -> _effects.send(ImageViewerEffect.LaunchShare(res.data))
                is AppResult.Failure -> _effects.send(ImageViewerEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    fun requestDeleteCurrent() {
        _uiState.update { it.copy(showDeleteDialog = true) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(showDeleteDialog = false) }
    }

    fun confirmDeleteCurrent() {
        val entry = _uiState.value.currentImage ?: return
        _uiState.update { it.copy(showDeleteDialog = false) }
        viewModelScope.launch {
            val target = FileTarget(
                mediaId = entry.id,
                uri = entry.uri,
                displayName = entry.displayName,
                mimeType = entry.mimeType,
            )
            when (val res = fileOperations.deleteFiles(listOf(target))) {
                FileOpResult.Success -> removeDeletedFromList(listOf(entry.id))
                is FileOpResult.NeedsPermission -> {
                    _uiState.update { it.copy(pendingDeleteIds = res.pendingDeleteIds) }
                    _effects.send(ImageViewerEffect.LaunchIntentSender(res.intentSender))
                }
                is FileOpResult.Failure -> _effects.send(ImageViewerEffect.ShowMessage(res.error.messageRes))
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        val state = _uiState.value
        val pendingDelete = state.pendingDeleteIds
        val pendingRotation = state.pendingRotationSave
        _uiState.update { it.copy(pendingDeleteIds = emptyList(), pendingRotationSave = false) }
        if (!granted) return

        viewModelScope.launch {
            if (pendingDelete.isNotEmpty()) {
                fileOperations.cleanupDeletedMediaIds(pendingDelete)
                removeDeletedFromList(pendingDelete)
            } else if (pendingRotation) {
                val entry = _uiState.value.currentImage ?: return@launch
                performSaveRotation(entry, _uiState.value.rotationDegrees)
            }
        }
    }

    private fun performSaveRotation(entry: ViewerImageEntry, degrees: Int) {
        viewModelScope.launch {
            when (val res = imageRepository.saveRotation(entry.id, entry.uri, entry.mimeType, degrees)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(rotationDegrees = 0) }
                    loadCurrentImage()
                    _effects.send(ImageViewerEffect.ShowMessage(R.string.viewer_save_rotation_saved))
                }
                is AppResult.Failure -> {
                    val writeIntent = if (res.error is AppError.AccessDenied) {
                        fileOperations.createMediaStoreWriteIntent(entry.uri)
                    } else {
                        null
                    }
                    if (writeIntent != null) {
                        _uiState.update { it.copy(pendingRotationSave = true) }
                        _effects.send(ImageViewerEffect.LaunchIntentSender(writeIntent))
                    } else {
                        _effects.send(ImageViewerEffect.ShowMessage(res.error.messageRes))
                    }
                }
            }
        }
    }

    private fun removeDeletedFromList(deletedIds: List<String>) {
        val current = _uiState.value
        val remaining = current.images.filter { it.id !in deletedIds }
        if (remaining.isEmpty()) {
            viewModelScope.launch { _effects.send(ImageViewerEffect.CloseViewer) }
            return
        }
        val nextIndex = current.currentIndex.coerceAtMost(remaining.lastIndex)
        _uiState.update {
            it.copy(
                images = remaining,
                currentIndex = nextIndex,
                rotationDegrees = 0,
                loadedImage = null,
            )
        }
        loadCurrentImage()
    }

    private fun loadCurrentImage() {
        val entry = _uiState.value.currentImage ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isDecoding = true, decodeErrorRes = null) }
            when (val res = imageRepository.loadImageForViewer(entry.uri, entry.mimeType)) {
                is AppResult.Success -> {
                    val loaded = res.data
                    val (w, h) = when (loaded) {
                        is LoadedImage.Static -> loaded.originalWidth to loaded.originalHeight
                        is LoadedImage.Animated -> loaded.width to loaded.height
                    }
                    _uiState.update { state ->
                        val updatedList = state.images.mapIndexed { idx, item ->
                            if (idx == state.currentIndex && (item.width == 0 || item.height == 0)) {
                                item.copy(width = w, height = h)
                            } else {
                                item
                            }
                        }
                        state.copy(
                            images = updatedList,
                            isDecoding = false,
                            loadedImage = loaded,
                            decodeErrorRes = null,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isDecoding = false,
                            loadedImage = null,
                            decodeErrorRes = R.string.viewer_decode_error,
                        )
                    }
                }
            }
        }
    }

    private fun emitMessage(@StringRes messageRes: Int) {
        viewModelScope.launch { _effects.send(ImageViewerEffect.ShowMessage(messageRes)) }
    }

    private fun ImageLibraryItem.toEntry(): ViewerImageEntry = ViewerImageEntry(
        id = id,
        uri = sourceUri,
        displayName = displayName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        dateAddedMs = dateAddedMs,
    )

    private fun guessMimeFromName(uriOrName: String): String {
        val ext = uriOrName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heic"
            else -> "image/jpeg"
        }
    }
}
