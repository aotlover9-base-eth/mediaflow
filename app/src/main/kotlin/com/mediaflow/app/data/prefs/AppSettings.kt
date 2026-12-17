package com.mediaflow.app.data.prefs

import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.DEFAULT_CORNER_ROUNDNESS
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

enum class UpscalingMode {
    OFF,
    AUTO,
    SHARPEN,
}

enum class ToneMappingMode {
    AUTO,
    GENTLE,
    STRONG,
}

enum class ScreenshotFormat {
    PNG,
    JPEG,
}

enum class UpdateSource {
    GITHUB,
    DRIVE,
}

enum class PlayerStyle {
    IMMERSIVE,
    MINI_PLAYER,
}

/**
 * Immutable snapshot of all user settings backed by DataStore (prompt.md section 15).
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = true,
    val colorSource: ColorSource = ColorSource.BRAND,
    val brandPalette: BrandPalette = BrandPalette.SUNRISE,
    val compactDensity: Boolean = false,
    val motionMode: MotionMode = MotionMode.EXPRESSIVE,
    val reduceMotion: ReduceMotionOption = ReduceMotionOption.FOLLOW_SYSTEM,
    val appLanguage: String = "system",
    val cornerRoundness: Int = DEFAULT_CORNER_ROUNDNESS,
    val engineDefault: String = "libvlc",
    val tryOtherEngine: Boolean = true,
    val hwDecode: HwDecodeMode = HwDecodeMode.AUTO,
    val defaultSpeed: Float = 1.0f,
    val resumeMode: ResumeMode = ResumeMode.AUTO,
    val finishedPercent: Int = 95,
    val autoPlayNext: Boolean = false,
    val autoPlayCredits: Boolean = false,
    val backgroundPlayback: Boolean = true,
    val pipOnHome: Boolean = true,
    val controlsTimeoutSeconds: Int = 3,
    val autoRotate: Boolean = true,
    val defaultAspect: String = "original",
    val subtitleLanguage: String = "none",
    val audioLanguage: String = "none",
    val forcedSubs: Boolean = true,
    val motionSmoothing: Boolean = false,
    val upscalingMode: UpscalingMode = UpscalingMode.AUTO,
    val sharpenStrength: Int = 40,
    val toneMapping: ToneMappingMode = ToneMappingMode.AUTO,
    val hdrOutput: Boolean = true,
    val sleepFade: Boolean = true,
    val screenshotFormat: ScreenshotFormat = ScreenshotFormat.PNG,
    val playerStyle: PlayerStyle = PlayerStyle.IMMERSIVE,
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
    val excludedFolders: Set<String> = emptySet(),
    val showAllFiles: Boolean = false,
    val historyPaused: Boolean = false,
    val showNetworkTab: Boolean = false,
    val networkTimeoutSeconds: Int = 10,
    val allowUntrustedCerts: Boolean = false,
    val castIdleMinutes: Int = 10,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = true,
    val lockAfterSeconds: Int = 0,
    val updateSourceDefault: UpdateSource = UpdateSource.GITHUB,
    val onboardingDone: Boolean = false,
    val lastSeenVersion: String = "none",
    val pinHash: String = "",
    val pinSalt: String = "",
    val pinIterations: Int = 100_000,
    val pinLength: Int = 0,
    val pinFailedCount: Int = 0,
    val pinLockoutUntilMs: Long = 0L,
    val recentSearches: List<String> = emptyList(),
    val lastPlayedMediaId: String? = null,
    val lastBackgroundedMs: Long = 0L,
)
