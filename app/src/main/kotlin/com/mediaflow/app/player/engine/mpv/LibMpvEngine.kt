package com.mediaflow.app.player.engine.mpv

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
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
import com.mediaflow.app.player.subtitles.SubtitleStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.lang.ref.WeakReference
import javax.inject.Inject
import kotlin.math.ln
import kotlin.math.roundToLong

/**
 * libmpv-backed PlaybackEngine using dev.jdtech.mpv.MPVLib.
 * Provides full live picture filters, HDR tone-mapping, color matrix override, shader sharpen,
 * native frame stepping, ASS/SRT styling, and native-resolution snapshots.
 */
class LibMpvEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : PlaybackEngine, MPVLib.EventObserver {

    override val engineType: EngineType = EngineType.LIBMPV

    override val capabilities: EngineCapabilities = EngineCapabilities(
        maxPitchKeptRate = 4.0f,
        supportsFrameStep = true,
        supportsNativeFrameStep = true,
        supportsSnapshot = true,
        supportsMotionSmoothing = false,
        supportsSharpen = true,
        supportsToneMapping = true,
        supportsLiveFilters = true,
        supportsRotationAndFlip = true,
        supportsSubtitleDelay = true,
        supportsAudioDelay = true,
        supportsExternalSubtitles = true,
        supportsSubtitleStyling = true,
        supportsLoudnessNormalization = true,
    )

    private val _events = MutableSharedFlow<EngineEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: Flow<EngineEvent> = _events.asSharedFlow()

    private var mpv: MPVLib? = null
    private var currentPfd: ParcelFileDescriptor? = null
    private var surfaceRef: WeakReference<SurfaceView>? = null
    private var hasOpenedCurrentSource = false
    private var currentFps = 0f
    private var durationMsCached = 0L
    private var currentTransform = VideoTransformState()
    private var currentMatrix = ColorMatrixMode.AUTO
    private var currentRange = ColorRange.AUTO
    private var currentFilters = FilterSettings()
    private var currentUpscaling = UpscalingConfig()

