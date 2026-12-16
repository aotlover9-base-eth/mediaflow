package com.mediaflow.app.player.engine.libvlc

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.prefs.HwDecodeMode
import com.mediaflow.app.player.engine.ChapterInfo
import com.mediaflow.app.player.engine.EngineCapabilities
import com.mediaflow.app.player.engine.EngineEvent
import com.mediaflow.app.player.engine.EngineOpenOptions
import com.mediaflow.app.player.engine.EngineSource
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.engine.MediaTrackInfo
import com.mediaflow.app.player.engine.PlaybackEngine
import com.mediaflow.app.player.picture.AspectMode
import com.mediaflow.app.player.picture.AspectRatioMath
import com.mediaflow.app.player.picture.ColorMatrixMode
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.FilterSettings
import com.mediaflow.app.player.picture.ToneMappingConfig
import com.mediaflow.app.player.picture.UpscalingConfig
import com.mediaflow.app.player.picture.VideoTransformState
import com.mediaflow.app.player.subtitles.SubtitleEncodingOption
import com.mediaflow.app.player.subtitles.SubtitleFinder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IVLCVout
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * libVLC-backed PlaybackEngine implementation.
 * Only this package imports org.videolan.libvlc.*; native errors map to typed AppErrors.
 */
class LibVlcEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : PlaybackEngine {

    override val engineType: EngineType = EngineType.LIBVLC

    override val capabilities: EngineCapabilities = EngineCapabilities(
        maxPitchKeptRate = 4.0f,
        supportsFrameStep = true,
        supportsNativeFrameStep = false,
        supportsSnapshot = true,
        supportsMotionSmoothing = false,
        supportsSharpen = true,
        supportsToneMapping = false,
        supportsLiveFilters = false,
        supportsRotationAndFlip = false,
        supportsSubtitleDelay = true,
        supportsAudioDelay = true,
        supportsExternalSubtitles = true,
        supportsSubtitleStyling = false,
        supportsLoudnessNormalization = true,
    )

    private val _events = MutableSharedFlow<EngineEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: Flow<EngineEvent> = _events.asSharedFlow()

    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var equalizer: MediaPlayer.Equalizer? = null
    private var currentPfd: ParcelFileDescriptor? = null
    private var currentSourceUri: Uri? = null
    private var surfaceRef: WeakReference<SurfaceView>? = null
    @Volatile private var hasOpenedCurrentSource = false
    @Volatile private var currentFps = 0f
    @Volatile private var currentWidth = 0
    @Volatile private var currentHeight = 0
    private var lastSubtitleEncoding = SubtitleEncodingOption.AUTO
    private var lastFilterOptions = FilterSettings()

