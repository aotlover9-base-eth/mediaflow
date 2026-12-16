package com.mediaflow.app.feature.videos

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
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
    val isLoading: Boolean = false,
    val isGridView: Boolean = true,
    val searchQuery: String = "",
    val selectedFilter: VideoFilter = VideoFilter.ALL,
)

sealed interface VideosEvent {
    data class SearchChanged(val query: String) : VideosEvent
    data class FilterSelected(val filter: VideoFilter) : VideosEvent
    data object ToggleLayoutClicked : VideosEvent
    data object SortClicked : VideosEvent
    data object SettingsClicked : VideosEvent
    data object ScanAgainClicked : VideosEvent
    data object AddFolderClicked : VideosEvent
}

sealed interface VideosEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : VideosEffect
}

/**
 * Holds S05 Videos screen state (layout toggle, filter chip selection, and search query).
 */
@HiltViewModel
class VideosViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(VideosUiState())
    val uiState: StateFlow<VideosUiState> = _uiState.asStateFlow()

    private val _effects = Channel<VideosEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: VideosEvent) {
        when (event) {
            is VideosEvent.SearchChanged -> _uiState.update { it.copy(searchQuery = event.query) }
            is VideosEvent.FilterSelected -> _uiState.update { it.copy(selectedFilter = event.filter) }
            VideosEvent.ToggleLayoutClicked -> _uiState.update { it.copy(isGridView = !it.isGridView) }
            VideosEvent.SortClicked -> emitMessage(R.string.coming_soon_m1)
            VideosEvent.SettingsClicked -> emitMessage(R.string.coming_soon_m8)
            VideosEvent.ScanAgainClicked -> emitMessage(R.string.coming_soon_m1)
            VideosEvent.AddFolderClicked -> emitMessage(R.string.coming_soon_m4)
        }
    }

    private fun emitMessage(@StringRes messageRes: Int) {
        viewModelScope.launch {
            _effects.send(VideosEffect.ShowMessage(messageRes))
        }
    }
}
