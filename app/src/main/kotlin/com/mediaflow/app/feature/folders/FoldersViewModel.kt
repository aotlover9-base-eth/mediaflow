package com.mediaflow.app.feature.folders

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

data class FoldersUiState(
    val hasFolders: Boolean = false,
)

sealed interface FoldersEvent {
    data object AddFolderClicked : FoldersEvent
}

sealed interface FoldersEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : FoldersEffect
}

/**
 * Coordinates S06 Folders tab state and SAF folder actions.
 */
@HiltViewModel
class FoldersViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(FoldersUiState())
    val uiState: StateFlow<FoldersUiState> = _uiState.asStateFlow()

    private val _effects = Channel<FoldersEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: FoldersEvent) {
        viewModelScope.launch {
            when (event) {
                FoldersEvent.AddFolderClicked -> _effects.send(FoldersEffect.ShowMessage(R.string.coming_soon_m4))
            }
        }
    }
}
