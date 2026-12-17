package com.mediaflow.app.core.design.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.mediaflow.app.core.design.tokens.DesignTokens

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ColorSource {
    WALLPAPER,
    BRAND,
    BOTH,
}

enum class BrandPalette {
    SUNRISE,
    LAGOON,
    BERRY,
}

data class ThemeConfig(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = true,
    val colorSource: ColorSource = ColorSource.BRAND,
    val brandPalette: BrandPalette = BrandPalette.SUNRISE,
    val compactDensity: Boolean = false,
    val motionMode: MotionMode = MotionMode.EXPRESSIVE,
    val reduceMotion: Boolean = false,
    val cornerRoundness: Int = DEFAULT_CORNER_ROUNDNESS,
)

/**
 * Builds the Material 3 ColorScheme for the given brand palette, brightness, and AMOLED setting.
 */
object MediaFlowPalettes {

    fun brandScheme(
        palette: BrandPalette,
        isDark: Boolean,
        amoledBlack: Boolean,
    ): ColorScheme {
        val base = when (palette) {
            BrandPalette.SUNRISE -> if (isDark) sunriseDark() else sunriseLight()
            BrandPalette.LAGOON -> if (isDark) lagoonDark() else lagoonLight()
            BrandPalette.BERRY -> if (isDark) berryDark() else berryLight()
        }
        return if (isDark && amoledBlack) applyAmoledSurfaces(base) else base
    }

    /**
     * Resolves the active color scheme from user preferences and an optional dynamic wallpaper scheme.
     * In BOTH mode, brand palette accents pair with dynamic wallpaper surfaces when available.
     */
    fun resolveColorScheme(
        config: ThemeConfig,
        isDark: Boolean,
        dynamicScheme: ColorScheme? = null,
    ): ColorScheme {
        val brand = brandScheme(config.brandPalette, isDark, config.amoledBlack)
        val resolved = when (config.colorSource) {
            ColorSource.BRAND -> brand
            ColorSource.WALLPAPER -> dynamicScheme ?: brand
            ColorSource.BOTH -> if (dynamicScheme != null) {
                dynamicScheme.copy(
                    primary = brand.primary,
                    onPrimary = brand.onPrimary,
                    primaryContainer = brand.primaryContainer,
                    onPrimaryContainer = brand.onPrimaryContainer,
                    secondary = brand.secondary,
                    onSecondary = brand.onSecondary,
                    secondaryContainer = brand.secondaryContainer,
                    onSecondaryContainer = brand.onSecondaryContainer,
                    tertiary = brand.tertiary,
                    onTertiary = brand.onTertiary,
                    tertiaryContainer = brand.tertiaryContainer,
                    onTertiaryContainer = brand.onTertiaryContainer,
                )
            } else {
                brand
            }
        }
        return if (isDark && config.amoledBlack) applyAmoledSurfaces(resolved) else resolved
    }

    private fun applyAmoledSurfaces(scheme: ColorScheme): ColorScheme = scheme.copy(
        background = DesignTokens.Amoled.surface,
        surface = DesignTokens.Amoled.surface,
        surfaceContainerLowest = DesignTokens.Amoled.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.Amoled.surfaceContainerLow,
        surfaceContainer = DesignTokens.Amoled.surfaceContainer,
        surfaceContainerHigh = DesignTokens.Amoled.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.Amoled.surfaceContainerHighest,
    )

    private fun sunriseLight(): ColorScheme = lightColorScheme(
        primary = DesignTokens.SunriseLight.primary,
        onPrimary = DesignTokens.SunriseLight.onPrimary,
        primaryContainer = DesignTokens.SunriseLight.primaryContainer,
        onPrimaryContainer = DesignTokens.SunriseLight.onPrimaryContainer,
        secondary = DesignTokens.SunriseLight.secondary,
        onSecondary = DesignTokens.SunriseLight.onSecondary,
        secondaryContainer = DesignTokens.SunriseLight.secondaryContainer,
        onSecondaryContainer = DesignTokens.SunriseLight.onSecondaryContainer,
        tertiary = DesignTokens.SunriseLight.tertiary,
        onTertiary = DesignTokens.SunriseLight.onTertiary,
        tertiaryContainer = DesignTokens.SunriseLight.tertiaryContainer,
        onTertiaryContainer = DesignTokens.SunriseLight.onTertiaryContainer,
        error = DesignTokens.SunriseLight.error,
        onError = DesignTokens.SunriseLight.onError,
        errorContainer = DesignTokens.SunriseLight.errorContainer,
        onErrorContainer = DesignTokens.SunriseLight.onErrorContainer,
        background = DesignTokens.SunriseLight.surface,
        onBackground = DesignTokens.SunriseLight.onSurface,
        surface = DesignTokens.SunriseLight.surface,
        onSurface = DesignTokens.SunriseLight.onSurface,
        surfaceVariant = DesignTokens.SunriseLight.surfaceVariant,
        onSurfaceVariant = DesignTokens.SunriseLight.onSurfaceVariant,
        surfaceContainerLowest = DesignTokens.SunriseLight.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.SunriseLight.surfaceContainerLow,
        surfaceContainer = DesignTokens.SunriseLight.surfaceContainer,
        surfaceContainerHigh = DesignTokens.SunriseLight.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.SunriseLight.surfaceContainerHighest,
        outline = DesignTokens.SunriseLight.outline,
        outlineVariant = DesignTokens.SunriseLight.outlineVariant,
        inverseSurface = DesignTokens.SunriseLight.inverseSurface,
        inverseOnSurface = DesignTokens.SunriseLight.inverseOnSurface,
    )

