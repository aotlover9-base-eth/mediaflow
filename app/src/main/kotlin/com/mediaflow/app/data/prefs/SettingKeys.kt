package com.mediaflow.app.data.prefs

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey

/**
 * Single source of truth for DataStore preference keys (prompt.md section 15).
 */
object SettingKeys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val AMOLED_BLACK = booleanPreferencesKey("amoled_black")
    val COLOR_SOURCE = stringPreferencesKey("color_source")
    val BRAND_PALETTE = stringPreferencesKey("brand_palette")
    val DENSITY = stringPreferencesKey("density")
    val MOTION_MODE = stringPreferencesKey("motion_mode")
    val REDUCE_MOTION = stringPreferencesKey("reduce_motion")
    val APP_LANGUAGE = stringPreferencesKey("app_language")

    val ENGINE_DEFAULT = stringPreferencesKey("engine_default")
    val TRY_OTHER_ENGINE = booleanPreferencesKey("try_other_engine")
    val HW_DECODE = stringPreferencesKey("hw_decode")
    val DEFAULT_SPEED = floatPreferencesKey("default_speed")
    val RESUME_MODE = stringPreferencesKey("resume_mode")
    val FINISHED_PERCENT = intPreferencesKey("finished_percent")
    val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
    val CONTROLS_TIMEOUT_S = intPreferencesKey("controls_timeout_s")

    val GESTURE_BRIGHTNESS = booleanPreferencesKey("gesture_brightness")
    val GESTURE_VOLUME = booleanPreferencesKey("gesture_volume")
    val GESTURE_SEEK = booleanPreferencesKey("gesture_seek")
    val GESTURE_DOUBLE_TAP = booleanPreferencesKey("gesture_double_tap")
    val GESTURE_ZOOM = booleanPreferencesKey("gesture_zoom")
    val GESTURE_LONG_PRESS = booleanPreferencesKey("gesture_long_press")
    val GESTURE_SENSITIVITY = stringPreferencesKey("gesture_sensitivity")
    val DOUBLE_TAP_SECONDS = intPreferencesKey("double_tap_seconds")
    val LONG_PRESS_SPEED = floatPreferencesKey("long_press_speed")

    val SCAN_ON_START = booleanPreferencesKey("scan_on_start")
    val LIBRARY_LAYOUT = stringPreferencesKey("library_layout")
    val DEFAULT_SORT = stringPreferencesKey("default_sort")
    val SHOW_THUMBNAILS = booleanPreferencesKey("show_thumbnails")
    val HISTORY_PAUSED = booleanPreferencesKey("history_paused")

    val RECENT_SEARCHES = stringSetPreferencesKey("recent_searches")
    val LAST_PLAYED_MEDIA_ID = stringPreferencesKey("last_played_media_id")
}
