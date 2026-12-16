package com.mediaflow.app.player.gestures

import com.mediaflow.app.data.prefs.GestureSensitivity
import kotlin.math.max
import kotlin.math.roundToInt

enum class ScreenZone {
    LEFT,
    CENTER,
    RIGHT,
}

/**
 * Pure math helpers for player touch gestures (zones, sensitivity, volume boost, seek scaling).
 */
object GestureMath {

    fun classifyZone(xPx: Float, widthPx: Float): ScreenZone {
        if (widthPx <= 0f) return ScreenZone.CENTER
        val ratio = (xPx / widthPx).coerceIn(0f, 1f)
        return when {
            ratio < 0.33f -> ScreenZone.LEFT
            ratio > 0.67f -> ScreenZone.RIGHT
            else -> ScreenZone.CENTER
        }
    }

    /**
     * Maps vertical drag delta (positive = down, negative = up) to window brightness 0.01..1.0.
     */
    fun computeBrightness(
        startBrightness: Float,
        deltaYPx: Float,
        heightPx: Float,
        sensitivity: GestureSensitivity,
    ): Float {
        if (heightPx <= 0f) return startBrightness.coerceIn(0.01f, 1f)
        val deltaFraction = (-deltaYPx / heightPx) * sensitivity.multiplier
        return (startBrightness + deltaFraction).coerceIn(0.01f, 1f)
    }

    /**
     * Maps vertical drag delta to 0..200% volume (0..100 device volume, 100..200 in-app boost).
     */
    fun computeVolumePercent(
        startPercent: Int,
        deltaYPx: Float,
        heightPx: Float,
        sensitivity: GestureSensitivity,
    ): Int {
        if (heightPx <= 0f) return startPercent.coerceIn(0, 200)
        val deltaPoints = (-deltaYPx / heightPx) * 200f * sensitivity.multiplier
        return (startPercent + deltaPoints).roundToInt().coerceIn(0, 200)
    }

    /**
     * Maps horizontal drag delta across the stage to a clamped target position in milliseconds.
     * A full-width drag covers 5% (low), 10% (medium), or 20% (high) of duration, minimum 5s.
     */
    fun computeSeekTargetMs(
        startPositionMs: Long,
        durationMs: Long,
        deltaXPx: Float,
        widthPx: Float,
        sensitivity: GestureSensitivity,
    ): Long {
        if (widthPx <= 0f || durationMs <= 0L) return startPositionMs.coerceAtLeast(0L)
        val fullWidthSpanMs = max(5_000L, (durationMs * sensitivity.seekFraction).toLong())
        val deltaMs = ((deltaXPx / widthPx) * fullWidthSpanMs).toLong()
        return (startPositionMs + deltaMs).coerceIn(0L, durationMs)
    }

    /**
     * Accumulates double-tap skips when consecutive taps occur within the 1.5s window.
     */
    fun accumulateDoubleTapDelta(
        lastTapTimeMs: Long,
        nowTimeMs: Long,
        previousDeltaSeconds: Int,
        stepSeconds: Int,
        zone: ScreenZone,
    ): Int {
        if (zone == ScreenZone.CENTER) return 0
        val signedStep = if (zone == ScreenZone.LEFT) -stepSeconds else stepSeconds
        val withinWindow = (nowTimeMs - lastTapTimeMs) <= 1_500L
        val sameDirection = (previousDeltaSeconds < 0 && signedStep < 0) ||
            (previousDeltaSeconds > 0 && signedStep > 0)
        return if (withinWindow && sameDirection) {
            previousDeltaSeconds + signedStep
        } else {
            signedStep
        }
    }

    fun clampZoom(zoom: Float): Float = zoom.coerceIn(1.0f, 4.0f)
}