    private fun sunriseDark(): ColorScheme = darkColorScheme(
        primary = DesignTokens.SunriseDark.primary,
        onPrimary = DesignTokens.SunriseDark.onPrimary,
        primaryContainer = DesignTokens.SunriseDark.primaryContainer,
        onPrimaryContainer = DesignTokens.SunriseDark.onPrimaryContainer,
        secondary = DesignTokens.SunriseDark.secondary,
        onSecondary = DesignTokens.SunriseDark.onSecondary,
        secondaryContainer = DesignTokens.SunriseDark.secondaryContainer,
        onSecondaryContainer = DesignTokens.SunriseDark.onSecondaryContainer,
        tertiary = DesignTokens.SunriseDark.tertiary,
        onTertiary = DesignTokens.SunriseDark.onTertiary,
        tertiaryContainer = DesignTokens.SunriseDark.tertiaryContainer,
        onTertiaryContainer = DesignTokens.SunriseDark.onTertiaryContainer,
        error = DesignTokens.SunriseDark.error,
        onError = DesignTokens.SunriseDark.onError,
        errorContainer = DesignTokens.SunriseDark.errorContainer,
        onErrorContainer = DesignTokens.SunriseDark.onErrorContainer,
        background = DesignTokens.SunriseDark.surface,
        onBackground = DesignTokens.SunriseDark.onSurface,
        surface = DesignTokens.SunriseDark.surface,
        onSurface = DesignTokens.SunriseDark.onSurface,
        surfaceVariant = DesignTokens.SunriseDark.surfaceVariant,
        onSurfaceVariant = DesignTokens.SunriseDark.onSurfaceVariant,
        surfaceContainerLowest = DesignTokens.SunriseDark.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.SunriseDark.surfaceContainerLow,
        surfaceContainer = DesignTokens.SunriseDark.surfaceContainer,
        surfaceContainerHigh = DesignTokens.SunriseDark.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.SunriseDark.surfaceContainerHighest,
        outline = DesignTokens.SunriseDark.outline,
        outlineVariant = DesignTokens.SunriseDark.outlineVariant,
        inverseSurface = DesignTokens.SunriseDark.inverseSurface,
        inverseOnSurface = DesignTokens.SunriseDark.inverseOnSurface,
    )

    private fun lagoonLight(): ColorScheme = sunriseLight().copy(
        primary = DesignTokens.LagoonLight.primary,
        onPrimary = DesignTokens.LagoonLight.onPrimary,
        primaryContainer = DesignTokens.LagoonLight.primaryContainer,
        onPrimaryContainer = DesignTokens.LagoonLight.onPrimaryContainer,
        secondary = DesignTokens.LagoonLight.secondary,
        onSecondary = DesignTokens.LagoonLight.onSecondary,
        secondaryContainer = DesignTokens.LagoonLight.secondaryContainer,
        onSecondaryContainer = DesignTokens.LagoonLight.onSecondaryContainer,
        tertiary = DesignTokens.LagoonLight.tertiary,
        onTertiary = DesignTokens.LagoonLight.onTertiary,
        tertiaryContainer = DesignTokens.LagoonLight.tertiaryContainer,
        onTertiaryContainer = DesignTokens.LagoonLight.onTertiaryContainer,
        background = DesignTokens.LagoonLight.surface,
        onBackground = DesignTokens.LagoonLight.onSurface,
        surface = DesignTokens.LagoonLight.surface,
        onSurface = DesignTokens.LagoonLight.onSurface,
        onSurfaceVariant = DesignTokens.LagoonLight.onSurfaceVariant,
        surfaceContainerLowest = DesignTokens.LagoonLight.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.LagoonLight.surfaceContainerLow,
        surfaceContainer = DesignTokens.LagoonLight.surfaceContainer,
        surfaceContainerHigh = DesignTokens.LagoonLight.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.LagoonLight.surfaceContainerHighest,
        outline = DesignTokens.LagoonLight.outline,
    )

