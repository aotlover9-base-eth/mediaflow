package com.mediaflow.app.player.picture

import kotlin.math.roundToInt

/**
 * Named picture filter presets from prompt.md §9.
 */
enum class FilterPreset {
    STANDARD,
    VIVID,
    CINEMATIC,
    WARM,
    COOL,
    CUSTOM,
}

/**
 * Live picture filter values applied in the video pipeline.
 * All ranges are clamped on construction or via [clamped].
 */
data class FilterSettings(
    val preset: FilterPreset = FilterPreset.STANDARD,
    val brightness: Int = NEUTRAL,
    val contrast: Int = NEUTRAL,
    val saturation: Int = NEUTRAL,
    val gamma: Int = NEUTRAL,
    val sharpness: Int = NEUTRAL,
    val hue: Int = NEUTRAL,
) {
    /**
     * Converts normalized hue (-100..100) into degrees (-180f..180f).
     */
    val hueDegrees: Float
        get() = (hue.coerceIn(MIN_SIGNED, MAX_SIGNED) / 100f) * 180f

    val isNeutral: Boolean
        get() = brightness == NEUTRAL &&
            contrast == NEUTRAL &&
            saturation == NEUTRAL &&
            gamma == NEUTRAL &&
            sharpness == NEUTRAL &&
            hue == NEUTRAL

    fun clamped(): FilterSettings = copy(
        brightness = brightness.coerceIn(MIN_SIGNED, MAX_SIGNED),
        contrast = contrast.coerceIn(MIN_SIGNED, MAX_SIGNED),
        saturation = saturation.coerceIn(MIN_SIGNED, MAX_SIGNED),
        gamma = gamma.coerceIn(MIN_SIGNED, MAX_SIGNED),
        sharpness = sharpness.coerceIn(MIN_SHARPNESS, MAX_SHARPNESS),
        hue = hue.coerceIn(MIN_SIGNED, MAX_SIGNED),
    )

    fun withBrightness(value: Int): FilterSettings =
        copy(preset = FilterPreset.CUSTOM, brightness = value.coerceIn(MIN_SIGNED, MAX_SIGNED))

    fun withContrast(value: Int): FilterSettings =
        copy(preset = FilterPreset.CUSTOM, contrast = value.coerceIn(MIN_SIGNED, MAX_SIGNED))

    fun withSaturation(value: Int): FilterSettings =
        copy(preset = FilterPreset.CUSTOM, saturation = value.coerceIn(MIN_SIGNED, MAX_SIGNED))

    fun withGamma(value: Int): FilterSettings =
        copy(preset = FilterPreset.CUSTOM, gamma = value.coerceIn(MIN_SIGNED, MAX_SIGNED))

    fun withSharpness(value: Int): FilterSettings =
        copy(preset = FilterPreset.CUSTOM, sharpness = value.coerceIn(MIN_SHARPNESS, MAX_SHARPNESS))

    fun withHue(value: Int): FilterSettings =
        copy(preset = FilterPreset.CUSTOM, hue = value.coerceIn(MIN_SIGNED, MAX_SIGNED))

    /**
     * Converts slider range (-100..100) to VLC/MPV linear contrast/saturation scale centered at 1.0.
     */
    fun toUnitScale(signedValue: Int, minScale: Float = 0f, maxScale: Float = 2f): Float {
        val clamped = signedValue.coerceIn(MIN_SIGNED, MAX_SIGNED)
        return if (clamped >= 0) {
            1f + (clamped / 100f) * (maxScale - 1f)
        } else {
            1f + (clamped / 100f) * (1f - minScale)
        }
    }

    /**
     * Converts VLC brightness range (0.0..2.0, neutral 1.0) or normalized offset (-1.0..1.0).
     */
    fun brightnessOffsetNormalized(): Float =
        brightness.coerceIn(MIN_SIGNED, MAX_SIGNED) / 100f

    fun gammaScale(): Float {
        val norm = gamma.coerceIn(MIN_SIGNED, MAX_SIGNED) / 100f
        return (1f + norm * 0.9f).coerceIn(0.1f, 3.0f)
    }

    fun sharpnessNormalized(): Float =
        sharpness.coerceIn(MIN_SHARPNESS, MAX_SHARPNESS) / 100f

    fun vlcHueDegrees(): Float = hueDegrees.roundToInt().toFloat()

    companion object {
        const val NEUTRAL = 0
        const val MIN_SIGNED = -100
        const val MAX_SIGNED = 100
        const val MIN_SHARPNESS = 0
        const val MAX_SHARPNESS = 100

        fun fromPreset(preset: FilterPreset, customSaved: FilterSettings = FilterSettings()): FilterSettings =
            when (preset) {
                FilterPreset.STANDARD -> FilterSettings(preset = FilterPreset.STANDARD)
                FilterPreset.VIVID -> FilterSettings(
                    preset = FilterPreset.VIVID,
                    saturation = 30,
                    contrast = 10,
                )
                FilterPreset.CINEMATIC -> FilterSettings(
                    preset = FilterPreset.CINEMATIC,
                    contrast = 15,
                    saturation = -8,
                    gamma = -5,
                )
                FilterPreset.WARM -> FilterSettings(
                    preset = FilterPreset.WARM,
                    hue = 8,
                    saturation = 5,
                )
                FilterPreset.COOL -> FilterSettings(
                    preset = FilterPreset.COOL,
                    hue = -8,
                    saturation = 5,
                )
                FilterPreset.CUSTOM -> customSaved.copy(preset = FilterPreset.CUSTOM).clamped()
            }
    }
}
