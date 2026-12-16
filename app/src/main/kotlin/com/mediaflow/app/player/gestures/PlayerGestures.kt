package com.mediaflow.app.player.gestures

import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mediaflow.app.data.prefs.GestureSensitivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

data class PlayerGestureConfig(
    val brightnessEnabled: Boolean = true,
    val volumeEnabled: Boolean = true,
    val seekEnabled: Boolean = true,
    val doubleTapEnabled: Boolean = true,
    val zoomEnabled: Boolean = true,
    val longPressEnabled: Boolean = true,
    val sensitivity: GestureSensitivity = GestureSensitivity.MEDIUM,
    val doubleTapSeconds: Int = 10,
    val longPressSpeed: Float = 2.0f,
    val isLocked: Boolean = false,
)

interface PlayerGestureCallbacks {
    fun currentPositionMs(): Long
    fun durationMs(): Long
    fun currentBrightness(): Float
    fun currentVolumePercent(): Int
    fun currentZoom(): Float
    fun onSingleTap()
    fun onDoubleTapSkip(deltaSeconds: Int)
    fun onBrightnessDrag(brightness: Float)
    fun onVolumeDrag(volumePercent: Int)
    fun onSeekPreview(targetMs: Long, deltaMs: Long)
    fun onSeekCommit(targetMs: Long)
    fun onSeekCancel()
    fun onLongPressStart(speed: Float)
    fun onLongPressEnd()
    fun onZoomPan(zoom: Float, panDelta: Offset)
    fun onGestureEnd()
}

private enum class ActiveDragMode {
    NONE,
    BRIGHTNESS,
    VOLUME,
    SEEK,
    PINCH_PAN,
}

/**
 * Attaches all S10 playback touch gestures to the video surface with 24dp system gesture exclusion
 * strips on the left and right edges so edge drags do not trigger Android system back.
 */
