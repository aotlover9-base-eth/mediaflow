package com.mediaflow.app.player.controller

import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.view.Display
import android.view.SurfaceView
import com.mediaflow.app.R
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.history.HistoryRepository
import com.mediaflow.app.data.history.ResumeRepository
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.markers.SkipMarkerKind
import com.mediaflow.app.data.markers.SkipMarkerRepository
import com.mediaflow.app.data.markers.SkipMarkers
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.HwDecodeMode
import com.mediaflow.app.data.prefs.ScreenshotFormat
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.player.engine.EngineEvent
import com.mediaflow.app.player.engine.EngineFactory
import com.mediaflow.app.player.engine.EngineOpenOptions
import com.mediaflow.app.player.engine.EngineSource
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.engine.PlaybackEngine
import com.mediaflow.app.player.picture.AspectMode
import com.mediaflow.app.player.picture.ColorMatrixMode
import com.mediaflow.app.player.picture.ColorMatrixResolver
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.CustomAspectRatio
import com.mediaflow.app.player.picture.CropMode
import com.mediaflow.app.player.picture.FilterPreset
import com.mediaflow.app.player.picture.FilterSettings
import com.mediaflow.app.player.picture.MotionSmoothingConfig
import com.mediaflow.app.player.picture.ToneMappingConfig
import com.mediaflow.app.player.picture.UpscalingConfig
import com.mediaflow.app.player.picture.VideoTransformState
import com.mediaflow.app.player.subtitles.SubtitleEncodingOption
import com.mediaflow.app.player.subtitles.SubtitleFinder
import com.mediaflow.app.player.subtitles.SubtitleStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Single owner of PlaybackEngine. Publishes immutable PlaybackState for UI, MediaSession,
 * notifications, and widgets, and coordinates engine switching/fallback, picture pipeline,
 * A-B repeat, sleep timer, skip markers, frame step, snapshots, and resume/history persistence.
 */
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engineFactory: EngineFactory,
    private val settingsStore: SettingsStore,
    private val resumeRepository: ResumeRepository,
    private val historyRepository: HistoryRepository,
    private val videoRepository: VideoRepository,
    private val skipMarkerRepository: SkipMarkerRepository,
    private val dispatchers: DispatcherProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)

    private var activeEngine: PlaybackEngine = engineFactory.create(EngineType.LIBVLC)
    private var engineEventsJob: Job? = null
    private var surfaceRef: WeakReference<SurfaceView>? = null

    private val _state = MutableStateFlow(
        PlaybackState(
            engineType = activeEngine.engineType,
            capabilities = activeEngine.capabilities,
            deviceSupportsHdr = detectHdrDisplaySupport(),
        ),
    )
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<ControllerNotice>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val notices: Flow<ControllerNotice> = _notices.asSharedFlow()

    private val picturePrefs by lazy {
        context.getSharedPreferences(PREFS_PICTURE_DEFAULTS, Context.MODE_PRIVATE)
    }
    private val fileOverridePrefs by lazy {
        context.getSharedPreferences(PREFS_FILE_OVERRIDES, Context.MODE_PRIVATE)
    }

    private var currentSettings = AppSettings()
    private var pendingStartPositionMs = 0L
    private var pendingResumePaused = false
    private var hasOpenedCurrent = false
    private var engineFallbackAttempted = false
    private var midPlaybackRetried = false
    private var activeHistoryId: Long? = null
    private var rateBeforeTemp: Float? = null
    private var baseVolumeBeforeFade: Int? = null
    private var autoTracksAppliedForCurrent = false
    private var lastAutoCreditsTriggeredMediaId: String? = null
    private var lastObservedSkipKind: SkipMarkerKind? = null
    private var dismissedSkipKind: SkipMarkerKind? = null

    private var openTimeoutJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var historyStartJob: Job? = null
    private var historyPauseCloseJob: Job? = null
    private var retryJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var skipMarkersJob: Job? = null
    private var skipPromptHideJob: Job? = null
    private var autoPlayCountdownJob: Job? = null

    private var onPlaybackActiveCallback: (() -> Unit)? = null

    init {
        subscribeToActiveEngine()
        scope.launch {
            settingsStore.settings.collect { settings ->
                val isFirstLoad = currentSettings == AppSettings() && !_state.value.isLoaded
                currentSettings = settings
                if (isFirstLoad) {
                    applyDefaultSettingsToState(settings)
                }
            }
        }
    }

    private fun subscribeToActiveEngine() {
        engineEventsJob?.cancel()
        val engine = activeEngine
        engineEventsJob = scope.launch {
            engine.events.collect { handleEngineEvent(it) }
        }
    }

    private fun applyDefaultSettingsToState(settings: AppSettings) {
        val preferredEngine = EngineType.fromKey(settings.engineDefault)
        if (preferredEngine != activeEngine.engineType && !_state.value.isLoaded && !_state.value.isLoading) {
            swapEngineInstance(preferredEngine)
        }
        val savedFilters = loadDefaultFilters()
        val aspectMode = AspectMode.fromKey(settings.defaultAspect)
        val hdrDisplay = detectHdrDisplaySupport()
        val motionAllowed = MotionSmoothingConfig(
            requestedEnabled = settings.motionSmoothing,
            batterySaverActive = isBatterySaverActive(),
            supportedByEngine = activeEngine.capabilities.supportsMotionSmoothing,
        ).effectiveEnabled

        _state.update {
            it.copy(
                engineType = activeEngine.engineType,
                capabilities = activeEngine.capabilities,
                rate = settings.defaultSpeed,
                filterSettings = savedFilters,
                videoTransform = it.videoTransform.copy(aspectMode = aspectMode),
                toneMappingMode = settings.toneMapping,
                hdrOutput = settings.hdrOutput,
                deviceSupportsHdr = hdrDisplay,
                upscalingMode = settings.upscalingMode,
                sharpenStrength = settings.sharpenStrength,
                motionSmoothing = motionAllowed,
                sleepTimer = it.sleepTimer.copy(fadeOutEnabled = settings.sleepFade),
            )
        }
    }

    fun setOnPlaybackActiveListener(listener: (() -> Unit)?) {
        onPlaybackActiveCallback = listener
    }

    fun attachSurface(surfaceView: SurfaceView) {
        surfaceRef = WeakReference(surfaceView)
        activeEngine.attachSurface(surfaceView)
    }

    fun detachSurface() {
        surfaceRef = null
        activeEngine.detachSurface()
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        activeEngine.updateSurfaceSize(width, height)
    }

    /**
     * Restores the last played video into a paused mini-player state after process death.
     */
    fun restoreLastSessionIfIdle() {
        if (_state.value.isLoaded || _state.value.isLoading) return
        scope.launch {
            val settings = settingsStore.settings.first()
            currentSettings = settings
            applyDefaultSettingsToState(settings)
            val lastId = settings.lastPlayedMediaId ?: return@launch
            val media = videoRepository.getVideoById(lastId) ?: return@launch
            val resume = resumeRepository.getResume(lastId)
            if (resume?.finished == true) return@launch

            val item = QueueItem(
                mediaId = media.id,
                uri = Uri.parse(media.sourceUri),
                title = media.displayName,
                mimeType = media.mimeType,
                durationMs = media.durationMs,
                width = media.width,
                height = media.height,
            )
            _state.update {
                it.copy(
                    queue = PlayQueue(items = listOf(item), currentIndex = 0),
                    isLoaded = true,
                    isPlaying = false,
                    positionMs = resume?.positionMs ?: 0L,
                    durationMs = media.durationMs,
                    width = media.width,
                    height = media.height,
                    videoCodec = media.videoCodec,
                    audioCodec = media.audioCodec,
                    hdrType = media.hdrType,
                )
            }
            observeSkipMarkersFor(item.mediaId)
        }
    }

    fun openQueue(
        items: List<QueueItem>,
        startIndex: Int,
        startFromZero: Boolean = false,
    ) {
        if (items.getOrNull(startIndex) == null) return
        scope.launch {
            closeActiveHistory()
            savePositionNowInternal()

            val currentQueue = _state.value.queue
            val queue = PlayQueue(
                items = items,
                currentIndex = startIndex,
                repeatMode = currentQueue.repeatMode,
                shuffleEnabled = false,
                originalItems = items,
            )
            openItemFromQueue(queue, startFromZero = startFromZero)
        }
    }

    private suspend fun openItemFromQueue(
        queue: PlayQueue,
        startFromZero: Boolean,
        explicitStartPositionMs: Long? = null,
        pauseAfterOpen: Boolean = false,
        hwModeOverride: HwDecodeMode? = null,
        isFallbackAttempt: Boolean = false,
    ) {
        val item = queue.currentItem ?: return
        val settings = settingsStore.settings.first()
        currentSettings = settings

        val savedResume = if (startFromZero || explicitStartPositionMs != null) {
            null
        } else {
            resumeRepository.getResume(item.mediaId)
        }
        val resumePos = explicitStartPositionMs ?: if (savedResume != null) {
            ResumePolicy.resolveStartPosition(
                savedPositionMs = savedResume.positionMs,
                durationMs = savedResume.durationMs.takeIf { it > 0L } ?: item.durationMs,
                finished = savedResume.finished,
            )
        } else {
            0L
        }

        pendingStartPositionMs = resumePos
        pendingResumePaused = pauseAfterOpen
        hasOpenedCurrent = false
        if (!isFallbackAttempt) {
            engineFallbackAttempted = false
            midPlaybackRetried = false
        }
        autoTracksAppliedForCurrent = false
        rateBeforeTemp = null
        lastObservedSkipKind = null
        dismissedSkipKind = null
        lastAutoCreditsTriggeredMediaId = null
        cancelBackgroundTimers()
        autoPlayCountdownJob?.cancel()

        val perFileMatrix = loadFileColorMatrix(item.mediaId)
        val initialTransform = VideoTransformState(
            aspectMode = AspectMode.fromKey(settings.defaultAspect),
        )
        val defaultFilters = loadDefaultFilters()
        val hdrDisplay = detectHdrDisplaySupport()
        val isNetSource = isNetworkUri(item.uri)

        _state.update {
            it.copy(
                queue = queue,
                isLoaded = true,
                isLoading = true,
                isPlaying = false,
                isBuffering = true,
                isEnded = false,
                positionMs = resumePos,
                durationMs = item.durationMs,
                rate = settings.defaultSpeed,
                error = null,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                chapters = emptyList(),
                currentChapterIndex = -1,
                selectedAudioTrackId = -1,
                selectedSubtitleTrackId = -1,
                audioDelayMs = 0L,
                subtitleDelayMs = 0L,
                subtitleEncoding = SubtitleEncodingOption.AUTO,
                abLoop = AbLoopState(),
                activeSkipPrompt = null,
                autoPlayCountdownSeconds = null,
                isLive = false,
                frameDropWarning = false,
                filterSettings = defaultFilters,
                videoTransform = initialTransform,
                colorMatrixMode = perFileMatrix,
                toneMappingMode = settings.toneMapping,
                hdrOutput = settings.hdrOutput,
                deviceSupportsHdr = hdrDisplay,
                upscalingMode = settings.upscalingMode,
                sharpenStrength = settings.sharpenStrength,
                capabilities = activeEngine.capabilities,
                engineType = activeEngine.engineType,
            )
        }

        observeSkipMarkersFor(item.mediaId)
        settingsStore.setLastPlayedMediaId(item.mediaId)
        onPlaybackActiveCallback?.invoke()

        val timeoutMs = if (isNetSource) NETWORK_OPEN_TIMEOUT_MS else LOCAL_OPEN_TIMEOUT_MS
        openTimeoutJob = scope.launch {
            delay(timeoutMs)
            if (!hasOpenedCurrent) {
                LocalLog.w("PlaybackController", "Timed out opening ${item.title}")
                activeEngine.stop()
                if (!tryEngineFallbackIfAllowed(AppError.NetworkTimeout("Timed out opening media"))) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isBuffering = false,
                            isPlaying = false,
                            error = AppError.NetworkTimeout("Timed out opening media"),
                        )
                    }
                }
            }
        }

        val currentState = _state.value
        activeEngine.open(
            source = EngineSource(
                mediaId = item.mediaId,
                uri = item.uri,
                title = item.title,
                mimeType = item.mimeType,
                isNetwork = isNetSource,
                allowUntrustedCert = settings.allowUntrustedCerts,
            ),
            options = EngineOpenOptions(
                hwDecodeMode = hwModeOverride ?: settings.hwDecode,
                startPositionMs = resumePos,
                speed = settings.defaultSpeed,
                volumePercent = effectiveEngineVolume(currentState.volumePercent, currentState.sleepTimer),
                filters = currentState.filterSettings,
                transform = currentState.videoTransform,
                toneMapping = ToneMappingConfig(
                    mode = currentState.toneMappingMode,
                    hdrOutputEnabled = currentState.hdrOutput,
                    deviceSupportsHdr = currentState.deviceSupportsHdr,
                ),
                colorMatrix = currentState.colorMatrixMode,
                colorRange = currentState.colorRange,
                upscaling = UpscalingConfig(currentState.upscalingMode, currentState.sharpenStrength),
                motionSmoothing = currentState.motionSmoothing,
                loudnessNormalization = currentState.loudnessNormalization,
                subtitleStyle = currentState.subtitleStyle,
                subtitleEncoding = currentState.subtitleEncoding,
                audioDelayMs = currentState.audioDelayMs,
                subtitleDelayMs = currentState.subtitleDelayMs,
            ),
        )
    }

    /**
     * Switches between libVLC and libmpv while preserving position and play/pause state (prompt.md §8).
     */
    fun switchEngine(target: EngineType) {
        if (target == activeEngine.engineType) return
        scope.launch {
            val current = _state.value
            val savedPos = current.positionMs
            val wasPlaying = current.isPlaying
            val currentItem = current.currentItem

            swapEngineInstance(target)
            _state.update {
                it.copy(
                    engineType = target,
                    capabilities = activeEngine.capabilities,
                    error = null,
                )
            }

            if (currentItem != null && current.isLoaded) {
                openItemFromQueue(
                    queue = current.queue,
                    startFromZero = false,
                    explicitStartPositionMs = savedPos,
                    pauseAfterOpen = !wasPlaying,
                    isFallbackAttempt = true,
                )
            }
            _notices.tryEmit(ControllerNotice.EngineSwitched(target))
        }
    }

    /**
     * Called from the error panel's "Try other engine" button.
     */
    fun tryOtherEngine() {
        val other = if (activeEngine.engineType == EngineType.LIBVLC) {
            EngineType.LIBMPV
        } else {
            EngineType.LIBVLC
        }
        switchEngine(other)
    }

    private fun swapEngineInstance(target: EngineType) {
        openTimeoutJob?.cancel()
        activeEngine.detachSurface()
        activeEngine.release()
        activeEngine = engineFactory.create(target)
        subscribeToActiveEngine()
        surfaceRef?.get()?.let { activeEngine.attachSurface(it) }
    }

    private fun tryEngineFallbackIfAllowed(error: AppError): Boolean {
        if (!currentSettings.tryOtherEngine || engineFallbackAttempted) return false
        val currentItem = _state.value.currentItem ?: return false
        engineFallbackAttempted = true
        val other = if (activeEngine.engineType == EngineType.LIBVLC) {
            EngineType.LIBMPV
        } else {
            EngineType.LIBVLC
        }
        LocalLog.w("PlaybackController", "Primary engine failed (${error.detail}); falling back to ${other.displayName}")
        scope.launch {
            val savedPos = pendingStartPositionMs.takeIf { it > 0L } ?: _state.value.positionMs
            swapEngineInstance(other)
            _state.update {
                it.copy(
                    engineType = other,
                    capabilities = activeEngine.capabilities,
                )
            }
            openItemFromQueue(
                queue = _state.value.queue,
                startFromZero = false,
                explicitStartPositionMs = savedPos,
                pauseAfterOpen = pendingResumePaused,
                isFallbackAttempt = true,
            )
            _notices.tryEmit(ControllerNotice.EngineSwitched(other))
        }
        return true
    }

    fun play() {
        val current = _state.value
        if (current.currentItem == null) return
        cancelAutoPlayCountdown()
        if (!hasOpenedCurrent && !current.isLoading) {
            scope.launch { openItemFromQueue(current.queue, startFromZero = false) }
            return
        }
        if (current.isEnded) {
            replay()
            return
        }
        onPlaybackActiveCallback?.invoke()
        activeEngine.play()
    }

    fun pause() {
        cancelAutoPlayCountdown()
        activeEngine.pause()
        _state.update { it.copy(isPlaying = false) }
        scope.launch { savePositionNowInternal() }
        schedulePauseHistoryClose()
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun replay() {
        val queue = _state.value.queue
        if (queue.currentItem == null) return
        scope.launch { openItemFromQueue(queue, startFromZero = true) }
    }

    fun seekTo(positionMs: Long) {
        if (_state.value.isLive) return
        val duration = _state.value.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        _state.update {
            it.copy(
                positionMs = clamped,
                isEnded = false,
                currentChapterIndex = findChapterIndexFor(it.chapters, clamped),
            )
        }
        activeEngine.seekTo(clamped)
        evaluateSkipMarkerAt(clamped)
    }

    fun skipBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun setSpeed(rate: Float) {
        val maxRate = _state.value.capabilities.maxPitchKeptRate
        val clamped = ((rate * 20f).roundToInt() / 20f).coerceIn(0.25f, maxRate)
        if (activeEngine.setRate(clamped)) {
            _state.update { it.copy(rate = clamped) }
        }
    }

    fun setTemporarySpeed(tempRate: Float) {
        if (rateBeforeTemp == null) {
            rateBeforeTemp = _state.value.rate
        }
        val maxRate = _state.value.capabilities.maxPitchKeptRate
        val clamped = tempRate.coerceIn(0.25f, maxRate)
        if (activeEngine.setRate(clamped)) {
            _state.update { it.copy(rate = clamped) }
        }
    }

    fun clearTemporarySpeed() {
        val prev = rateBeforeTemp ?: return
        rateBeforeTemp = null
        if (activeEngine.setRate(prev)) {
            _state.update { it.copy(rate = prev) }
        }
    }

    fun setVolumePercent(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 200)
        if (baseVolumeBeforeFade != null) {
            baseVolumeBeforeFade = clamped
        }
        _state.update { it.copy(volumePercent = clamped) }
        activeEngine.setVolume(effectiveEngineVolume(clamped, _state.value.sleepTimer))
    }

    fun setKeepVolumeBoost(keep: Boolean) {
        _state.update { it.copy(keepVolumeBoost = keep) }
    }

    fun setLoudnessNormalization(enabled: Boolean) {
        activeEngine.setLoudnessNormalization(enabled)
        _state.update { it.copy(loudnessNormalization = enabled) }
    }

    // --- Queue operations (S12 / prompt.md §10.7) ---

    fun next() {
        cancelAutoPlayCountdown()
        val nextIdx = _state.value.queue.nextIndex() ?: return
        val nextQueue = _state.value.queue.copy(currentIndex = nextIdx)
        scope.launch {
            closeActiveHistory()
            savePositionNowInternal()
            openItemFromQueue(nextQueue, startFromZero = false)
        }
    }

    fun previous() {
        cancelAutoPlayCountdown()
        val current = _state.value
        when (val action = current.queue.previousIndexOrRestart(current.positionMs)) {
            PreviousAction.None -> Unit
            PreviousAction.RestartCurrent -> seekTo(0L)
            is PreviousAction.GoToIndex -> {
                val prevQueue = current.queue.copy(currentIndex = action.index)
                scope.launch {
                    closeActiveHistory()
                    savePositionNowInternal()
                    openItemFromQueue(prevQueue, startFromZero = false)
                }
            }
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(queue = it.queue.withShuffle(!it.queue.shuffleEnabled)) }
    }

    fun setRepeatMode(mode: RepeatMode) {
        _state.update { it.copy(queue = it.queue.withRepeatMode(mode)) }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.queue.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(next)
    }

    fun addToQueue(items: List<QueueItem>) {
        if (items.isEmpty()) return
        val wasEmpty = _state.value.queue.items.isEmpty()
        _state.update { it.copy(queue = it.queue.addItems(items)) }
        if (wasEmpty) {
            scope.launch { openItemFromQueue(_state.value.queue, startFromZero = false) }
        }
    }

    fun playNextInQueue(item: QueueItem) {
        val wasEmpty = _state.value.queue.items.isEmpty()
        _state.update { it.copy(queue = it.queue.playNext(item)) }
        if (wasEmpty) {
            scope.launch { openItemFromQueue(_state.value.queue, startFromZero = false) }
        }
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        val removingCurrent = index == current.queue.currentIndex
        val updated = current.queue.removeAt(index)
        _state.update { it.copy(queue = updated) }
        if (removingCurrent) {
            if (updated.currentItem != null) {
                scope.launch { openItemFromQueue(updated, startFromZero = false) }
            } else {
                stopAndSave()
                _state.update { it.copy(isLoaded = false) }
            }
        }
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        _state.update { it.copy(queue = it.queue.reorder(fromIndex, toIndex)) }
    }

    /**
     * Applies an in-place queue update (items, currentIndex, repeatMode) without reopening the current item.
     */
    fun updateQueue(
        items: List<QueueItem>,
        currentIndex: Int,
        repeatMode: RepeatMode = _state.value.queue.repeatMode,
    ) {
        _state.update {
            it.copy(
                queue = it.queue.copy(
                    items = items,
                    currentIndex = currentIndex.coerceIn(-1, items.lastIndex),
                    repeatMode = repeatMode,
                    originalItems = if (it.queue.shuffleEnabled) it.queue.originalItems else items,
                ),
            )
        }
    }

    fun clearQueue() {
        cancelAutoPlayCountdown()
        stopAndSave()
        _state.update {
            it.copy(
                queue = it.queue.clear(),
                isLoaded = false,
                isEnded = false,
                positionMs = 0L,
                durationMs = 0L,
            )
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val queue = _state.value.queue
        if (index !in queue.items.indices) return
        val updated = queue.copy(currentIndex = index)
        scope.launch {
            closeActiveHistory()
            savePositionNowInternal()
            openItemFromQueue(updated, startFromZero = false)
        }
    }

    fun cancelAutoPlayCountdown() {
        autoPlayCountdownJob?.cancel()
        autoPlayCountdownJob = null
        _state.update { it.copy(autoPlayCountdownSeconds = null) }
    }

    // --- Tracks, Subtitles & Audio Delay (§10.5-10.6) ---

    fun setAudioTrack(trackId: Int) {
        activeEngine.setAudioTrack(trackId)
        _state.update { state ->
            state.copy(
                selectedAudioTrackId = trackId,
                audioTracks = state.audioTracks.map { it.copy(isSelected = it.id == trackId) },
            )
        }
    }

    fun setSubtitleTrack(trackId: Int) {
        val track = _state.value.subtitleTracks.firstOrNull { it.id == trackId }
        if (track?.isImageSubtitle == true) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.player_image_subtitles_unsupported))
            return
        }
        activeEngine.setSubtitleTrack(trackId)
        _state.update { state ->
            state.copy(
                selectedSubtitleTrackId = trackId,
                subtitleTracks = state.subtitleTracks.map { it.copy(isSelected = it.id == trackId) },
            )
        }
    }

    fun addExternalSubtitle(uri: Uri): Boolean {
        val added = activeEngine.addExternalSubtitle(uri, _state.value.subtitleEncoding)
        if (!added) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.player_subtitle_read_error))
        }
        return added
    }

    fun setSubtitleEncoding(encoding: SubtitleEncodingOption) {
        activeEngine.setSubtitleEncoding(encoding)
        _state.update { it.copy(subtitleEncoding = encoding) }
    }

    fun setForcedSubtitles(enabled: Boolean) {
        scope.launch {
            settingsStore.update { it[SettingKeys.FORCED_SUBS] = enabled }
        }
    }

    fun setSubtitleStyle(style: SubtitleStyle) {
        val clamped = style.clamped()
        activeEngine.setSubtitleStyle(clamped)
        _state.update { it.copy(subtitleStyle = clamped) }
    }

    fun resetSubtitleStyle() {
        setSubtitleStyle(SubtitleStyle.DEFAULT)
    }

    fun setSubtitleDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(-60_000L, 60_000L)
        activeEngine.setSubtitleDelay(clamped)
        _state.update { it.copy(subtitleDelayMs = clamped) }
    }

    fun stepSubtitleDelay(deltaMs: Long = 50L) {
        setSubtitleDelay(_state.value.subtitleDelayMs + deltaMs)
    }

    fun setAudioDelay(delayMs: Long) {
        val clamped = delayMs.coerceIn(-5_000L, 5_000L)
        activeEngine.setAudioDelay(clamped)
        _state.update { it.copy(audioDelayMs = clamped) }
    }

    fun stepAudioDelay(deltaMs: Long = 50L) {
        setAudioDelay(_state.value.audioDelayMs + deltaMs)
    }

    // --- Picture Filters, Aspect, Color Matrix, Tone Mapping, Upscaling (§9) ---

    fun setFilters(filters: FilterSettings) {
        val clamped = filters.clamped()
        activeEngine.setFilters(clamped)
        _state.update { it.copy(filterSettings = clamped) }
    }

    fun applyFilterPreset(preset: FilterPreset) {
        val next = FilterSettings.fromPreset(preset, loadDefaultFilters())
        setFilters(next)
    }

    fun resetFilters() {
        setFilters(FilterSettings.fromPreset(FilterPreset.STANDARD))
    }

    fun saveCurrentFiltersAsDefault() {
        val f = _state.value.filterSettings.clamped()
        picturePrefs.edit()
            .putString(KEY_FILTER_PRESET, f.preset.name)
            .putInt(KEY_FILTER_BRIGHTNESS, f.brightness)
            .putInt(KEY_FILTER_CONTRAST, f.contrast)
            .putInt(KEY_FILTER_SATURATION, f.saturation)
            .putInt(KEY_FILTER_GAMMA, f.gamma)
            .putInt(KEY_FILTER_SHARPNESS, f.sharpness)
            .putInt(KEY_FILTER_HUE, f.hue)
            .apply()
    }

    fun setAspectMode(mode: AspectMode) {
        val next = _state.value.videoTransform.copy(aspectMode = mode)
        applyTransform(next)
    }

    fun setCustomAspectRatio(width: Int, height: Int) {
        val custom = CustomAspectRatio(width, height).clamped()
        val next = _state.value.videoTransform.copy(
            aspectMode = AspectMode.CUSTOM,
            customAspectRatio = custom,
        )
        applyTransform(next)
    }

    fun setCropMode(crop: CropMode) {
        val next = _state.value.videoTransform.copy(cropMode = crop)
        activeEngine.setCrop(next)
        _state.update { it.copy(videoTransform = next) }
    }

    fun rotateVideo90() {
        val next = _state.value.videoTransform.rotatedBy90()
        activeEngine.setRotation(next.rotationDegrees)
        _state.update { it.copy(videoTransform = next) }
    }

    fun setVideoRotation(degrees: Int) {
        val next = _state.value.videoTransform.withRotation(degrees)
        activeEngine.setRotation(next.rotationDegrees)
        _state.update { it.copy(videoTransform = next) }
    }

    fun toggleFlipHorizontal() {
        val cur = _state.value.videoTransform
        val next = cur.copy(flipHorizontal = !cur.flipHorizontal)
        activeEngine.setFlip(next.flipHorizontal, next.flipVertical)
        _state.update { it.copy(videoTransform = next) }
    }

    fun toggleFlipVertical() {
        val cur = _state.value.videoTransform
        val next = cur.copy(flipVertical = !cur.flipVertical)
        activeEngine.setFlip(next.flipHorizontal, next.flipVertical)
        _state.update { it.copy(videoTransform = next) }
    }

    fun setVideoZoom(zoom: Float) {
        val next = _state.value.videoTransform.withZoom(zoom)
        activeEngine.setZoom(next.zoom)
        _state.update { it.copy(videoTransform = next) }
    }

    fun setVideoPan(panX: Float, panY: Float) {
        val next = _state.value.videoTransform.copy(panX = panX, panY = panY)
        activeEngine.setPan(panX, panY)
        _state.update { it.copy(videoTransform = next) }
    }

    fun resetVideoTransform() {
        val reset = VideoTransformState()
        activeEngine.setAspect(reset)
        activeEngine.setZoom(reset.zoom)
        activeEngine.setPan(0f, 0f)
        activeEngine.setRotation(0)
        activeEngine.setFlip(horizontal = false, vertical = false)
        _state.update { it.copy(videoTransform = reset) }
    }

    private fun applyTransform(transform: VideoTransformState) {
        activeEngine.setAspect(transform)
        _state.update { it.copy(videoTransform = transform) }
    }

    fun setToneMapping(mode: ToneMappingMode) {
        val state = _state.value
        activeEngine.setToneMapping(
            ToneMappingConfig(
                mode = mode,
                hdrOutputEnabled = state.hdrOutput,
                deviceSupportsHdr = state.deviceSupportsHdr,
            ),
        )
        _state.update { it.copy(toneMappingMode = mode) }
    }

    fun setHdrOutput(enabled: Boolean) {
        val state = _state.value
        activeEngine.setToneMapping(
            ToneMappingConfig(
                mode = state.toneMappingMode,
                hdrOutputEnabled = enabled,
                deviceSupportsHdr = state.deviceSupportsHdr,
            ),
        )
        _state.update { it.copy(hdrOutput = enabled) }
    }

    fun setColorMatrixOverride(matrix: ColorMatrixMode) {
        val current = _state.value
        current.currentItem?.mediaId?.let { mediaId ->
            saveFileColorMatrix(mediaId, matrix)
        }
        activeEngine.setColorMatrixOverride(matrix, current.colorRange)
        val resolved = ColorMatrixResolver.resolve(
            overrideMode = matrix,
            overrideRange = current.colorRange,
            streamMatrix = current.resolvedColor?.matrix?.label.orEmpty(),
            videoHeight = current.height,
        )
        _state.update { it.copy(colorMatrixMode = matrix, resolvedColor = resolved) }
    }

    fun setColorRange(range: ColorRange) {
        val current = _state.value
        activeEngine.setColorMatrixOverride(current.colorMatrixMode, range)
        val resolved = ColorMatrixResolver.resolve(
            overrideMode = current.colorMatrixMode,
            overrideRange = range,
            videoHeight = current.height,
        )
        _state.update { it.copy(colorRange = range, resolvedColor = resolved) }
    }

    fun setUpscaling(mode: UpscalingMode, sharpenStrength: Int = _state.value.sharpenStrength) {
        val clamped = sharpenStrength.coerceIn(0, 100)
        activeEngine.setUpscaling(UpscalingConfig(mode, clamped))
        _state.update { it.copy(upscalingMode = mode, sharpenStrength = clamped) }
    }

    fun setMotionSmoothing(enabled: Boolean) {
        val effective = MotionSmoothingConfig(
            requestedEnabled = enabled,
            batterySaverActive = isBatterySaverActive(),
            supportedByEngine = activeEngine.capabilities.supportsMotionSmoothing,
        ).effectiveEnabled
        if (enabled && isBatterySaverActive()) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.capability_motion_smoothing_battery))
        }
        activeEngine.setMotionSmoothing(effective)
        _state.update { it.copy(motionSmoothing = effective) }
    }

    // --- Chapters & Skip Markers (S13 / §10.8) ---

    fun selectChapter(index: Int) {
        val chapter = _state.value.chapters.getOrNull(index) ?: return
        activeEngine.selectChapter(index)
        seekTo(chapter.startMs)
        _state.update { it.copy(currentChapterIndex = index) }
    }

    fun nextChapter() {
        val chapters = _state.value.chapters
        if (chapters.isEmpty()) return
        val nextIdx = (_state.value.currentChapterIndex + 1).coerceAtMost(chapters.lastIndex)
        selectChapter(nextIdx)
    }

    fun previousChapter() {
        val chapters = _state.value.chapters
        if (chapters.isEmpty()) return
        val prevIdx = (_state.value.currentChapterIndex - 1).coerceAtLeast(0)
        selectChapter(prevIdx)
    }

    fun markIntroStart() {
        val mediaId = _state.value.currentItem?.mediaId ?: return
        val pos = _state.value.positionMs
        scope.launch {
            val updated = skipMarkerRepository.setIntroStart(mediaId, pos)
            _state.update { it.copy(skipMarkers = updated) }
            evaluateSkipMarkerAt(_state.value.positionMs)
        }
    }

    fun markIntroEnd() {
        val mediaId = _state.value.currentItem?.mediaId ?: return
        val pos = _state.value.positionMs
        scope.launch {
            val updated = skipMarkerRepository.setIntroEnd(mediaId, pos)
            _state.update { it.copy(skipMarkers = updated) }
            evaluateSkipMarkerAt(_state.value.positionMs)
        }
    }

    fun markCreditsStart() {
        val mediaId = _state.value.currentItem?.mediaId ?: return
        val pos = _state.value.positionMs
        scope.launch {
            val updated = skipMarkerRepository.setCreditsStart(mediaId, pos)
            _state.update { it.copy(skipMarkers = updated) }
            evaluateSkipMarkerAt(_state.value.positionMs)
        }
    }

    fun clearSkipMarkers() {
        val mediaId = _state.value.currentItem?.mediaId ?: return
        scope.launch {
            skipMarkerRepository.clearMarkers(mediaId)
            _state.update { it.copy(skipMarkers = null, activeSkipPrompt = null) }
        }
    }

    fun skipActiveMarker() {
        val state = _state.value
        val markers = state.skipMarkers ?: return
        when (state.activeSkipPrompt) {
            SkipMarkerKind.INTRO -> {
                val endMs = markers.introEndMs ?: return
                dismissActiveSkipPrompt()
                seekTo(endMs)
            }
            SkipMarkerKind.CREDITS -> {
                dismissActiveSkipPrompt()
                if (state.hasNext) {
                    next()
                } else {
                    seekTo(state.durationMs)
                }
            }
            null -> Unit
        }
    }

    fun dismissActiveSkipPrompt() {
        skipPromptHideJob?.cancel()
        dismissedSkipKind = _state.value.activeSkipPrompt
        _state.update { it.copy(activeSkipPrompt = null) }
    }

    // --- A-B Loop, Sleep Timer, Frame Step, Screenshot, Lock (§10.4 / §10.9) ---

    fun setAbLoopPointA() {
        if (_state.value.isLive) return
        _state.update { it.copy(abLoop = it.abLoop.withPointA(it.positionMs)) }
    }

    fun setAbLoopPointB() {
        if (_state.value.isLive) return
        _state.update { it.copy(abLoop = it.abLoop.withPointB(it.positionMs)) }
    }

    fun toggleAbLoop() {
        val current = _state.value.abLoop
        if (!current.canEnable) return
        _state.update { it.copy(abLoop = it.abLoop.withEnabled(!current.enabled)) }
    }

    fun clearAbLoop() {
        _state.update { it.copy(abLoop = it.abLoop.clear()) }
    }

    fun startSleepTimerMinutes(minutes: Int) {
        val fadeEnabled = currentSettings.sleepFade
        val (timerState, clamped) = SleepTimerState.forDuration(minutes, fadeEnabled)
        if (clamped.wasClamped) {
            _notices.tryEmit(ControllerNotice.SleepTimerClamped(clamped.minutes))
        }
        baseVolumeBeforeFade = _state.value.volumePercent
        _state.update { it.copy(sleepTimer = timerState) }
        startSleepTicker()
    }

    fun startSleepTimerEndOfVideo() {
        if (_state.value.isLive) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.player_live_unavailable))
            return
        }
        sleepTimerJob?.cancel()
        baseVolumeBeforeFade = _state.value.volumePercent
        val timerState = SleepTimerState.forEndOfVideo(currentSettings.sleepFade)
        _state.update { it.copy(sleepTimer = timerState) }
    }

    fun setSleepTimerFadeOut(enabled: Boolean) {
        _state.update { it.copy(sleepTimer = it.sleepTimer.copy(fadeOutEnabled = enabled)) }
        scope.launch {
            settingsStore.update { it[SettingKeys.SLEEP_FADE] = enabled }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val restoreVol = baseVolumeBeforeFade ?: _state.value.volumePercent
        baseVolumeBeforeFade = null
        activeEngine.setVolume(restoreVol)
        _state.update {
            it.copy(
                sleepTimer = SleepTimerState(fadeOutEnabled = currentSettings.sleepFade),
            )
        }
    }

    fun frameStep(forward: Boolean) = performFrameStep(forward = forward)

    fun frameStepForward() = performFrameStep(forward = true)

    fun frameStepBackward() = performFrameStep(forward = false)

    private fun performFrameStep(forward: Boolean) {
        val current = _state.value
        if (current.isLive) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.player_live_unavailable))
            return
        }
        if (current.isPlaying) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.capability_frame_step_pause_required))
            return
        }
        if (!current.capabilities.supportsFrameStep) {
            _notices.tryEmit(ControllerNotice.InfoMessage(R.string.capability_frame_step_unavailable))
            return
        }
        activeEngine.frameStep(forward)
    }

    fun takeScreenshot() {
        val current = _state.value
        val item = current.currentItem ?: return
        if (!current.capabilities.supportsSnapshot) {
            _notices.tryEmit(ControllerNotice.ScreenshotFailed(AppError.Unsupported("Snapshot unavailable")))
            return
        }

        scope.launch {
            val format = currentSettings.screenshotFormat
            val ext = if (format == ScreenshotFormat.JPEG) "jpg" else "png"
            val mime = if (format == ScreenshotFormat.JPEG) "image/jpeg" else "image/png"
            val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val safeTitle = sanitizeFileName(item.title.substringBeforeLast('.', item.title))
            val fileName = "MediaFlow_${safeTitle}_$timestamp.$ext"
            val tempFile = File(context.cacheDir, "snap_$timestamp.$ext")

            val result = activeEngine.takeSnapshot(tempFile)
            when (result) {
                is AppResult.Failure -> {
                    tempFile.delete()
                    _notices.tryEmit(ControllerNotice.ScreenshotFailed(result.error))
                }
                is AppResult.Success -> {
                    val saveResult = saveSnapshotToMediaStore(result.data, fileName, mime)
                    tempFile.delete()
                    when (saveResult) {
                        is AppResult.Success -> {
                            _notices.tryEmit(
                                ControllerNotice.ScreenshotSaved(
                                    uri = saveResult.data,
                                    savedAsSdr = current.hdrType.isNotBlank(),
                                ),
                            )
                        }
                        is AppResult.Failure -> {
                            _notices.tryEmit(ControllerNotice.ScreenshotFailed(saveResult.error))
                        }
                    }
                }
            }
        }
    }

    private suspend fun saveSnapshotToMediaStore(
        sourceFile: File,
        displayName: String,
        mimeType: String,
    ): AppResult<Uri> = withContext(dispatchers.io) {
        try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/MediaFlow/Screenshots",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: return@withContext AppResult.Failure(AppError.StorageUnavailable("Unable to create MediaStore entry"))

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Unable to open output stream")

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                AppResult.Success(uri)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } catch (t: Throwable) {
            val msg = t.message.orEmpty()
            if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                AppResult.Failure(AppError.StorageFull(msg))
            } else {
                LocalLog.e("PlaybackController", "Screenshot save failed", t)
                AppResult.Failure(AppError.Unknown(msg))
            }
        }
    }

    fun setLocked(locked: Boolean) {
        _state.update { it.copy(isLocked = locked) }
    }

    fun retry() {
        val queue = _state.value.queue
        if (queue.currentItem == null) return
        scope.launch { openItemFromQueue(queue, startFromZero = false) }
    }

    fun onBackgroundPauseIfDisabled() {
        if (!currentSettings.backgroundPlayback && _state.value.isPlaying) {
            pause()
        }
    }

    fun savePositionNow() {
        scope.launch { savePositionNowInternal() }
    }

    fun stopAndSave() {
        cancelBackgroundTimers()
        cancelSleepTimer()
        cancelAutoPlayCountdown()
        if (!_state.value.keepVolumeBoost && _state.value.volumePercent > 100) {
            setVolumePercent(100)
        }
        scope.launch {
            savePositionNowInternal()
            closeActiveHistory()
        }
        activeEngine.stop()
        _state.update { it.copy(isPlaying = false, isBuffering = false, isLocked = false) }
    }

    fun release() {
        cancelBackgroundTimers()
        cancelSleepTimer()
        cancelAutoPlayCountdown()
        skipMarkersJob?.cancel()
        skipPromptHideJob?.cancel()
        scope.launch {
            savePositionNowInternal()
            closeActiveHistory()
        }
        activeEngine.release()
    }

    private fun handleEngineEvent(event: EngineEvent) {
        when (event) {
            is EngineEvent.Opened -> {
                openTimeoutJob?.cancel()
                hasOpenedCurrent = true
                midPlaybackRetried = false
                if (pendingStartPositionMs > 0L) {
                    activeEngine.seekTo(pendingStartPositionMs)
                }
                if (pendingResumePaused) {
                    activeEngine.pause()
                }
                val startPos = pendingStartPositionMs
                pendingStartPositionMs = 0L
                val wasResumePaused = pendingResumePaused
                pendingResumePaused = false

                val currentState = _state.value
                val isNet = currentState.currentItem?.uri?.let { isNetworkUri(it) } == true
                val isLiveStream = isNet && event.durationMs <= 0L

                val resolvedColor = ColorMatrixResolver.resolve(
                    overrideMode = currentState.colorMatrixMode,
                    overrideRange = currentState.colorRange,
                    streamMatrix = event.colorMatrix,
                    streamRange = event.colorRange,
                    streamPrimaries = event.colorPrimaries,
                    streamTransfer = event.colorTransfer,
                    videoHeight = event.height,
                )

                _state.update {
                    it.copy(
                        isLoading = false,
                        isBuffering = false,
                        isPlaying = if (wasResumePaused) false else it.isPlaying,
                        durationMs = if (event.durationMs > 0L) event.durationMs else it.durationMs,
                        positionMs = startPos.coerceAtLeast(it.positionMs),
                        width = event.width,
                        height = event.height,
                        frameRate = event.frameRate,
                        hdrType = event.hdrType,
                        videoCodec = event.videoCodec,
                        audioCodec = event.audioCodec,
                        container = event.container,
                        bitrate = event.bitrate,
                        bitDepth = event.bitDepth,
                        sarNum = event.sarNum,
                        sarDen = event.sarDen,
                        resolvedColor = resolvedColor,
                        isLive = isLiveStream,
                        hasVideo = event.hasVideoTrack || (event.width > 0 && event.height > 0),
                        error = null,
                    )
                }
                loadSidecarSubtitlesIfLocal()
                startPeriodicSave()
            }

            is EngineEvent.VideoSizeChanged -> {
                _state.update { state ->
                    val newFps = if (event.frameRate > 0f) event.frameRate else state.frameRate
                    val newCodec = event.videoCodec.ifBlank { state.videoCodec }
                    val newHdr = event.hdrType.ifBlank { state.hdrType }
                    val resolvedColor = if (state.width == 0 && event.height > 0) {
                        ColorMatrixResolver.resolve(
                            overrideMode = state.colorMatrixMode,
                            overrideRange = state.colorRange,
                            streamMatrix = "",
                            streamRange = "",
                            streamPrimaries = "",
                            streamTransfer = "",
                            videoHeight = event.height,
                        )
                    } else {
                        state.resolvedColor
                    }
                    state.copy(
                        width = if (event.width > 0) event.width else state.width,
                        height = if (event.height > 0) event.height else state.height,
                        frameRate = newFps,
                        videoCodec = newCodec,
                        hdrType = newHdr,
                        sarNum = event.sarNum.coerceAtLeast(1),
                        sarDen = event.sarDen.coerceAtLeast(1),
                        resolvedColor = resolvedColor,
                        hasVideo = state.hasVideo || (event.width > 0 && event.height > 0),
                    )
                }
            }

            is EngineEvent.PositionChanged -> {
                val current = _state.value
                val duration = if (event.durationMs > 0L) event.durationMs else current.durationMs
                val pos = event.positionMs

                // A-B loop check
                val loopTarget = current.abLoop.loopTargetFor(pos)
                if (loopTarget != null) {
                    seekTo(loopTarget)
                    return
                }

                _state.update { state ->
                    state.copy(
                        positionMs = pos,
                        durationMs = duration,
                        isLive = (state.currentItem?.uri?.let { isNetworkUri(it) } == true) && duration <= 0L,
                        currentChapterIndex = findChapterIndexFor(state.chapters, pos),
                    )
                }
                evaluateSkipMarkerAt(pos)
            }

            is EngineEvent.BufferingChanged -> {
                _state.update { it.copy(isBuffering = event.isBuffering) }
            }

            is EngineEvent.PlayStateChanged -> {
                _state.update { it.copy(isPlaying = event.isPlaying, isEnded = false) }
                if (event.isPlaying) {
                    historyPauseCloseJob?.cancel()
                    scheduleHistoryStart()
                } else {
                    historyStartJob?.cancel()
                    scope.launch { savePositionNowInternal() }
                    schedulePauseHistoryClose()
                }
            }

            EngineEvent.Ended -> {
                cancelBackgroundTimers()
                val current = _state.value
                val item = current.currentItem
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        isEnded = true,
                        positionMs = it.durationMs,
                    )
                }
                if (item != null) {
                    scope.launch {
                        resumeRepository.savePosition(
                            mediaId = item.mediaId,
                            positionMs = current.durationMs,
                            durationMs = current.durationMs,
                            finishedPercent = currentSettings.finishedPercent,
                        )
                        closeActiveHistory()
                    }
                }
                if (current.sleepTimer.mode == SleepTimerMode.END_OF_VIDEO) {
                    cancelSleepTimer()
                } else if (currentSettings.autoPlayNext && current.hasNext) {
                    startAutoPlayCountdown()
                }
            }

            is EngineEvent.TracksChanged -> {
                val selectedAudio = event.audioTracks.firstOrNull { it.isSelected }?.id ?: -1
                val selectedSub = event.subtitleTracks.firstOrNull { it.isSelected }?.id ?: -1
                _state.update {
                    it.copy(
                        audioTracks = event.audioTracks,
                        subtitleTracks = event.subtitleTracks,
                        selectedAudioTrackId = selectedAudio,
                        selectedSubtitleTrackId = selectedSub,
                        hasAudio = event.audioTracks.isNotEmpty(),
                        hasVideo = event.hasVideoTrack?.let { hasVid -> it.width > 0 || hasVid } ?: it.hasVideo,
                    )
                }
                if (!autoTracksAppliedForCurrent && (event.audioTracks.isNotEmpty() || event.subtitleTracks.isNotEmpty())) {
                    autoTracksAppliedForCurrent = true
                    applyPreferredTracks(event.audioTracks, event.subtitleTracks)
                }
            }

            is EngineEvent.ChaptersChanged -> {
                _state.update {
                    it.copy(
                        chapters = event.chapters,
                        currentChapterIndex = findChapterIndexFor(event.chapters, it.positionMs),
                    )
                }
            }

            is EngineEvent.FrameDropWarning -> {
                if (_state.value.rate >= 2.0f && !_state.value.frameDropWarning) {
                    _state.update { it.copy(frameDropWarning = true) }
                    _notices.tryEmit(ControllerNotice.InfoMessage(R.string.player_frame_drops_note))
                }
            }

            is EngineEvent.Error -> {
                openTimeoutJob?.cancel()
                if (!hasOpenedCurrent) {
                    if (tryEngineFallbackIfAllowed(event.error)) {
                        return
                    }
                } else if (!midPlaybackRetried) {
                    midPlaybackRetried = true
                    val savedPos = _state.value.positionMs
                    val useSwFallback = currentSettings.hwDecode == HwDecodeMode.AUTO
                    retryJob?.cancel()
                    retryJob = scope.launch {
                        delay(MID_PLAYBACK_RETRY_DELAY_MS)
                        val queue = _state.value.queue
                        if (queue.currentItem != null) {
                            openItemFromQueue(
                                queue = queue,
                                startFromZero = false,
                                explicitStartPositionMs = savedPos,
                                hwModeOverride = if (useSwFallback) HwDecodeMode.SOFTWARE else null,
                                isFallbackAttempt = true,
                            )
                        }
                    }
                    return
                }
                cancelBackgroundTimers()
                _state.update {
                    it.copy(
                        isLoading = false,
                        isBuffering = false,
                        isPlaying = false,
                        error = event.error,
                    )
                }
            }
        }
    }

    private fun loadSidecarSubtitlesIfLocal() {
        val item = _state.value.currentItem ?: return
        if (isNetworkUri(item.uri)) return
        scope.launch {
            val found = withContext(dispatchers.io) {
                SubtitleFinder.findMatchingSubtitles(context, item.uri, item.title)
            }
            found.forEach { sub ->
                activeEngine.addExternalSubtitle(sub.uri, _state.value.subtitleEncoding)
            }
        }
    }

    private fun applyPreferredTracks(
        audioTracks: List<com.mediaflow.app.player.engine.MediaTrackInfo>,
        subtitleTracks: List<com.mediaflow.app.player.engine.MediaTrackInfo>,
    ) {
        SubtitleFinder.selectPreferredAudioTrack(audioTracks, currentSettings.audioLanguage)?.let { track ->
            if (!track.isSelected) setAudioTrack(track.id)
        }
        SubtitleFinder.selectPreferredSubtitleTrack(
            tracks = subtitleTracks,
            preferredLanguage = currentSettings.subtitleLanguage,
            forcedSubsEnabled = currentSettings.forcedSubs,
        )?.let { track ->
            if (!track.isSelected) setSubtitleTrack(track.id)
        }
    }

    private fun observeSkipMarkersFor(mediaId: String) {
        skipMarkersJob?.cancel()
        skipMarkersJob = scope.launch {
            skipMarkerRepository.observeMarkers(mediaId).collect { markers ->
                _state.update { it.copy(skipMarkers = markers) }
                evaluateSkipMarkerAt(_state.value.positionMs)
            }
        }
    }

    private fun evaluateSkipMarkerAt(positionMs: Long) {
        val state = _state.value
        val markers = state.skipMarkers
        val activeKind = markers?.activeKindAt(positionMs, state.durationMs)

        if (activeKind == null) {
            lastObservedSkipKind = null
            dismissedSkipKind = null
            if (state.activeSkipPrompt != null) {
                skipPromptHideJob?.cancel()
                _state.update { it.copy(activeSkipPrompt = null) }
            }
            return
        }

        if (activeKind != lastObservedSkipKind) {
            lastObservedSkipKind = activeKind
            dismissedSkipKind = null
            showSkipPromptWithTimeout(activeKind)
        } else if (dismissedSkipKind != activeKind && state.activeSkipPrompt != activeKind) {
            showSkipPromptWithTimeout(activeKind)
        }

        if (activeKind == SkipMarkerKind.CREDITS &&
            currentSettings.autoPlayCredits &&
            state.hasNext &&
            state.autoPlayCountdownSeconds == null &&
            lastAutoCreditsTriggeredMediaId != state.currentItem?.mediaId
        ) {
            lastAutoCreditsTriggeredMediaId = state.currentItem?.mediaId
            startAutoPlayCountdown()
        }
    }

    private fun showSkipPromptWithTimeout(kind: SkipMarkerKind) {
        skipPromptHideJob?.cancel()
        _state.update { it.copy(activeSkipPrompt = kind) }
        skipPromptHideJob = scope.launch {
            delay(SKIP_PROMPT_AUTO_HIDE_MS)
            dismissedSkipKind = kind
            _state.update { if (it.activeSkipPrompt == kind) it.copy(activeSkipPrompt = null) else it }
        }
    }

    private fun startAutoPlayCountdown() {
        autoPlayCountdownJob?.cancel()
        autoPlayCountdownJob = scope.launch {
            for (sec in AUTO_PLAY_COUNTDOWN_SECONDS downTo 1) {
                _state.update { it.copy(autoPlayCountdownSeconds = sec) }
                delay(1_000L)
            }
            _state.update { it.copy(autoPlayCountdownSeconds = null) }
            if (_state.value.hasNext) {
                next()
            }
        }
    }

    private fun startSleepTicker() {
        sleepTimerJob?.cancel()
        sleepTimerJob = scope.launch {
            while (true) {
                delay(SleepTimerState.TICK_INTERVAL_MS)
                val current = _state.value.sleepTimer
                if (current.mode != SleepTimerMode.DURATION) break
                val nextTimer = current.tickOneSecond()
                _state.update { it.copy(sleepTimer = nextTimer) }

                val baseVol = baseVolumeBeforeFade ?: _state.value.volumePercent
                activeEngine.setVolume(effectiveEngineVolume(baseVol, nextTimer))

                if (nextTimer.remainingMs <= 0L) {
                    pause()
                    cancelSleepTimer()
                    break
                }
            }
        }
    }

    private fun effectiveEngineVolume(baseVolume: Int, sleepTimer: SleepTimerState): Int {
        val factor = sleepTimer.fadeVolumeFactor
        return (baseVolume * factor).roundToInt().coerceIn(0, 200)
    }

    private fun findChapterIndexFor(
        chapters: List<com.mediaflow.app.player.engine.ChapterInfo>,
        positionMs: Long,
    ): Int {
        if (chapters.isEmpty()) return -1
        var matched = 0
        for (i in chapters.indices) {
            if (positionMs >= chapters[i].startMs) {
                matched = i
            } else {
                break
            }
        }
        return matched
    }

    private fun startPeriodicSave() {
        periodicSaveJob?.cancel()
        periodicSaveJob = scope.launch {
            while (true) {
                delay(RESUME_SAVE_INTERVAL_MS)
                if (_state.value.isPlaying) {
                    savePositionNowInternal()
                }
            }
        }
    }

    private fun scheduleHistoryStart() {
        if (activeHistoryId != null || currentSettings.historyPaused) return
        historyStartJob?.cancel()
        historyStartJob = scope.launch {
            delay(HISTORY_START_DELAY_MS)
            val current = _state.value
            val item = current.currentItem ?: return@launch
            if (current.isPlaying && activeHistoryId == null && !currentSettings.historyPaused) {
                activeHistoryId = historyRepository.startEntry(item.mediaId, current.positionMs)
            }
        }
    }

    private fun schedulePauseHistoryClose() {
        if (activeHistoryId == null) return
        historyPauseCloseJob?.cancel()
        historyPauseCloseJob = scope.launch {
            delay(HISTORY_PAUSE_CLOSE_DELAY_MS)
            closeActiveHistory()
        }
    }

    private suspend fun closeActiveHistory() {
        val id = activeHistoryId ?: return
        activeHistoryId = null
        historyRepository.closeEntry(id, _state.value.positionMs)
    }

    private suspend fun savePositionNowInternal() {
        val current = _state.value
        val item = current.currentItem ?: return
        if (!current.isLoaded || current.durationMs <= 0L) return
        resumeRepository.savePosition(
            mediaId = item.mediaId,
            positionMs = current.positionMs,
            durationMs = current.durationMs,
            finishedPercent = currentSettings.finishedPercent,
        )
    }

    private fun cancelBackgroundTimers() {
        openTimeoutJob?.cancel()
        periodicSaveJob?.cancel()
        historyStartJob?.cancel()
        historyPauseCloseJob?.cancel()
        retryJob?.cancel()
    }

    private fun loadDefaultFilters(): FilterSettings {
        val presetName = picturePrefs.getString(KEY_FILTER_PRESET, FilterPreset.STANDARD.name)
        val preset = FilterPreset.entries.firstOrNull { it.name == presetName } ?: FilterPreset.STANDARD
        return FilterSettings(
            preset = preset,
            brightness = picturePrefs.getInt(KEY_FILTER_BRIGHTNESS, 0),
            contrast = picturePrefs.getInt(KEY_FILTER_CONTRAST, 0),
            saturation = picturePrefs.getInt(KEY_FILTER_SATURATION, 0),
            gamma = picturePrefs.getInt(KEY_FILTER_GAMMA, 0),
            sharpness = picturePrefs.getInt(KEY_FILTER_SHARPNESS, 0),
            hue = picturePrefs.getInt(KEY_FILTER_HUE, 0),
        ).clamped()
    }

    private fun loadFileColorMatrix(mediaId: String): ColorMatrixMode {
        val saved = fileOverridePrefs.getString("matrix_$mediaId", null) ?: return ColorMatrixMode.AUTO
        return ColorMatrixMode.entries.firstOrNull { it.name == saved } ?: ColorMatrixMode.AUTO
    }

    private fun saveFileColorMatrix(mediaId: String, mode: ColorMatrixMode) {
        fileOverridePrefs.edit().putString("matrix_$mediaId", mode.name).apply()
    }

    private fun isBatterySaverActive(): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }.getOrDefault(false)

    private fun detectHdrDisplaySupport(): Boolean = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return false
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            display.mode.supportedHdrTypes.isNotEmpty()
        } else {
            @Suppress("DEPRECATION") // Required on API 31-33 before Display.Mode.supportedHdrTypes existed.
            display.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true
        }
    }.getOrDefault(false)

    private fun isNetworkUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        return scheme in setOf("http", "https", "smb", "nfs", "rtsp", "rtmp")
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40).ifBlank { "Video" }

    companion object {
        private const val LOCAL_OPEN_TIMEOUT_MS = 15_000L
        private const val NETWORK_OPEN_TIMEOUT_MS = 30_000L
        private const val MID_PLAYBACK_RETRY_DELAY_MS = 2_000L
        private const val RESUME_SAVE_INTERVAL_MS = 5_000L
        private const val HISTORY_START_DELAY_MS = 5_000L
        private const val HISTORY_PAUSE_CLOSE_DELAY_MS = 30_000L
        private const val SKIP_PROMPT_AUTO_HIDE_MS = 5_000L
        private const val AUTO_PLAY_COUNTDOWN_SECONDS = 3

        private const val PREFS_PICTURE_DEFAULTS = "player_picture_defaults"
        private const val PREFS_FILE_OVERRIDES = "player_file_overrides"
        private const val KEY_FILTER_PRESET = "preset"
        private const val KEY_FILTER_BRIGHTNESS = "brightness"
        private const val KEY_FILTER_CONTRAST = "contrast"
        private const val KEY_FILTER_SATURATION = "saturation"
        private const val KEY_FILTER_GAMMA = "gamma"
        private const val KEY_FILTER_SHARPNESS = "sharpness"
        private const val KEY_FILTER_HUE = "hue"
    }
}
