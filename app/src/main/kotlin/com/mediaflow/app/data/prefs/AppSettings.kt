package com.mediaflow.app.data.prefs

import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.MotionMode
import com.mediaflow.app.core.design.theme.ThemeMode

enum class HwDecodeMode {
    AUTO,
    HARDWARE,
    SOFTWARE,
}

enum class ResumeMode {
    AUTO,
    ASK,
}

enum class GestureSensitivity(val multiplier: Float, val seekFraction: Float) {
    LOW(0.6f, 0.05f),
    MEDIUM(1.0f, 0.10f),
    HIGH(1.5f, 0.20f),
}

enum class VideoSortOption {
    NAME,
    DATE_ADDED,
    DATE_MODIFIED,
    DURATION,
    SIZE,
    LAST_PLAYED,
}

enum class ReduceMotionOption {
    FOLLOW_SYSTEM,
    ON,
    OFF,
}

/**
 * Immutable snapshot of user settings backed by DataStore with defaults from prompt.md section 15.
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = true,
    val colorSource: ColorSource = ColorSource.BOTH,
    val brandPalette: BrandPalette = BrandPalette.SUNRISE,
    val compactDensity: Boolean = false,
    val motionMode: MotionMode = MotionMode.EXPRESSIVE,
    val reduceMotion: ReduceMotionOption = ReduceMotionOption.FOLLOW_SYSTEM,
    val engineDefault: String = "libvlc",
    val tryOtherEngine: Boolean = true,
    val hwDecode: HwDecodeMode = HwDecodeMode.AUTO,
    val defaultSpeed: Float = 1.0f,
    val resumeMode: ResumeMode = ResumeMode.AUTO,
    val finishedPercent: Int = 95,
    val backgroundPlayback: Boolean = true,
    val controlsTimeoutSeconds: Int = 3,
    val gestureBrightness: Boolean = true,
    val gestureVolume: Boolean = true,
    val gestureSeek: Boolean = true,
    val gestureDoubleTap: Boolean = true,
    val gestureZoom: Boolean = true,
    val gestureLongPress: Boolean = true,
    val gestureSensitivity: GestureSensitivity = GestureSensitivity.MEDIUM,
    val doubleTapSeconds: Int = 10,
    val longPressSpeed: Float = 2.0f,
    val scanOnStart: Boolean = true,
    val isGridLayout: Boolean = true,
    val defaultSort: VideoSortOption = VideoSortOption.DATE_ADDED,
    val showThumbnails: Boolean = true,
    val historyPaused: Boolean = false,
    val lastPlayedMediaId: String? = null,
)
