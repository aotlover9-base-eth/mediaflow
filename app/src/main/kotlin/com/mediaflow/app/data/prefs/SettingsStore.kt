package com.mediaflow.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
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
class SettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore = context.mediaFlowDataStore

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

    suspend fun setGridLayout(isGrid: Boolean) {
        dataStore.edit { prefs ->
            prefs[SettingKeys.LIBRARY_LAYOUT] = if (isGrid) "grid" else "list"
        }
    }

    suspend fun setDefaultSort(sort: VideoSortOption) {
        dataStore.edit { prefs ->
            prefs[SettingKeys.DEFAULT_SORT] = sort.name.lowercase()
        }
    }

    suspend fun setLastPlayedMediaId(mediaId: String?) {
        dataStore.edit { prefs ->
            if (mediaId == null) {
                prefs.remove(SettingKeys.LAST_PLAYED_MEDIA_ID)
            } else {
                prefs[SettingKeys.LAST_PLAYED_MEDIA_ID] = mediaId
            }
        }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        dataStore.edit { prefs ->
            prefs[SettingKeys.DEFAULT_SPEED] = speed.coerceIn(0.25f, 4.0f)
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

        return AppSettings(
            themeMode = themeMode,
            amoledBlack = this[SettingKeys.AMOLED_BLACK] ?: true,
            colorSource = colorSource,
            brandPalette = brandPalette,
            compactDensity = this[SettingKeys.DENSITY] == "compact",
            motionMode = motionMode,
            reduceMotion = reduceMotion,
            engineDefault = this[SettingKeys.ENGINE_DEFAULT] ?: "libvlc",
            tryOtherEngine = this[SettingKeys.TRY_OTHER_ENGINE] ?: true,
            hwDecode = hwDecode,
            defaultSpeed = (this[SettingKeys.DEFAULT_SPEED] ?: 1.0f).coerceIn(0.25f, 4.0f),
            resumeMode = resumeMode,
            finishedPercent = (this[SettingKeys.FINISHED_PERCENT] ?: 95).coerceIn(80, 100),
            backgroundPlayback = this[SettingKeys.BACKGROUND_PLAYBACK] ?: true,
            controlsTimeoutSeconds = (this[SettingKeys.CONTROLS_TIMEOUT_S] ?: 3).coerceIn(2, 10),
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
            historyPaused = this[SettingKeys.HISTORY_PAUSED] ?: false,
            lastPlayedMediaId = this[SettingKeys.LAST_PLAYED_MEDIA_ID],
        )
    }
}
