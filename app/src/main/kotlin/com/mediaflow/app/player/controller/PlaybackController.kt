package com.mediaflow.app.player.controller

import android.net.Uri
import android.view.SurfaceView
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.history.HistoryRepository
import com.mediaflow.app.data.history.ResumeRepository
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.player.engine.EngineEvent
import com.mediaflow.app.player.engine.EngineOpenOptions
import com.mediaflow.app.player.engine.EngineSource
import com.mediaflow.app.player.engine.PlaybackEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single owner of PlaybackEngine. Publishes immutable PlaybackState for UI, MediaSession,
 * notifications, and widgets, and coordinates resume and history persistence.
 */
@Singleton
class PlaybackController @Inject constructor(
    private val engine: PlaybackEngine,
    private val settingsStore: SettingsStore,
    private val resumeRepository: ResumeRepository,
    private val historyRepository: HistoryRepository,
    private val videoRepository: VideoRepository,
    private val dispatchers: DispatcherProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)

    private val _state = MutableStateFlow(PlaybackState(engineType = engine.engineType))
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var currentSettings = AppSettings()
    private var pendingStartPositionMs = 0L
    private var hasOpenedCurrent = false
    private var midPlaybackRetried = false
    private var activeHistoryId: Long? = null
    private var rateBeforeTemp: Float? = null

    private var openTimeoutJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var historyStartJob: Job? = null
    private var historyPauseCloseJob: Job? = null
    private var retryJob: Job? = null

    private var onPlaybackActiveCallback: (() -> Unit)? = null

    init {
        scope.launch {
            settingsStore.settings.collect { currentSettings = it }
        }
        scope.launch {
            engine.events.collect { handleEngineEvent(it) }
        }
    }

    fun setOnPlaybackActiveListener(listener: (() -> Unit)?) {
        onPlaybackActiveCallback = listener
    }

    fun attachSurface(surfaceView: SurfaceView) {
        engine.attachSurface(surfaceView)
    }

    fun detachSurface() {
        engine.detachSurface()
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        engine.updateSurfaceSize(width, height)
    }

    /**
     * Restores the last played video into a paused mini-player state after process death.
     */
    fun restoreLastSessionIfIdle() {
        if (_state.value.isLoaded || _state.value.isLoading) return
        scope.launch {
            val settings = settingsStore.settings.first()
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
                )
            }
        }
    }

    fun openQueue(
        items: List<QueueItem>,
        startIndex: Int,
        startFromZero: Boolean = false,
    ) {
        val target = items.getOrNull(startIndex) ?: return
        scope.launch {
            closeActiveHistory()
            savePositionNowInternal()

            val queue = PlayQueue(
                items = items,
                currentIndex = startIndex,
                repeatMode = _state.value.queue.repeatMode,
            )
            openItemFromQueue(queue, startFromZero)
        }
    }

    private suspend fun openItemFromQueue(queue: PlayQueue, startFromZero: Boolean) {
        val item = queue.currentItem ?: return
        val settings = settingsStore.settings.first()
        currentSettings = settings

        val savedResume = if (startFromZero) null else resumeRepository.getResume(item.mediaId)
        val resumePos = if (savedResume != null) {
            ResumePolicy.resolveStartPosition(
                savedPositionMs = savedResume.positionMs,
                durationMs = savedResume.durationMs.takeIf { it > 0L } ?: item.durationMs,
                finished = savedResume.finished,
            )
        } else {
            0L
        }

        pendingStartPositionMs = resumePos
        hasOpenedCurrent = false
        midPlaybackRetried = false
        rateBeforeTemp = null
        cancelBackgroundTimers()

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
            )
        }

        settingsStore.setLastPlayedMediaId(item.mediaId)
        onPlaybackActiveCallback?.invoke()

        openTimeoutJob = scope.launch {
            delay(LOCAL_OPEN_TIMEOUT_MS)
            if (!hasOpenedCurrent) {
                LocalLog.w("PlaybackController", "Timed out opening ${item.title}")
                engine.stop()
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

        engine.open(
            source = EngineSource(
                mediaId = item.mediaId,
                uri = item.uri,
                title = item.title,
                mimeType = item.mimeType,
            ),
            options = EngineOpenOptions(
                hwDecodeMode = settings.hwDecode,
                startPositionMs = resumePos,
                speed = settings.defaultSpeed,
                volumePercent = _state.value.volumePercent,
            ),
        )
    }

    fun play() {
        val current = _state.value
        val item = current.currentItem ?: return
        if (!hasOpenedCurrent && !current.isLoading) {
            // Re-open paused restored session from disk
            scope.launch { openItemFromQueue(current.queue, startFromZero = false) }
            return
        }
        if (current.isEnded) {
            replay()
            return
        }
        onPlaybackActiveCallback?.invoke()
        engine.play()
    }

    fun pause() {
        engine.pause()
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
        val duration = _state.value.durationMs
        val clamped = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        _state.update { it.copy(positionMs = clamped, isEnded = false) }
        engine.seekTo(clamped)
    }

    fun skipBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun setSpeed(rate: Float) {
        val clamped = ((rate * 20f).toInt() / 20f).coerceIn(0.25f, 4.0f)
        if (engine.setRate(clamped)) {
            _state.update { it.copy(rate = clamped) }
        }
    }

    fun setTemporarySpeed(tempRate: Float) {
        if (rateBeforeTemp == null) {
            rateBeforeTemp = _state.value.rate
        }
        val clamped = tempRate.coerceIn(0.25f, 4.0f)
        if (engine.setRate(clamped)) {
            _state.update { it.copy(rate = clamped) }
        }
    }

    fun clearTemporarySpeed() {
        val prev = rateBeforeTemp ?: return
        rateBeforeTemp = null
        if (engine.setRate(prev)) {
            _state.update { it.copy(rate = prev) }
        }
    }

    fun setVolumePercent(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 200)
        engine.setVolume(clamped)
        _state.update { it.copy(volumePercent = clamped) }
    }

    fun next() {
        val nextIdx = _state.value.queue.nextIndex() ?: return
        val nextQueue = _state.value.queue.copy(currentIndex = nextIdx)
        scope.launch {
            closeActiveHistory()
            savePositionNowInternal()
            openItemFromQueue(nextQueue, startFromZero = false)
        }
    }

    fun previous() {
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
        scope.launch {
            savePositionNowInternal()
            closeActiveHistory()
        }
        engine.stop()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    fun release() {
        cancelBackgroundTimers()
        scope.launch {
            savePositionNowInternal()
            closeActiveHistory()
        }
        engine.release()
    }

    private fun handleEngineEvent(event: EngineEvent) {
        when (event) {
            is EngineEvent.Opened -> {
                openTimeoutJob?.cancel()
                hasOpenedCurrent = true
                midPlaybackRetried = false
                if (pendingStartPositionMs > 0L) {
                    engine.seekTo(pendingStartPositionMs)
                }
                val startPos = pendingStartPositionMs
                pendingStartPositionMs = 0L

                _state.update {
                    it.copy(
                        isLoading = false,
                        isBuffering = false,
                        durationMs = if (event.durationMs > 0L) event.durationMs else it.durationMs,
                        positionMs = startPos.coerceAtLeast(it.positionMs),
                        width = event.width,
                        height = event.height,
                        frameRate = event.frameRate,
                        hdrType = event.hdrType,
                        error = null,
                    )
                }
                startPeriodicSave()
            }

            is EngineEvent.PositionChanged -> {
                _state.update { state ->
                    state.copy(
                        positionMs = event.positionMs,
                        durationMs = if (event.durationMs > 0L) event.durationMs else state.durationMs,
                    )
                }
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
            }

            is EngineEvent.TracksChanged -> Unit

            is EngineEvent.Error -> {
                openTimeoutJob?.cancel()
                if (hasOpenedCurrent && !midPlaybackRetried) {
                    midPlaybackRetried = true
                    retryJob?.cancel()
                    retryJob = scope.launch {
                        delay(MID_PLAYBACK_RETRY_DELAY_MS)
                        retry()
                    }
                } else {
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

    companion object {
        private const val LOCAL_OPEN_TIMEOUT_MS = 15_000L
        private const val MID_PLAYBACK_RETRY_DELAY_MS = 2_000L
        private const val RESUME_SAVE_INTERVAL_MS = 5_000L
        private const val HISTORY_START_DELAY_MS = 5_000L
        private const val HISTORY_PAUSE_CLOSE_DELAY_MS = 30_000L
    }
}
