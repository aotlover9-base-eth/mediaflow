package com.mediaflow.app.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.BrandPalette
import com.mediaflow.app.core.design.theme.ColorSource
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MotionMode
import com.mediaflow.app.core.design.theme.ThemeMode
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.ReduceMotionOption
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Appearance section covering theme_mode, amoled_black, color_source,
 * brand_palette, density, motion_mode, reduce_motion, and app_language.
 */
@Composable
fun AppearanceSettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val amoledAllowed = settings.themeMode != ThemeMode.LIGHT
    val brandPaletteAllowed = settings.colorSource != ColorSource.WALLPAPER

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSegmentedRow(
            title = stringResource(R.string.pref_theme_mode),
            options = listOf(
                ThemeMode.SYSTEM to R.string.pref_theme_system,
                ThemeMode.LIGHT to R.string.pref_theme_light,
                ThemeMode.DARK to R.string.pref_theme_dark,
            ),
            selected = settings.themeMode,
            onSelect = viewModel::setThemeMode,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_amoled_black),
            helper = stringResource(R.string.pref_amoled_black_desc),
            checked = settings.amoledBlack,
            onCheckedChange = viewModel::setAmoledBlack,
            enabled = amoledAllowed,
            disabledReason = stringResource(R.string.pref_amoled_disabled_reason),
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_color_source),
            options = listOf(
                ColorSource.WALLPAPER to R.string.pref_color_wallpaper,
                ColorSource.BRAND to R.string.pref_color_brand,
                ColorSource.BOTH to R.string.pref_color_both,
            ),
            selected = settings.colorSource,
            onSelect = viewModel::setColorSource,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_brand_palette),
            options = listOf(
                BrandPalette.SUNRISE to R.string.pref_palette_sunrise,
                BrandPalette.LAGOON to R.string.pref_palette_lagoon,
                BrandPalette.BERRY to R.string.pref_palette_berry,
            ),
            selected = settings.brandPalette,
            onSelect = viewModel::setBrandPalette,
            enabled = brandPaletteAllowed,
            disabledReason = stringResource(R.string.pref_palette_disabled_reason),
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_density),
            options = listOf(
                false to R.string.pref_density_comfortable,
                true to R.string.pref_density_compact,
            ),
            selected = settings.compactDensity,
            onSelect = viewModel::setCompactDensity,
        )

        CornerRoundnessControllerCard(
            roundnessPercent = settings.cornerRoundness,
            onRoundnessChange = viewModel::setCornerRoundness,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_motion_mode),
            options = listOf(
                MotionMode.EXPRESSIVE to R.string.pref_motion_expressive,
                MotionMode.SUBTLE to R.string.pref_motion_subtle,
                MotionMode.OFF to R.string.pref_motion_off,
            ),
            selected = settings.motionMode,
            onSelect = viewModel::setMotionMode,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_reduce_motion),
            options = listOf(
                ReduceMotionOption.FOLLOW_SYSTEM to R.string.pref_reduce_follow,
                ReduceMotionOption.ON to R.string.pref_reduce_on,
                ReduceMotionOption.OFF to R.string.pref_reduce_off,
            ),
            selected = settings.reduceMotion,
            onSelect = viewModel::setReduceMotion,
        )

        SettingsDropdownRow(
            title = stringResource(R.string.pref_app_language),
            options = listOf(
                "system" to stringResource(R.string.pref_lang_system),
                "en" to stringResource(R.string.pref_lang_en),
            ),
            selected = settings.appLanguage,
            onSelect = viewModel::setAppLanguage,
        )
    }
}