    private fun ensureMpv(options: EngineOpenOptions? = null) {
        if (mpv != null) return
        val instance = MPVLib.create(context.applicationContext)
            ?: throw IllegalStateException("Failed to create MPVLib instance")
        instance.setOptionString("vo", "gpu")
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("ao", "audiotrack,opensles")
        instance.setOptionString("hwdec-codecs", "all")
        val hwdec = when (options?.hwDecodeMode ?: HwDecodeMode.AUTO) {
            HwDecodeMode.AUTO -> "mediacodec-copy"
            HwDecodeMode.HARDWARE -> "mediacodec"
            HwDecodeMode.SOFTWARE -> "no"
        }
        instance.setOptionString("hwdec", hwdec)
        instance.setOptionString("audio-pitch-correction", "yes")
        instance.setOptionString("volume-max", "200")
        instance.setOptionString("keep-open", "no")
        instance.setOptionString("sub-auto", "no")
        instance.setOptionString("dither-depth", "auto")
        instance.setOptionString("scale", options?.upscaling?.toMpvScale() ?: "lanczos")
        instance.setOptionString("cscale", "lanczos")
        instance.setOptionString("dscale", "mitchell")
        instance.setOptionString("cache", "yes")
        instance.setOptionString("demuxer-max-bytes", (64 * 1024 * 1024).toString())
        instance.setOptionString("demuxer-max-back-bytes", (32 * 1024 * 1024).toString())
        instance.init()

        instance.addObserver(this)
        instance.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("track-list/count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("chapter-list/count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("drop-frame-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv = instance
    }

    override fun attachSurface(surfaceView: SurfaceView) {
        surfaceRef = WeakReference(surfaceView)
        val instance = mpv ?: return
        val surface = surfaceView.holder.surface
        if (surface != null && surface.isValid) {
            runCatching {
                instance.attachSurface(surface)
                if (surfaceView.width > 0 && surfaceView.height > 0) {
                    instance.setPropertyString("android-surface-size", "${surfaceView.width}x${surfaceView.height}")
                }
                if (currentFps > 0f) {
                    applySurfaceFrameRate(surfaceView, currentFps)
                }
            }.onFailure { err ->
                LocalLog.w("LibMpvEngine", "Surface attach warning: ${err.message}")
            }
        }
    }

    override fun detachSurface() {
        surfaceRef?.get()?.let { clearSurfaceFrameRate(it) }
        surfaceRef = null
        runCatching { mpv?.detachSurface() }
    }

    override fun updateSurfaceSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        runCatching {
            mpv?.setPropertyString("android-surface-size", "${width}x${height}")
        }
    }

    override suspend fun open(source: EngineSource, options: EngineOpenOptions) {
        withContext(dispatchers.main) {
            try {
                ensureMpv(options)
                val instance = mpv ?: return@withContext

                hasOpenedCurrentSource = false
                currentFps = 0f
                durationMsCached = 0L
                currentTransform = options.transform
                currentMatrix = options.colorMatrix
                currentRange = options.colorRange
                currentFilters = options.filters
                currentUpscaling = options.upscaling

                closePfd()
                surfaceRef?.get()?.let { attachSurface(it) }

                val hwdec = when (options.hwDecodeMode) {
                    HwDecodeMode.AUTO -> "mediacodec-copy"
                    HwDecodeMode.HARDWARE -> "mediacodec"
                    HwDecodeMode.SOFTWARE -> "no"
                }
                instance.setPropertyString("hwdec", hwdec)
                instance.setPropertyString("tls-verify", if (source.allowUntrustedCert) "no" else "yes")
                instance.setPropertyDouble("speed", options.speed.coerceIn(0.25f, 4.0f).toDouble())
                instance.setPropertyInt("volume", options.volumePercent.coerceIn(0, 200))
                instance.setPropertyBoolean("pause", false)

                applyAllOptions(options)

                val loadTarget = when (source.uri.scheme?.lowercase()) {
                    "content" -> {
                        val pfd = context.contentResolver.openFileDescriptor(source.uri, "r")
                            ?: throw FileNotFoundException("Unable to open content URI")
                        currentPfd = pfd
                        "fd://${pfd.fd}"
                    }
                    else -> source.uri.toString()
                }

                instance.command(arrayOf("loadfile", loadTarget, "replace"))
            } catch (fnf: FileNotFoundException) {
                LocalLog.w("LibMpvEngine", "File not found: ${source.uri}", fnf)
                _events.tryEmit(EngineEvent.Error(AppError.NotFound(fnf.message)))
            } catch (se: SecurityException) {
                LocalLog.w("LibMpvEngine", "Permission missing for ${source.uri}", se)
                _events.tryEmit(EngineEvent.Error(AppError.PermissionMissing(se.message)))
            } catch (t: Throwable) {
                LocalLog.e("LibMpvEngine", "Failed opening media in libmpv", t)
                _events.tryEmit(EngineEvent.Error(AppError.Unknown(t.message)))
            }
        }
    }

    private fun applyAllOptions(options: EngineOpenOptions) {
        setFilters(options.filters)
        setToneMapping(options.toneMapping)
        setColorMatrixOverride(options.colorMatrix, options.colorRange)
        setUpscaling(options.upscaling)
        setAspect(options.transform)
        setSubtitleStyle(options.subtitleStyle)
        setSubtitleEncoding(options.subtitleEncoding)
        setSubtitleDelay(options.subtitleDelayMs)
        setAudioDelay(options.audioDelayMs)
        setLoudnessNormalization(options.loudnessNormalization)
    }

    override fun play() {
        runCatching { mpv?.setPropertyBoolean("pause", false) }
            .onFailure { _events.tryEmit(EngineEvent.Error(AppError.Unknown(it.message))) }
    }

    override fun pause() {
        runCatching { mpv?.setPropertyBoolean("pause", true) }
    }

    override fun stop() {
        surfaceRef?.get()?.let { clearSurfaceFrameRate(it) }
        currentFps = 0f
        runCatching { mpv?.command(arrayOf("stop")) }
        closePfd()
    }

    override fun release() {
        detachSurface()
        runCatching {
            mpv?.removeObserver(this)
            mpv?.destroy()
        }
        mpv = null
        closePfd()
    }

    override fun seekTo(positionMs: Long) {
        val sec = (positionMs.coerceAtLeast(0L) / 1000.0)
        runCatching {
            mpv?.command(arrayOf("seek", sec.toString(), "absolute+exact"))
        }
    }

    override fun setRate(rate: Float): Boolean {
        val clamped = rate.coerceIn(0.25f, 4.0f)
        return runCatching {
            mpv?.setPropertyDouble("speed", clamped.toDouble())
            mpv != null
        }.getOrDefault(false)
    }

    override fun setVolume(volumePercent: Int) {
        runCatching {
            mpv?.setPropertyInt("volume", volumePercent.coerceIn(0, 200))
        }
    }

    override fun setAudioTrack(trackId: Int) {
        runCatching {
            if (trackId < 0) {
                mpv?.setPropertyString("aid", "no")
            } else {
                mpv?.setPropertyInt("aid", trackId)
            }
            emitTracks()
        }
    }

    override fun setSubtitleTrack(trackId: Int) {
        runCatching {
            if (trackId < 0) {
                mpv?.setPropertyString("sid", "no")
            } else {
                mpv?.setPropertyInt("sid", trackId)
            }
            emitTracks()
        }
    }

    override fun addExternalSubtitle(uri: Uri, encoding: SubtitleEncodingOption): Boolean {
        val instance = mpv ?: return false
        setSubtitleEncoding(encoding)
        return runCatching {
            val target = when (uri.scheme?.lowercase()) {
                "file" -> uri.path ?: uri.toString()
                else -> uri.toString()
            }
            instance.command(arrayOf("sub-add", target, "select"))
            emitTracks()
            true
        }.getOrDefault(false)
    }

    override fun setSubtitleEncoding(encoding: SubtitleEncodingOption) {
        runCatching {
            mpv?.setPropertyString("sub-codepage", encoding.mpvCodepage)
        }
    }

    override fun setSubtitleStyle(style: SubtitleStyle) {
        val instance = mpv ?: return
        val clamped = style.clamped()
        runCatching {
            instance.setPropertyString("sub-font", clamped.fontFamily)
            instance.setPropertyDouble("sub-font-size", (clamped.fontSizeSp * 2.2).toDouble())
            instance.setPropertyString("sub-color", clamped.toMpvColor(clamped.textColorArgb))
            instance.setPropertyString("sub-border-color", clamped.toMpvColor(clamped.outlineColorArgb))
            instance.setPropertyDouble("sub-border-size", clamped.outlineWidthDp.toDouble())
            instance.setPropertyDouble("sub-shadow-offset", if (clamped.shadowEnabled) 1.5 else 0.0)
            instance.setPropertyString(
                "sub-back-color",
                clamped.toMpvColor(clamped.backgroundColorArgb, clamped.backgroundOpacity),
            )
            instance.setPropertyInt("sub-pos", clamped.verticalPositionPercent)
            instance.setPropertyString("sub-ass-override", if (clamped.overrideAssStyles) "force" else "no")
        }
    }

    override fun setSubtitleDelay(delayMs: Long) {
        runCatching {
            mpv?.setPropertyDouble("sub-delay", delayMs.coerceIn(-60_000L, 60_000L) / 1000.0)
        }
    }

    override fun setAudioDelay(delayMs: Long) {
        runCatching {
            mpv?.setPropertyDouble("audio-delay", delayMs.coerceIn(-5_000L, 5_000L) / 1000.0)
        }
    }

    override fun setAspect(transform: VideoTransformState) {
        currentTransform = transform
        val instance = mpv ?: return
        runCatching {
            val aspectStr = AspectRatioMath.toEngineAspectString(transform) ?: "-1"
            instance.setPropertyString("video-aspect-override", aspectStr)
            instance.setPropertyString(
                "keepaspect",
                if (transform.aspectMode == AspectMode.STRETCH) "no" else "yes",
            )
            instance.setPropertyDouble(
                "panscan",
                if (transform.aspectMode == AspectMode.FILL) 1.0 else 0.0,
            )
            instance.setPropertyInt("video-rotate", transform.rotationDegrees)
            rebuildVideoFilterChain()
        }
    }

    override fun setZoom(zoom: Float) {
        val clamped = zoom.coerceIn(VideoTransformState.MIN_ZOOM, VideoTransformState.MAX_ZOOM)
        currentTransform = currentTransform.withZoom(clamped)
        runCatching {
            val log2Zoom = ln(clamped.toDouble()) / ln(2.0)
            mpv?.setPropertyDouble("video-zoom", log2Zoom)
        }
    }

    override fun setPan(panX: Float, panY: Float) {
        currentTransform = currentTransform.copy(panX = panX, panY = panY)
        runCatching {
            mpv?.setPropertyDouble("video-pan-x", panX.toDouble().coerceIn(-1.0, 1.0))
            mpv?.setPropertyDouble("video-pan-y", panY.toDouble().coerceIn(-1.0, 1.0))
        }
    }

    override fun setCrop(transform: VideoTransformState) = setAspect(transform)

    override fun setRotation(degrees: Int) {
        currentTransform = currentTransform.withRotation(degrees)
        runCatching {
            mpv?.setPropertyInt("video-rotate", currentTransform.rotationDegrees)
        }
    }

    override fun setFlip(horizontal: Boolean, vertical: Boolean) {
        currentTransform = currentTransform.copy(flipHorizontal = horizontal, flipVertical = vertical)
        rebuildVideoFilterChain()
    }

    override fun setFilters(filters: FilterSettings) {
        currentFilters = filters
        val instance = mpv ?: return
        val clamped = filters.clamped()
        runCatching {
            instance.setPropertyInt("brightness", clamped.brightness)
            instance.setPropertyInt("contrast", clamped.contrast)
            instance.setPropertyInt("saturation", clamped.saturation)
            instance.setPropertyInt("gamma", clamped.gamma)
            instance.setPropertyInt("hue", clamped.hue)
            applyCombinedSharpen()
        }
    }

    override fun setToneMapping(config: ToneMappingConfig) {
        val instance = mpv ?: return
        runCatching {
            instance.setPropertyString("tone-mapping", config.toMpvToneMappingAlgorithm())
            config.toMpvToneMappingParam()?.let {
                instance.setPropertyString("tone-mapping-param", it)
            }
            instance.setPropertyString(
                "target-colorspace-hint",
                if (config.hdrOutputEnabled && config.deviceSupportsHdr) "yes" else "no",
            )
        }
    }

    override fun setColorMatrixOverride(matrix: ColorMatrixMode, range: ColorRange) {
        currentMatrix = matrix
        currentRange = range
        runCatching {
            mpv?.setPropertyString("video-output-levels", range.mpvValue)
        }
        rebuildVideoFilterChain()
    }

    override fun setUpscaling(config: UpscalingConfig) {
        currentUpscaling = config
        val instance = mpv ?: return
        runCatching {
            instance.setPropertyString("scale", config.toMpvScale())
            applyCombinedSharpen()
        }
    }

    override fun setLoudnessNormalization(enabled: Boolean) {
        runCatching {
            mpv?.setPropertyString(
                "af",
                if (enabled) "lavfi=[loudnorm=I=-16:TP=-1.5:LRA=11]" else "",
            )
        }
    }

    override fun selectChapter(chapterIndex: Int) {
        runCatching {
            if (chapterIndex >= 0) {
                mpv?.setPropertyInt("chapter", chapterIndex)
            }
        }
    }

    override fun frameStep(forward: Boolean): Boolean {
        val instance = mpv ?: return false
        val isPaused = instance.getPropertyBoolean("pause") ?: false
        if (!isPaused) return false
        return runCatching {
            instance.command(arrayOf(if (forward) "frame-step" else "frame-back-step"))
            true
        }.getOrDefault(false)
    }

    override suspend fun takeSnapshot(outputFile: File): AppResult<File> {
        val instance = mpv ?: return AppResult.Failure(AppError.Unsupported("libmpv is not initialized"))
        return withContext(dispatchers.io) {
            try {
                outputFile.parentFile?.mkdirs()
                val fmt = if (outputFile.extension.equals("jpg", true) || outputFile.extension.equals("jpeg", true)) {
                    "jpg"
                } else {
                    "png"
                }
                instance.setPropertyString("screenshot-format", fmt)
                instance.command(arrayOf("screenshot-to-file", outputFile.absolutePath, "video"))
                var attempts = 0
                while ((!outputFile.exists() || outputFile.length() == 0L) && attempts < 10) {
                    delay(50L)
                    attempts++
                }
                if (outputFile.exists() && outputFile.length() > 0L) {
                    AppResult.Success(outputFile)
                } else {
                    AppResult.Failure(AppError.Unknown("libmpv did not produce a snapshot file"))
                }
            } catch (t: Throwable) {
                val msg = t.message.orEmpty()
                if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                    AppResult.Failure(AppError.StorageFull(msg))
                } else {
                    AppResult.Failure(AppError.Unknown(msg))
                }
            }
        }
    }

