package com.mediaflow.app.feature.player

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.BookmarkDao
import com.mediaflow.app.data.db.daos.FavoriteDao
import com.mediaflow.app.data.db.daos.SkipMarkerDao
import com.mediaflow.app.data.db.entities.BookmarkEntity
import com.mediaflow.app.data.db.entities.FavoriteEntity
import com.mediaflow.app.data.db.entities.SkipMarkerEntity
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.ResumeMode
import com.mediaflow.app.data.prefs.ScreenshotFormat
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.player.controller.PlayQueue
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.QueueItem
import com.mediaflow.app.player.controller.RepeatMode
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.gestures.GestureOverlayState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.roundToInt

sealed interface PlayerEffect {
    data class ShowMessage(
        @StringRes val messageRes: Int,
        val formatArg: String? = null,
    ) : PlayerEffect

    data class ApplyWindowBrightness(val brightness: Float) : PlayerEffect
    data class ApplySessionOrientation(val orientation: SessionOrientation) : PlayerEffect
    data object RequestPipMode : PlayerEffect
    data class OpenExternalUri(val uri: Uri, val mimeType: String) : PlayerEffect
    data class ShareUri(val uri: Uri, val mimeType: String, val title: String) : PlayerEffect
}

private data class PlayerChromeState(
    val controlsVisible: Boolean = true,
    val isLocked: Boolean = false,
    val unlockHintVisible: Boolean = false,
    val isPipMode: Boolean = false,
    val sessionOrientation: SessionOrientation = SessionOrientation.AUTO,
    val activeSheetTab: PlayerSheetTab? = null,
    val queueSheetVisible: Boolean = false,
    val chaptersSheetVisible: Boolean = false,
    val sleepTimerDialogVisible: Boolean = false,
    val gestureOverlay: GestureOverlayState = GestureOverlayState(),
    val zoom: Float = 1.0f,
    val panOffset: Offset = Offset.Zero,
    val windowBrightness: Float = -1f,
    val screenshotSnackbar: ScreenshotSnackbarState = ScreenshotSnackbarState.Hidden,
)

private data class PictureAndAspectState(
    val pictureFilters: PictureFiltersState = PictureFiltersState(),
    val toneMapping: ToneMappingMode = ToneMappingMode.AUTO,
    val upscalingMode: UpscalingMode = UpscalingMode.AUTO,
    val sharpenStrength: Int = 40,
    val motionSmoothing: Boolean = false,
    val aspectState: AspectTransformState = AspectTransformState(),
)

private data class AudioAndSubtitleState(
    val audioTracks: List<AudioTrackUi> = emptyList(),
    val keepVolumeBoost: Boolean = false,
    val loudnessNormalization: Boolean = false,
    val audioDelayMs: Int = 0,
    val subtitleTracks: List<SubtitleTrackUi> = emptyList(),
    val subtitleDelayMs: Int = 0,
    val subtitleEncoding: SubtitleEncoding = SubtitleEncoding.AUTO,
    val subtitleStyle: SubtitleStyleState = SubtitleStyleState(),
)

