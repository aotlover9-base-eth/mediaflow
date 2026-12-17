package com.mediaflow.app.data.prefs

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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
    val CORNER_ROUNDNESS = intPreferencesKey("corner_roundness")

    val ENGINE_DEFAULT = stringPreferencesKey("engine_default")
    val TRY_OTHER_ENGINE = booleanPreferencesKey("try_other_engine")
    val HW_DECODE = stringPreferencesKey("hw_decode")
    val DEFAULT_SPEED = floatPreferencesKey("default_speed")
    val RESUME_MODE = stringPreferencesKey("resume_mode")
    val FINISHED_PERCENT = intPreferencesKey("finished_percent")
    val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
    val AUTO_PLAY_CREDITS = booleanPreferencesKey("auto_play_credits")
    val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
    val PIP_ON_HOME = booleanPreferencesKey("pip_on_home")
    val CONTROLS_TIMEOUT_S = intPreferencesKey("controls_timeout_s")
    val AUTO_ROTATE = booleanPreferencesKey("auto_rotate")
    val DEFAULT_ASPECT = stringPreferencesKey("default_aspect")
    val SUBTITLE_LANGUAGE = stringPreferencesKey("subtitle_language")
    val AUDIO_LANGUAGE = stringPreferencesKey("audio_language")
    val FORCED_SUBS = booleanPreferencesKey("forced_subs")
    val MOTION_SMOOTHING = booleanPreferencesKey("motion_smoothing")
    val UPSCALING_MODE = stringPreferencesKey("upscaling_mode")
    val SHARPEN_STRENGTH = intPreferencesKey("sharpen_strength")
    val TONE_MAPPING = stringPreferencesKey("tone_mapping")
    val HDR_OUTPUT = booleanPreferencesKey("hdr_output")
    val SLEEP_FADE = booleanPreferencesKey("sleep_fade")
    val SCREENSHOT_FORMAT = stringPreferencesKey("screenshot_format")
    val PLAYER_STYLE = stringPreferencesKey("player_style")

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
    val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
    val SHOW_ALL_FILES = booleanPreferencesKey("show_all_files")
    val HISTORY_PAUSED = booleanPreferencesKey("history_paused")

    val SHOW_NETWORK_TAB = booleanPreferencesKey("show_network_tab")
    val NETWORK_TIMEOUT_S = intPreferencesKey("network_timeout_s")
    val ALLOW_UNTRUSTED_CERTS = booleanPreferencesKey("allow_untrusted_certs")
    val CAST_IDLE_MINUTES = intPreferencesKey("cast_idle_minutes")

    val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
    val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
    val LOCK_AFTER_SECONDS = intPreferencesKey("lock_after_seconds")

    val UPDATE_SOURCE_DEFAULT = stringPreferencesKey("update_source_default")
    val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    val LAST_SEEN_VERSION = stringPreferencesKey("last_seen_version")

    val PIN_HASH = stringPreferencesKey("pin_hash")
    val PIN_SALT = stringPreferencesKey("pin_salt")
    val PIN_ITERATIONS = intPreferencesKey("pin_iterations")
    val PIN_LENGTH = intPreferencesKey("pin_length")
    val PIN_FAILED_COUNT = intPreferencesKey("pin_failed_count")
    val PIN_LOCKOUT_UNTIL_MS = longPreferencesKey("pin_lockout_until_ms")

    val RECENT_SEARCHES = stringSetPreferencesKey("recent_searches")
    val LAST_PLAYED_MEDIA_ID = stringPreferencesKey("last_played_media_id")
    val LAST_BACKGROUNDED_MS = longPreferencesKey("last_backgrounded_ms")
}