fun Modifier.playerGestures(
    config: PlayerGestureConfig,
    scope: CoroutineScope,
    callbacks: PlayerGestureCallbacks,
): Modifier = composed {
    val currentConfig by rememberUpdatedState(config)
    val currentCallbacks by rememberUpdatedState(callbacks)
    val density = LocalDensity.current
    val exclusionWidthPx = with(density) { 24.dp.toPx() }
    val touchSlopPx = with(density) { 10.dp.toPx() }
    val doubleTapRadiusPx = with(density) { 30.dp.toPx() }

    var stageSize = IntSize.Zero
    var lastSingleTapTime = 0L
    var lastSingleTapPos = Offset.Zero
    var lastDoubleTapCommitTime = 0L
    var accumulatedSkipSeconds = 0
    var singleTapJob: Job? = null

    this
        .onSizeChanged { stageSize = it }
        .systemGestureExclusion { coordinates ->
            val w = coordinates.size.width.toFloat()
            val h = coordinates.size.height.toFloat()
            if (w <= 0f || h <= 0f) return@systemGestureExclusion Rect.Zero
            // Keep left edge excluded up to platform's 200dp cap; narrow if small.
            val strip = exclusionWidthPx.coerceAtMost(w / 6f)
            Rect(0f, 0f, strip, h)
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val cfg = currentConfig
                if (cfg.isLocked) {
                    // Quick tap while locked only notifies controller to show unlock hint.
                    var upEvent = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.all { !it.pressed }) {
                            upEvent = true
                            break
                        }
                    }
                    if (upEvent) currentCallbacks.onSingleTap()
                    return@awaitEachGesture
                }

                val startPos = down.position
                val downTime = System.currentTimeMillis()
                val zone = GestureMath.classifyZone(startPos.x, stageSize.width.toFloat())
                var dragMode = ActiveDragMode.NONE
                var longPressActive = false
                var totalDelta = Offset.Zero
                var startBrightness = currentCallbacks.currentBrightness()
                var startVolume = currentCallbacks.currentVolumePercent()
                var startSeekPos = currentCallbacks.currentPositionMs()
                var latestSeekTarget = startSeekPos
                var multiTouchSeen = false

                val longPressJob = scope.launch {
                    delay(500L)
                    if (cfg.longPressEnabled && dragMode == ActiveDragMode.NONE && !multiTouchSeen) {
                        longPressActive = true
                        currentCallbacks.onLongPressStart(cfg.longPressSpeed)
                    }
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressedCount = event.changes.count { it.pressed }

                        if (pressedCount > 1) {
                            multiTouchSeen = true
                            longPressJob.cancel()
                            if (dragMode == ActiveDragMode.SEEK) {
                                // Second finger cancels seek so pinch and seek never conflict.
                                currentCallbacks.onSeekCancel()
                            }
                            if (cfg.zoomEnabled) {
                                dragMode = ActiveDragMode.PINCH_PAN
                                val zoomFactor = event.calculateZoom()
                                val pan = event.calculatePan()
                                val size = event.calculateCentroidSize(useCurrent = true)
                                if (zoomFactor != 1f || pan != Offset.Zero || size > 0f) {
                                    val newZoom = GestureMath.clampZoom(currentCallbacks.currentZoom() * zoomFactor)
                                    currentCallbacks.onZoomPan(newZoom, pan)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } else if (pressedCount == 1 && !multiTouchSeen && !longPressActive) {
                            val change = event.changes.first()
                            val delta = change.position - change.previousPosition
                            totalDelta += delta

                            if (dragMode == ActiveDragMode.NONE && totalDelta.getDistance() > touchSlopPx) {
                                longPressJob.cancel()
                                val horizontal = abs(totalDelta.x) >= abs(totalDelta.y)
                                dragMode = when {
                                    horizontal && cfg.seekEnabled -> {
                                        startSeekPos = currentCallbacks.currentPositionMs()
                                        ActiveDragMode.SEEK
                                    }
                                    !horizontal && zone == ScreenZone.LEFT && cfg.brightnessEnabled -> {
                                        startBrightness = currentCallbacks.currentBrightness()
                                        ActiveDragMode.BRIGHTNESS
                                    }
                                    !horizontal && zone == ScreenZone.RIGHT && cfg.volumeEnabled -> {
                                        startVolume = currentCallbacks.currentVolumePercent()
                                        ActiveDragMode.VOLUME
                                    }
                                    else -> ActiveDragMode.NONE
                                }
                            }

                            when (dragMode) {
                                ActiveDragMode.BRIGHTNESS -> {
                                    val b = GestureMath.computeBrightness(
                                        startBrightness = startBrightness,
                                        deltaYPx = totalDelta.y,
                                        heightPx = stageSize.height.toFloat(),
                                        sensitivity = cfg.sensitivity,
                                    )
                                    currentCallbacks.onBrightnessDrag(b)
                                    change.consume()
                                }
                                ActiveDragMode.VOLUME -> {
                                    val v = GestureMath.computeVolumePercent(
                                        startPercent = startVolume,
                                        deltaYPx = totalDelta.y,
                                        heightPx = stageSize.height.toFloat(),
                                        sensitivity = cfg.sensitivity,
                                    )
                                    currentCallbacks.onVolumeDrag(v)
                                    change.consume()
                                }
                                ActiveDragMode.SEEK -> {
                                    val dur = currentCallbacks.durationMs()
                                    val target = GestureMath.computeSeekTargetMs(
                                        startPositionMs = startSeekPos,
                                        durationMs = dur,
                                        deltaXPx = totalDelta.x,
                                        widthPx = stageSize.width.toFloat(),
                                        sensitivity = cfg.sensitivity,
                                    )
                                    latestSeekTarget = target
                                    currentCallbacks.onSeekPreview(target, target - startSeekPos)
                                    change.consume()
                                }
                                else -> Unit
                            }
                        }

                        if (event.changes.all { !it.pressed }) {
                            break
                        }
                    }
                } finally {
                    longPressJob.cancel()
                }

                val upTime = System.currentTimeMillis()
                when {
                    longPressActive -> currentCallbacks.onLongPressEnd()
                    dragMode == ActiveDragMode.SEEK -> currentCallbacks.onSeekCommit(latestSeekTarget)
                    dragMode == ActiveDragMode.BRIGHTNESS ||
                        dragMode == ActiveDragMode.VOLUME ||
                        dragMode == ActiveDragMode.PINCH_PAN -> currentCallbacks.onGestureEnd()
                    !multiTouchSeen && (upTime - downTime) <= 300L && totalDelta.getDistance() <= touchSlopPx -> {
                        val isDoubleTap = cfg.doubleTapEnabled &&
                            zone != ScreenZone.CENTER &&
                            (upTime - lastSingleTapTime) <= 300L &&
                            (startPos - lastSingleTapPos).getDistance() <= doubleTapRadiusPx

                        if (isDoubleTap) {
                            singleTapJob?.cancel()
                            val deltaSec = GestureMath.accumulateDoubleTapDelta(
                                lastTapTimeMs = lastDoubleTapCommitTime,
                                nowTimeMs = upTime,
                                previousDeltaSeconds = accumulatedSkipSeconds,
                                stepSeconds = cfg.doubleTapSeconds,
                                zone = zone,
                            )
                            accumulatedSkipSeconds = deltaSec
                            lastDoubleTapCommitTime = upTime
                            lastSingleTapTime = 0L
                            currentCallbacks.onDoubleTapSkip(deltaSec)
                        } else {
                            lastSingleTapTime = upTime
                            lastSingleTapPos = startPos
                            if (cfg.doubleTapEnabled && zone != ScreenZone.CENTER) {
                                singleTapJob?.cancel()
                                singleTapJob = scope.launch {
                                    delay(180L)
                                    currentCallbacks.onSingleTap()
                                }
                            } else {
                                currentCallbacks.onSingleTap()
                            }
                        }
                    }
                }
            }
        }
}
