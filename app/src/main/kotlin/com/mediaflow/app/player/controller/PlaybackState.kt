package com.mediaflow.app.player.controller

import android.net.Uri
import androidx.annotation.StringRes
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.data.markers.SkipMarkerKind
import com.mediaflow.app.data.markers.SkipMarkers
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.player.engine.ChapterInfo
import com.mediaflow.app.player.engine.EngineCapabilities
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.engine.MediaTrackInfo
import com.mediaflow.app.player.picture.ColorDescription
import com.mediaflow.app.player.picture.ColorMatrixMode
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.FilterSettings
import com.mediaflow.app.player.picture.UpscalingConfig
import com.mediaflow.app.player.picture.VideoTransformState
import com.mediaflow.app.player.subtitles.SubtitleEncodingOption
import com.mediaflow.app.player.subtitles.SubtitleStyle

/**
 * One-time controller notifications consumed by S10 UI (snackbars and banners).
 */
sealed interface ControllerNotice {
    data class EngineSwitched(val engineType: EngineType) : ControllerNotice
    data class ScreenshotSaved(val uri: Uri, val savedAsSdr: Boolean) : ControllerNotice
    data class ScreenshotFailed(val error: AppError) : ControllerNotice
    data class SleepTimerClamped(val minutes: Int) : ControllerNotice
    data class InfoMessage(@StringRes val messageRes: Int) : ControllerNotice
}

/**
 * Single immutable playback state observed by S10 Player, S11-S13 sheets, MiniPlayerBar,
 * MediaSession, Notifications, and Widgets.
 */
data class PlaybackState(
    val queue: PlayQueue = PlayQueue(),
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val rate: Float = 1.0f,
    val volumePercent: Int = 100,
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float = 0f,
    val hdrType: String = "",
    val engineType: EngineType = EngineType.LIBVLC,
    val error: AppError? = null,
    // M2-M3 extended playback state
    val capabilities: EngineCapabilities = EngineCapabilities(),
    val audioTracks: List<MediaTrackInfo> = emptyList(),
    val subtitleTracks: List<MediaTrackInfo> = emptyList(),
    val chapters: List<ChapterInfo> = emptyList(),
    val currentChapterIndex: Int = -1,
    val selectedAudioTrackId: Int = -1,
    val selectedSubtitleTrackId: Int = -1,
    val audioDelayMs: Long = 0L,
    val subtitleDelayMs: Long = 0L,
    val subtitleStyle: SubtitleStyle = SubtitleStyle.DEFAULT,
    val subtitleEncoding: SubtitleEncodingOption = SubtitleEncodingOption.AUTO,
    val loudnessNormalization: Boolean = false,
    val keepVolumeBoost: Boolean = false,
    val filterSettings: FilterSettings = FilterSettings(),
    val videoTransform: VideoTransformState = VideoTransformState(),
    val toneMappingMode: ToneMappingMode = ToneMappingMode.AUTO,
    val hdrOutput: Boolean = true,
    val deviceSupportsHdr: Boolean = false,
    val colorMatrixMode: ColorMatrixMode = ColorMatrixMode.AUTO,
    val colorRange: ColorRange = ColorRange.AUTO,
    val resolvedColor: ColorDescription? = null,
    val upscalingMode: UpscalingMode = UpscalingMode.AUTO,
    val sharpenStrength: Int = UpscalingConfig.DEFAULT_SHARPEN_STRENGTH,
    val motionSmoothing: Boolean = false,
    val abLoop: AbLoopState = AbLoopState(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val skipMarkers: SkipMarkers? = null,
    val activeSkipPrompt: SkipMarkerKind? = null,
    val autoPlayCountdownSeconds: Int? = null,
    val isLive: Boolean = false,
    val hasAudio: Boolean = true,
    val hasVideo: Boolean = true,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val container: String = "",
    val bitrate: Long = 0L,
    val bitDepth: Int = 8,
    val sarNum: Int = 1,
    val sarDen: Int = 1,
    val frameDropWarning: Boolean = false,
    val isLocked: Boolean = false,
) {
    val currentItem: QueueItem?
        get() = queue.currentItem

    val hasNext: Boolean
        get() = queue.hasNext

    val remainingMs: Long
        get() = if (durationMs > 0L) (durationMs - positionMs).coerceAtLeast(0L) else -1L
}
