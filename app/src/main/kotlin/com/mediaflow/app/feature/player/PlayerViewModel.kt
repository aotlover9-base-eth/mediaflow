package com.mediaflow.app.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.view.SurfaceView
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.connections.cast.CastController
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.data.db.daos.FavoriteDao
import com.mediaflow.app.data.db.entities.FavoriteEntity
import com.mediaflow.app.data.files.ColorMatrixOverride
import com.mediaflow.app.data.history.BookmarkRepository
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.data.library.VideoRepository
import com.mediaflow.app.data.markers.SkipMarkerKind
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.ResumeMode
import com.mediaflow.app.data.prefs.SettingKeys
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.player.controller.ControllerNotice
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.PlaybackState
import com.mediaflow.app.player.controller.QueueItem
import com.mediaflow.app.player.controller.RepeatMode
import com.mediaflow.app.player.controller.SleepTimerMode
import com.mediaflow.app.player.engine.EngineType
import com.mediaflow.app.player.gestures.GestureOverlayState
import com.mediaflow.app.player.picture.AspectRatioMath
import com.mediaflow.app.player.picture.ColorMatrixMode
import com.mediaflow.app.player.picture.ColorRange
import com.mediaflow.app.player.picture.CropMode
import com.mediaflow.app.player.picture.FilterPreset
import com.mediaflow.app.player.picture.VideoTransformState
import com.mediaflow.app.player.pip.PipController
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
import javax.inject.Inject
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
    val unlockHintVisible: Boolean = false,
    val isPipMode: Boolean = false,
    val sessionOrientation: SessionOrientation = SessionOrientation.AUTO,
    val activeSheetTab: PlayerSheetTab? = null,
    val queueSheetVisible: Boolean = false,
    val chaptersSheetVisible: Boolean = false,
    val sleepTimerDialogVisible: Boolean = false,
    val castSheetVisible: Boolean = false,
    val bookmarksSheetVisible: Boolean = false,
    val videoInfoSheetVisible: Boolean = false,
    val gestureOverlay: GestureOverlayState = GestureOverlayState(),
    val panOffset: Offset = Offset.Zero,
    val windowBrightness: Float = -1f,
    val isScrubbing: Boolean = false,
    val effectiveVolumePercent: Int? = null,
    val screenshotSnackbar: ScreenshotSnackbarState = ScreenshotSnackbarState.Hidden,
    val selectedSleepPresetMinutes: Int? = null,
    val resumePromptPositionMs: Long? = null,
)

