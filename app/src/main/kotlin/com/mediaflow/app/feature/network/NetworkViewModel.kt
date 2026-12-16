package com.mediaflow.app.feature.network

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

data class NetworkUiState(
    val hasSources: Boolean = false,
)

sealed interface NetworkEvent {
    data object AddShareClicked : NetworkEvent
    data object AddLinkClicked : NetworkEvent
}

sealed interface NetworkEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : NetworkEffect
}

/**
 * Coordinates S09 Network tab state and share/link actions.
 */
@HiltViewModel
class NetworkViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(NetworkUiState())
    val uiState: StateFlow<NetworkUiState> = _uiState.asStateFlow()

    private val _effects = Channel<NetworkEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: NetworkEvent) {
        viewModelScope.launch {
            when (event) {
                NetworkEvent.AddShareClicked,
                NetworkEvent.AddLinkClicked,
                -> _effects.send(NetworkEffect.ShowMessage(R.string.coming_soon_m6))
            }
        }
    }
}
