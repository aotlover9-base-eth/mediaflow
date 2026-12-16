package com.mediaflow.app.player.engine.libvlc

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.Surface
import android.view.SurfaceView
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.prefs.HwDecodeMode
import com.mediaflow.app.player.engine.EngineEvent
import com.mediaflow.app.player.engine.EngineOpenOptions
import com.mediaflow.app.player.engine.EngineSource
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.engine.MediaTrackInfo
import com.mediaflow.app.player.engine.PlaybackEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IVLCVout
import java.io.FileNotFoundException
import java.lang.ref.WeakReference
import javax.inject.Inject

/**
 * libVLC-backed PlaybackEngine implementation.
 * Only this package imports org.videolan.libvlc.*; native errors map to typed AppErrors.
 */
class LibVlcEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : PlaybackEngine {

    override val engineType: EngineType = EngineType.LIBVLC

    private val _events = MutableSharedFlow<EngineEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: Flow<EngineEvent> = _events.asSharedFlow()

    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentPfd: ParcelFileDescriptor? = null
    private var surfaceRef: WeakReference<SurfaceView>? = null
    private var hasOpenedCurrentSource = false
    private var currentFps = 0f

    private fun ensurePlayer() {
        if (mediaPlayer != null && libVlc != null) return
        val options = arrayListOf(
            "--no-drop-late-frames",
            "--no-skip-frames",
            "--audio-time-stretch",
            "--aout=audiotrack",
        )
        val vlc = LibVLC(context, options)
        val mp = MediaPlayer(vlc)
        mp.setEventListener { event -> handleVlcEvent(event) }
        libVlc = vlc
        mediaPlayer = mp
    }

    override fun attachSurface(surfaceView: SurfaceView) {
        surfaceRef = WeakReference(surfaceView)
        val mp = mediaPlayer ?: return
        runCatching {
            val vout: IVLCVout = mp.vlcVout
            if (vout.areViewsAttached()) {
                vout.detachViews()
            }
            vout.setVideoView(surfaceView)
            if (surfaceView.width > 0 && surfaceView.height > 0) {
                vout.setWindowSize(surfaceView.width, surfaceView.height)
            }
            vout.attachViews()
            if (currentFps > 0f) {
                applySurfaceFrameRate(surfaceView, currentFps)
            }
        }.onFailure { err ->
            LocalLog.w("LibVlcEngine", "Surface attach warning: ${err.message}")
        }
    }