/**
 * Coordinates S10-S13, S19-S20 player UI chrome, gestures, and sheet visibility while
 * delegating all playback, picture, audio, subtitle, queue, A-B loop, sleep timer,
 * skip marker, frame step, and screenshot operations directly to [PlaybackController].
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val controller: PlaybackController,
    val pipController: PipController,
    val castController: CastController,
    private val settingsStore: SettingsStore,
    private val favoriteDao: FavoriteDao,
    private val bookmarkRepository: BookmarkRepository,
    private val videoRepository: VideoRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _chrome = MutableStateFlow(PlayerChromeState())

    private var hideControlsJob: Job? = null
    private var clearOverlayJob: Job? = null
    private var unlockHintJob: Job? = null
    private var screenshotDismissJob: Job? = null

    private var stageWidthPx: Float = 0f
    private var stageHeightPx: Float = 0f
    private var latestSettings = AppSettings()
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

    private val libraryVideosFlow = videoRepository.observeAllVideos()

    val uiState: StateFlow<PlayerUiState> = combine(
        controller.state,
        settingsStore.settings,
        _chrome,
        isFavoriteFlow,
        libraryVideosFlow,
    ) { playback, settings, chrome, isFav, library ->
        mapToUiState(
            playback = playback,
            settings = settings,
            chrome = chrome,
            isFavorite = isFav,
            libraryVideos = library,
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
        observeControllerNotices()
    }

    private fun mapToUiState(
        playback: PlaybackState,
        settings: AppSettings,
        chrome: PlayerChromeState,
        isFavorite: Boolean,
        libraryVideos: List<VideoLibraryItem>,
    ): PlayerUiState {
        val currentItem = playback.currentItem
        val isNetworkLink = currentItem?.uri?.scheme?.let { scheme ->
            scheme.equals("http", ignoreCase = true) ||
                scheme.equals("https", ignoreCase = true) ||
                scheme.equals("rtsp", ignoreCase = true) ||
                scheme.equals("smb", ignoreCase = true) ||
                scheme.equals("nfs", ignoreCase = true)
        } == true

        val audioTracks = playback.audioTracks.map { track ->
            AudioTrackUi(
                id = track.id,
                label = track.name,
                language = track.language,
                codec = track.codec,
                channels = if (track.channels > 0) "${track.channels}ch" else "",
                isSelected = track.isSelected,
            )
        }
        val subtitleTracks = playback.subtitleTracks.map { track ->
            SubtitleTrackUi(
                id = track.id,
                label = track.name,
                language = track.language,
                format = track.format.ifBlank { track.codec },
                isDefault = track.isDefault,
                isForced = track.isForced,
                isSelected = track.isSelected,
                isImageSubtitle = track.isImageSubtitle,
            )
        }
        val isAudioOnly = currentItem?.mimeType?.startsWith("audio/", ignoreCase = true) == true ||
            (playback.isLoaded && !playback.isLoading && !playback.hasVideo && playback.hasAudio)

        val caps = playback.capabilities
        val uiCapabilities = EngineCapabilitiesUi(
            supportsSpeedAbove2xWithPitch = caps.maxPitchKeptRate > 2.0f,
            supportsFrameStep = caps.supportsFrameStep,
            supportsSnapshot = caps.supportsSnapshot,
            supportsMotionSmoothing = caps.supportsMotionSmoothing,
            supportsSharpenUpscaling = caps.supportsSharpen,
            supportsToneMapping = caps.supportsToneMapping,
            supportsExternalSubtitles = caps.supportsExternalSubtitles,
            supportsSubtitleDelay = caps.supportsSubtitleDelay,
            supportsAudioDelay = caps.supportsAudioDelay,
        )

        return PlayerUiState(
            playback = playback,
            queue = playback.queue,
            settings = settings,
            controlsVisible = chrome.controlsVisible,
            isLocked = playback.isLocked,
            unlockHintVisible = chrome.unlockHintVisible,
            isPipMode = chrome.isPipMode,
            sessionOrientation = chrome.sessionOrientation,
            activeSheetTab = chrome.activeSheetTab,
            queueSheetVisible = chrome.queueSheetVisible,
            chaptersSheetVisible = chrome.chaptersSheetVisible,
            sleepTimerDialogVisible = chrome.sleepTimerDialogVisible,
            castSheetVisible = chrome.castSheetVisible,
            bookmarksSheetVisible = chrome.bookmarksSheetVisible,
            videoInfoSheetVisible = chrome.videoInfoSheetVisible,
            pictureFilters = PictureFiltersState.fromCore(playback.filterSettings),
            toneMapping = playback.toneMappingMode,
            hdrOutput = playback.hdrOutput,
            colorRange = playback.colorRange,
            upscalingMode = playback.upscalingMode,
            sharpenStrength = playback.sharpenStrength,
            motionSmoothing = playback.motionSmoothing,
            isBatterySaver = powerManager.isPowerSaveMode,
            aspectState = AspectTransformState.fromCore(playback.videoTransform),
            audioTracks = audioTracks,
            effectiveVolumePercent = chrome.effectiveVolumePercent ?: currentVolumePercent(),
            keepVolumeBoost = playback.keepVolumeBoost,
            loudnessNormalization = playback.loudnessNormalization,
            audioDelayMs = playback.audioDelayMs.toInt(),
            subtitleTracks = subtitleTracks,
            subtitleDelayMs = playback.subtitleDelayMs.toInt(),
            subtitleEncoding = SubtitleEncoding.fromCore(playback.subtitleEncoding),
            subtitleStyle = SubtitleStyleState.fromCore(playback.subtitleStyle),
            abLoop = AbLoopState(
                pointAMs = playback.abLoop.pointAMs,
                pointBMs = playback.abLoop.pointBMs,
                enabled = playback.abLoop.enabled,
            ),
            chapters = playback.chapters.map { ch ->
                ChapterItem(index = ch.index, title = ch.title, startMs = ch.startMs)
            },
            skipMarkers = SkipMarkerState(
                introStartMs = playback.skipMarkers?.introStartMs,
                introEndMs = playback.skipMarkers?.introEndMs,
                creditsStartMs = playback.skipMarkers?.creditsStartMs,
                showSkipIntroPill = playback.activeSkipPrompt == SkipMarkerKind.INTRO,
                showSkipCreditsPill = playback.activeSkipPrompt == SkipMarkerKind.CREDITS,
            ),
            sleepTimer = SleepTimerState(
                isActive = playback.sleepTimer.isActive,
                endOfVideo = playback.sleepTimer.mode == SleepTimerMode.END_OF_VIDEO,
                selectedPresetMinutes = if (playback.sleepTimer.mode == SleepTimerMode.DURATION) {
                    chrome.selectedSleepPresetMinutes
                } else {
                    null
                },
                remainingSeconds = (playback.sleepTimer.remainingMs / 1_000L).coerceAtLeast(0L),
                fadeOutEnabled = playback.sleepTimer.fadeOutEnabled,
            ),
            shuffleEnabled = playback.queue.shuffleEnabled,
            isFavorite = isFavorite,
            isNetworkLink = isNetworkLink,
            isLiveStream = playback.isLive,
            isAudioOnly = isAudioOnly,
            resumePromptPositionMs = chrome.resumePromptPositionMs,
            autoPlayCountdownSeconds = playback.autoPlayCountdownSeconds,
            screenshotSnackbar = chrome.screenshotSnackbar,
            libraryVideos = libraryVideos,
            capabilities = uiCapabilities,
            gestureOverlay = chrome.gestureOverlay,
            zoom = playback.videoTransform.zoom,
            panOffset = chrome.panOffset,
            windowBrightness = chrome.windowBrightness,
        )
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                latestSettings = settings
            }
        }
    }

    private fun observePlaybackUpdates() {
        viewModelScope.launch {
            controller.state.collect { playback ->
                val mediaId = playback.currentItem?.mediaId
                if (mediaId != lastObservedMediaId) {
                    lastObservedMediaId = mediaId
                    _chrome.update {
                        it.copy(
                            panOffset = Offset.Zero,
                            resumePromptPositionMs = null,
                        )
                    }
                }
                if (!playback.sleepTimer.isActive && _chrome.value.selectedSleepPresetMinutes != null) {
                    _chrome.update { it.copy(selectedSleepPresetMinutes = null) }
                }
                checkResumeAskPrompt(playback)
            }
        }
    }

    private fun observeControllerNotices() {
        viewModelScope.launch {
            controller.notices.collect { notice ->
                when (notice) {
                    is ControllerNotice.EngineSwitched -> {
                        val msgRes = if (notice.engineType == EngineType.LIBMPV) {
                            R.string.engine_switched_libmpv
                        } else {
                            R.string.engine_switched_libvlc
                        }
                        _effects.send(PlayerEffect.ShowMessage(msgRes))
                    }

                    is ControllerNotice.ScreenshotSaved -> {
                        showScreenshotResult(
                            ScreenshotSnackbarState.Saved(
                                uri = notice.uri,
                                savedAsSdr = notice.savedAsSdr,
                            ),
                        )
                    }

                    is ControllerNotice.ScreenshotFailed -> {
                        showScreenshotResult(
                            ScreenshotSnackbarState.Error(
                                isStorageFull = notice.error is AppError.StorageFull,
                            ),
                        )
                    }

                    is ControllerNotice.SleepTimerClamped -> {
                        _effects.send(PlayerEffect.ShowMessage(R.string.sleep_timer_clamped))
                    }

                    is ControllerNotice.InfoMessage -> {
                        _effects.send(PlayerEffect.ShowMessage(notice.messageRes))
                    }
                }
            }
        }
    }

    private fun checkResumeAskPrompt(playback: PlaybackState) {
        val item = playback.currentItem ?: return
        if (latestSettings.resumeMode == ResumeMode.ASK &&
            !playback.isLoading &&
            playback.isLoaded &&
            playback.positionMs > 3_000L &&
            resumePromptShownForMediaId != item.mediaId
        ) {
            resumePromptShownForMediaId = item.mediaId
            controller.pause()
            _chrome.update { it.copy(resumePromptPositionMs = playback.positionMs) }
        }
    }

    fun cancelAutoPlayCountdown() = controller.cancelAutoPlayCountdown()

    fun confirmResumeFromPrompt() {
        _chrome.update { it.copy(resumePromptPositionMs = null) }
        controller.play()
    }

    fun startOverFromPrompt() {
        _chrome.update { it.copy(resumePromptPositionMs = null) }
        controller.seekTo(0L)
        controller.play()
    }

    // Surface binding
    fun attachSurface(surfaceView: SurfaceView) {
        if (surfaceView.width > 0 && surfaceView.height > 0) {
            stageWidthPx = surfaceView.width.toFloat()
            stageHeightPx = surfaceView.height.toFloat()
        }
        controller.attachSurface(surfaceView)
    }

    fun detachSurface() {
        controller.detachSurface()
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            stageWidthPx = width.toFloat()
            stageHeightPx = height.toFloat()
        }
        controller.updateSurfaceSize(width, height)
    }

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
        controller.next()
        resetAutoHide()
    }

    fun previous() {
        controller.previous()
        resetAutoHide()
    }

    fun retry() = controller.retry()
    fun replay() = controller.replay()

    fun setSpeed(rate: Float) {
        controller.setSpeed(rate)
        resetAutoHide()
    }

    // Lock, PiP, Orientation
    fun lockScreen() {
        hideControlsJob?.cancel()
        controller.setLocked(true)
        _chrome.update {
            it.copy(
                controlsVisible = false,
                unlockHintVisible = true,
                activeSheetTab = null,
                queueSheetVisible = false,
                chaptersSheetVisible = false,
                sleepTimerDialogVisible = false,
                castSheetVisible = false,
                bookmarksSheetVisible = false,
                videoInfoSheetVisible = false,
            )
        }
        scheduleUnlockHintHide()
    }

    fun unlockScreen() {
        unlockHintJob?.cancel()
        controller.setLocked(false)
        _chrome.update {
            it.copy(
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
                castSheetVisible = false,
                bookmarksSheetVisible = false,
                videoInfoSheetVisible = false,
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
                castSheetVisible = if (visible) false else it.castSheetVisible,
                bookmarksSheetVisible = if (visible) false else it.bookmarksSheetVisible,
                videoInfoSheetVisible = if (visible) false else it.videoInfoSheetVisible,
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
                castSheetVisible = if (visible) false else it.castSheetVisible,
                bookmarksSheetVisible = if (visible) false else it.bookmarksSheetVisible,
                videoInfoSheetVisible = if (visible) false else it.videoInfoSheetVisible,
            )
        }
        if (visible) hideControlsJob?.cancel() else scheduleAutoHide()
    }

    fun setSleepTimerDialogVisible(visible: Boolean) {
        _chrome.update { it.copy(sleepTimerDialogVisible = visible) }
        if (visible) hideControlsJob?.cancel() else scheduleAutoHide()
    }

    fun openCastSheet() {
        hideControlsJob?.cancel()
        _chrome.update {
            it.copy(
                castSheetVisible = true,
                activeSheetTab = null,
                queueSheetVisible = false,
                chaptersSheetVisible = false,
                bookmarksSheetVisible = false,
                videoInfoSheetVisible = false,
            )
        }
    }

    fun closeCastSheet() {
        _chrome.update { it.copy(castSheetVisible = false) }
        scheduleAutoHide()
    }

    fun openBookmarksSheet() {
        hideControlsJob?.cancel()
        _chrome.update {
            it.copy(
                bookmarksSheetVisible = true,
                activeSheetTab = null,
                queueSheetVisible = false,
                chaptersSheetVisible = false,
                castSheetVisible = false,
                videoInfoSheetVisible = false,
            )
        }
    }

    fun closeBookmarksSheet() {
        _chrome.update { it.copy(bookmarksSheetVisible = false) }
        scheduleAutoHide()
    }

    fun openVideoInfoSheet() {
        hideControlsJob?.cancel()
        _chrome.update {
            it.copy(
                videoInfoSheetVisible = true,
                activeSheetTab = null,
                queueSheetVisible = false,
                chaptersSheetVisible = false,
                castSheetVisible = false,
                bookmarksSheetVisible = false,
            )
        }
    }

    fun closeVideoInfoSheet() {
        _chrome.update { it.copy(videoInfoSheetVisible = false) }
        scheduleAutoHide()
    }

    // S11 Picture Tab -> PlaybackController
    fun selectPicturePreset(preset: PicturePreset) {
        controller.applyFilterPreset(preset.toCorePreset())
    }

    fun updatePictureFilter(
        brightness: Int? = null,
        contrast: Int? = null,
        saturation: Int? = null,
        gamma: Int? = null,
        sharpness: Int? = null,
        hue: Int? = null,
    ) {
        val current = controller.state.value.filterSettings
        val next = current.copy(
            preset = FilterPreset.CUSTOM,
            brightness = brightness ?: current.brightness,
            contrast = contrast ?: current.contrast,
            saturation = saturation ?: current.saturation,
            gamma = gamma ?: current.gamma,
            sharpness = sharpness ?: current.sharpness,
            hue = hue ?: current.hue,
        ).clamped()
        controller.setFilters(next)
    }

    fun resetAllPictureFilters() = controller.resetFilters()

    fun setToneMapping(mode: ToneMappingMode) = controller.setToneMapping(mode)

    fun setHdrOutput(enabled: Boolean) = controller.setHdrOutput(enabled)

    fun setColorRange(range: ColorRange) = controller.setColorRange(range)

    fun setUpscalingMode(mode: UpscalingMode) {
        controller.setUpscaling(mode, controller.state.value.sharpenStrength)
    }

    fun setSharpenStrength(strength: Int) {
        controller.setUpscaling(controller.state.value.upscalingMode, strength)
    }

    fun setMotionSmoothing(enabled: Boolean) = controller.setMotionSmoothing(enabled)

    fun setColorMatrixOverride(override: ColorMatrixOverride) {
        val mode = when (override) {
            ColorMatrixOverride.AUTO -> ColorMatrixMode.AUTO
            ColorMatrixOverride.BT_601 -> ColorMatrixMode.BT601
            ColorMatrixOverride.BT_709 -> ColorMatrixMode.BT709
            ColorMatrixOverride.BT_2020 -> ColorMatrixMode.BT2020
        }
        controller.setColorMatrixOverride(mode)
    }

    fun savePictureSettingsAsDefault() {
        controller.saveCurrentFiltersAsDefault()
        val playback = controller.state.value
        viewModelScope.launch {
            settingsStore.update { prefs ->
                prefs[SettingKeys.TONE_MAPPING] = playback.toneMappingMode.name.lowercase()
                prefs[SettingKeys.UPSCALING_MODE] = playback.upscalingMode.name.lowercase()
                prefs[SettingKeys.SHARPEN_STRENGTH] = playback.sharpenStrength
                prefs[SettingKeys.MOTION_SMOOTHING] = playback.motionSmoothing
                prefs[SettingKeys.DEFAULT_ASPECT] = playback.videoTransform.aspectMode.key
            }
            _effects.send(PlayerEffect.ShowMessage(R.string.sheet_saved_as_default))
        }
    }

    // S11 Aspect Tab -> PlaybackController
    fun selectAspectMode(mode: AspectMode) {
        controller.setAspectMode(mode.toCoreAspectMode())
    }

    fun setCustomAspectRatio(width: Int, height: Int) {
        controller.setCustomAspectRatio(width, height)
    }

    fun setCropMode(crop: CropMode) {
        controller.setCropMode(crop)
    }

    fun toggleCrop() {
        val currentCrop = controller.state.value.videoTransform.cropMode
        val nextCrop = if (currentCrop == CropMode.NONE) CropMode.CROP_16_9 else CropMode.NONE
        controller.setCropMode(nextCrop)
    }

    fun setZoom(zoom: Float) {
        val clamped = zoom.coerceIn(VideoTransformState.MIN_ZOOM, VideoTransformState.MAX_ZOOM)
        controller.setVideoZoom(clamped)
        if (clamped <= 1.01f) {
            _chrome.update { it.copy(panOffset = Offset.Zero) }
            controller.setVideoPan(0f, 0f)
        }
    }

    fun rotateVideo(deltaDegrees: Int) {
        val current = controller.state.value.videoTransform.rotationDegrees
        val next = ((current + deltaDegrees) % 360 + 360) % 360
        controller.setVideoRotation(next)
    }

    fun toggleFlipHorizontal() = controller.toggleFlipHorizontal()

    fun toggleFlipVertical() = controller.toggleFlipVertical()

    fun resetAspectTransforms() {
        _chrome.update { it.copy(panOffset = Offset.Zero) }
        controller.resetVideoTransform()
    }

    // S11 Audio Tab -> PlaybackController
    fun selectAudioTrack(trackId: Int) = controller.setAudioTrack(trackId)

    fun setVolumeBoostPercent(percent: Int) {
        applyUnifiedVolume(percent, showOverlay = false)
    }

    fun setKeepVolumeBoost(keep: Boolean) = controller.setKeepVolumeBoost(keep)

    fun setLoudnessNormalization(enabled: Boolean) = controller.setLoudnessNormalization(enabled)

    fun adjustAudioDelay(deltaMs: Int) = controller.stepAudioDelay(deltaMs.toLong())

    fun resetAudioDelay() = controller.setAudioDelay(0L)

    // S11 Subtitles Tab -> PlaybackController
    fun selectSubtitleTrack(trackId: Int) = controller.setSubtitleTrack(trackId)

    fun addExternalSubtitleUri(uri: Uri) {
        controller.addExternalSubtitle(uri)
    }

    fun setForcedSubtitles(enabled: Boolean) = controller.setForcedSubtitles(enabled)

    fun adjustSubtitleDelay(deltaMs: Int) = controller.stepSubtitleDelay(deltaMs.toLong())

    fun resetSubtitleDelay() = controller.setSubtitleDelay(0L)

    fun setSubtitleEncoding(encoding: SubtitleEncoding) {
        controller.setSubtitleEncoding(encoding.toCoreEncoding())
    }

    fun updateSubtitleStyle(transform: (SubtitleStyleState) -> SubtitleStyleState) {
        val currentUi = SubtitleStyleState.fromCore(controller.state.value.subtitleStyle)
        val nextUi = transform(currentUi)
        controller.setSubtitleStyle(nextUi.toCoreStyle())
    }

    fun resetSubtitleStyle() = controller.resetSubtitleStyle()

    // S11 Playback Tab -> PlaybackController
    fun setAbPointA() = controller.setAbLoopPointA()

    fun setAbPointB() = controller.setAbLoopPointB()

    fun toggleAbLoop(enabled: Boolean) {
        if (enabled != controller.state.value.abLoop.enabled) {
            controller.toggleAbLoop()
        }
    }

    fun clearAbLoop() = controller.clearAbLoop()

    fun stepFrame(forward: Boolean) {
        controller.frameStep(forward)
        resetAutoHide()
    }

    fun setDoubleTapSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsStore.update { it[SettingKeys.DOUBLE_TAP_SECONDS] = seconds }
        }
    }

    // S11 Engine Tab & Error recovery -> PlaybackController
    fun switchEngine(engineType: EngineType) {
        controller.switchEngine(engineType)
    }

    fun tryOtherEngine() {
        controller.tryOtherEngine()
    }

    // S12 Queue Sheet -> PlaybackController
    fun jumpToQueueIndex(index: Int) = controller.jumpToQueueIndex(index)

    fun moveQueueItem(fromIndex: Int, toIndex: Int) = controller.reorderQueue(fromIndex, toIndex)

    fun removeQueueItem(index: Int) = controller.removeFromQueue(index)

    fun addVideoToQueue(video: VideoLibraryItem, playNext: Boolean) {
        val item = QueueItem(
            mediaId = video.id,
            uri = Uri.parse(video.sourceUri),
            title = video.displayName,
            mimeType = video.mimeType,
            durationMs = video.durationMs,
            width = video.width,
            height = video.height,
        )
        if (playNext) {
            controller.playNextInQueue(item)
        } else {
            controller.addToQueue(listOf(item))
        }
    }

    fun toggleShuffle() = controller.toggleShuffle()

    fun cycleRepeatMode() = controller.cycleRepeatMode()

    fun clearQueue() = controller.clearQueue()

    fun updateQueue(
        items: List<QueueItem>,
        currentIndex: Int,
        repeatMode: RepeatMode = controller.state.value.queue.repeatMode,
    ) = controller.updateQueue(items, currentIndex, repeatMode)

    // S13 Chapters -> PlaybackController
    fun jumpToChapter(chapter: ChapterItem) {
        controller.selectChapter(chapter.index)
        setChaptersSheetVisible(false)
        resetAutoHide()
    }

    fun previousChapter() {
        controller.previousChapter()
        resetAutoHide()
    }

    fun nextChapter() {
        controller.nextChapter()
        resetAutoHide()
    }

    // Skip markers & Bookmarks & Favorites
    fun skipIntro() = controller.skipActiveMarker()

    fun skipCredits() = controller.skipActiveMarker()

    fun markIntroStart() {
        val pos = controller.state.value.positionMs
        controller.markIntroStart()
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShowMessage(R.string.player_markers_saved, Formatters.formatDuration(pos)))
        }
    }

    fun markIntroEnd() {
        val pos = controller.state.value.positionMs
        controller.markIntroEnd()
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShowMessage(R.string.player_markers_saved, Formatters.formatDuration(pos)))
        }
    }

    fun markCreditsStart() {
        val pos = controller.state.value.positionMs
        controller.markCreditsStart()
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShowMessage(R.string.player_markers_saved, Formatters.formatDuration(pos)))
        }
    }

    fun clearSkipMarkers() {
        controller.clearSkipMarkers()
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShowMessage(R.string.player_markers_cleared))
        }
    }

    fun addBookmarkAtCurrentPosition(thumbnail: Bitmap? = null) {
        val item = controller.state.value.currentItem ?: return
        val pos = controller.state.value.positionMs
        val label = Formatters.formatDuration(pos)
        viewModelScope.launch {
            bookmarkRepository.addBookmark(
                mediaId = item.mediaId,
                positionMs = pos,
                label = label,
                thumbnail = thumbnail,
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

    // S19 Sleep Timer -> PlaybackController
    fun startSleepTimerMinutes(minutes: Int, presetMinutes: Int?) {
        _chrome.update { it.copy(selectedSleepPresetMinutes = presetMinutes) }
        controller.startSleepTimerMinutes(minutes)
    }

    fun startSleepTimerEndOfVideo() {
        _chrome.update { it.copy(selectedSleepPresetMinutes = null) }
        controller.startSleepTimerEndOfVideo()
    }

    fun setSleepTimerFadeOut(enabled: Boolean) = controller.setSleepTimerFadeOut(enabled)

    fun cancelSleepTimer() {
        _chrome.update { it.copy(selectedSleepPresetMinutes = null) }
        controller.cancelSleepTimer()
    }

    // S20 Screenshot capture & snackbar actions -> PlaybackController
    fun captureScreenshot() {
        controller.takeScreenshot()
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
        _chrome.update { it.copy(panOffset = Offset.Zero) }
        controller.setVideoZoom(1.0f)
        controller.setVideoPan(0f, 0f)
    }

    fun onSingleTap() {
        if (controller.state.value.isLocked) {
            _chrome.update { it.copy(unlockHintVisible = true) }
            scheduleUnlockHintHide()
            return
        }
        val next = !_chrome.value.controlsVisible
        _chrome.update { it.copy(controlsVisible = next) }
        if (next) scheduleAutoHide() else hideControlsJob?.cancel()
    }

    fun onDoubleTapSkip(deltaSeconds: Int) {
        if (controller.state.value.isLocked) return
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
        if (controller.state.value.isLocked) return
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
        if (controller.state.value.isLocked) return
        applyUnifiedVolume(volumePercent, showOverlay = true)
    }

    private fun applyUnifiedVolume(volumePercent: Int, showOverlay: Boolean) {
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
        _chrome.update {
            it.copy(
                effectiveVolumePercent = clamped,
                gestureOverlay = if (showOverlay) GestureOverlayState(volumePercent = clamped) else it.gestureOverlay,
            )
        }
    }

    fun onSeekPreview(targetMs: Long, deltaMs: Long) {
        if (controller.state.value.isLocked) return
        _chrome.update {
            it.copy(gestureOverlay = GestureOverlayState(seekTargetMs = targetMs, seekDeltaMs = deltaMs))
        }
    }

    fun onSeekCommit(targetMs: Long) {
        if (controller.state.value.isLocked) return
        controller.seekTo(targetMs)
        scheduleOverlayClear(600L)
    }

    fun onSeekCancel() {
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState()) }
    }

    fun onLongPressStart(speed: Float) {
        if (controller.state.value.isLocked) return
        controller.setTemporarySpeed(speed)
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState(longPressSpeed = speed)) }
    }

    fun onLongPressEnd() {
        controller.clearTemporarySpeed()
        _chrome.update { it.copy(gestureOverlay = GestureOverlayState()) }
    }

    fun onZoomPan(newZoom: Float, panDelta: Offset) {
        if (controller.state.value.isLocked) return
        val clampedZoom = newZoom.coerceIn(VideoTransformState.MIN_ZOOM, VideoTransformState.MAX_ZOOM)
        controller.setVideoZoom(clampedZoom)
        if (clampedZoom <= 1.01f) {
            _chrome.update { it.copy(panOffset = Offset.Zero) }
            controller.setVideoPan(0f, 0f)
            return
        }

        val playback = controller.state.value
        val rawPan = _chrome.value.panOffset + panDelta
        val (clampedX, clampedY) = if (stageWidthPx > 0f && stageHeightPx > 0f) {
            val (renderedW, renderedH) = AspectRatioMath.computeRenderedSize(
                viewportWidth = stageWidthPx,
                viewportHeight = stageHeightPx,
                videoWidth = playback.width,
                videoHeight = playback.height,
                sarNum = playback.sarNum,
                sarDen = playback.sarDen,
                transform = playback.videoTransform.copy(zoom = clampedZoom),
            )
            AspectRatioMath.clampPan(
                panX = rawPan.x,
                panY = rawPan.y,
                renderedWidth = renderedW,
                renderedHeight = renderedH,
                viewportWidth = stageWidthPx,
                viewportHeight = stageHeightPx,
            )
        } else {
            rawPan.x to rawPan.y
        }

        _chrome.update { it.copy(panOffset = Offset(clampedX, clampedY)) }
        val normX = if (stageWidthPx > 0f) (clampedX / stageWidthPx).coerceIn(-1f, 1f) else 0f
        val normY = if (stageHeightPx > 0f) (clampedY / stageHeightPx).coerceIn(-1f, 1f) else 0f
        controller.setVideoPan(normX, normY)
    }

    fun onGestureEnd() {
        scheduleOverlayClear(700L)
    }

    // Lifecycle & cleanup
    fun onScrubbingChanged(scrubbing: Boolean) {
        _chrome.update { it.copy(isScrubbing = scrubbing) }
        if (scrubbing) {
            hideControlsJob?.cancel()
        } else {
            resetAutoHide()
        }
    }

    fun onLeavingPlayerScreen() {
        if (controller.state.value.isLocked) {
            unlockScreen()
        }
        if (!controller.state.value.keepVolumeBoost && controller.state.value.volumePercent > 100) {
            controller.setVolumePercent(100)
        }
        controller.savePositionNow()
        if (!latestSettings.backgroundPlayback && !_chrome.value.isPipMode && controller.state.value.isPlaying) {
            controller.pause()
        }
    }

    fun onAppBackgrounded() {
        if (controller.state.value.isLocked && !_chrome.value.isPipMode) {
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

    private fun resetAutoHide() {
        if (controller.state.value.isLocked) return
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
                chrome.sleepTimerDialogVisible ||
                chrome.castSheetVisible ||
                chrome.bookmarksSheetVisible ||
                chrome.videoInfoSheetVisible
            if (controller.state.value.isPlaying && !sheetOpen && !chrome.isScrubbing && !controller.state.value.isLocked) {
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
        private const val SCREENSHOT_SNACKBAR_MS = 5_000L
        private const val GITHUB_ISSUES_URL = "https://github.com/aotlover9-base-eth/mediaflow/issues"
    }
}
