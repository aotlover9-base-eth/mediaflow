package com.mediaflow.app.player.subtitles

/**
 * Styling options applied to text subtitles (SRT/VTT, and optionally ASS/SSA when [overrideAssStyles] is true).
 * Matches prompt.md §10.5.
 */
data class SubtitleStyle(
    val fontFamily: String = DEFAULT_FONT,
    val fontSizeSp: Float = DEFAULT_FONT_SIZE_SP,
    val textColorArgb: Long = DEFAULT_TEXT_COLOR,
    val outlineColorArgb: Long = DEFAULT_OUTLINE_COLOR,
    val outlineWidthDp: Float = DEFAULT_OUTLINE_WIDTH_DP,
    val shadowEnabled: Boolean = true,
    val backgroundColorArgb: Long = DEFAULT_BACKGROUND_COLOR,
    val backgroundOpacity: Float = DEFAULT_BACKGROUND_OPACITY,
    val verticalPositionPercent: Int = DEFAULT_VERTICAL_POSITION,
    val overrideAssStyles: Boolean = false,
) {
    fun clamped(): SubtitleStyle = copy(
        fontSizeSp = fontSizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP),
        outlineWidthDp = outlineWidthDp.coerceIn(MIN_OUTLINE_DP, MAX_OUTLINE_DP),
        backgroundOpacity = backgroundOpacity.coerceIn(0f, 1f),
        verticalPositionPercent = verticalPositionPercent.coerceIn(0, 100),
    )

    /**
     * Formats an ARGB color as MPV's #AARRGGBB hex string.
     */
    fun toMpvColor(argb: Long, alphaScale: Float = 1f): String {
        val baseAlpha = ((argb ushr 24) and 0xFF)
        val scaledAlpha = (baseAlpha * alphaScale.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        val rgb = argb and 0x00FFFFFFL
        return String.format("#%02X%06X", scaledAlpha, rgb)
    }

    companion object {
        const val DEFAULT_FONT = "sans-serif"
        const val DEFAULT_FONT_SIZE_SP = 20f
        const val MIN_FONT_SIZE_SP = 12f
        const val MAX_FONT_SIZE_SP = 48f
        const val DEFAULT_TEXT_COLOR = 0xFFFFFFFFL
        const val DEFAULT_OUTLINE_COLOR = 0xFF000000L
        const val DEFAULT_OUTLINE_WIDTH_DP = 2f
        const val MIN_OUTLINE_DP = 0f
        const val MAX_OUTLINE_DP = 4f
        const val DEFAULT_BACKGROUND_COLOR = 0xFF000000L
        const val DEFAULT_BACKGROUND_OPACITY = 0.35f
        const val DEFAULT_VERTICAL_POSITION = 92

        val DEFAULT = SubtitleStyle()
    }
}
