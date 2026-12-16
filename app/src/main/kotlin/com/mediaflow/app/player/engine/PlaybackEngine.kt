package com.mediaflow.app.player.engine

import android.net.Uri
import android.view.SurfaceView
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.prefs.HwDecodeMode
import com.mediaflow.app.player.picture.ColorMatrixMode
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.FilterSettings
import com.mediaflow.app.player.picture.ToneMappingConfig
import com.mediaflow.app.player.picture.UpscalingConfig
import com.mediaflow.app.player.picture.VideoTransformState
import com.mediaflow.app.player.subtitles.SubtitleEncodingOption
import com.mediaflow.app.player.subtitles.SubtitleStyle
import kotlinx.coroutines.flow.Flow
import java.io.File

enum class EngineType(val displayName: String, val key: String) {
    LIBVLC("libVLC", "libvlc"),
    LIBMPV("libmpv", "libmpv");

    companion object {
        fun fromKey(key: String): EngineType =
            entries.firstOrNull { it.key.equals(key.trim(), ignoreCase = true) } ?: LIBVLC
    }
}

data class EngineSource(
    val mediaId: String,
    val uri: Uri,
    val title: String,
    val mimeType: String = "",
    val isNetwork: Boolean = false,
    val allowUntrustedCert: Boolean = false,
    val httpHeaders: Map<String, String> = emptyMap(),
)

data class EngineOpenOptions(
    val hwDecodeMode: HwDecodeMode = HwDecodeMode.AUTO,
    val startPositionMs: Long = 0L,
    val speed: Float = 1.0f,
    val volumePercent: Int = 100,
    val filters: FilterSettings = FilterSettings(),
    val transform: VideoTransformState = VideoTransformState(),
    val toneMapping: ToneMappingConfig = ToneMappingConfig(),
    val colorMatrix: ColorMatrixMode = ColorMatrixMode.AUTO,
    val colorRange: ColorRange = ColorRange.AUTO,
    val upscaling: UpscalingConfig = UpscalingConfig(),
    val motionSmoothing: Boolean = false,
    val loudnessNormalization: Boolean = false,
    val subtitleStyle: SubtitleStyle = SubtitleStyle.DEFAULT,
    val subtitleEncoding: SubtitleEncodingOption = SubtitleEncodingOption.AUTO,
    val audioDelayMs: Long = 0L,
    val subtitleDelayMs: Long = 0L,
)

data class MediaTrackInfo(
    val id: Int,
    val name: String,
    val language: String = "",
    val codec: String = "",
    val isSelected: Boolean = false,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isImageSubtitle: Boolean = false,
    val channels: Int = 0,
    val format: String = "",
)

data class ChapterInfo(
    val index: Int,
    val title: String,
    val startMs: Long,
    val endMs: Long = 0L,
)

/**
 * Declares runtime capabilities of the active engine so unsupported controls disable with a reason.
 */
data class EngineCapabilities(
    val maxPitchKeptRate: Float = 4.0f,
    val supportsFrameStep: Boolean = true,
    val supportsNativeFrameStep: Boolean = false,
    val supportsSnapshot: Boolean = true,
    val supportsMotionSmoothing: Boolean = false,
    val supportsSharpen: Boolean = false,
    val supportsToneMapping: Boolean = false,
    val supportsLiveFilters: Boolean = false,
    val supportsRotationAndFlip: Boolean = false,
    val supportsSubtitleDelay: Boolean = true,
    val supportsAudioDelay: Boolean = true,
    val supportsExternalSubtitles: Boolean = true,
    val supportsSubtitleStyling: Boolean = false,
    val supportsLoudnessNormalization: Boolean = true,
)

sealed interface EngineEvent {
    data class Opened(
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val frameRate: Float,
        val videoCodec: String,
        val audioCodec: String,
        val hdrType: String,
        val container: String = "",
        val bitrate: Long = 0L,
        val bitDepth: Int = 8,
        val sarNum: Int = 1,
        val sarDen: Int = 1,
        val colorMatrix: String = "",
        val colorRange: String = "",
        val colorPrimaries: String = "",
        val colorTransfer: String = "",
        val hasVideoTrack: Boolean = width > 0 && height > 0,
    ) : EngineEvent

    data class VideoSizeChanged(
        val width: Int,
        val height: Int,
        val frameRate: Float = 0f,
        val videoCodec: String = "",
        val hdrType: String = "",
        val sarNum: Int = 1,
        val sarDen: Int = 1,
    ) : EngineEvent

    data class PositionChanged(val positionMs: Long, val durationMs: Long) : EngineEvent
    data class BufferingChanged(val isBuffering: Boolean, val percent: Float) : EngineEvent
    data class PlayStateChanged(val isPlaying: Boolean) : EngineEvent
    data object Ended : EngineEvent
    data class TracksChanged(
        val audioTracks: List<MediaTrackInfo>,
        val subtitleTracks: List<MediaTrackInfo>,
        val hasVideoTrack: Boolean? = null,
    ) : EngineEvent

    data class ChaptersChanged(val chapters: List<ChapterInfo>) : EngineEvent
    data class FrameDropWarning(val droppedFrames: Long) : EngineEvent
    data class Error(val error: AppError) : EngineEvent
}

/**
 * Unified abstraction over native playback engines (libVLC and libmpv).
 */
interface PlaybackEngine {
    val engineType: EngineType
    val capabilities: EngineCapabilities
    val events: Flow<EngineEvent>

    fun attachSurface(surfaceView: SurfaceView)
    fun detachSurface()
    fun updateSurfaceSize(width: Int, height: Int)

    suspend fun open(source: EngineSource, options: EngineOpenOptions)
    fun play()
    fun pause()
    fun stop()
    fun release()

    fun seekTo(positionMs: Long)
    fun setRate(rate: Float): Boolean
    fun setVolume(volumePercent: Int)

    fun setAudioTrack(trackId: Int) {}
    fun setSubtitleTrack(trackId: Int) {}
    fun addExternalSubtitle(
        uri: Uri,
        encoding: SubtitleEncodingOption = SubtitleEncodingOption.AUTO,
    ): Boolean = false

    fun setSubtitleEncoding(encoding: SubtitleEncodingOption) {}
    fun setSubtitleStyle(style: SubtitleStyle) {}
    fun setSubtitleDelay(delayMs: Long) {}
    fun setAudioDelay(delayMs: Long) {}

    fun setAspect(transform: VideoTransformState) {}
    fun setZoom(zoom: Float) {}
    fun setPan(panX: Float, panY: Float) {}
    fun setCrop(transform: VideoTransformState) {}
    fun setRotation(degrees: Int) {}
    fun setFlip(horizontal: Boolean, vertical: Boolean) {}

    fun setFilters(filters: FilterSettings) {}
    fun setToneMapping(config: ToneMappingConfig) {}
    fun setColorMatrixOverride(matrix: ColorMatrixMode, range: ColorRange) {}
    fun setUpscaling(config: UpscalingConfig) {}
    fun setMotionSmoothing(enabled: Boolean) {}
    fun setLoudnessNormalization(enabled: Boolean) {}

    fun selectChapter(chapterIndex: Int) {}
    fun frameStep(forward: Boolean): Boolean = false
    suspend fun takeSnapshot(outputFile: File): AppResult<File>
}
