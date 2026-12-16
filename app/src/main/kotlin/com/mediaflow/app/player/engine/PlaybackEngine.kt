package com.mediaflow.app.player.engine

import android.net.Uri
import android.view.SurfaceView
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.data.prefs.HwDecodeMode
import kotlinx.coroutines.flow.Flow

enum class EngineType {
    LIBVLC,
    LIBMPV,
}

data class EngineSource(
    val mediaId: String,
    val uri: Uri,
    val title: String,
    val mimeType: String = "",
)

data class EngineOpenOptions(
    val hwDecodeMode: HwDecodeMode = HwDecodeMode.AUTO,
    val startPositionMs: Long = 0L,
    val speed: Float = 1.0f,
    val volumePercent: Int = 100,
)

data class MediaTrackInfo(
    val id: Int,
    val name: String,
    val language: String,
    val codec: String,
    val isSelected: Boolean,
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
    ) : EngineEvent

    data class PositionChanged(val positionMs: Long, val durationMs: Long) : EngineEvent
    data class BufferingChanged(val isBuffering: Boolean, val percent: Float) : EngineEvent
    data class PlayStateChanged(val isPlaying: Boolean) : EngineEvent
    data object Ended : EngineEvent
    data class TracksChanged(
        val audioTracks: List<MediaTrackInfo>,
        val subtitleTracks: List<MediaTrackInfo>,
    ) : EngineEvent

    data class Error(val error: AppError) : EngineEvent
}

/**
 * Unified abstraction over native playback engines (libVLC in M1, libmpv added in M2).
 */
interface PlaybackEngine {
    val engineType: EngineType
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

    // Extended controls implemented across M2 and M3
    fun setAudioTrack(trackId: Int) {}
    fun setSubtitleTrack(trackId: Int) {}
}