private data class PlaybackExtrasState(
    val abLoop: AbLoopState = AbLoopState(),
    val chapters: List<ChapterItem> = emptyList(),
    val skipMarkers: SkipMarkerState = SkipMarkerState(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val queueOverride: PlayQueue? = null,
    val unshuffledOrder: List<QueueItem>? = null,
    val shuffleEnabled: Boolean = false,
    val resumePromptPositionMs: Long? = null,
    val autoPlayCountdownSeconds: Int? = null,
)

/**
 * Coordinates S10-S13 and S19-S20 player UI state, A-B loop, sleep timer fade,
 * skip intro/credits pills, picture/aspect controls, queue editing, and screenshots.
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val controller: PlaybackController,
    private val settingsStore: SettingsStore,
    private val skipMarkerDao: SkipMarkerDao,
    private val favoriteDao: FavoriteDao,
    private val bookmarkDao: BookmarkDao,
    private val videoRepository: VideoRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _chrome = MutableStateFlow(PlayerChromeState())
    private val _picture = MutableStateFlow(PictureAndAspectState())
    private val _audioSubs = MutableStateFlow(AudioAndSubtitleState())
    private val _extras = MutableStateFlow(PlaybackExtrasState())

    private var surfaceRef: WeakReference<SurfaceView>? = null
    private var hideControlsJob: Job? = null
    private var clearOverlayJob: Job? = null
    private var unlockHintJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var skipIntroHideJob: Job? = null
    private var skipCreditsHideJob: Job? = null
    private var autoPlayCountdownJob: Job? = null
    private var screenshotDismissJob: Job? = null

    private var dismissedIntroThisVisit = false
    private var dismissedCreditsThisVisit = false
    private var wasInIntroRange = false
    private var wasInCreditsRange = false
    private var autoPlayedAtCreditsForMediaId: String? = null
    private var sleepFadeBaseVolume: Int? = null
    private var latestSettings = AppSettings()
    private var defaultsLoaded = false
    private var lastObservedMediaId: String? = null
    private var resumePromptShownForMediaId: String? = null

    private val _effects = Channel<PlayerEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private val currentMediaIdFlow = controller.state
        .map { it.currentItem?.mediaId }
        .distinctUntilChanged()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val isFavoriteFlow = currentMediaIdFlow.flatMapLatest { mediaId ->
        if (mediaId == null) flowOf(false) else favoriteDao.observeIsFavorite(mediaId)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val skipMarkerFlow = currentMediaIdFlow.flatMapLatest { mediaId ->
        if (mediaId == null) flowOf(null) else skipMarkerDao.observeForMedia(mediaId)
    }

    private val libraryVideosFlow = videoRepository.observeAllVideos()

    private val dbContextFlow = combine(
        isFavoriteFlow,
        skipMarkerFlow,
        libraryVideosFlow,
    ) { isFav, marker, library ->
        Triple(isFav, marker, library)
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        controller.state,
        settingsStore.settings,
        _chrome,
        _picture,
        _audioSubs,
    ) { playback, settings, chrome, picture, audioSubs ->
        PlayerUiState(
            playback = playback,
            settings = settings,
            controlsVisible = chrome.controlsVisible,
            isLocked = chrome.isLocked,
            unlockHintVisible = chrome.unlockHintVisible,
            isPipMode = chrome.isPipMode,
            sessionOrientation = chrome.sessionOrientation,
            activeSheetTab = chrome.activeSheetTab,
            queueSheetVisible = chrome.queueSheetVisible,
            chaptersSheetVisible = chrome.chaptersSheetVisible,
            sleepTimerDialogVisible = chrome.sleepTimerDialogVisible,
            pictureFilters = picture.pictureFilters,
            toneMapping = picture.toneMapping,
            upscalingMode = picture.upscalingMode,
            sharpenStrength = picture.sharpenStrength,
            motionSmoothing = picture.motionSmoothing,
            isBatterySaver = powerManager.isPowerSaveMode,
            aspectState = picture.aspectState,
            audioTracks = audioSubs.audioTracks,
            keepVolumeBoost = audioSubs.keepVolumeBoost,
            loudnessNormalization = audioSubs.loudnessNormalization,
            audioDelayMs = audioSubs.audioDelayMs,
            subtitleTracks = audioSubs.subtitleTracks,
            subtitleDelayMs = audioSubs.subtitleDelayMs,
            subtitleEncoding = audioSubs.subtitleEncoding,
            subtitleStyle = audioSubs.subtitleStyle,
            gestureOverlay = chrome.gestureOverlay,
            zoom = chrome.zoom,
            panOffset = chrome.panOffset,
            windowBrightness = chrome.windowBrightness,
            screenshotSnackbar = chrome.screenshotSnackbar,
        )
    }.combine(_extras) { state, extras ->
        val activeQueue = extras.queueOverride ?: state.playback.queue
        val currentItem = state.playback.currentItem
        val isNetworkLink = currentItem?.uri?.scheme?.let {
            it.equals("http", ignoreCase = true) ||
                it.equals("https", ignoreCase = true) ||
                it.equals("rtsp", ignoreCase = true)
        } == true
        val isLive = isNetworkLink && state.playback.durationMs <= 0L && !state.playback.isLoading
        val isAudioOnly = currentItem?.mimeType?.startsWith("audio/", ignoreCase = true) == true ||
            (state.playback.isLoaded && !state.playback.isLoading && state.playback.width == 0 && state.playback.height == 0 && state.audioTracks.isNotEmpty())
        state.copy(
            queue = activeQueue,
            abLoop = extras.abLoop,
            chapters = extras.chapters,
            skipMarkers = extras.skipMarkers,
            sleepTimer = extras.sleepTimer,
            shuffleEnabled = extras.shuffleEnabled,
            isNetworkLink = isNetworkLink,
            isLiveStream = isLive,
            isAudioOnly = isAudioOnly,
            resumePromptPositionMs = extras.resumePromptPositionMs,
            autoPlayCountdownSeconds = extras.autoPlayCountdownSeconds,
        )
    }.combine(dbContextFlow) { state, (isFav, marker, library) ->
        state.copy(
            isFavorite = isFav,
            libraryVideos = library,
            skipMarkers = state.skipMarkers.copy(
                introStartMs = marker?.introStartMs ?: state.skipMarkers.introStartMs,
                introEndMs = marker?.introEndMs ?: state.skipMarkers.introEndMs,
                creditsStartMs = marker?.creditsStartMs ?: state.skipMarkers.creditsStartMs,
            ),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(playback = controller.state.value),
    )

    init {
        scheduleAutoHide()
        observeSettings()
        observePlaybackUpdates()
        observeSkipMarkers()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                latestSettings = settings
                if (!defaultsLoaded) {
                    defaultsLoaded = true
                    _picture.update {
                        it.copy(
                            toneMapping = settings.toneMapping,
                            upscalingMode = settings.upscalingMode,
                            sharpenStrength = settings.sharpenStrength,
                            motionSmoothing = settings.motionSmoothing && !powerManager.isPowerSaveMode,
                            aspectState = it.aspectState.copy(
                                mode = AspectMode.fromKey(settings.defaultAspect),
                            ),
                        )
                    }
                    _extras.update {
                        it.copy(sleepTimer = it.sleepTimer.copy(fadeOutEnabled = settings.sleepFade))
                    }
                }
            }
        }
    }

    private fun observeSkipMarkers() {
        viewModelScope.launch {
            skipMarkerFlow.collect { marker ->
                _extras.update {
                    it.copy(
                        skipMarkers = it.skipMarkers.copy(
                            introStartMs = marker?.introStartMs,
                            introEndMs = marker?.introEndMs,
                            creditsStartMs = marker?.creditsStartMs,
                        ),
                    )
                }
            }
        }
    }

    private fun observePlaybackUpdates() {
        viewModelScope.launch {
            controller.state.collect { playback ->
                val mediaId = playback.currentItem?.mediaId
                if (mediaId != lastObservedMediaId) {
                    lastObservedMediaId = mediaId
                    onMediaChanged(playback)
                }

                checkAbLoop(playback)
                checkSkipMarkerRanges(playback)
                checkSleepTimerEndOfVideo(playback)
                checkResumeAskPrompt(playback)
                checkAutoPlayNext(playback)
            }
        }
    }

    private fun onMediaChanged(playback: com.mediaflow.app.player.controller.PlaybackState) {
        dismissedIntroThisVisit = false
        dismissedCreditsThisVisit = false
        wasInIntroRange = false
        wasInCreditsRange = false
        autoPlayedAtCreditsForMediaId = null
        autoPlayCountdownJob?.cancel()
        _extras.update {
            it.copy(
                abLoop = AbLoopState(),
                queueOverride = playback.queue,
                autoPlayCountdownSeconds = null,
                resumePromptPositionMs = null,
            )
        }
    }

    private fun checkAbLoop(playback: com.mediaflow.app.player.controller.PlaybackState) {
        val ab = _extras.value.abLoop
        if (!ab.enabled || ab.pointAMs == null || ab.pointBMs == null) return
        if (playback.isPlaying && playback.positionMs >= ab.pointBMs) {
            controller.seekTo(ab.pointAMs)
        }
    }

    private fun checkSkipMarkerRanges(playback: com.mediaflow.app.player.controller.PlaybackState) {
        if (playback.durationMs in 1L..5_000L) return
        val markers = _extras.value.skipMarkers
        val pos = playback.positionMs

        val inIntro = markers.introStartMs != null &&
            markers.introEndMs != null &&
            pos in markers.introStartMs..markers.introEndMs
        if (inIntro && !wasInIntroRange) {
            wasInIntroRange = true
            dismissedIntroThisVisit = false
            showSkipIntroPillWithAutoHide()
        } else if (!inIntro && wasInIntroRange) {
            wasInIntroRange = false
            skipIntroHideJob?.cancel()
            _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipIntroPill = false)) }
        }

        val inCredits = markers.creditsStartMs != null && pos >= markers.creditsStartMs
        if (inCredits && !wasInCreditsRange) {
            wasInCreditsRange = true
            dismissedCreditsThisVisit = false
            if (latestSettings.autoPlayCredits &&
                playback.hasNext &&
                autoPlayedAtCreditsForMediaId != playback.currentItem?.mediaId
            ) {
                autoPlayedAtCreditsForMediaId = playback.currentItem?.mediaId
                startAutoPlayCountdown()
            } else {
                showSkipCreditsPillWithAutoHide()
            }
        } else if (!inCredits && wasInCreditsRange) {
            wasInCreditsRange = false
            skipCreditsHideJob?.cancel()
            _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipCreditsPill = false)) }
        }
    }

    private fun showSkipIntroPillWithAutoHide() {
        if (dismissedIntroThisVisit) return
        _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipIntroPill = true)) }
        skipIntroHideJob?.cancel()
        skipIntroHideJob = viewModelScope.launch {
            delay(SKIP_PILL_TIMEOUT_MS)
            dismissedIntroThisVisit = true
            _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipIntroPill = false)) }
        }
    }

    private fun showSkipCreditsPillWithAutoHide() {
        if (dismissedCreditsThisVisit) return
        _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipCreditsPill = true)) }
        skipCreditsHideJob?.cancel()
        skipCreditsHideJob = viewModelScope.launch {
            delay(SKIP_PILL_TIMEOUT_MS)
            dismissedCreditsThisVisit = true
            _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipCreditsPill = false)) }
        }
    }

    private fun checkSleepTimerEndOfVideo(playback: com.mediaflow.app.player.controller.PlaybackState) {
        val timer = _extras.value.sleepTimer
        if (timer.isActive && timer.endOfVideo && playback.isEnded) {
            cancelSleepTimer()
        }
    }

    private fun checkResumeAskPrompt(playback: com.mediaflow.app.player.controller.PlaybackState) {
        val item = playback.currentItem ?: return
        if (latestSettings.resumeMode == ResumeMode.ASK &&
            !playback.isLoading &&
            playback.isLoaded &&
            playback.positionMs > 3_000L &&
            resumePromptShownForMediaId != item.mediaId
        ) {
            resumePromptShownForMediaId = item.mediaId
            controller.pause()
            _extras.update { it.copy(resumePromptPositionMs = playback.positionMs) }
        }
    }

    private fun checkAutoPlayNext(playback: com.mediaflow.app.player.controller.PlaybackState) {
        if (playback.isEnded && latestSettings.autoPlayNext && playback.hasNext) {
            if (_extras.value.autoPlayCountdownSeconds == null && autoPlayCountdownJob?.isActive != true) {
                startAutoPlayCountdown()
            }
        } else if (!playback.isEnded && autoPlayCountdownJob?.isActive == true && !wasInCreditsRange) {
            cancelAutoPlayCountdown()
        }
    }

    private fun startAutoPlayCountdown() {
        autoPlayCountdownJob?.cancel()
        autoPlayCountdownJob = viewModelScope.launch {
            for (sec in 3 downTo 1) {
                _extras.update { it.copy(autoPlayCountdownSeconds = sec) }
                delay(1_000L)
            }
            _extras.update { it.copy(autoPlayCountdownSeconds = null) }
            next()
        }
    }

    fun cancelAutoPlayCountdown() {
        autoPlayCountdownJob?.cancel()
        _extras.update { it.copy(autoPlayCountdownSeconds = null) }
    }

    fun confirmResumeFromPrompt() {
        _extras.update { it.copy(resumePromptPositionMs = null) }
        controller.play()
    }

    fun startOverFromPrompt() {
        _extras.update { it.copy(resumePromptPositionMs = null) }
        controller.seekTo(0L)
        controller.play()
    }

    // Surface binding
    fun attachSurface(surfaceView: SurfaceView) {
        surfaceRef = WeakReference(surfaceView)
        controller.attachSurface(surfaceView)
    }

    fun detachSurface() {
        controller.detachSurface()
    }

    fun updateSurfaceSize(width: Int, height: Int) = controller.updateSurfaceSize(width, height)

    // Transport & core playback
    fun togglePlayPause() {
        controller.togglePlayPause()
        resetAutoHide()
    }

    fun seekTo(positionMs: Long) {
        controller.seekTo(positionMs)
        resetAutoHide()
    }

    fun skipBy(seconds: Int) {
        controller.skipBy(seconds * 1_000L)
        resetAutoHide()
    }

    fun next() {
        cancelAutoPlayCountdown()
        val activeQueue = _extras.value.queueOverride
        if (activeQueue != null && activeQueue != controller.state.value.queue) {
            val nextIdx = activeQueue.nextIndex() ?: return
            controller.openQueue(activeQueue.items, nextIdx)
        } else {
            controller.next()
        }
        resetAutoHide()
    }

    fun previous() {
        val current = controller.state.value
        val activeQueue = _extras.value.queueOverride
        if (activeQueue != null && activeQueue != current.queue) {
            val prevIdx = when (val action = activeQueue.previousIndexOrRestart(current.positionMs)) {
                com.mediaflow.app.player.controller.PreviousAction.None -> return
                com.mediaflow.app.player.controller.PreviousAction.RestartCurrent -> {
                    controller.seekTo(0L)
                    resetAutoHide()
                    return
                }
                is com.mediaflow.app.player.controller.PreviousAction.GoToIndex -> action.index
            }
            controller.openQueue(activeQueue.items, prevIdx)
        } else {
            controller.previous()
        }
        resetAutoHide()
    }

    fun retry() = controller.retry()
    fun replay() = controller.replay()

    fun setSpeed(rate: Float) {
        val snapped = (((rate * 20f).roundToInt()) / 20f).coerceIn(0.25f, 4.0f)
        val effective = if (!uiState.value.capabilities.supportsSpeedAbove2xWithPitch && snapped > 2.0f) {
            2.0f
        } else {
            snapped
        }
        controller.setSpeed(effective)
        resetAutoHide()
    }

    // Lock, PiP, Orientation
    fun lockScreen() {
        hideControlsJob?.cancel()
        _chrome.update {
            it.copy(
                isLocked = true,
                controlsVisible = false,
                unlockHintVisible = true,
                activeSheetTab = null,
                queueSheetVisible = false,
                chaptersSheetVisible = false,
                sleepTimerDialogVisible = false,
            )
        }
        scheduleUnlockHintHide()
    }

    fun unlockScreen() {
        unlockHintJob?.cancel()
        _chrome.update {
            it.copy(
                isLocked = false,
                unlockHintVisible = false,
                controlsVisible = true,
            )
        }
        scheduleAutoHide()
    }

    fun setPipMode(inPip: Boolean) {
        _chrome.update {
            it.copy(
                isPipMode = inPip,
                controlsVisible = if (inPip) false else it.controlsVisible,
            )
        }
    }

    fun requestPip() {
        viewModelScope.launch {
            _effects.send(PlayerEffect.RequestPipMode)
        }
    }

    fun cycleOrientation() {
        val next = when (_chrome.value.sessionOrientation) {
            SessionOrientation.AUTO -> SessionOrientation.LANDSCAPE
            SessionOrientation.LANDSCAPE -> SessionOrientation.PORTRAIT
            SessionOrientation.PORTRAIT -> SessionOrientation.AUTO
        }
        _chrome.update { it.copy(sessionOrientation = next) }
        viewModelScope.launch {
            _effects.send(PlayerEffect.ApplySessionOrientation(next))
            val labelRes = when (next) {
                SessionOrientation.AUTO -> R.string.player_orientation_auto
                SessionOrientation.PORTRAIT -> R.string.player_orientation_portrait
                SessionOrientation.LANDSCAPE -> R.string.player_orientation_landscape
            }
            _effects.send(PlayerEffect.ShowMessage(R.string.player_orientation_toast, appContext.getString(labelRes)))
        }
        resetAutoHide()
    }

    // Sheets & Dialogs
    fun openSettingsSheet(tab: PlayerSheetTab) {
        hideControlsJob?.cancel()
        _chrome.update {
            it.copy(
                activeSheetTab = tab,
                queueSheetVisible = false,
                chaptersSheetVisible = false,
                sleepTimerDialogVisible = false,
            )
        }
    }

    fun closeSettingsSheet() {
        _chrome.update { it.copy(activeSheetTab = null) }
        scheduleAutoHide()
    }

    fun setQueueSheetVisible(visible: Boolean) {
        _chrome.update {
            it.copy(
                queueSheetVisible = visible,
                activeSheetTab = if (visible) null else it.activeSheetTab,
                chaptersSheetVisible = if (visible) false else it.chaptersSheetVisible,
            )
        }
        if (visible) hideControlsJob?.cancel() else scheduleAutoHide()
    }

    fun setChaptersSheetVisible(visible: Boolean) {
        _chrome.update {
            it.copy(
                chaptersSheetVisible = visible,
                activeSheetTab = if (visible) null else it.activeSheetTab,
                queueSheetVisible = if (visible) false else it.queueSheetVisible,
            )
        }
        if (visible) hideControlsJob?.cancel() else scheduleAutoHide()
    }

    fun setSleepTimerDialogVisible(visible: Boolean) {
        _chrome.update { it.copy(sleepTimerDialogVisible = visible) }
        if (visible) hideControlsJob?.cancel() else scheduleAutoHide()
    }

    // S11 Picture Tab
    fun selectPicturePreset(preset: PicturePreset) {
        _picture.update { it.copy(pictureFilters = PictureFiltersState.fromPreset(preset)) }
    }

    fun updatePictureFilter(
        brightness: Int? = null,
        contrast: Int? = null,
        saturation: Int? = null,
        gamma: Int? = null,
        sharpness: Int? = null,
        hue: Int? = null,
    ) {
        _picture.update { state ->
            val f = state.pictureFilters
            state.copy(
                pictureFilters = f.copy(
                    brightness = (brightness ?: f.brightness).coerceIn(-100, 100),
                    contrast = (contrast ?: f.contrast).coerceIn(-100, 100),
                    saturation = (saturation ?: f.saturation).coerceIn(-100, 100),
                    gamma = (gamma ?: f.gamma).coerceIn(-100, 100),
                    sharpness = (sharpness ?: f.sharpness).coerceIn(0, 100),
                    hue = (hue ?: f.hue).coerceIn(-100, 100),
                    preset = PicturePreset.CUSTOM,
                ),
            )
        }
    }

    fun resetAllPictureFilters() {
        _picture.update { it.copy(pictureFilters = PictureFiltersState.fromPreset(PicturePreset.STANDARD)) }
    }

    fun setToneMapping(mode: ToneMappingMode) {
        _picture.update { it.copy(toneMapping = mode) }
    }

    fun setUpscalingMode(mode: UpscalingMode) {
        _picture.update { it.copy(upscalingMode = mode) }
    }

    fun setSharpenStrength(strength: Int) {
        _picture.update { it.copy(sharpenStrength = strength.coerceIn(0, 100)) }
    }

    fun setMotionSmoothing(enabled: Boolean) {
        if (powerManager.isPowerSaveMode && enabled) return
        _picture.update { it.copy(motionSmoothing = enabled) }
    }

    fun savePictureSettingsAsDefault() {
        val currentPic = _picture.value
        viewModelScope.launch {
            settingsStore.update { prefs ->
                prefs[SettingKeys.TONE_MAPPING] = currentPic.toneMapping.name.lowercase()
                prefs[SettingKeys.UPSCALING_MODE] = currentPic.upscalingMode.name.lowercase()
                prefs[SettingKeys.SHARPEN_STRENGTH] = currentPic.sharpenStrength
                prefs[SettingKeys.MOTION_SMOOTHING] = currentPic.motionSmoothing
                prefs[SettingKeys.DEFAULT_ASPECT] = currentPic.aspectState.mode.key
            }
            _effects.send(PlayerEffect.ShowMessage(R.string.sheet_saved_as_default))
        }
    }

    // S11 Aspect Tab
    fun selectAspectMode(mode: AspectMode) {
        _picture.update { it.copy(aspectState = it.aspectState.copy(mode = mode)) }
    }

    fun setCustomAspectRatio(width: Int, height: Int) {
        _picture.update {
            it.copy(
                aspectState = it.aspectState.copy(
                    mode = AspectMode.CUSTOM,
                    customWidth = width.coerceIn(1, 99),
                    customHeight = height.coerceIn(1, 99),
                ),
            )
        }
    }

    fun toggleCrop() {
        _picture.update {
            it.copy(aspectState = it.aspectState.copy(cropEnabled = !it.aspectState.cropEnabled))
        }
    }

    fun setZoom(zoom: Float) {
        val clamped = zoom.coerceIn(1.0f, 4.0f)
        _chrome.update {
            it.copy(
                zoom = clamped,
                panOffset = if (clamped <= 1.01f) Offset.Zero else it.panOffset,
            )
        }
    }

    fun rotateVideo(deltaDegrees: Int) {
        _picture.update { state ->
            val next = ((state.aspectState.rotationDegrees + deltaDegrees) % 360 + 360) % 360
            state.copy(aspectState = state.aspectState.copy(rotationDegrees = next))
        }
    }

    fun toggleFlipHorizontal() {
        _picture.update {
            it.copy(aspectState = it.aspectState.copy(flipHorizontal = !it.aspectState.flipHorizontal))
        }
    }

    fun toggleFlipVertical() {
        _picture.update {
            it.copy(aspectState = it.aspectState.copy(flipVertical = !it.aspectState.flipVertical))
        }
    }

    fun resetAspectTransforms() {
        _picture.update { it.copy(aspectState = AspectTransformState()) }
        resetZoom()
    }

    // S11 Audio Tab
    fun selectAudioTrack(trackId: Int) {
        _audioSubs.update { state ->
            state.copy(
                audioTracks = state.audioTracks.map { it.copy(isSelected = it.id == trackId) },
            )
        }
    }

    fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(0, 200)
        onVolumeDrag(clamped)
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState()) }
    }

    fun setKeepVolumeBoost(keep: Boolean) {
        _audioSubs.update { it.copy(keepVolumeBoost = keep) }
    }

    fun setLoudnessNormalization(enabled: Boolean) {
        _audioSubs.update { it.copy(loudnessNormalization = enabled) }
    }

    fun adjustAudioDelay(deltaMs: Int) {
        _audioSubs.update {
            it.copy(audioDelayMs = (it.audioDelayMs + deltaMs).coerceIn(-5_000, 5_000))
        }
    }

    fun resetAudioDelay() {
        _audioSubs.update { it.copy(audioDelayMs = 0) }
    }

    // S11 Subtitles Tab
    fun selectSubtitleTrack(trackId: Int) {
        _audioSubs.update { state ->
            val target = state.subtitleTracks.firstOrNull { it.id == trackId }
            if (target?.isImageSubtitle == true) return@update state
            state.copy(
                subtitleTracks = state.subtitleTracks.map { it.copy(isSelected = it.id == trackId) },
            )
        }
    }

    fun addExternalSubtitleUri(uri: Uri) {
        val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "External"
        val ext = fileName.substringAfterLast('.', "SRT").uppercase(Locale.US)
        val newTrack = SubtitleTrackUi(
            id = (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
            label = fileName,
            language = "",
            format = ext,
            isSelected = true,
        )
        _audioSubs.update { state ->
            state.copy(
                subtitleTracks = state.subtitleTracks.map { it.copy(isSelected = false) } + newTrack,
            )
        }
    }

    fun setForcedSubtitles(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.FORCED_SUBS] = enabled }
        }
    }

    fun adjustSubtitleDelay(deltaMs: Int) {
        _audioSubs.update {
            it.copy(subtitleDelayMs = (it.subtitleDelayMs + deltaMs).coerceIn(-60_000, 60_000))
        }
    }

    fun resetSubtitleDelay() {
        _audioSubs.update { it.copy(subtitleDelayMs = 0) }
    }

    fun setSubtitleEncoding(encoding: SubtitleEncoding) {
        _audioSubs.update { it.copy(subtitleEncoding = encoding) }
    }

    fun updateSubtitleStyle(transform: (SubtitleStyleState) -> SubtitleStyleState) {
        _audioSubs.update { it.copy(subtitleStyle = transform(it.subtitleStyle)) }
    }

    fun resetSubtitleStyle() {
        _audioSubs.update { it.copy(subtitleStyle = SubtitleStyleState()) }
    }

    // S11 Playback Tab: A-B, Frame Step, Skip amount
    fun setAbPointA() {
        val pos = controller.state.value.positionMs
        _extras.update { state ->
            val currentB = state.abLoop.pointBMs
            val nextLoop = if (currentB != null && currentB < pos) {
                state.abLoop.copy(pointAMs = currentB, pointBMs = pos)
            } else {
                state.abLoop.copy(pointAMs = pos)
            }
            state.copy(abLoop = nextLoop)
        }
    }

    fun setAbPointB() {
        val pos = controller.state.value.positionMs
        _extras.update { state ->
            val currentA = state.abLoop.pointAMs
            val nextLoop = if (currentA != null && pos < currentA) {
                state.abLoop.copy(pointAMs = pos, pointBMs = currentA)
            } else {
                state.abLoop.copy(pointBMs = pos)
            }
            state.copy(abLoop = nextLoop)
        }
    }

    fun toggleAbLoop(enabled: Boolean) {
        _extras.update { state ->
            if (!state.abLoop.canEnable) state else state.copy(abLoop = state.abLoop.copy(enabled = enabled))
        }
    }

    fun clearAbLoop() {
        _extras.update { it.copy(abLoop = AbLoopState()) }
    }

    fun stepFrame(forward: Boolean) {
        val playback = controller.state.value
        if (playback.isPlaying) {
            showDisabledReason(R.string.player_pause_to_step)
            return
        }
        if (!uiState.value.capabilities.supportsFrameStep) {
            showDisabledReason(R.string.player_frame_step_unavailable)
            return
        }
        val fps = if (playback.frameRate > 1f) playback.frameRate else 30f
        val frameMs = (1_000f / fps).roundToInt().toLong().coerceAtLeast(16L)
        val delta = if (forward) frameMs else -frameMs
        controller.seekTo(playback.positionMs + delta)
    }

    fun setDoubleTapSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.DOUBLE_TAP_SECONDS] = seconds }
        }
    }

    // S11 Engine Tab
    fun switchEngine(engineType: EngineType) {
        if (controller.state.value.engineType == engineType) return
        val key = if (engineType == EngineType.LIBMPV) "libmpv" else "libvlc"
        val labelRes = if (engineType == EngineType.LIBMPV) R.string.engine_libmpv else R.string.engine_libvlc
        viewModelScope.launch {
            settingsStore.setEngineDefault(key)
            _effects.send(
                PlayerEffect.ShowMessage(
                    R.string.engine_switched_to,
                    appContext.getString(labelRes),
                ),
            )
        }
    }

    // S12 Queue Sheet
    fun jumpToQueueIndex(index: Int) {
        val queue = uiState.value.queue
        if (index !in queue.items.indices) return
        controller.openQueue(queue.items, index)
        _extras.update { it.copy(queueOverride = queue.copy(currentIndex = index)) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val queue = uiState.value.queue
        if (fromIndex !in queue.items.indices || toIndex !in queue.items.indices || fromIndex == toIndex) return
        if (fromIndex == queue.currentIndex || toIndex == queue.currentIndex) return
        val mutable = queue.items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        _extras.update {
            it.copy(queueOverride = queue.copy(items = mutable))
        }
    }

    fun removeQueueItem(index: Int) {
        val queue = uiState.value.queue
        if (index !in queue.items.indices) return
        val mutable = queue.items.toMutableList()
        mutable.removeAt(index)
        val newCurrent = when {
            mutable.isEmpty() -> -1
            index < queue.currentIndex -> queue.currentIndex - 1
            index == queue.currentIndex -> queue.currentIndex.coerceAtMost(mutable.lastIndex)
            else -> queue.currentIndex
        }
        val updated = queue.copy(items = mutable, currentIndex = newCurrent)
        _extras.update { it.copy(queueOverride = updated) }
        if (index == queue.currentIndex && mutable.isNotEmpty()) {
            controller.openQueue(mutable, newCurrent)
        }
    }

    fun addVideoToQueue(video: VideoLibraryItem, playNext: Boolean) {
        val newItem = QueueItem(
            mediaId = video.id,
            uri = Uri.parse(video.sourceUri),
            title = video.displayName,
            mimeType = video.mimeType,
            durationMs = video.durationMs,
            width = video.width,
            height = video.height,
        )
        val queue = uiState.value.queue
        val mutable = queue.items.toMutableList()
        val insertIndex = if (playNext && queue.currentIndex >= 0) {
            (queue.currentIndex + 1).coerceAtMost(mutable.size)
        } else {
            mutable.size
        }
        mutable.add(insertIndex, newItem)
        val newCurrent = if (queue.currentIndex < 0 && mutable.isNotEmpty()) 0 else queue.currentIndex
        _extras.update {
            it.copy(queueOverride = queue.copy(items = mutable, currentIndex = newCurrent))
        }
    }

    fun toggleShuffle() {
        val queue = uiState.value.queue
        val currentlyShuffled = _extras.value.shuffleEnabled
        if (!currentlyShuffled) {
            if (queue.items.size <= 2 || queue.currentIndex < 0) {
                _extras.update { it.copy(shuffleEnabled = true) }
                return
            }
            val currentIdx = queue.currentIndex
            val head = queue.items.subList(0, currentIdx + 1)
            val tail = queue.items.subList(currentIdx + 1, queue.items.size).shuffled()
            _extras.update {
                it.copy(
                    shuffleEnabled = true,
                    unshuffledOrder = queue.items,
                    queueOverride = queue.copy(items = head + tail),
                )
            }
        } else {
            val original = _extras.value.unshuffledOrder
            val currentMediaId = queue.currentItem?.mediaId
            val restored = if (original != null) {
                val idx = original.indexOfFirst { it.mediaId == currentMediaId }.takeIf { it >= 0 } ?: queue.currentIndex
                queue.copy(items = original, currentIndex = idx)
            } else {
                queue
            }
            _extras.update {
                it.copy(
                    shuffleEnabled = false,
                    unshuffledOrder = null,
                    queueOverride = restored,
                )
            }
        }
    }

    fun cycleRepeatMode() {
        val queue = uiState.value.queue
        val nextMode = when (queue.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _extras.update { it.copy(queueOverride = queue.copy(repeatMode = nextMode)) }
    }

    fun clearQueue() {
        val queue = uiState.value.queue
        val current = queue.currentItem
        val cleared = if (current != null) {
            queue.copy(items = listOf(current), currentIndex = 0)
        } else {
            PlayQueue()
        }
        _extras.update {
            it.copy(
                queueOverride = cleared,
                shuffleEnabled = false,
                unshuffledOrder = null,
            )
        }
    }

    // S13 Chapters
    fun jumpToChapter(chapter: ChapterItem) {
        controller.seekTo(chapter.startMs)
        setChaptersSheetVisible(false)
        resetAutoHide()
    }

    fun previousChapter() {
        val chapters = uiState.value.chapters
        val idx = uiState.value.activeChapterIndex
        if (chapters.isEmpty() || idx < 0) return
        val target = chapters[(idx - 1).coerceAtLeast(0)]
        controller.seekTo(target.startMs)
        resetAutoHide()
    }

    fun nextChapter() {
        val chapters = uiState.value.chapters
        val idx = uiState.value.activeChapterIndex
        if (chapters.isEmpty() || idx < 0) return
        val target = chapters[(idx + 1).coerceAtMost(chapters.lastIndex)]
        controller.seekTo(target.startMs)
        resetAutoHide()
    }

    // Skip markers & Bookmarks & Favorites
    fun skipIntro() {
        val end = uiState.value.skipMarkers.introEndMs ?: return
        dismissedIntroThisVisit = true
        skipIntroHideJob?.cancel()
        _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipIntroPill = false)) }
        controller.seekTo(end)
    }

    fun skipCredits() {
        dismissedCreditsThisVisit = true
        skipCreditsHideJob?.cancel()
        _extras.update { it.copy(skipMarkers = it.skipMarkers.copy(showSkipCreditsPill = false)) }
        if (controller.state.value.hasNext) {
            next()
        } else {
            val dur = controller.state.value.durationMs
            if (dur > 0L) controller.seekTo(dur)
        }
    }

    fun markIntroStart() = saveSkipMarker { current, pos ->
        (current ?: SkipMarkerEntity(itMediaId(), null, null, null)).copy(introStartMs = pos)
    }

    fun markIntroEnd() = saveSkipMarker { current, pos ->
        (current ?: SkipMarkerEntity(itMediaId(), null, null, null)).copy(introEndMs = pos)
    }

    fun markCreditsStart() = saveSkipMarker { current, pos ->
        (current ?: SkipMarkerEntity(itMediaId(), null, null, null)).copy(creditsStartMs = pos)
    }

    fun clearSkipMarkers() {
        val mediaId = controller.state.value.currentItem?.mediaId ?: return
        viewModelScope.launch(dispatchers.io) {
            skipMarkerDao.deleteForMedia(mediaId)
            _extras.update { it.copy(skipMarkers = SkipMarkerState()) }
            _effects.send(PlayerEffect.ShowMessage(R.string.player_markers_cleared))
        }
    }

    private fun itMediaId(): String = controller.state.value.currentItem?.mediaId.orEmpty()

    private fun saveSkipMarker(transform: (SkipMarkerEntity?, Long) -> SkipMarkerEntity) {
        val mediaId = controller.state.value.currentItem?.mediaId ?: return
        val pos = controller.state.value.positionMs
        viewModelScope.launch(dispatchers.io) {
            val existing = skipMarkerDao.getForMedia(mediaId)
            val updated = transform(existing, pos)
            skipMarkerDao.upsert(updated)
            _effects.send(
                PlayerEffect.ShowMessage(
                    R.string.player_markers_saved,
                    Formatters.formatDuration(pos),
                ),
            )
        }
    }

    fun addBookmarkAtCurrentPosition() {
        val item = controller.state.value.currentItem ?: return
        val pos = controller.state.value.positionMs
        val label = Formatters.formatDuration(pos)
        viewModelScope.launch(dispatchers.io) {
            bookmarkDao.insert(
                BookmarkEntity(
                    mediaId = item.mediaId,
                    positionMs = pos,
                    label = label,
                    thumbnailPath = null,
                    createdMs = System.currentTimeMillis(),
                ),
            )
            _effects.send(PlayerEffect.ShowMessage(R.string.player_bookmark_added, label))
        }
    }

    fun toggleFavorite() {
        val mediaId = controller.state.value.currentItem?.mediaId ?: return
        val currentlyFav = uiState.value.isFavorite
        viewModelScope.launch(dispatchers.io) {
            if (currentlyFav) {
                favoriteDao.delete(mediaId)
            } else {
                favoriteDao.insert(FavoriteEntity(mediaId = mediaId, addedMs = System.currentTimeMillis()))
            }
        }
    }

    // S19 Sleep Timer
    fun startSleepTimerMinutes(minutes: Int, presetMinutes: Int?) {
        val clampedMinutes = minutes.coerceIn(1, 720)
        sleepTimerJob?.cancel()
        sleepFadeBaseVolume = null
        val totalSeconds = clampedMinutes * 60L
        _extras.update {
            it.copy(
                sleepTimer = it.sleepTimer.copy(
                    isActive = true,
                    endOfVideo = false,
                    selectedPresetMinutes = presetMinutes,
                    remainingSeconds = totalSeconds,
                ),
            )
        }
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (remaining > 0L) {
                delay(1_000L)
                remaining--
                val timer = _extras.value.sleepTimer
                if (timer.fadeOutEnabled && remaining in 1L..10L) {
                    if (sleepFadeBaseVolume == null) {
                        sleepFadeBaseVolume = controller.state.value.volumePercent
                    }
                    val base = sleepFadeBaseVolume ?: 100
                    val faded = ((base * remaining) / 10L).toInt().coerceIn(0, 200)
                    controller.setVolumePercent(faded)
                }
                _extras.update {
                    it.copy(sleepTimer = it.sleepTimer.copy(remainingSeconds = remaining))
                }
            }
            controller.pause()
            sleepFadeBaseVolume?.let { controller.setVolumePercent(it) }
            sleepFadeBaseVolume = null
            _extras.update {
                it.copy(
                    sleepTimer = SleepTimerState(fadeOutEnabled = it.sleepTimer.fadeOutEnabled),
                )
            }
        }
    }

    fun startSleepTimerEndOfVideo() {
        sleepTimerJob?.cancel()
        sleepFadeBaseVolume = null
        _extras.update {
            it.copy(
                sleepTimer = it.sleepTimer.copy(
                    isActive = true,
                    endOfVideo = true,
                    selectedPresetMinutes = null,
                    remainingSeconds = 0L,
                ),
            )
        }
    }

    fun setSleepTimerFadeOut(enabled: Boolean) {
        _extras.update {
            it.copy(sleepTimer = it.sleepTimer.copy(fadeOutEnabled = enabled))
        }
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.SLEEP_FADE] = enabled }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepFadeBaseVolume?.let { controller.setVolumePercent(it) }
        sleepFadeBaseVolume = null
        _extras.update {
            it.copy(
                sleepTimer = SleepTimerState(fadeOutEnabled = it.sleepTimer.fadeOutEnabled),
            )
        }
    }

    // S20 Screenshot capture & snackbar actions
    fun captureScreenshot() {
        if (!uiState.value.capabilities.supportsSnapshot) {
            showDisabledReason(R.string.screenshot_disabled_reason)
            return
        }
        val surface = surfaceRef?.get()
        val playback = controller.state.value
        val title = playback.currentItem?.title ?: "MediaFlow"
        val isHdr = playback.hdrType.isNotBlank()
        val format = latestSettings.screenshotFormat

        viewModelScope.launch {
            val bitmap = surface?.let { captureSurfaceBitmap(it) }
            if (bitmap == null) {
                showScreenshotResult(ScreenshotSnackbarState.Error(isStorageFull = false))
                return@launch
            }
            val result = withContext(dispatchers.io) {
                saveScreenshotBitmap(bitmap, title, format)
            }
            bitmap.recycle()
            showScreenshotResult(
                result.fold(
                    onSuccess = { uri -> ScreenshotSnackbarState.Saved(uri = uri, savedAsSdr = isHdr) },
                    onFailure = { err ->
                        val isFull = err.message?.contains("ENOSPC", ignoreCase = true) == true ||
                            err.message?.contains("space", ignoreCase = true) == true
                        ScreenshotSnackbarState.Error(isStorageFull = isFull)
                    },
                ),
            )
        }
    }

    private suspend fun captureSurfaceBitmap(surfaceView: SurfaceView): Bitmap? {
        if (surfaceView.width <= 0 || surfaceView.height <= 0 || !surfaceView.holder.surface.isValid) {
            return null
        }
        val bitmap = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
        return suspendCancellableCoroutine { cont ->
            try {
                PixelCopy.request(
                    surfaceView,
                    bitmap,
                    { copyResult ->
                        if (copyResult == PixelCopy.SUCCESS) {
                            cont.resume(bitmap)
                        } else {
                            bitmap.recycle()
                            cont.resume(null)
                        }
                    },
                    Handler(Looper.getMainLooper()),
                )
            } catch (t: Throwable) {
                LocalLog.w("PlayerViewModel", "PixelCopy failed", t)
                bitmap.recycle()
                cont.resume(null)
            }
        }
    }

    private fun saveScreenshotBitmap(
        bitmap: Bitmap,
        rawTitle: String,
        format: ScreenshotFormat,
    ): Result<Uri> = runCatching {
        val safeTitle = rawTitle.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_-]+"), "_")
            .trim('_')
            .ifBlank { "Video" }
            .take(40)
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val isJpeg = format == ScreenshotFormat.JPEG
        val ext = if (isJpeg) "jpg" else "png"
        val mime = if (isJpeg) "image/jpeg" else "image/png"
        val fileName = "MediaFlow_${safeTitle}_$timestamp.$ext"
        val compressFormat = if (isJpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/MediaFlow/Screenshots",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = appContext.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to create MediaStore entry")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(compressFormat, 95, out)) {
                    throw IOException("Failed to encode screenshot")
                }
            } ?: throw IOException("Could not open screenshot output stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    private fun showScreenshotResult(state: ScreenshotSnackbarState) {
        _chrome.update { it.copy(screenshotSnackbar = state) }
        screenshotDismissJob?.cancel()
        screenshotDismissJob = viewModelScope.launch {
            delay(SCREENSHOT_SNACKBAR_MS)
            _chrome.update { it.copy(screenshotSnackbar = ScreenshotSnackbarState.Hidden) }
        }
    }

    fun dismissScreenshotSnackbar() {
        screenshotDismissJob?.cancel()
        _chrome.update { it.copy(screenshotSnackbar = ScreenshotSnackbarState.Hidden) }
    }

    fun openScreenshot(uri: Uri) {
        dismissScreenshotSnackbar()
        viewModelScope.launch {
            _effects.send(PlayerEffect.OpenExternalUri(uri, "image/*"))
        }
    }

    fun shareScreenshot(uri: Uri) {
        dismissScreenshotSnackbar()
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShareUri(uri, "image/*", appContext.getString(R.string.player_screenshot)))
        }
    }

    fun shareCurrentMedia() {
        val item = controller.state.value.currentItem ?: return
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShareUri(item.uri, item.mimeType.ifBlank { "video/*" }, item.title))
        }
    }

    fun reportProblem() {
        val uri = Uri.parse(GITHUB_ISSUES_URL)
        viewModelScope.launch {
            _effects.send(PlayerEffect.OpenExternalUri(uri, ""))
        }
    }

    // Gestures
    fun resetZoom() {
        _chrome.update { it.copy(zoom = 1.0f, panOffset = Offset.Zero) }
    }

    fun onSingleTap() {
        if (_chrome.value.isLocked) {
            _chrome.update { it.copy(unlockHintVisible = true) }
            scheduleUnlockHintHide()
            return
        }
        val next = !_chrome.value.controlsVisible
        _chrome.update { it.copy(controlsVisible = next) }
        if (next) scheduleAutoHide() else hideControlsJob?.cancel()
    }

    fun onDoubleTapSkip(deltaSeconds: Int) {
        if (_chrome.value.isLocked) return
        val step = latestSettings.doubleTapSeconds
        val signedStep = if (deltaSeconds < 0) -step else step
        controller.skipBy(signedStep * 1_000L)
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState(doubleTapTotalSeconds = deltaSeconds)) }
        scheduleOverlayClear(1_200L)
    }

    fun currentBrightness(): Float {
        val current = _chrome.value.windowBrightness
        return if (current >= 0f) current else 0.5f
    }

    fun onBrightnessDrag(brightness: Float) {
        if (_chrome.value.isLocked) return
        _chrome.update {
            it.copy(
                windowBrightness = brightness,
                gestureOverlay = GestureOverlayState(brightnessPercent = (brightness * 100f).roundToInt()),
            )
        }
        viewModelScope.launch {
            _effects.send(PlayerEffect.ApplyWindowBrightness(brightness))
        }
    }

    fun currentVolumePercent(): Int {
        val boost = controller.state.value.volumePercent
        if (boost > 100) return boost
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun onVolumeDrag(volumePercent: Int) {
        if (_chrome.value.isLocked) return
        val clamped = volumePercent.coerceIn(0, 200)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (clamped <= 100) {
            val targetStreamVol = ((clamped / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStreamVol, 0)
            controller.setVolumePercent(100)
        } else {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
            controller.setVolumePercent(clamped)
        }
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState(volumePercent = clamped)) }
    }

    fun onSeekPreview(targetMs: Long, deltaMs: Long) {
        if (_chrome.value.isLocked) return
        _chrome.update {
            it.copy(gestureOverlay = GestureOverlayState(seekTargetMs = targetMs, seekDeltaMs = deltaMs))
        }
    }

    fun onSeekCommit(targetMs: Long) {
        if (_chrome.value.isLocked) return
        controller.seekTo(targetMs)
        scheduleOverlayClear(600L)
    }

    fun onSeekCancel() {
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState()) }
    }

    fun onLongPressStart(speed: Float) {
        if (_chrome.value.isLocked) return
        controller.setTemporarySpeed(speed)
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState(longPressSpeed = speed)) }
    }

    fun onLongPressEnd() {
        controller.clearTemporarySpeed()
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState()) }
    }

    fun onZoomPan(newZoom: Float, panDelta: Offset) {
        if (_chrome.value.isLocked) return
        _chrome.update { current ->
            current.copy(
                zoom = newZoom,
                panOffset = if (newZoom <= 1.01f) Offset.Zero else current.panOffset + panDelta,
            )
        }
    }

    fun onGestureEnd() {
        scheduleOverlayClear(700L)
    }

    // Lifecycle & cleanup
    fun onLeavingPlayerScreen() {
        if (_chrome.value.isLocked) {
            unlockScreen()
        }
        if (!_audioSubs.value.keepVolumeBoost && controller.state.value.volumePercent > 100) {
            controller.setVolumePercent(100)
        }
        controller.savePositionNow()
    }

    fun onAppBackgrounded() {
        if (_chrome.value.isLocked && !_chrome.value.isPipMode) {
            unlockScreen()
        }
        controller.savePositionNow()
        controller.onBackgroundPauseIfDisabled()
    }

    fun showDisabledReason(@StringRes messageRes: Int) {
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShowMessage(messageRes))
        }
    }

    override fun onCleared() {
        cancelSleepTimer()
        super.onCleared()
    }

    private fun resetAutoHide() {
        if (_chrome.value.isLocked) return
        _chrome.update { it.copy(controlsVisible = true) }
        scheduleAutoHide()
    }

    private fun scheduleAutoHide() {
        hideControlsJob?.cancel()
        val timeoutMs = latestSettings.controlsTimeoutSeconds * 1_000L
        hideControlsJob = viewModelScope.launch {
            delay(timeoutMs)
            val chrome = _chrome.value
            val sheetOpen = chrome.activeSheetTab != null ||
                chrome.queueSheetVisible ||
                chrome.chaptersSheetVisible ||
                chrome.sleepTimerDialogVisible
            if (controller.state.value.isPlaying && !sheetOpen && !chrome.isLocked) {
                _chrome.update { it.copy(controlsVisible = false) }
            }
        }
    }

    private fun scheduleOverlayClear(delayMs: Long) {
        clearOverlayJob?.cancel()
        clearOverlayJob = viewModelScope.launch {
            delay(delayMs)
            _chrome.update { it.copy(gestureOverlay = GestureOverlayState()) }
        }
    }

    private fun scheduleUnlockHintHide() {
        unlockHintJob?.cancel()
        unlockHintJob = viewModelScope.launch {
            delay(2_500L)
            _chrome.update { it.copy(unlockHintVisible = false) }
        }
    }

    companion object {
        private const val SKIP_PILL_TIMEOUT_MS = 5_000L
        private const val SCREENSHOT_SNACKBAR_MS = 5_000L
        private const val GITHUB_ISSUES_URL = "https://github.com/mediaflow/mediaflow/issues"
    }
}
