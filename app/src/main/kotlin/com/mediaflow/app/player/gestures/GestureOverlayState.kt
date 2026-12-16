package com.mediaflow.app.player.gestures

/**
 * Transient overlay state rendered over the S10 video stage during active gestures.
 */
data class GestureOverlayState(
    val brightnessPercent: Int? = null,
    val volumePercent: Int? = null,
    val seekTargetMs: Long? = null,
    val seekDeltaMs: Long? = null,
    val doubleTapTotalSeconds: Int? = null,
    val longPressSpeed: Float? = null,
) {
    val volumeMayDistort: Boolean
        get() = (volumePercent ?: 0) > 100
}