    private fun ensurePlayer(options: EngineOpenOptions? = null) {
        if (mediaPlayer != null && libVlc != null) return
        val vlcArgs = arrayListOf(
            "--no-drop-late-frames",
            "--no-skip-frames",
            "--audio-time-stretch",
            "--aout=audiotrack",
        )
        options?.let { opts ->
            vlcArgs.add("--subsdec-encoding=${opts.subtitleEncoding.mpvCodepage.uppercase()}")
        }
        val vlc = LibVLC(context, vlcArgs)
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
            vout.attachViews { _, width, height, visibleWidth, visibleHeight, sarNum, sarDen ->
                val resolvedW = if (visibleWidth > 0) visibleWidth else width
                val resolvedH = if (visibleHeight > 0) visibleHeight else height
                if (resolvedW > 0 && resolvedH > 0) {
                    onVideoLayoutUpdated(resolvedW, resolvedH, sarNum, sarDen)
                }
            }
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
                lastSubtitleEncoding = options.subtitleEncoding
                lastFilterOptions = options.filters
                ensurePlayer(options)
                val vlc = libVlc ?: return@withContext
                val mp = mediaPlayer ?: return@withContext

                hasOpenedCurrentSource = false
                currentSourceUri = source.uri
                currentFps = 0f
                currentWidth = 0
                currentHeight = 0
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

                applyMediaOptions(media, options)

                mp.media = media
                media.release()

                surfaceRef?.get()?.let { attachSurface(it) }
                mp.rate = options.speed.coerceIn(0.25f, 4.0f)
                mp.volume = options.volumePercent.coerceIn(0, 200)
                setAudioDelay(options.audioDelayMs)
                setSubtitleDelay(options.subtitleDelayMs)
                setAspect(options.transform)
                setLoudnessNormalization(options.loudnessNormalization)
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

    private fun applyMediaOptions(media: Media, options: EngineOpenOptions) {
        val filters = options.filters
        val activeFilters = mutableListOf<String>()
        if (!filters.isNeutral) {
            activeFilters.add("adjust")
            media.addOption(":brightness=${filters.toUnitScale(filters.brightness, 0f, 2f)}")
            media.addOption(":contrast=${filters.toUnitScale(filters.contrast, 0f, 2f)}")
            media.addOption(":saturation=${filters.toUnitScale(filters.saturation, 0f, 3f)}")
            media.addOption(":gamma=${filters.gammaScale()}")
            media.addOption(":hue=${filters.vlcHueDegrees().toInt()}")
        }
        val sharpenVal = if (options.upscaling.mode == com.mediaflow.app.data.prefs.UpscalingMode.SHARPEN) {
            options.upscaling.clampedStrength / 100f
        } else {
            filters.sharpnessNormalized()
        }
        if (sharpenVal > 0f) {
            activeFilters.add("sharpen")
            media.addOption(":sharpen-sigma=${(sharpenVal * 2f).coerceIn(0f, 2f)}")
        }
        if (activeFilters.isNotEmpty()) {
            media.addOption(":video-filter=${activeFilters.joinToString(":")}")
        }
        if (options.loudnessNormalization) {
            media.addOption(":audio-filter=normvol")
        }
        if (options.subtitleEncoding != SubtitleEncodingOption.AUTO) {
            media.addOption(":subsdec-encoding=${options.subtitleEncoding.charsetName}")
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
        runCatching { mediaPlayer?.setEqualizer(null) }
        equalizer = null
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
            mp.setTime(clamped, false)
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

    override fun setAudioTrack(trackId: Int) {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.audioTrack = trackId
            emitTracks(mp)
        }
    }

    override fun setSubtitleTrack(trackId: Int) {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.spuTrack = trackId
            emitTracks(mp)
        }
    }

    override fun addExternalSubtitle(uri: Uri, encoding: SubtitleEncodingOption): Boolean {
        val mp = mediaPlayer ?: return false
        lastSubtitleEncoding = encoding
        return runCatching {
            val added = mp.addSlave(IMedia.Slave.Type.Subtitle, uri, true)
            if (added) emitTracks(mp)
            added
        }.getOrDefault(false)
    }

    override fun setSubtitleEncoding(encoding: SubtitleEncodingOption) {
        lastSubtitleEncoding = encoding
    }

    override fun setSubtitleDelay(delayMs: Long) {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.spuDelay = delayMs.coerceIn(-60_000L, 60_000L) * 1000L
        }
    }