    override fun detachSurface() {
        val surfaceView = surfaceRef?.get()
        if (surfaceView != null) {
            clearSurfaceFrameRate(surfaceView)
        }
        surfaceRef = null
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.vlcVout.areViewsAttached()) {
                mp.vlcVout.detachViews()
            }
        }
    }

    override fun updateSurfaceSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.vlcVout.areViewsAttached()) {
                mp.vlcVout.setWindowSize(width, height)
            }
        }
    }

    override suspend fun open(source: EngineSource, options: EngineOpenOptions) {
        withContext(dispatchers.main) {
            try {
                ensurePlayer()
                val vlc = libVlc ?: return@withContext
                val mp = mediaPlayer ?: return@withContext

                hasOpenedCurrentSource = false
                currentFps = 0f
                mp.stop()
                closePfd()

                val media = when (source.uri.scheme?.lowercase()) {
                    "content" -> {
                        val pfd = context.contentResolver.openFileDescriptor(source.uri, "r")
                            ?: throw FileNotFoundException("Unable to open content URI")
                        currentPfd = pfd
                        Media(vlc, pfd.fileDescriptor)
                    }
                    else -> Media(vlc, source.uri)
                }

                val hasHwDecoders = hasHardwareVideoDecoder()
                when (options.hwDecodeMode) {
                    HwDecodeMode.AUTO -> media.setHWDecoderEnabled(hasHwDecoders, false)
                    HwDecodeMode.HARDWARE -> media.setHWDecoderEnabled(true, true)
                    HwDecodeMode.SOFTWARE -> media.setHWDecoderEnabled(false, false)
                }

                mp.media = media
                media.release()

                surfaceRef?.get()?.let { attachSurface(it) }
                mp.rate = options.speed.coerceIn(0.25f, 4.0f)
                mp.volume = options.volumePercent.coerceIn(0, 200)
                mp.play()
            } catch (fnf: FileNotFoundException) {
                LocalLog.w("LibVlcEngine", "File not found: ${source.uri}", fnf)
                _events.tryEmit(EngineEvent.Error(AppError.NotFound(fnf.message)))
            } catch (se: SecurityException) {
                LocalLog.w("LibVlcEngine", "Permission missing for ${source.uri}", se)
                _events.tryEmit(EngineEvent.Error(AppError.PermissionMissing(se.message)))
            } catch (t: Throwable) {
                LocalLog.e("LibVlcEngine", "Failed opening media in libVLC", t)
                _events.tryEmit(EngineEvent.Error(AppError.Unknown(t.message)))
            }
        }
    }

    override fun play() {
        runCatching { mediaPlayer?.play() }
            .onFailure { _events.tryEmit(EngineEvent.Error(AppError.Unknown(it.message))) }
    }

    override fun pause() {
        runCatching {
            val mp = mediaPlayer ?: return
            if (mp.isPlaying) mp.pause()
        }
    }

    override fun stop() {
        surfaceRef?.get()?.let { clearSurfaceFrameRate(it) }
        currentFps = 0f
        runCatching { mediaPlayer?.stop() }
        closePfd()
    }

    override fun release() {
        detachSurface()
        runCatching { mediaPlayer?.setEventListener(null) }
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        runCatching { libVlc?.release() }
        mediaPlayer = null
        libVlc = null
        closePfd()
    }

    override fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        runCatching {
            val clamped = positionMs.coerceAtLeast(0L)
            mp.time = clamped
        }
    }

    override fun setRate(rate: Float): Boolean {
        val mp = mediaPlayer ?: return false
        val clamped = rate.coerceIn(0.25f, 4.0f)
        return runCatching {
            mp.rate = clamped
            true
        }.getOrDefault(false)
    }

    override fun setVolume(volumePercent: Int) {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.volume = volumePercent.coerceIn(0, 200)
        }
    }

    private fun handleVlcEvent(event: MediaPlayer.Event) {
        val mp = mediaPlayer ?: return
        when (event.type) {
            MediaPlayer.Event.Opening -> {
                _events.tryEmit(EngineEvent.BufferingChanged(isBuffering = true, percent = 0f))
            }

            MediaPlayer.Event.Buffering -> {
                val pct = event.buffering
                _events.tryEmit(EngineEvent.BufferingChanged(isBuffering = pct < 100f, percent = pct))
            }

            MediaPlayer.Event.Playing -> {
                if (!hasOpenedCurrentSource) {
                    emitOpenedEvent(mp)
                }
                _events.tryEmit(EngineEvent.BufferingChanged(isBuffering = false, percent = 100f))
                _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = true))
            }

            MediaPlayer.Event.Paused -> {
                _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = false))
            }

            MediaPlayer.Event.Stopped -> {
                _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = false))
            }

            MediaPlayer.Event.TimeChanged -> {
                if (!hasOpenedCurrentSource && mp.length > 0L) {
                    emitOpenedEvent(mp)
                }
                _events.tryEmit(
                    EngineEvent.PositionChanged(
                        positionMs = event.timeChanged.coerceAtLeast(0L),
                        durationMs = mp.length.coerceAtLeast(0L),
                    ),
                )
            }

            MediaPlayer.Event.LengthChanged -> {
                if (!hasOpenedCurrentSource && event.lengthChanged > 0L) {
                    emitOpenedEvent(mp)
                }
            }

            MediaPlayer.Event.EndReached -> {
                _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = false))
                _events.tryEmit(EngineEvent.Ended)
            }

            MediaPlayer.Event.EncounteredError -> {
                LocalLog.e("LibVlcEngine", "libVLC reported EncounteredError")
                _events.tryEmit(EngineEvent.Error(AppError.Corrupt("Playback failed in libVLC")))
            }

            MediaPlayer.Event.ESAdded -> {
                emitTracks(mp)
            }
        }
    }

    private fun emitOpenedEvent(mp: MediaPlayer) {
        hasOpenedCurrentSource = true
        val videoTrack = mp.currentVideoTrack
        val width = videoTrack?.width ?: 0
        val height = videoTrack?.height ?: 0
        val fps = if (videoTrack != null && videoTrack.frameRateDen > 0) {
            videoTrack.frameRateNum.toFloat() / videoTrack.frameRateDen.toFloat()
        } else {
            0f
        }
        currentFps = fps
        surfaceRef?.get()?.let { view ->
            if (fps > 0f) applySurfaceFrameRate(view, fps)
        }

        val audioTrack = mp.audioTracks?.firstOrNull { it.id == mp.audioTrack }
        _events.tryEmit(
            EngineEvent.Opened(
                durationMs = mp.length.coerceAtLeast(0L),
                width = width,
                height = height,
                frameRate = fps,
                videoCodec = videoTrack?.codec.orEmpty(),
                audioCodec = audioTrack?.name.orEmpty(),
                hdrType = detectHdrType(mp.media),
            ),
        )
        emitTracks(mp)
    }

    private fun emitTracks(mp: MediaPlayer) {
        val currentAudio = mp.audioTrack
        val audio = mp.audioTracks?.map { track ->
            MediaTrackInfo(
                id = track.id,
                name = track.name ?: "Track ${track.id}",
                language = "",
                codec = "",
                isSelected = track.id == currentAudio,
            )
        }.orEmpty()

        val currentSub = mp.spuTrack
        val subs = mp.spuTracks?.map { track ->
            MediaTrackInfo(
                id = track.id,
                name = track.name ?: "Track ${track.id}",
                language = "",
                codec = "",
                isSelected = track.id == currentSub,
            )
        }.orEmpty()

        _events.tryEmit(EngineEvent.TracksChanged(audioTracks = audio, subtitleTracks = subs))
    }

    private fun detectHdrType(media: IMedia?): String {
        if (media == null) return ""
        return runCatching {
            val count = media.trackCount
            for (i in 0 until count) {
                val track = media.getTrack(i)
                if (track is IMedia.VideoTrack) {
                    val name = track.codec.orEmpty()
                    if (name.contains("dvhe", ignoreCase = true) || name.contains("dvh1", ignoreCase = true)) {
                        return@runCatching "Dolby Vision"
                    }
                }
            }
            ""
        }.getOrDefault("")
    }

    private fun hasHardwareVideoDecoder(): Boolean = runCatching {
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        infos.any { info ->
            !info.isEncoder &&
                info.isHardwareAccelerated &&
                info.supportedTypes.any { it.startsWith("video/", ignoreCase = true) }
        }
    }.getOrDefault(true)

    private fun applySurfaceFrameRate(surfaceView: SurfaceView, fps: Float) {
        if (fps <= 0f) return
        val surface = surfaceView.holder.surface
        if (surface != null && surface.isValid) {
            runCatching {
                surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        }
    }

    private fun clearSurfaceFrameRate(surfaceView: SurfaceView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val surface = surfaceView.holder.surface
            if (surface != null && surface.isValid) {
                runCatching {
                    surface.setFrameRate(0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                }
            }
        }
    }

    private fun closePfd() {
        runCatching { currentPfd?.close() }
        currentPfd = null
    }
}
