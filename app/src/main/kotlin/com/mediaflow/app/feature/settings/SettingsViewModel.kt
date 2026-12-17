package com.mediaflow.app.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.BuildConfig
import com.mediaflow.app.R
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.MotionMode
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.core.security.LockPolicy
import com.mediaflow.app.data.db.daos.BookmarkDao
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.library.ThumbnailCache
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.GestureSensitivity
import com.mediaflow.app.data.prefs.HwDecodeMode
import com.mediaflow.app.data.prefs.PlayerStyle
import com.mediaflow.app.data.prefs.ReduceMotionOption
import com.mediaflow.app.data.prefs.ResumeMode
import com.mediaflow.app.data.prefs.ScreenshotFormat
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpdateSource
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.data.prefs.VideoSortOption
import com.mediaflow.app.feature.about.copyDiagnosticsToClipboard
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class SettingsSection {
    APPEARANCE,
    PLAYER,
    GESTURES,
    LIBRARY,
    NETWORK,
    CONNECTIONS,
    SECURITY,
    DATA,
    ABOUT,
    UPDATES,
}

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
) {
    val hasConfiguredPin: Boolean
        get() = settings.pinHash.isNotBlank() && settings.pinSalt.isNotBlank()
}

sealed interface SettingsEffect {
    data class ShowMessage(val messageRes: Int) : SettingsEffect
}