    override fun setAudioDelay(delayMs: Long) {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.audioDelay = delayMs.coerceIn(-5_000L, 5_000L) * 1000L
        }
    }

    override fun setAspect(transform: VideoTransformState) {
        val mp = mediaPlayer ?: return
        runCatching {
            val aspectStr = AspectRatioMath.toEngineAspectString(transform)
            mp.aspectRatio = aspectStr
            mp.videoScale = when (transform.aspectMode) {
                AspectMode.FIT -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                AspectMode.FILL -> MediaPlayer.ScaleType.SURFACE_FILL
                AspectMode.STRETCH -> MediaPlayer.ScaleType.SURFACE_FILL
                AspectMode.ORIGINAL -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
                else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
            }
        }
    }

    override fun setCrop(transform: VideoTransformState) {
        setAspect(transform)
    }

    override fun setFilters(filters: FilterSettings) {
        lastFilterOptions = filters
    }

    override fun setToneMapping(config: ToneMappingConfig) {
        // libVLC handles HDR-to-SDR automatically without runtime tone-mapping curve selection.
    }

    override fun setColorMatrixOverride(matrix: ColorMatrixMode, range: ColorRange) {
        // libVLC does not support runtime colormatrix property swaps without reopening.
    }

    override fun setUpscaling(config: UpscalingConfig) {
        // Applied on open via Media options.
    }

    override fun setLoudnessNormalization(enabled: Boolean) {
        val mp = mediaPlayer ?: return
        runCatching {
            if (enabled) {
                val eq = equalizer ?: MediaPlayer.Equalizer.create().also { equalizer = it }
                eq.preAmp = 4.0f
                mp.setEqualizer(eq)
            } else {
                mp.setEqualizer(null)
            }
        }
    }

    override fun selectChapter(chapterIndex: Int) {
        val mp = mediaPlayer ?: return
        runCatching {
            if (chapterIndex >= 0) {
                mp.chapter = chapterIndex
            }
        }
    }

    override fun frameStep(forward: Boolean): Boolean {
        val mp = mediaPlayer ?: return false
        if (mp.isPlaying) return false
        return runCatching {
            val stepMs = if (currentFps > 0f) (1000f / currentFps).roundToLong().coerceAtLeast(16L) else 33L
            val delta = if (forward) stepMs else -stepMs
            val duration = mp.length.coerceAtLeast(0L)
            val target = if (duration > 0L) {
                (mp.time + delta).coerceIn(0L, duration)
            } else {
                (mp.time + delta).coerceAtLeast(0L)
            }
            mp.setTime(target, false)
            _events.tryEmit(EngineEvent.PositionChanged(target, duration))
            true
        }.getOrDefault(false)
    }

    override suspend fun takeSnapshot(outputFile: File): AppResult<File> {
        val mp = mediaPlayer
        val surfaceView = surfaceRef?.get()
        val surface = surfaceView?.holder?.surface
        val targetW = when {
            currentWidth > 0 && currentHeight > 0 -> currentWidth.coerceAtMost(3840)
            surfaceView != null && surfaceView.width > 0 -> surfaceView.width
            else -> 1280
        }
        val targetH = when {
            currentWidth > 0 && currentHeight > 0 -> {
                val scale = targetW.toFloat() / currentWidth.toFloat()
                (currentHeight * scale).roundToInt().coerceAtLeast(1)
            }
            surfaceView != null && surfaceView.height > 0 -> surfaceView.height
            else -> 720
        }

        var capturedBitmap: Bitmap? = null
        if (surfaceView != null && surface != null && surface.isValid) {
            capturedBitmap = requestPixelCopy(surfaceView, surface, targetW, targetH)
        }
        if (capturedBitmap == null) {
            val posMs = runCatching { mp?.time?.coerceAtLeast(0L) ?: 0L }.getOrDefault(0L)
            capturedBitmap = captureFrameWithMetadataRetriever(posMs)
        }
        val bitmap = capturedBitmap
            ?: return AppResult.Failure(AppError.Unknown("Snapshot capture unavailable for this video surface"))

        return withContext(dispatchers.io) {
            try {
                outputFile.parentFile?.mkdirs()
                val format = if (outputFile.extension.equals("jpg", true) || outputFile.extension.equals("jpeg", true)) {
                    Bitmap.CompressFormat.JPEG
                } else {
                    Bitmap.CompressFormat.PNG
                }
                FileOutputStream(outputFile).use { out ->
                    bitmap.compress(format, 95, out)
                }
                AppResult.Success(outputFile)
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                    AppResult.Failure(AppError.StorageFull(msg))
                } else {
                    AppResult.Failure(AppError.Unknown(msg))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private suspend fun requestPixelCopy(
        surfaceView: SurfaceView,
        surface: Surface,
        width: Int,
        height: Int,
    ): Bitmap? {
        val candidate = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val viewResult = suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            runCatching {
                PixelCopy.request(
                    surfaceView,
                    candidate,
                    { resultCode -> if (cont.isActive) cont.resume(resultCode) },
                    handler,
                )
            }.onFailure {
                if (cont.isActive) cont.resume(PixelCopy.ERROR_UNKNOWN)
            }
        }
        if (viewResult == PixelCopy.SUCCESS) return candidate

        val surfaceResult = suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            runCatching {
                PixelCopy.request(
                    surface,
                    candidate,
                    { resultCode -> if (cont.isActive) cont.resume(resultCode) },
                    handler,
                )
            }.onFailure {
                if (cont.isActive) cont.resume(PixelCopy.ERROR_UNKNOWN)
            }
        }
        if (surfaceResult == PixelCopy.SUCCESS) return candidate

        LocalLog.w("LibVlcEngine", "PixelCopy failed (view=$viewResult, surface=$surfaceResult)")
        candidate.recycle()
        return null
    }

    private suspend fun captureFrameWithMetadataRetriever(positionMs: Long): Bitmap? = withContext(dispatchers.io) {
        val uri = currentSourceUri ?: return@withContext null
        val retriever = MediaMetadataRetriever()
        try {
            when (uri.scheme?.lowercase()) {
                "content", "file", null -> retriever.setDataSource(context, uri)
                "http", "https" -> retriever.setDataSource(uri.toString(), emptyMap())
                else -> return@withContext null
            }
            val timeUs = (positionMs.coerceAtLeast(0L)) * 1_000L
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (t: Throwable) {
            LocalLog.w("LibVlcEngine", "MediaMetadataRetriever snapshot fallback failed: ${t.message}")
            null
        } finally {
            runCatching { retriever.release() }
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
                } else if (currentWidth == 0 || currentHeight == 0) {
                    refreshVideoSize(mp)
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

            MediaPlayer.Event.Vout -> {
                if (event.voutCount > 0) {
                    refreshVideoSize(mp)
                }
            }

            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected,
            -> {
                refreshVideoSize(mp)
                emitTracks(mp)
            }
        }
    }

    private fun onVideoLayoutUpdated(width: Int, height: Int, sarNum: Int, sarDen: Int) {
        val mp = mediaPlayer
        val videoTrack = runCatching { mp?.currentVideoTrack }.getOrNull()
        val fps = if (videoTrack != null && videoTrack.frameRateDen > 0) {
            videoTrack.frameRateNum.toFloat() / videoTrack.frameRateDen.toFloat()
        } else {
            currentFps
        }
        val finalW = videoTrack?.width?.takeIf { it > 0 } ?: width
        val finalH = videoTrack?.height?.takeIf { it > 0 } ?: height
        if (finalW <= 0 || finalH <= 0) return

        currentWidth = finalW
        currentHeight = finalH
        if (fps > 0f && fps != currentFps) {
            currentFps = fps
            surfaceRef?.get()?.let { applySurfaceFrameRate(it, fps) }
        }
        _events.tryEmit(
            EngineEvent.VideoSizeChanged(
                width = finalW,
                height = finalH,
                frameRate = fps,
                videoCodec = videoTrack?.codec.orEmpty(),
                hdrType = detectHdrType(mp?.media),
                sarNum = (videoTrack?.sarNum?.takeIf { it > 0 } ?: sarNum).coerceAtLeast(1),
                sarDen = (videoTrack?.sarDen?.takeIf { it > 0 } ?: sarDen).coerceAtLeast(1),
            ),
        )
    }

    private fun refreshVideoSize(mp: MediaPlayer) {
        val videoTrack = runCatching { mp.currentVideoTrack }.getOrNull() ?: return
        val w = videoTrack.width
        val h = videoTrack.height
        if (w <= 0 || h <= 0) return
        val fps = if (videoTrack.frameRateDen > 0) {
            videoTrack.frameRateNum.toFloat() / videoTrack.frameRateDen.toFloat()
        } else {
            currentFps
        }
        if (w != currentWidth || h != currentHeight || (fps > 0f && currentFps == 0f)) {
            currentWidth = w
            currentHeight = h
            if (fps > 0f) {
                currentFps = fps
                surfaceRef?.get()?.let { applySurfaceFrameRate(it, fps) }
            }
            _events.tryEmit(
                EngineEvent.VideoSizeChanged(
                    width = w,
                    height = h,
                    frameRate = fps,
                    videoCodec = videoTrack.codec.orEmpty(),
                    hdrType = detectHdrType(mp.media),
                    sarNum = videoTrack.sarNum.takeIf { it > 0 } ?: 1,
                    sarDen = videoTrack.sarDen.takeIf { it > 0 } ?: 1,
                ),
            )
        }
    }

    private fun emitOpenedEvent(mp: MediaPlayer) {
        hasOpenedCurrentSource = true
        val videoTrack = mp.currentVideoTrack
        val width = videoTrack?.width ?: 0
        val height = videoTrack?.height ?: 0
        currentWidth = width
        currentHeight = height
        val fps = if (videoTrack != null && videoTrack.frameRateDen > 0) {
            videoTrack.frameRateNum.toFloat() / videoTrack.frameRateDen.toFloat()
        } else {
            0f
        }
        currentFps = fps
        surfaceRef?.get()?.let { view ->
            if (fps > 0f) applySurfaceFrameRate(view, fps)
        }

        val audioDesc = mp.audioTracks?.firstOrNull { it.id == mp.audioTrack }
        val media = mp.media
        val audioMeta = findTrackMeta(media, IMedia.Track.Type.Audio, mp.audioTrack)
        val hasVideoTrack = (width > 0 && height > 0) ||
            (runCatching { mp.videoTracksCount }.getOrDefault(0) > 0) ||
            hasMediaVideoTrack(media)

        _events.tryEmit(
            EngineEvent.Opened(
                durationMs = mp.length.coerceAtLeast(0L),
                width = width,
                height = height,
                frameRate = fps,
                videoCodec = videoTrack?.codec.orEmpty(),
                audioCodec = audioMeta?.codec?.takeIf { it.isNotBlank() } ?: audioDesc?.name.orEmpty(),
                hdrType = detectHdrType(media),
                bitrate = videoTrack?.bitrate?.toLong() ?: 0L,
                sarNum = videoTrack?.sarNum?.takeIf { it > 0 } ?: 1,
                sarDen = videoTrack?.sarDen?.takeIf { it > 0 } ?: 1,
                hasVideoTrack = hasVideoTrack,
            ),
        )
        emitTracks(mp)
        emitChapters(mp)
    }

    private fun hasMediaVideoTrack(media: IMedia?): Boolean {
        if (media == null) return false
        return runCatching {
            val count = media.trackCount
            for (i in 0 until count) {
                if (media.getTrack(i).type == IMedia.Track.Type.Video) return@runCatching true
            }
            false
        }.getOrDefault(false)
    }

    private fun emitTracks(mp: MediaPlayer) {
        val media = mp.media
        val currentAudio = mp.audioTrack
        val hasVideoTrack = (currentWidth > 0 && currentHeight > 0) ||
            (runCatching { mp.videoTracksCount }.getOrDefault(0) > 0) ||
            hasMediaVideoTrack(media)
        val audio = mp.audioTracks?.map { track ->
            val meta = findTrackMeta(media, IMedia.Track.Type.Audio, track.id) as? IMedia.AudioTrack
            MediaTrackInfo(
                id = track.id,
                name = track.name ?: "Track ${track.id}",
                language = meta?.language.orEmpty(),
                codec = meta?.codec.orEmpty(),
                isSelected = track.id == currentAudio,
                channels = meta?.channels ?: 0,
            )
        }.orEmpty()

        val currentSub = mp.spuTrack
        val subs = mp.spuTracks?.map { track ->
            val meta = findTrackMeta(media, IMedia.Track.Type.Text, track.id) as? IMedia.SubtitleTrack
            val codec = meta?.codec.orEmpty()
            val name = track.name ?: "Track ${track.id}"
            val isImage = SubtitleFinder.isImageSubtitleCodec(codec) || SubtitleFinder.isImageSubtitleCodec(name)
            MediaTrackInfo(
                id = track.id,
                name = name,
                language = meta?.language.orEmpty(),
                codec = codec,
                isSelected = track.id == currentSub,
                isForced = name.contains("forced", ignoreCase = true),
                isImageSubtitle = isImage,
                format = codec,
            )
        }.orEmpty()

        _events.tryEmit(
            EngineEvent.TracksChanged(
                audioTracks = audio,
                subtitleTracks = subs,
                hasVideoTrack = hasVideoTrack,
            ),
        )
    }

    private fun emitChapters(mp: MediaPlayer) {
        val raw = runCatching { mp.getChapters(-1) }.getOrNull() ?: return
        val chapters = raw.mapIndexed { index, chapter ->
            ChapterInfo(
                index = index,
                title = chapter.name?.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}",
                startMs = chapter.timeOffset.coerceAtLeast(0L),
                endMs = (chapter.timeOffset + chapter.duration).coerceAtLeast(0L),
            )
        }
        _events.tryEmit(EngineEvent.ChaptersChanged(chapters))
    }

    private fun findTrackMeta(media: IMedia?, type: Int, id: Int): IMedia.Track? {
        if (media == null) return null
        return runCatching {
            val count = media.trackCount
            for (i in 0 until count) {
                val track = media.getTrack(i)
                if (track.type == type && track.id == id) return@runCatching track
            }
            null
        }.getOrNull()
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
