package com.mediaflow.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.data.prefs.PlayerStyle
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val currentPage: Int = 0,
    val mediaAccessGranted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorSource: ColorSource = ColorSource.BOTH,
    val brandPalette: BrandPalette = BrandPalette.SUNRISE,
    val playerStyle: PlayerStyle = PlayerStyle.IMMERSIVE,
)

sealed interface OnboardingEvent {
    data class GoToPage(val page: Int) : OnboardingEvent
    data object NextClicked : OnboardingEvent
    data object BackClicked : OnboardingEvent
    data object SkipClicked : OnboardingEvent
    data object AllowAccessClicked : OnboardingEvent
    data object ContinueWithoutAccessClicked : OnboardingEvent
    data class MediaPermissionResult(val granted: Boolean) : OnboardingEvent
    data class SelectThemeMode(val mode: ThemeMode) : OnboardingEvent
    data class SelectColorSource(val source: ColorSource) : OnboardingEvent
    data class SelectPalette(val palette: BrandPalette) : OnboardingEvent
    data class SelectPlayerStyle(val style: PlayerStyle) : OnboardingEvent
}

sealed interface OnboardingEffect {
    data object RequestMediaPermission : OnboardingEffect
    data object Completed : OnboardingEffect
}

/**
 * Coordinates S02 Onboarding pages, permission request trigger, and immediate Look persistence.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val currentPage = MutableStateFlow(0)
    private val mediaGranted = MutableStateFlow(false)

    val uiState: StateFlow<OnboardingUiState> = combine(
        currentPage,
        mediaGranted,
        settingsStore.settings,
    ) { page, granted, settings ->
        OnboardingUiState(
            currentPage = page,
            mediaAccessGranted = granted,
            themeMode = settings.themeMode,
            colorSource = settings.colorSource,
            brandPalette = settings.brandPalette,
            playerStyle = settings.playerStyle,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = OnboardingUiState(),
    )

    private val _effects = Channel<OnboardingEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onEvent(event: OnboardingEvent) {
        when (event) {
            is OnboardingEvent.GoToPage -> currentPage.value = event.page.coerceIn(0, LAST_PAGE)
            OnboardingEvent.NextClicked -> {
                if (currentPage.value < LAST_PAGE) {
                    currentPage.update { it + 1 }
                } else {
                    completeOnboarding()
                }
            }
            OnboardingEvent.BackClicked -> currentPage.update { (it - 1).coerceAtLeast(0) }
            OnboardingEvent.SkipClicked -> completeOnboarding()
            OnboardingEvent.AllowAccessClicked -> viewModelScope.launch {
                _effects.send(OnboardingEffect.RequestMediaPermission)
            }
            OnboardingEvent.ContinueWithoutAccessClicked -> currentPage.value = LAST_PAGE
            is OnboardingEvent.MediaPermissionResult -> {
                mediaGranted.value = event.granted
                if (event.granted) {
                    currentPage.value = LAST_PAGE
                }
            }
            is OnboardingEvent.SelectThemeMode -> viewModelScope.launch {
                settingsStore.update { it[SettingKeys.THEME_MODE] = event.mode.name.lowercase() }
            }
            is OnboardingEvent.SelectColorSource -> viewModelScope.launch {
                settingsStore.update { it[SettingKeys.COLOR_SOURCE] = event.source.name.lowercase() }
            }
            is OnboardingEvent.SelectPalette -> viewModelScope.launch {
                settingsStore.update { it[SettingKeys.BRAND_PALETTE] = event.palette.name.lowercase() }
            }
            is OnboardingEvent.SelectPlayerStyle -> viewModelScope.launch {
                val raw = if (event.style == PlayerStyle.MINI_PLAYER) "mini_player" else "immersive"
                settingsStore.update { it[SettingKeys.PLAYER_STYLE] = raw }
            }
        }
    }

    private fun completeOnboarding() {
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.ONBOARDING_DONE] = true }
            _effects.send(OnboardingEffect.Completed)
        }
    }

    companion object {
        const val PAGE_COUNT = 3
        const val LAST_PAGE = PAGE_COUNT - 1
    }
}