/**
 * Single ViewModel backing S21 Settings overview and all ten S22 settings sections,
 * persisting every key defined in prompt.md §15 via SettingsStore.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val settingsStore: SettingsStore,
    private val historyDao: HistoryDao,
    private val bookmarkDao: BookmarkDao,
    private val thumbnailCache: ThumbnailCache,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = settingsStore.settings
        .map { SettingsUiState(settings = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsUiState(),
        )

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    // Appearance
    fun setThemeMode(mode: ThemeMode) = updatePref { it[SettingKeys.THEME_MODE] = mode.name.lowercase() }
    fun setAmoledBlack(enabled: Boolean) = updatePref { it[SettingKeys.AMOLED_BLACK] = enabled }
    fun setColorSource(source: ColorSource) = updatePref { it[SettingKeys.COLOR_SOURCE] = source.name.lowercase() }
    fun setBrandPalette(palette: BrandPalette) = updatePref { it[SettingKeys.BRAND_PALETTE] = palette.name.lowercase() }
    fun setCompactDensity(compact: Boolean) = updatePref {
        it[SettingKeys.DENSITY] = if (compact) "compact" else "comfortable"
    }
    fun setMotionMode(mode: MotionMode) = updatePref { it[SettingKeys.MOTION_MODE] = mode.name.lowercase() }
    fun setReduceMotion(option: ReduceMotionOption) = updatePref {
        it[SettingKeys.REDUCE_MOTION] = when (option) {
            ReduceMotionOption.FOLLOW_SYSTEM -> "follow_system"
            ReduceMotionOption.ON -> "on"
            ReduceMotionOption.OFF -> "off"
        }
    }
    fun setAppLanguage(lang: String) = updatePref { it[SettingKeys.APP_LANGUAGE] = lang }
    fun setCornerRoundness(percent: Int) = updatePref {
        it[SettingKeys.CORNER_ROUNDNESS] = percent.coerceIn(0, 100)
    }

    // Player
    fun setPlayerStyle(style: PlayerStyle) = updatePref {
        it[SettingKeys.PLAYER_STYLE] = if (style == PlayerStyle.MINI_PLAYER) "mini_player" else "immersive"
    }
    fun setEngineDefault(engine: String) = updatePref { it[SettingKeys.ENGINE_DEFAULT] = engine }
    fun setTryOtherEngine(enabled: Boolean) = updatePref { it[SettingKeys.TRY_OTHER_ENGINE] = enabled }
    fun setHwDecode(mode: HwDecodeMode) = updatePref { it[SettingKeys.HW_DECODE] = mode.name.lowercase() }
    fun setDefaultSpeed(speed: Float) = updatePref {
        val snapped = ((speed * 20f).toInt() / 20f).coerceIn(0.25f, 4.0f)
        it[SettingKeys.DEFAULT_SPEED] = snapped
    }
    fun setResumeMode(mode: ResumeMode) = updatePref { it[SettingKeys.RESUME_MODE] = mode.name.lowercase() }
    fun setFinishedPercent(percent: Int) = updatePref {
        it[SettingKeys.FINISHED_PERCENT] = percent.coerceIn(80, 100)
    }
    fun setAutoPlayNext(enabled: Boolean) = updatePref { it[SettingKeys.AUTO_PLAY_NEXT] = enabled }
    fun setAutoPlayCredits(enabled: Boolean) = updatePref { it[SettingKeys.AUTO_PLAY_CREDITS] = enabled }
    fun setBackgroundPlayback(enabled: Boolean) = updatePref { it[SettingKeys.BACKGROUND_PLAYBACK] = enabled }
    fun setPipOnHome(enabled: Boolean) = updatePref { it[SettingKeys.PIP_ON_HOME] = enabled }
    fun setControlsTimeoutSeconds(seconds: Int) = updatePref {
        it[SettingKeys.CONTROLS_TIMEOUT_S] = seconds.coerceIn(2, 10)
    }
    fun setAutoRotate(enabled: Boolean) = updatePref { it[SettingKeys.AUTO_ROTATE] = enabled }
    fun setDefaultAspect(aspect: String) = updatePref { it[SettingKeys.DEFAULT_ASPECT] = aspect }
    fun setSubtitleLanguage(lang: String) = updatePref { it[SettingKeys.SUBTITLE_LANGUAGE] = lang }
    fun setAudioLanguage(lang: String) = updatePref { it[SettingKeys.AUDIO_LANGUAGE] = lang }
    fun setForcedSubs(enabled: Boolean) = updatePref { it[SettingKeys.FORCED_SUBS] = enabled }
    fun setMotionSmoothing(enabled: Boolean) = updatePref { it[SettingKeys.MOTION_SMOOTHING] = enabled }
    fun setUpscalingMode(mode: UpscalingMode) = updatePref { it[SettingKeys.UPSCALING_MODE] = mode.name.lowercase() }
    fun setSharpenStrength(strength: Int) = updatePref {
        it[SettingKeys.SHARPEN_STRENGTH] = strength.coerceIn(0, 100)
    }
    fun setToneMapping(mode: ToneMappingMode) = updatePref { it[SettingKeys.TONE_MAPPING] = mode.name.lowercase() }
    fun setHdrOutput(enabled: Boolean) = updatePref { it[SettingKeys.HDR_OUTPUT] = enabled }
    fun setSleepFade(enabled: Boolean) = updatePref { it[SettingKeys.SLEEP_FADE] = enabled }
    fun setScreenshotFormat(format: ScreenshotFormat) = updatePref {
        it[SettingKeys.SCREENSHOT_FORMAT] = format.name.lowercase()
    }

    // Gestures
    fun setGestureBrightness(enabled: Boolean) = updatePref { it[SettingKeys.GESTURE_BRIGHTNESS] = enabled }
    fun setGestureVolume(enabled: Boolean) = updatePref { it[SettingKeys.GESTURE_VOLUME] = enabled }
    fun setGestureSeek(enabled: Boolean) = updatePref { it[SettingKeys.GESTURE_SEEK] = enabled }
    fun setGestureDoubleTap(enabled: Boolean) = updatePref { it[SettingKeys.GESTURE_DOUBLE_TAP] = enabled }
    fun setGestureZoom(enabled: Boolean) = updatePref { it[SettingKeys.GESTURE_ZOOM] = enabled }
    fun setGestureLongPress(enabled: Boolean) = updatePref { it[SettingKeys.GESTURE_LONG_PRESS] = enabled }
    fun setGestureSensitivity(sensitivity: GestureSensitivity) = updatePref {
        it[SettingKeys.GESTURE_SENSITIVITY] = sensitivity.name.lowercase()
    }
    fun setDoubleTapSeconds(seconds: Int) = updatePref { it[SettingKeys.DOUBLE_TAP_SECONDS] = seconds }
    fun setLongPressSpeed(speed: Float) = updatePref { it[SettingKeys.LONG_PRESS_SPEED] = speed }

    // Library
    fun setScanOnStart(enabled: Boolean) = updatePref { it[SettingKeys.SCAN_ON_START] = enabled }
    fun setLibraryGrid(isGrid: Boolean) = updatePref {
        it[SettingKeys.LIBRARY_LAYOUT] = if (isGrid) "grid" else "list"
    }
    fun setDefaultSort(sort: VideoSortOption) = updatePref { it[SettingKeys.DEFAULT_SORT] = sort.name.lowercase() }
    fun setShowThumbnails(enabled: Boolean) = updatePref { it[SettingKeys.SHOW_THUMBNAILS] = enabled }
    fun addExcludedFolder(folderUri: String) = updatePref { prefs ->
        val next = (prefs[SettingKeys.EXCLUDED_FOLDERS] ?: emptySet()) + folderUri
        prefs[SettingKeys.EXCLUDED_FOLDERS] = next
    }
    fun removeExcludedFolder(folderUri: String) = updatePref { prefs ->
        val next = (prefs[SettingKeys.EXCLUDED_FOLDERS] ?: emptySet()) - folderUri
        prefs[SettingKeys.EXCLUDED_FOLDERS] = next
    }
    fun setShowAllFiles(enabled: Boolean) = updatePref { it[SettingKeys.SHOW_ALL_FILES] = enabled }
    fun setHistoryPaused(paused: Boolean) = updatePref { it[SettingKeys.HISTORY_PAUSED] = paused }

    // Network & Connections
    fun setShowNetworkTab(enabled: Boolean) = updatePref { it[SettingKeys.SHOW_NETWORK_TAB] = enabled }
    fun setNetworkTimeoutSeconds(seconds: Int) = updatePref { it[SettingKeys.NETWORK_TIMEOUT_S] = seconds }
    fun setAllowUntrustedCerts(enabled: Boolean) = updatePref { it[SettingKeys.ALLOW_UNTRUSTED_CERTS] = enabled }
    fun setCastIdleMinutes(minutes: Int) = updatePref {
        it[SettingKeys.CAST_IDLE_MINUTES] = minutes.coerceIn(1, 30)
    }

    // Security
    fun setAppLockEnabled(enabled: Boolean) = updatePref { prefs ->
        val hasPin = !prefs[SettingKeys.PIN_HASH].isNullOrBlank() && !prefs[SettingKeys.PIN_SALT].isNullOrBlank()
        if (hasPin || !enabled) {
            prefs[SettingKeys.APP_LOCK_ENABLED] = enabled
        }
    }
    fun setBiometricEnabled(enabled: Boolean) = updatePref { it[SettingKeys.BIOMETRIC_ENABLED] = enabled }
    fun setLockAfterSeconds(seconds: Int) {
        if (seconds !in LockPolicy.VALID_LOCK_AFTER_OPTIONS_SECONDS) return
        updatePref { it[SettingKeys.LOCK_AFTER_SECONDS] = seconds }
    }

    // Updates
    fun setUpdateSourceDefault(source: UpdateSource) = updatePref {
        it[SettingKeys.UPDATE_SOURCE_DEFAULT] = source.name.lowercase()
    }

    // Data actions
    fun clearHistory() {
        viewModelScope.launch {
            withContext(dispatchers.io) { historyDao.clearAll() }
            _effects.send(SettingsEffect.ShowMessage(R.string.data_action_done))
        }
    }

    fun clearBookmarks() {
        viewModelScope.launch {
            withContext(dispatchers.io) { bookmarkDao.clearAll() }
            _effects.send(SettingsEffect.ShowMessage(R.string.data_action_done))
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            thumbnailCache.clear()
            _effects.send(SettingsEffect.ShowMessage(R.string.data_action_done))
        }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            settingsStore.resetAllToDefaults()
            _effects.send(SettingsEffect.ShowMessage(R.string.data_action_done))
        }
    }

    fun copyDiagnostics() {
        copyDiagnosticsToClipboard(appContext)
        viewModelScope.launch {
            _effects.send(SettingsEffect.ShowMessage(R.string.data_diagnostics_copied))
        }
    }

    private fun updatePref(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        viewModelScope.launch {
            settingsStore.update(block)
        }
    }
}
