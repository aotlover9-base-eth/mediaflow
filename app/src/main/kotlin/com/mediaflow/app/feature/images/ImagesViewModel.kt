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

enum class ImageCategoryKind {
    ALL,
    RECENT,
    CAMERA,
    SCREENSHOTS,
    DOWNLOADS,
    ANIMATED,
}

sealed interface ImageCollectionTarget {
    val title: String

    data class SmartCategory(
        val kind: ImageCategoryKind,
        override val title: String,
    ) : ImageCollectionTarget

    data class FolderAlbum(
        val folderName: String,
        override val title: String = folderName,
    ) : ImageCollectionTarget
}

data class ImageCategoryCard(
    val kind: ImageCategoryKind,
    val title: String,
    val count: Int,
    val coverItem: ImageLibraryItem?,
)

data class ImageAlbumCard(
    val folderName: String,
    val count: Int,
    val coverItem: ImageLibraryItem,
)

data class ImagesUiState(
    val isScanning: Boolean = false,
    val searchQuery: String = "",
    val sortOption: ImageSortOption = ImageSortOption.DATE_ADDED,
    val grouping: ImageGrouping = ImageGrouping.MONTH,
    val sortMenuExpanded: Boolean = false,
    val permissionState: MediaPermissionState = MediaPermissionState.GRANTED,
    val selectedCollection: ImageCollectionTarget? = null,
    val categories: List<ImageCategoryCard> = emptyList(),
    val albums: List<ImageAlbumCard> = emptyList(),
    val groups: List<ImageGroup> = emptyList(),
    val totalCount: Int = 0,
    val activeItemCount: Int = 0,
) {
    val hasImages: Boolean
        get() = totalCount > 0 || groups.isNotEmpty()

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
    data class CategoryClicked(val category: ImageCategoryCard) : ImagesEvent
    data class AlbumClicked(val album: ImageAlbumCard) : ImagesEvent
    data object CloseCollection : ImagesEvent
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
    private val _grouping = MutableStateFlow(ImageGrouping.MONTH)
    private val _sortMenuExpanded = MutableStateFlow(false)
    private val _selectedCollection = MutableStateFlow<ImageCollectionTarget?>(null)
    private val _permissionState = MutableStateFlow(PermissionHelper.evaluateMediaPermission(appContext))

    private val _effects = Channel<ImagesEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<ImagesUiState> = combine(
        imageRepository.observeImages(),
        _isScanning,
        _searchQuery,
        _sortOption,
        _grouping,
        _selectedCollection,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val items = values[0] as List<ImageLibraryItem>
        val scanning = values[1] as Boolean
        val query = values[2] as String
        val sort = values[3] as ImageSortOption
        val grouping = values[4] as ImageGrouping
        val selected = values[5] as ImageCollectionTarget?

        val categories = buildSmartCategories(items)
        val albums = buildAlbums(items, sort)

        val scopedItems = when (selected) {
            null -> items
            is ImageCollectionTarget.SmartCategory -> filterSmartCategory(items, selected.kind)
            is ImageCollectionTarget.FolderAlbum -> items.filter { it.folderName == selected.folderName }
        }

        val effectiveGrouping = when (selected) {
            is ImageCollectionTarget.FolderAlbum -> if (query.isBlank()) ImageGrouping.MONTH else grouping
            else -> grouping
        }

        val grouped = ImageRepository.groupAndSort(
            items = scopedItems,
            query = query,
            sort = sort,
            grouping = effectiveGrouping,
            todayLabel = appContext.getString(R.string.images_today),
            yesterdayLabel = appContext.getString(R.string.images_yesterday),
        )
        ImagesUiState(
            isScanning = scanning,
            searchQuery = query,
            sortOption = sort,
            grouping = grouping,
            selectedCollection = selected,
            categories = categories,
            albums = albums,
            groups = grouped,
            totalCount = items.size,
            activeItemCount = grouped.sumOf { it.items.size },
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
            is ImagesEvent.CategoryClicked -> {
                _selectedCollection.value = ImageCollectionTarget.SmartCategory(
                    kind = event.category.kind,
                    title = event.category.title,
                )
            }
            is ImagesEvent.AlbumClicked -> {
                _selectedCollection.value = ImageCollectionTarget.FolderAlbum(
                    folderName = event.album.folderName,
                )
            }
            ImagesEvent.CloseCollection -> {
                _selectedCollection.value = null
                _searchQuery.value = ""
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

    private fun buildSmartCategories(items: List<ImageLibraryItem>): List<ImageCategoryCard> {
        if (items.isEmpty()) return emptyList()
        val sortedNewest = items.sortedByDescending { it.dateAddedMs }
        val result = ArrayList<ImageCategoryCard>(6)

        result.add(
            ImageCategoryCard(
                kind = ImageCategoryKind.ALL,
                title = appContext.getString(R.string.images_category_all),
                count = sortedNewest.size,
                coverItem = sortedNewest.firstOrNull(),
            ),
        )

        val recent = filterSmartCategory(sortedNewest, ImageCategoryKind.RECENT)
        if (recent.isNotEmpty()) {
            result.add(
                ImageCategoryCard(
                    kind = ImageCategoryKind.RECENT,
                    title = appContext.getString(R.string.images_category_recent),
                    count = recent.size,
                    coverItem = recent.first(),
                ),
            )
        }

        val camera = filterSmartCategory(sortedNewest, ImageCategoryKind.CAMERA)
        if (camera.isNotEmpty()) {
            result.add(
                ImageCategoryCard(
                    kind = ImageCategoryKind.CAMERA,
                    title = appContext.getString(R.string.images_category_camera),
                    count = camera.size,
                    coverItem = camera.first(),
                ),
            )
        }

        val screenshots = filterSmartCategory(sortedNewest, ImageCategoryKind.SCREENSHOTS)
        if (screenshots.isNotEmpty()) {
            result.add(
                ImageCategoryCard(
                    kind = ImageCategoryKind.SCREENSHOTS,
                    title = appContext.getString(R.string.images_category_screenshots),
                    count = screenshots.size,
                    coverItem = screenshots.first(),
                ),
            )
        }

        val downloads = filterSmartCategory(sortedNewest, ImageCategoryKind.DOWNLOADS)
        if (downloads.isNotEmpty()) {
            result.add(
                ImageCategoryCard(
                    kind = ImageCategoryKind.DOWNLOADS,
                    title = appContext.getString(R.string.images_category_downloads),
                    count = downloads.size,
                    coverItem = downloads.first(),
                ),
            )
        }

        val animated = filterSmartCategory(sortedNewest, ImageCategoryKind.ANIMATED)
        if (animated.isNotEmpty()) {
            result.add(
                ImageCategoryCard(
                    kind = ImageCategoryKind.ANIMATED,
                    title = appContext.getString(R.string.images_category_animated),
                    count = animated.size,
                    coverItem = animated.first(),
                ),
            )
        }
        return result
    }

    private fun filterSmartCategory(
        items: List<ImageLibraryItem>,
        kind: ImageCategoryKind,
    ): List<ImageLibraryItem> = when (kind) {
        ImageCategoryKind.ALL -> items
        ImageCategoryKind.RECENT -> {
            val cutoffMs = System.currentTimeMillis() - SEVEN_DAYS_MS
            items.filter { maxOf(it.dateAddedMs, it.dateModifiedMs) >= cutoffMs }
        }
        ImageCategoryKind.CAMERA -> items.filter {
            val f = it.folderName.lowercase()
            f == "camera" || f == "dcim"
        }
        ImageCategoryKind.SCREENSHOTS -> items.filter {
            it.folderName.contains("screenshot", ignoreCase = true)
        }
        ImageCategoryKind.DOWNLOADS -> items.filter {
            it.folderName.contains("download", ignoreCase = true)
        }
        ImageCategoryKind.ANIMATED -> items.filter {
            it.mimeType.equals("image/gif", ignoreCase = true) ||
                it.displayName.endsWith(".gif", ignoreCase = true)
        }
    }

    private fun buildAlbums(
        items: List<ImageLibraryItem>,
        sort: ImageSortOption,
    ): List<ImageAlbumCard> {
        val grouped = items.groupBy { it.folderName }
        val cards = grouped.entries.mapNotNull { (folder, list) ->
            val cover = list.maxByOrNull { maxOf(it.dateAddedMs, it.dateModifiedMs) } ?: return@mapNotNull null
            ImageAlbumCard(
                folderName = folder,
                count = list.size,
                coverItem = cover,
            )
        }
        return when (sort) {
            ImageSortOption.NAME -> cards.sortedBy { it.folderName.lowercase() }
            ImageSortOption.SIZE -> cards.sortedByDescending { it.count }
            ImageSortOption.DATE_ADDED -> cards.sortedByDescending { it.coverItem.dateAddedMs }
            ImageSortOption.DATE_MODIFIED -> cards.sortedByDescending { it.coverItem.dateModifiedMs }
        }
    }

    companion object {
        private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
