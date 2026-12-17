package com.mediaflow.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.DEFAULT_CORNER_ROUNDNESS
import com.mediaflow.app.core.design.theme.MotionMode
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.core.logging.LocalLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.mediaFlowDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mediaflow_settings",
)

/**
 * Persists and streams typed user preferences using Jetpack DataStore.
 */
@Singleton
class SettingsStore internal constructor(
    private val dataStore: DataStore<Preferences>,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.mediaFlowDataStore)

    val settings: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                LocalLog.w("SettingsStore", "Failed to read preferences, falling back to defaults", exception)
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toAppSettings() }

    suspend fun update(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit { block(it) }
    }

    suspend fun setGridLayout(isGrid: Boolean) {
        dataStore.edit { it[SettingKeys.LIBRARY_LAYOUT] = if (isGrid) "grid" else "list" }
    }

    suspend fun setDefaultSort(sort: VideoSortOption) {
        dataStore.edit { it[SettingKeys.DEFAULT_SORT] = sort.name.lowercase() }
    }

    suspend fun setLastPlayedMediaId(mediaId: String?) {
        dataStore.edit { prefs ->
            if (mediaId == null) prefs.remove(SettingKeys.LAST_PLAYED_MEDIA_ID)
            else prefs[SettingKeys.LAST_PLAYED_MEDIA_ID] = mediaId
        }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        dataStore.edit { it[SettingKeys.DEFAULT_SPEED] = speed.coerceIn(0.25f, 4.0f) }
    }

    suspend fun setEngineDefault(engine: String) {
        dataStore.edit { it[SettingKeys.ENGINE_DEFAULT] = engine }
    }

    suspend fun setHistoryPaused(paused: Boolean) {
        dataStore.edit { it[SettingKeys.HISTORY_PAUSED] = paused }
    }

    suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[SettingKeys.RECENT_SEARCHES]?.toMutableList() ?: mutableListOf()
            current.removeAll { it.equals(trimmed, ignoreCase = true) }
            current.add(0, trimmed)
            prefs[SettingKeys.RECENT_SEARCHES] = current.take(10).toSet()
        }
    }

    suspend fun clearRecentSearches() {
        dataStore.edit { it.remove(SettingKeys.RECENT_SEARCHES) }
    }

    suspend fun resetAllToDefaults() {
        dataStore.edit { prefs ->
            val pinHash = prefs[SettingKeys.PIN_HASH]
            val pinSalt = prefs[SettingKeys.PIN_SALT]
            val pinIter = prefs[SettingKeys.PIN_ITERATIONS]
            val pinLength = prefs[SettingKeys.PIN_LENGTH]
            val appLockEnabled = prefs[SettingKeys.APP_LOCK_ENABLED]
            val biometricEnabled = prefs[SettingKeys.BIOMETRIC_ENABLED]
            val lockAfterSeconds = prefs[SettingKeys.LOCK_AFTER_SECONDS]
            val onboarding = prefs[SettingKeys.ONBOARDING_DONE]
            val lastSeenVersion = prefs[SettingKeys.LAST_SEEN_VERSION]
            prefs.clear()
            if (pinHash != null && pinSalt != null && pinIter != null) {
                prefs[SettingKeys.PIN_HASH] = pinHash
                prefs[SettingKeys.PIN_SALT] = pinSalt
                prefs[SettingKeys.PIN_ITERATIONS] = pinIter
                if (pinLength != null) prefs[SettingKeys.PIN_LENGTH] = pinLength
                if (appLockEnabled != null) prefs[SettingKeys.APP_LOCK_ENABLED] = appLockEnabled
                if (biometricEnabled != null) prefs[SettingKeys.BIOMETRIC_ENABLED] = biometricEnabled
                if (lockAfterSeconds != null) prefs[SettingKeys.LOCK_AFTER_SECONDS] = lockAfterSeconds
            }
            if (onboarding != null) {
                prefs[SettingKeys.ONBOARDING_DONE] = onboarding
            }
            if (lastSeenVersion != null) {
                prefs[SettingKeys.LAST_SEEN_VERSION] = lastSeenVersion
            }
        }
    }

    private fun Preferences.toAppSettings(): AppSettings {
        val themeMode = when (this[SettingKeys.THEME_MODE]) {
            "light" -> ThemeMode.LIGHT
            "dark" -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
        val colorSource = when (this[SettingKeys.COLOR_SOURCE]) {
            "wallpaper" -> ColorSource.WALLPAPER
            "brand" -> ColorSource.BRAND
            else -> ColorSource.BOTH
        }
        val brandPalette = when (this[SettingKeys.BRAND_PALETTE]) {
            "lagoon" -> BrandPalette.LAGOON
            "berry" -> BrandPalette.BERRY
            else -> BrandPalette.SUNRISE
        }
        val motionMode = when (this[SettingKeys.MOTION_MODE]) {
            "subtle" -> MotionMode.SUBTLE
            "off" -> MotionMode.OFF
            else -> MotionMode.EXPRESSIVE
        }
        val reduceMotion = when (this[SettingKeys.REDUCE_MOTION]) {
            "on" -> ReduceMotionOption.ON
            "off" -> ReduceMotionOption.OFF
            else -> ReduceMotionOption.FOLLOW_SYSTEM
        }
        val hwDecode = when (this[SettingKeys.HW_DECODE]) {
            "hardware" -> HwDecodeMode.HARDWARE
            "software" -> HwDecodeMode.SOFTWARE
            else -> HwDecodeMode.AUTO
        }
        val resumeMode = when (this[SettingKeys.RESUME_MODE]) {
            "ask" -> ResumeMode.ASK
            else -> ResumeMode.AUTO
        }
        val sensitivity = when (this[SettingKeys.GESTURE_SENSITIVITY]) {
            "low" -> GestureSensitivity.LOW
            "high" -> GestureSensitivity.HIGH
            else -> GestureSensitivity.MEDIUM
        }
        val sort = VideoSortOption.entries.firstOrNull {
            it.name.equals(this[SettingKeys.DEFAULT_SORT], ignoreCase = true)
        } ?: VideoSortOption.DATE_ADDED
        val upscaling = when (this[SettingKeys.UPSCALING_MODE]) {
            "off" -> UpscalingMode.OFF
            "sharpen" -> UpscalingMode.SHARPEN
            else -> UpscalingMode.AUTO
        }
        val toneMapping = when (this[SettingKeys.TONE_MAPPING]) {
            "gentle" -> ToneMappingMode.GENTLE
            "strong" -> ToneMappingMode.STRONG
            else -> ToneMappingMode.AUTO
        }
        val screenshotFmt = when (this[SettingKeys.SCREENSHOT_FORMAT]) {
            "jpeg" -> ScreenshotFormat.JPEG
            else -> ScreenshotFormat.PNG
        }
        val updateSrc = when (this[SettingKeys.UPDATE_SOURCE_DEFAULT]) {
            "drive" -> UpdateSource.DRIVE
            else -> UpdateSource.GITHUB
        }
        val playerStyle = when (this[SettingKeys.PLAYER_STYLE]) {
            "mini_player" -> PlayerStyle.MINI_PLAYER
            else -> PlayerStyle.IMMERSIVE
        }

        return AppSettings(
            themeMode = themeMode,
            amoledBlack = this[SettingKeys.AMOLED_BLACK] ?: true,
            colorSource = colorSource,
            brandPalette = brandPalette,
            compactDensity = this[SettingKeys.DENSITY] == "compact",
            motionMode = motionMode,
            reduceMotion = reduceMotion,
            appLanguage = this[SettingKeys.APP_LANGUAGE] ?: "system",
            cornerRoundness = (this[SettingKeys.CORNER_ROUNDNESS] ?: DEFAULT_CORNER_ROUNDNESS).coerceIn(0, 100),
            engineDefault = this[SettingKeys.ENGINE_DEFAULT] ?: "libvlc",
            tryOtherEngine = this[SettingKeys.TRY_OTHER_ENGINE] ?: true,
            hwDecode = hwDecode,
            defaultSpeed = (this[SettingKeys.DEFAULT_SPEED] ?: 1.0f).coerceIn(0.25f, 4.0f),
            resumeMode = resumeMode,
            finishedPercent = (this[SettingKeys.FINISHED_PERCENT] ?: 95).coerceIn(80, 100),
            autoPlayNext = this[SettingKeys.AUTO_PLAY_NEXT] ?: false,
            autoPlayCredits = this[SettingKeys.AUTO_PLAY_CREDITS] ?: false,
            backgroundPlayback = this[SettingKeys.BACKGROUND_PLAYBACK] ?: true,
            pipOnHome = this[SettingKeys.PIP_ON_HOME] ?: true,
            controlsTimeoutSeconds = (this[SettingKeys.CONTROLS_TIMEOUT_S] ?: 3).coerceIn(2, 10),
            autoRotate = this[SettingKeys.AUTO_ROTATE] ?: true,
            defaultAspect = this[SettingKeys.DEFAULT_ASPECT] ?: "original",
            subtitleLanguage = this[SettingKeys.SUBTITLE_LANGUAGE] ?: "none",
            audioLanguage = this[SettingKeys.AUDIO_LANGUAGE] ?: "none",
            forcedSubs = this[SettingKeys.FORCED_SUBS] ?: true,
            motionSmoothing = this[SettingKeys.MOTION_SMOOTHING] ?: false,
            upscalingMode = upscaling,
            sharpenStrength = (this[SettingKeys.SHARPEN_STRENGTH] ?: 40).coerceIn(0, 100),
            toneMapping = toneMapping,
            hdrOutput = this[SettingKeys.HDR_OUTPUT] ?: true,
            sleepFade = this[SettingKeys.SLEEP_FADE] ?: true,
            screenshotFormat = screenshotFmt,
            playerStyle = playerStyle,
            gestureBrightness = this[SettingKeys.GESTURE_BRIGHTNESS] ?: true,
            gestureVolume = this[SettingKeys.GESTURE_VOLUME] ?: true,
            gestureSeek = this[SettingKeys.GESTURE_SEEK] ?: true,
            gestureDoubleTap = this[SettingKeys.GESTURE_DOUBLE_TAP] ?: true,
            gestureZoom = this[SettingKeys.GESTURE_ZOOM] ?: true,
            gestureLongPress = this[SettingKeys.GESTURE_LONG_PRESS] ?: true,
            gestureSensitivity = sensitivity,
            doubleTapSeconds = this[SettingKeys.DOUBLE_TAP_SECONDS] ?: 10,
            longPressSpeed = this[SettingKeys.LONG_PRESS_SPEED] ?: 2.0f,
            scanOnStart = this[SettingKeys.SCAN_ON_START] ?: true,
            isGridLayout = (this[SettingKeys.LIBRARY_LAYOUT] ?: "grid") != "list",
            defaultSort = sort,
            showThumbnails = this[SettingKeys.SHOW_THUMBNAILS] ?: true,
            excludedFolders = this[SettingKeys.EXCLUDED_FOLDERS] ?: emptySet(),
            showAllFiles = this[SettingKeys.SHOW_ALL_FILES] ?: false,
            historyPaused = this[SettingKeys.HISTORY_PAUSED] ?: false,
            showNetworkTab = this[SettingKeys.SHOW_NETWORK_TAB] ?: false,
            networkTimeoutSeconds = this[SettingKeys.NETWORK_TIMEOUT_S] ?: 10,
            allowUntrustedCerts = this[SettingKeys.ALLOW_UNTRUSTED_CERTS] ?: false,
            castIdleMinutes = (this[SettingKeys.CAST_IDLE_MINUTES] ?: 10).coerceIn(1, 30),
            appLockEnabled = this[SettingKeys.APP_LOCK_ENABLED] ?: false,
            biometricEnabled = this[SettingKeys.BIOMETRIC_ENABLED] ?: true,
            lockAfterSeconds = this[SettingKeys.LOCK_AFTER_SECONDS] ?: 0,
            updateSourceDefault = updateSrc,
            onboardingDone = this[SettingKeys.ONBOARDING_DONE] ?: false,
            lastSeenVersion = this[SettingKeys.LAST_SEEN_VERSION] ?: "none",
            pinHash = this[SettingKeys.PIN_HASH] ?: "",
            pinSalt = this[SettingKeys.PIN_SALT] ?: "",
            pinIterations = this[SettingKeys.PIN_ITERATIONS] ?: 100_000,
            pinLength = this[SettingKeys.PIN_LENGTH] ?: 0,
            pinFailedCount = this[SettingKeys.PIN_FAILED_COUNT] ?: 0,
            pinLockoutUntilMs = this[SettingKeys.PIN_LOCKOUT_UNTIL_MS] ?: 0L,
            recentSearches = this[SettingKeys.RECENT_SEARCHES]?.toList().orEmpty(),
            lastPlayedMediaId = this[SettingKeys.LAST_PLAYED_MEDIA_ID],
            lastBackgroundedMs = this[SettingKeys.LAST_BACKGROUNDED_MS] ?: 0L,
        )
    }
}
