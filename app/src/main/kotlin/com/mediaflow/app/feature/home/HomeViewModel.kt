package com.mediaflow.app.feature.home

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
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val hasMedia: Boolean = false,
)

sealed interface HomeEvent {
    data object SearchClicked : HomeEvent
    data object SettingsClicked : HomeEvent
    data object ScanAgainClicked : HomeEvent
    data object AddFolderClicked : HomeEvent
}

sealed interface HomeEffect {
    data object NavigateToVideosSearch : HomeEffect
    data class ShowMessage(@StringRes val messageRes: Int) : HomeEffect
}

/**
 * Coordinates S04 Home UI state and navigation/action effects.
 * In M0, displays the empty library state until the M1 MediaStore scanner is added.
 */
@HiltViewModel
class HomeViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: HomeEvent) {
        viewModelScope.launch {
            when (event) {
                HomeEvent.SearchClicked -> _effects.send(HomeEffect.NavigateToVideosSearch)
                HomeEvent.SettingsClicked -> _effects.send(HomeEffect.ShowMessage(R.string.coming_soon_m8))
                HomeEvent.ScanAgainClicked -> _effects.send(HomeEffect.ShowMessage(R.string.coming_soon_m1))
                HomeEvent.AddFolderClicked -> _effects.send(HomeEffect.ShowMessage(R.string.coming_soon_m4))
            }
        }
    }
}