    private fun lagoonDark(): ColorScheme = sunriseDark().copy(
        primary = DesignTokens.LagoonDark.primary,
        onPrimary = DesignTokens.LagoonDark.onPrimary,
        primaryContainer = DesignTokens.LagoonDark.primaryContainer,
        onPrimaryContainer = DesignTokens.LagoonDark.onPrimaryContainer,
        secondary = DesignTokens.LagoonDark.secondary,
        onSecondary = DesignTokens.LagoonDark.onSecondary,
        tertiary = DesignTokens.LagoonDark.tertiary,
        onTertiary = DesignTokens.LagoonDark.onTertiary,
        background = DesignTokens.LagoonDark.surface,
        onBackground = DesignTokens.LagoonDark.onSurface,
        surface = DesignTokens.LagoonDark.surface,
        onSurface = DesignTokens.LagoonDark.onSurface,
        surfaceVariant = DesignTokens.LagoonDark.surfaceVariant,
        onSurfaceVariant = DesignTokens.LagoonDark.onSurfaceVariant,
        surfaceContainerLowest = DesignTokens.LagoonDark.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.LagoonDark.surfaceContainerLow,
        surfaceContainer = DesignTokens.LagoonDark.surfaceContainer,
        surfaceContainerHigh = DesignTokens.LagoonDark.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.LagoonDark.surfaceContainerHighest,
        outline = DesignTokens.LagoonDark.outline,
    )

    private fun berryLight(): ColorScheme = sunriseLight().copy(
        primary = DesignTokens.BerryLight.primary,
        onPrimary = DesignTokens.BerryLight.onPrimary,
        primaryContainer = DesignTokens.BerryLight.primaryContainer,
        onPrimaryContainer = DesignTokens.BerryLight.onPrimaryContainer,
        secondary = DesignTokens.BerryLight.secondary,
        onSecondary = DesignTokens.BerryLight.onSecondary,
        secondaryContainer = DesignTokens.BerryLight.secondaryContainer,
        onSecondaryContainer = DesignTokens.BerryLight.onSecondaryContainer,
        tertiary = DesignTokens.BerryLight.tertiary,
        onTertiary = DesignTokens.BerryLight.onTertiary,
        tertiaryContainer = DesignTokens.BerryLight.tertiaryContainer,
        onTertiaryContainer = DesignTokens.BerryLight.onTertiaryContainer,
        background = DesignTokens.BerryLight.surface,
        onBackground = DesignTokens.BerryLight.onSurface,
        surface = DesignTokens.BerryLight.surface,
        onSurface = DesignTokens.BerryLight.onSurface,
        onSurfaceVariant = DesignTokens.BerryLight.onSurfaceVariant,
        surfaceContainerLowest = DesignTokens.BerryLight.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.BerryLight.surfaceContainerLow,
        surfaceContainer = DesignTokens.BerryLight.surfaceContainer,
        surfaceContainerHigh = DesignTokens.BerryLight.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.BerryLight.surfaceContainerHighest,
        outline = DesignTokens.BerryLight.outline,
    )

    private fun berryDark(): ColorScheme = sunriseDark().copy(
        primary = DesignTokens.BerryDark.primary,
        onPrimary = DesignTokens.BerryDark.onPrimary,
        primaryContainer = DesignTokens.BerryDark.primaryContainer,
        onPrimaryContainer = DesignTokens.BerryDark.onPrimaryContainer,
        secondary = DesignTokens.BerryDark.secondary,
        onSecondary = DesignTokens.BerryDark.onSecondary,
        tertiary = DesignTokens.BerryDark.tertiary,
        onTertiary = DesignTokens.BerryDark.onTertiary,
        background = DesignTokens.BerryDark.surface,
        onBackground = DesignTokens.BerryDark.onSurface,
        surface = DesignTokens.BerryDark.surface,
        onSurface = DesignTokens.BerryDark.onSurface,
        surfaceVariant = DesignTokens.BerryDark.surfaceVariant,
        onSurfaceVariant = DesignTokens.BerryDark.onSurfaceVariant,
        surfaceContainerLowest = DesignTokens.BerryDark.surfaceContainerLowest,
        surfaceContainerLow = DesignTokens.BerryDark.surfaceContainerLow,
        surfaceContainer = DesignTokens.BerryDark.surfaceContainer,
        surfaceContainerHigh = DesignTokens.BerryDark.surfaceContainerHigh,
        surfaceContainerHighest = DesignTokens.BerryDark.surfaceContainerHighest,
        outline = DesignTokens.BerryDark.outline,
    )
}
