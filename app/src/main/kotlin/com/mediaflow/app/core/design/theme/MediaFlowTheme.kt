package com.mediaflow.app.core.design.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.mediaflow.app.core.design.tokens.DesignTokens

@Immutable
data class MediaFlowSpacing(
    val xs: Dp = DesignTokens.Spacing.xs,
    val sm: Dp = DesignTokens.Spacing.sm,
    val md: Dp = DesignTokens.Spacing.md,
    val lg: Dp = DesignTokens.Spacing.lg,
    val xl: Dp = DesignTokens.Spacing.xl,
    val xxl: Dp = DesignTokens.Spacing.xxl,
    val touchMin: Dp = DesignTokens.Spacing.touchMin,
    val screenMargin: Dp = DesignTokens.Spacing.screenMargin,
) {
    companion object {
        val Compact = MediaFlowSpacing(
            xs = DesignTokens.Spacing.xs,
            sm = DesignTokens.Spacing.xs,
            md = DesignTokens.Spacing.sm,
            lg = DesignTokens.Spacing.md,
            xl = DesignTokens.Spacing.lg,
            xxl = DesignTokens.Spacing.xxl,
            touchMin = DesignTokens.Spacing.touchMin,
            screenMargin = DesignTokens.Spacing.md,
        )
    }
}

val LocalMediaFlowSpacing = staticCompositionLocalOf { MediaFlowSpacing() }
val LocalMediaFlowMotion = staticCompositionLocalOf { MediaFlowMotion() }

/**
 * Top-level Material 3 Expressive theme for MediaFlow.
 * Supplies color tokens, Nunito/Roboto typography, 24dp/28dp shapes, spacing, and motion specs.
 */
@Composable
fun MediaFlowTheme(
    config: ThemeConfig = ThemeConfig(),
    content: @Composable () -> Unit,
) {
    val isDark = when (config.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val dynamicScheme = if (
        config.colorSource != ColorSource.BRAND &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }

    val colorScheme = MediaFlowPalettes.resolveColorScheme(
        config = config,
        isDark = isDark,
        dynamicScheme = dynamicScheme,
    )
    val spacing = if (config.compactDensity) MediaFlowSpacing.Compact else MediaFlowSpacing()
    val motion = MediaFlowMotion(
        mode = config.motionMode,
        reduceMotion = config.reduceMotion,
    )

    CompositionLocalProvider(
        LocalMediaFlowSpacing provides spacing,
        LocalMediaFlowMotion provides motion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MediaFlowTypography,
            shapes = MediaFlowShapes,
            content = content,
        )
    }
}
