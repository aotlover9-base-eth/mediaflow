package com.mediaflow.app.player.picture

import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode

/**
 * Tone-mapping configuration for HDR-to-SDR conversion when the display is SDR or HDR output is off.
 */
data class ToneMappingConfig(
    val mode: ToneMappingMode = ToneMappingMode.AUTO,
    val hdrOutputEnabled: Boolean = true,
    val deviceSupportsHdr: Boolean = false,
) {
    /**
     * Tone mapping applies whenever HDR output is disabled or the display lacks HDR capability.
     */
    val shouldToneMapToSdr: Boolean
        get() = !hdrOutputEnabled || !deviceSupportsHdr

    fun toMpvToneMappingAlgorithm(): String = when (mode) {
        ToneMappingMode.AUTO -> "bt.2390"
        ToneMappingMode.GENTLE -> "spline"
        ToneMappingMode.STRONG -> "reinhard"
    }

    fun toMpvToneMappingParam(): String? = when (mode) {
        ToneMappingMode.AUTO -> null
        ToneMappingMode.GENTLE -> "0.35"
        ToneMappingMode.STRONG -> "0.75"
    }
}

/**
 * Hardware/GPU upscaling and optional shader sharpening (no AI upscaler).
 */
data class UpscalingConfig(
    val mode: UpscalingMode = UpscalingMode.AUTO,
    val sharpenStrength: Int = DEFAULT_SHARPEN_STRENGTH,
) {
    val clampedStrength: Int
        get() = sharpenStrength.coerceIn(0, 100)

    fun toMpvScale(): String = when (mode) {
        UpscalingMode.OFF -> "bilinear"
        UpscalingMode.AUTO -> "lanczos"
        UpscalingMode.SHARPEN -> "ewa_lanczossharp"
    }

    fun toMpvSharpenValue(): Float = if (mode == UpscalingMode.SHARPEN) {
        (clampedStrength / 100f) * 1.5f
    } else {
        0f
    }

    companion object {
        const val DEFAULT_SHARPEN_STRENGTH = 40
    }
}

/**
 * Motion smoothing configuration respecting battery saver and engine capability.
 */
data class MotionSmoothingConfig(
    val requestedEnabled: Boolean = false,
    val batterySaverActive: Boolean = false,
    val supportedByEngine: Boolean = false,
) {
    val effectiveEnabled: Boolean
        get() = requestedEnabled && !batterySaverActive && supportedByEngine
}