    private fun applyCombinedSharpen() {
        val upscalingSharpen = currentUpscaling.toMpvSharpenValue()
        val filterSharpen = currentFilters.sharpnessNormalized() * 1.5f
        val combined = maxOf(upscalingSharpen, filterSharpen).toDouble()
        runCatching {
            mpv?.setPropertyDouble("sharpen", combined)
        }
    }

    private fun rebuildVideoFilterChain() {
        val instance = mpv ?: return
        val filters = mutableListOf<String>()
        if (currentTransform.flipHorizontal) filters.add("hflip")
        if (currentTransform.flipVertical) filters.add("vflip")
        if (currentMatrix != ColorMatrixMode.AUTO) {
            filters.add("format=colormatrix=${currentMatrix.mpvValue}")
        }
        runCatching {
            instance.setPropertyString("vf", filters.joinToString(","))
        }
    }

    override fun event(eventId: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                emitOpenedEvent()
            }
            MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> {
                if (!hasOpenedCurrentSource) {
                    emitOpenedEvent()
                }
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                _events.tryEmit(EngineEvent.BufferingChanged(isBuffering = false, percent = 100f))
            }
        }
    }

    override fun eventEndFile(reason: Int, error: Int) {
        when (reason) {
            0 -> { // MPV_END_FILE_REASON_EOF
                _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = false))
                _events.tryEmit(EngineEvent.Ended)
            }
            4 -> { // MPV_END_FILE_REASON_ERROR
                LocalLog.e("LibMpvEngine", "libmpv end-file error=$error")
                _events.tryEmit(EngineEvent.Error(AppError.Corrupt("Playback failed in libmpv ($error)")))
            }
        }
    }

    override fun eventProperty(property: String) {
        when (property) {
            "track-list/count" -> emitTracks()
            "chapter-list/count" -> emitChapters()
        }
    }

    override fun eventProperty(property: String, value: Long) {
        when (property) {
            "track-list/count" -> emitTracks()
            "chapter-list/count" -> emitChapters()
            "video-params/w", "video-params/h" -> emitVideoSizeUpdate()
            "drop-frame-count" -> {
                if (value > 0L) {
                    _events.tryEmit(EngineEvent.FrameDropWarning(value))
                }
            }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "duration" -> {
                durationMsCached = (value * 1000.0).roundToLong().coerceAtLeast(0L)
            }
            "time-pos" -> {
                val posMs = (value * 1000.0).roundToLong().coerceAtLeast(0L)
                _events.tryEmit(EngineEvent.PositionChanged(posMs, durationMsCached))
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = !value))
            "paused-for-cache" -> _events.tryEmit(EngineEvent.BufferingChanged(isBuffering = value, percent = if (value) 0f else 100f))
        }
    }

    override fun eventProperty(property: String, value: String) = Unit

    private fun emitOpenedEvent() {
        val instance = mpv ?: return
        hasOpenedCurrentSource = true
        val durationSec = instance.getPropertyDouble("duration") ?: 0.0
        durationMsCached = (durationSec * 1000.0).roundToLong().coerceAtLeast(0L)
        val width = instance.getPropertyInt("width") ?: instance.getPropertyInt("video-params/w") ?: 0
        val height = instance.getPropertyInt("height") ?: instance.getPropertyInt("video-params/h") ?: 0
        val fps = (instance.getPropertyDouble("container-fps")
            ?: instance.getPropertyDouble("estimated-vf-fps")
            ?: 0.0).toFloat()
        currentFps = fps
        surfaceRef?.get()?.let { view ->
            if (fps > 0f) applySurfaceFrameRate(view, fps)
        }

        val vCodec = instance.getPropertyString("video-codec").orEmpty()
        val aCodec = instance.getPropertyString("audio-codec-name")
            ?: instance.getPropertyString("audio-codec").orEmpty()
        val transfer = instance.getPropertyString("video-params/gamma").orEmpty()
        val primaries = instance.getPropertyString("video-params/primaries").orEmpty()
        val matrix = instance.getPropertyString("video-params/colormatrix").orEmpty()
        val range = instance.getPropertyString("video-params/colorlevels").orEmpty()
        val container = instance.getPropertyString("file-format").orEmpty()
        val bitrate = (instance.getPropertyDouble("video-bitrate") ?: 0.0).roundToLong()

        val hdrType = detectHdrType(vCodec, transfer)
        val hasVideoTrack = (width > 0 && height > 0) || hasMpvVideoTrack(instance)

        _events.tryEmit(
            EngineEvent.Opened(
                durationMs = durationMsCached,
                width = width,
                height = height,
                frameRate = fps,
                videoCodec = vCodec,
                audioCodec = aCodec,
                hdrType = hdrType,
                container = container,
                bitrate = bitrate,
                colorMatrix = matrix,
                colorRange = range,
                colorPrimaries = primaries,
                colorTransfer = transfer,
                hasVideoTrack = hasVideoTrack,
            ),
        )
        _events.tryEmit(EngineEvent.PlayStateChanged(isPlaying = !(instance.getPropertyBoolean("pause") ?: false)))
        emitTracks()
        emitChapters()
    }

    private fun emitVideoSizeUpdate() {
        val instance = mpv ?: return
        val w = instance.getPropertyInt("video-params/w") ?: instance.getPropertyInt("width") ?: 0
        val h = instance.getPropertyInt("video-params/h") ?: instance.getPropertyInt("height") ?: 0
        if (w <= 0 || h <= 0) return
        val fps = (instance.getPropertyDouble("container-fps")
            ?: instance.getPropertyDouble("estimated-vf-fps")
            ?: 0.0).toFloat()
        if (fps > 0f && fps != currentFps) {
            currentFps = fps
            surfaceRef?.get()?.let { applySurfaceFrameRate(it, fps) }
        }
        val vCodec = instance.getPropertyString("video-codec").orEmpty()
        val transfer = instance.getPropertyString("video-params/gamma").orEmpty()
        _events.tryEmit(
            EngineEvent.VideoSizeChanged(
                width = w,
                height = h,
                frameRate = fps,
                videoCodec = vCodec,
                hdrType = detectHdrType(vCodec, transfer),
            ),
        )
    }

    private fun hasMpvVideoTrack(instance: MPVLib): Boolean {
        val count = instance.getPropertyInt("track-list/count") ?: 0
        for (i in 0 until count) {
            if (instance.getPropertyString("track-list/$i/type") == "video") return true
        }
        return false
    }

    private fun emitTracks() {
        val instance = mpv ?: return
        val count = instance.getPropertyInt("track-list/count") ?: 0
        val audio = mutableListOf<MediaTrackInfo>()
        val subs = mutableListOf<MediaTrackInfo>()
        var hasVideo = false
        for (i in 0 until count) {
            val type = instance.getPropertyString("track-list/$i/type").orEmpty()
            val id = instance.getPropertyInt("track-list/$i/id") ?: continue
            val title = instance.getPropertyString("track-list/$i/title").orEmpty()
            val lang = instance.getPropertyString("track-list/$i/lang").orEmpty()
            val codec = instance.getPropertyString("track-list/$i/codec").orEmpty()
            val selected = instance.getPropertyBoolean("track-list/$i/selected") ?: false
            val isDefault = instance.getPropertyBoolean("track-list/$i/default") ?: false
            val isForced = instance.getPropertyBoolean("track-list/$i/forced") ?: false
            val channels = instance.getPropertyInt("track-list/$i/demux-channel-count") ?: 0
            val label = title.ifBlank { lang.ifBlank { "Track $id" } }

            when (type) {
                "video" -> hasVideo = true
                "audio" -> audio.add(
                    MediaTrackInfo(
                        id = id,
                        name = label,
                        language = lang,
                        codec = codec,
                        isSelected = selected,
                        isDefault = isDefault,
                        channels = channels,
                    ),
                )
                "sub" -> subs.add(
                    MediaTrackInfo(
                        id = id,
                        name = label,
                        language = lang,
                        codec = codec,
                        isSelected = selected,
                        isDefault = isDefault,
                        isForced = isForced,
                        isImageSubtitle = SubtitleFinder.isImageSubtitleCodec(codec),
                        format = codec,
                    ),
                )
            }
        }
        _events.tryEmit(
            EngineEvent.TracksChanged(
                audioTracks = audio,
                subtitleTracks = subs,
                hasVideoTrack = hasVideo,
            ),
        )
    }

    private fun emitChapters() {
        val instance = mpv ?: return
        val count = instance.getPropertyInt("chapter-list/count") ?: 0
        val chapters = (0 until count).map { i ->
            val title = instance.getPropertyString("chapter-list/$i/title").orEmpty()
                .ifBlank { "Chapter ${i + 1}" }
            val startSec = instance.getPropertyDouble("chapter-list/$i/time") ?: 0.0
            ChapterInfo(
                index = i,
                title = title,
                startMs = (startSec * 1000.0).roundToLong().coerceAtLeast(0L),
            )
        }
        _events.tryEmit(EngineEvent.ChaptersChanged(chapters))
    }

    private fun detectHdrType(codec: String, transfer: String): String {
        val c = codec.lowercase()
        val t = transfer.lowercase()
        return when {
            c.contains("dvhe") || c.contains("dvh1") || t.contains("dolby") -> "Dolby Vision"
            t.contains("pq") || t.contains("smpte2084") -> "HDR10"
            t.contains("hlg") || t.contains("arib-std-b67") -> "HLG"
            else -> ""
        }
    }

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
