package com.mediaflow.app.feature.player

import android.content.Context
import android.media.AudioManager
import android.view.SurfaceView
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediaflow.app.R
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.SettingsStore
import com.mediaflow.app.player.controller.PlaybackController
import com.mediaflow.app.player.controller.PlaybackState
import com.mediaflow.app.player.gestures.GestureOverlayState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val settings: AppSettings = AppSettings(),
    val controlsVisible: Boolean = true,
    val speedSheetVisible: Boolean = false,
    val gestureOverlay: GestureOverlayState = GestureOverlayState(),
    val zoom: Float = 1.0f,
    val panOffset: Offset = Offset.Zero,
    val windowBrightness: Float = -1f, // -1f means system default
)

sealed interface PlayerEffect {
    data class ShowMessage(@StringRes val messageRes: Int) : PlayerEffect
    data class ApplyWindowBrightness(val brightness: Float) : PlayerEffect
}

/**
 * Coordinates S10 Player UI state, controls auto-hide, volume/brightness gesture mapping,
 * zoom/pan, and speed sheet actions on top of PlaybackController.
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val controller: PlaybackController,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _controlsVisible = MutableStateFlow(true)
    private val _speedSheetVisible = MutableStateFlow(false)
    private val _gestureOverlay = MutableStateFlow(GestureOverlayState())
    private val _zoom = MutableStateFlow(1.0f)
    private val _panOffset = MutableStateFlow(Offset.Zero)
    private val _brightness = MutableStateFlow(-1f)

    private var hideControlsJob: Job? = null
    private var clearOverlayJob: Job? = null

    private val _effects = Channel<PlayerEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    val uiState: StateFlow<PlayerUiState> = combine(
        controller.state,
        settingsStore.settings,
        _controlsVisible,
        _speedSheetVisible,
        _gestureOverlay,
    ) { playback, settings, controls, speedSheet, overlay ->
        PlayerUiState(
            playback = playback,
            settings = settings,
            controlsVisible = controls,
            speedSheetVisible = speedSheet,
            gestureOverlay = overlay,
        )
    }.combine(_zoom) { state, zoom ->
        state.copy(zoom = zoom)
    }.combine(_panOffset) { state, pan ->
        state.copy(panOffset = pan)
    }.combine(_brightness) { state, brightness ->
        state.copy(windowBrightness = brightness)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(playback = controller.state.value),
    )

    init {
        scheduleAutoHide()
    }

    fun attachSurface(surfaceView: SurfaceView) = controller.attachSurface(surfaceView)
    fun detachSurface() = controller.detachSurface()
    fun updateSurfaceSize(w: Int, h: Int) = controller.updateSurfaceSize(w, h)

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

    fun showSpeedSheet(visible: Boolean) {
        _speedSheetVisible.value = visible
        if (visible) hideControlsJob?.cancel() else scheduleAutoHide()
    }

    fun resetZoom() {
        _zoom.value = 1.0f
        _panOffset.value = Offset.Zero
    }

    fun onSingleTap() {
        val next = !_controlsVisible.value
        _controlsVisible.value = next
        if (next) scheduleAutoHide() else hideControlsJob?.cancel()
    }

    fun onDoubleTapSkip(deltaSeconds: Int) {
        val step = uiState.value.settings.doubleTapSeconds
        val signedStep = if (deltaSeconds < 0) -step else step
        controller.skipBy(signedStep * 1_000L)
        _gestureOverlay.value = GestureOverlayState(doubleTapTotalSeconds = deltaSeconds)
        scheduleOverlayClear(1_200L)
    }

    fun currentBrightness(): Float {
        val current = _brightness.value
        return if (current >= 0f) current else 0.5f
    }

    fun onBrightnessDrag(brightness: Float) {
        _brightness.value = brightness
        _gestureOverlay.value = GestureOverlayState(brightnessPercent = (brightness * 100f).roundToInt())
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
        _gestureOverlay.value = GestureOverlayState(volumePercent = clamped)
    }

    fun onSeekPreview(targetMs: Long, deltaMs: Long) {
        _gestureOverlay.value = GestureOverlayState(seekTargetMs = targetMs, seekDeltaMs = deltaMs)
    }

    fun onSeekCommit(targetMs: Long) {
        controller.seekTo(targetMs)
        scheduleOverlayClear(600L)
    }

    fun onSeekCancel() {
        _gestureOverlay.value = GestureOverlayState()
    }

    fun onLongPressStart(speed: Float) {
        controller.setTemporarySpeed(speed)
        _gestureOverlay.value = GestureOverlayState(longPressSpeed = speed)
    }

    fun onLongPressEnd() {
        controller.clearTemporarySpeed()
        _gestureOverlay.value = GestureOverlayState()
    }

    fun onZoomPan(newZoom: Float, panDelta: Offset) {
        _zoom.value = newZoom
        _panOffset.update { current ->
            if (newZoom <= 1.01f) Offset.Zero else current + panDelta
        }
    }

    fun onGestureEnd() {
        scheduleOverlayClear(700L)
    }

    fun onLeavingPlayerScreen() {
        controller.savePositionNow()
    }

    fun onAppBackgrounded() {
        controller.savePositionNow()
        controller.onBackgroundPauseIfDisabled()
    }

    fun showDeferredFeatureMessage(@StringRes messageRes: Int) {
        viewModelScope.launch {
            _effects.send(PlayerEffect.ShowMessage(messageRes))
        }
    }

    private fun resetAutoHide() {
        _controlsVisible.value = true
        scheduleAutoHide()
    }

    private fun scheduleAutoHide() {
        hideControlsJob?.cancel()
        val timeoutMs = uiState.value.settings.controlsTimeoutSeconds * 1_000L
        hideControlsJob = viewModelScope.launch {
            delay(timeoutMs)
            if (controller.state.value.isPlaying && !_speedSheetVisible.value) {
                _controlsVisible.value = false
            }
        }
    }

    private fun scheduleOverlayClear(delayMs: Long) {
        clearOverlayJob?.cancel()
        clearOverlayJob = viewModelScope.launch {
            delay(delayMs)
            _gestureOverlay.value = GestureOverlayState()
        }
    }
}
