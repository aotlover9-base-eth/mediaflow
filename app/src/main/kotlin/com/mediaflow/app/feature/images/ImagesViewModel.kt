package com.mediaflow.app.feature.images

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.library.ImageGroup
import com.mediaflow.app.data.library.ImageGrouping
import com.mediaflow.app.data.library.ImageLibraryItem
import com.mediaflow.app.data.library.ImageRepository
import com.mediaflow.app.data.library.ImageSortOption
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

data class ImagesUiState(
    val isScanning: Boolean = false,
    val searchQuery: String = "",
    val sortOption: ImageSortOption = ImageSortOption.DATE_ADDED,
    val grouping: ImageGrouping = ImageGrouping.FOLDER,
    val sortMenuExpanded: Boolean = false,
    val permissionState: MediaPermissionState = MediaPermissionState.GRANTED,
    val groups: List<ImageGroup> = emptyList(),
    val totalCount: Int = 0,
) {
    val hasImages: Boolean
        get() = groups.isNotEmpty()

    val flatOrderedIds: List<String>
        get() = groups.flatMap { group -> group.items.map { it.id } }
}

sealed interface ImagesEvent {
    data class SearchChanged(val query: String) : ImagesEvent
    data object ClearSearchClicked : ImagesEvent
    data object SlideshowClicked : ImagesEvent
    data class SortMenuExpandedChanged(val expanded: Boolean) : ImagesEvent
    data class SortSelected(val sort: ImageSortOption) : ImagesEvent
    data class GroupingSelected(val grouping: ImageGrouping) : ImagesEvent
    data object ScanAgainClicked : ImagesEvent
    data object AddFolderClicked : ImagesEvent
    data class ImageClicked(val item: ImageLibraryItem) : ImagesEvent
}

sealed interface ImagesEffect {
    data class OpenViewer(
        val imageId: String,
        val orderedIds: List<String>,
        val startSlideshow: Boolean,
    ) : ImagesEffect

    data object NavigateToFolders : ImagesEffect
    data class ShowMessage(@StringRes val messageRes: Int) : ImagesEffect
}

/**
 * Coordinates S07 Images tab with MediaStore image scanning, folder/month grouping, sorting,
 * search, and slideshow/viewer launching.
 */
@HiltViewModel
class ImagesViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val imageRepository: ImageRepository,
) : ViewModel() {

    private val _isScanning = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val _sortOption = MutableStateFlow(ImageSortOption.DATE_ADDED)
    private val _grouping = MutableStateFlow(ImageGrouping.FOLDER)
    private val _sortMenuExpanded = MutableStateFlow(false)
    private val _permissionState = MutableStateFlow(PermissionHelper.evaluateMediaPermission(appContext))

    private val _effects = Channel<ImagesEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<ImagesUiState> = combine(
        imageRepository.observeImages(),
        _isScanning,
        _searchQuery,
        _sortOption,
        _grouping,
    ) { items, scanning, query, sort, grouping ->
        val grouped = ImageRepository.groupAndSort(
            items = items,
            query = query,
            sort = sort,
            grouping = grouping,
            todayLabel = appContext.getString(R.string.images_today),
            yesterdayLabel = appContext.getString(R.string.images_yesterday),
        )
        ImagesUiState(
            isScanning = scanning,
            searchQuery = query,
            sortOption = sort,
            grouping = grouping,
            groups = grouped,
            totalCount = items.size,
        )
    }.combine(_sortMenuExpanded) { state, expanded ->
        state.copy(sortMenuExpanded = expanded)
    }.combine(_permissionState) { state, perm ->
        state.copy(permissionState = perm)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ImagesUiState(),
    )

    fun refreshPermissions(activity: Activity?, hasRequestedBefore: Boolean) {
        val state = PermissionHelper.evaluateMediaPermission(appContext, activity, hasRequestedBefore)
        val prev = _permissionState.value
        _permissionState.value = state
        if (PermissionHelper.canScanVideos(state) && (prev != state || uiState.value.totalCount == 0)) {
            scanNow()
        }
    }

    fun scanNow() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            when (val res = imageRepository.scanDeviceImages()) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> _effects.send(ImagesEffect.ShowMessage(res.error.messageRes))
            }
            _isScanning.value = false
        }
    }

    suspend fun loadThumbnail(item: ImageLibraryItem): Bitmap? =
        imageRepository.loadThumbnail(item)

    fun onEvent(event: ImagesEvent) {
        when (event) {
            is ImagesEvent.SearchChanged -> _searchQuery.value = event.query
            ImagesEvent.ClearSearchClicked -> _searchQuery.value = ""
            ImagesEvent.SlideshowClicked -> {
                val ids = uiState.value.flatOrderedIds
                if (ids.isEmpty()) {
                    emitMessage(R.string.images_empty_title)
                } else {
                    viewModelScope.launch {
                        _effects.send(
                            ImagesEffect.OpenViewer(
                                imageId = ids.first(),
                                orderedIds = ids,
                                startSlideshow = true,
                            ),
                        )
                    }
                }
            }
            is ImagesEvent.SortMenuExpandedChanged -> _sortMenuExpanded.value = event.expanded
            is ImagesEvent.SortSelected -> {
                _sortOption.value = event.sort
                _sortMenuExpanded.value = false
            }
            is ImagesEvent.GroupingSelected -> {
                _grouping.value = event.grouping
                _sortMenuExpanded.value = false
            }
            ImagesEvent.ScanAgainClicked -> scanNow()
            ImagesEvent.AddFolderClicked -> viewModelScope.launch {
                _effects.send(ImagesEffect.NavigateToFolders)
            }
            is ImagesEvent.ImageClicked -> {
                val ids = uiState.value.flatOrderedIds.ifEmpty { listOf(event.item.id) }
                viewModelScope.launch {
                    _effects.send(
                        ImagesEffect.OpenViewer(
                            imageId = event.item.id,
                            orderedIds = ids,
                            startSlideshow = false,
                        ),
                    )
                }
            }
        }
    }

    private fun emitMessage(@StringRes messageRes: Int) {
        viewModelScope.launch {
            _effects.send(ImagesEffect.ShowMessage(messageRes))
        }
    }
}
