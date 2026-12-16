package com.mediaflow.app.feature.images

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

data class ImagesUiState(
    val searchQuery: String = "",
    val hasImages: Boolean = false,
)

sealed interface ImagesEvent {
    data class SearchChanged(val query: String) : ImagesEvent
    data object SlideshowClicked : ImagesEvent
    data object SortClicked : ImagesEvent
    data object ScanAgainClicked : ImagesEvent
    data object AddFolderClicked : ImagesEvent
}

sealed interface ImagesEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : ImagesEffect
}

/**
 * Coordinates S07 Images tab state and user actions.
 */
@HiltViewModel
class ImagesViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(ImagesUiState())
    val uiState: StateFlow<ImagesUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ImagesEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: ImagesEvent) {
        when (event) {
            is ImagesEvent.SearchChanged -> _uiState.update { it.copy(searchQuery = event.query) }
            ImagesEvent.SlideshowClicked -> emitMessage(R.string.coming_soon_m5)
            ImagesEvent.SortClicked -> emitMessage(R.string.coming_soon_m5)
            ImagesEvent.ScanAgainClicked -> emitMessage(R.string.coming_soon_m5)
            ImagesEvent.AddFolderClicked -> emitMessage(R.string.coming_soon_m4)
        }
    }

    private fun emitMessage(@StringRes messageRes: Int) {
        viewModelScope.launch {
            _effects.send(ImagesEffect.ShowMessage(messageRes))
        }
    }
}
