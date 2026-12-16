package com.mediaflow.app.feature.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.HwDecodeMode
import com.mediaflow.app.data.prefs.PlayerStyle
import com.mediaflow.app.data.prefs.ResumeMode
import com.mediaflow.app.data.prefs.ScreenshotFormat
import com.mediaflow.app.data.prefs.ToneMappingMode
import com.mediaflow.app.data.prefs.UpscalingMode
import com.mediaflow.app.feature.settings.SettingsViewModel
import java.util.Locale
import kotlin.math.roundToInt

/**
 * S22 Player section covering every Player key in prompt.md §15.
 */
@Composable
fun PlayerSettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val languageOptions = listOf(
        "none" to stringResource(R.string.pref_lang_none),
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "ja" to "日本語",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSegmentedRow(
            title = stringResource(R.string.pref_player_style),
            options = listOf(
                PlayerStyle.IMMERSIVE to R.string.pref_player_style_immersive,
                PlayerStyle.MINI_PLAYER to R.string.pref_player_style_mini,
            ),
            selected = settings.playerStyle,
            onSelect = viewModel::setPlayerStyle,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_engine_default),
            options = listOf(
                "libvlc" to R.string.pref_engine_libvlc,
                "libmpv" to R.string.pref_engine_libmpv,
            ),
            selected = settings.engineDefault,
            onSelect = viewModel::setEngineDefault,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_try_other_engine),
            helper = stringResource(R.string.pref_try_other_engine_desc),
            checked = settings.tryOtherEngine,
            onCheckedChange = viewModel::setTryOtherEngine,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_hw_decode),
            options = listOf(
                HwDecodeMode.AUTO to R.string.pref_hw_auto,
                HwDecodeMode.HARDWARE to R.string.pref_hw_hardware,
                HwDecodeMode.SOFTWARE to R.string.pref_hw_software,
            ),
            selected = settings.hwDecode,
            onSelect = viewModel::setHwDecode,
        )

        val speedSteps = (settings.defaultSpeed * 20f).roundToInt().coerceIn(5, 80)
        SettingsIntSliderRow(
            title = stringResource(R.string.pref_default_speed),
            value = speedSteps,
            valueRange = 5..80,
            step = 1,
            valueLabel = String.format(Locale.US, "%.2fx", speedSteps / 20f),
            onValueChange = { viewModel.setDefaultSpeed(it / 20f) },
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_resume_mode),
            options = listOf(
                ResumeMode.AUTO to R.string.pref_resume_auto,
                ResumeMode.ASK to R.string.pref_resume_ask,
            ),
            selected = settings.resumeMode,
            onSelect = viewModel::setResumeMode,
        )

        SettingsIntSliderRow(
            title = stringResource(R.string.pref_finished_percent),
            value = settings.finishedPercent,
            valueRange = 80..100,
            step = 1,
            valueLabel = "${settings.finishedPercent}%",
            onValueChange = viewModel::setFinishedPercent,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_auto_play_next),
            checked = settings.autoPlayNext,
            onCheckedChange = viewModel::setAutoPlayNext,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_auto_play_credits),
            checked = settings.autoPlayCredits,
            onCheckedChange = viewModel::setAutoPlayCredits,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_background_playback),
            checked = settings.backgroundPlayback,
            onCheckedChange = viewModel::setBackgroundPlayback,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_pip_on_home),
            checked = settings.pipOnHome,
            onCheckedChange = viewModel::setPipOnHome,
        )

        SettingsIntSliderRow(
            title = stringResource(R.string.pref_controls_timeout),
            value = settings.controlsTimeoutSeconds,
            valueRange = 2..10,
            step = 1,
            valueLabel = "${settings.controlsTimeoutSeconds} s",
            onValueChange = viewModel::setControlsTimeoutSeconds,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_auto_rotate),
            checked = settings.autoRotate,
            onCheckedChange = viewModel::setAutoRotate,
        )

        SettingsChipRow(
            title = stringResource(R.string.pref_default_aspect),
            options = listOf(
                "original" to "Original",
                "fit" to "Fit",
                "fill" to "Fill",
                "16:9" to "16:9",
                "21:9" to "21:9",
                "4:3" to "4:3",
                "1:1" to "1:1",
            ),
            selected = settings.defaultAspect,
            onSelect = viewModel::setDefaultAspect,
        )

        SettingsDropdownRow(
            title = stringResource(R.string.pref_subtitle_language),
            options = languageOptions,
            selected = settings.subtitleLanguage,
            onSelect = viewModel::setSubtitleLanguage,
        )

        SettingsDropdownRow(
            title = stringResource(R.string.pref_audio_language),
            options = languageOptions,
            selected = settings.audioLanguage,
            onSelect = viewModel::setAudioLanguage,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_forced_subs),
            checked = settings.forcedSubs,
            onCheckedChange = viewModel::setForcedSubs,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_motion_smoothing),
            helper = stringResource(R.string.pref_motion_smoothing_desc),
            checked = settings.motionSmoothing,
            onCheckedChange = viewModel::setMotionSmoothing,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_upscaling_mode),
            options = listOf(
                UpscalingMode.OFF to R.string.pref_upscaling_off,
                UpscalingMode.AUTO to R.string.pref_upscaling_auto,
                UpscalingMode.SHARPEN to R.string.pref_upscaling_sharpen,
            ),
            selected = settings.upscalingMode,
            onSelect = viewModel::setUpscalingMode,
        )

        SettingsIntSliderRow(
            title = stringResource(R.string.pref_sharpen_strength),
            value = settings.sharpenStrength,
            valueRange = 0..100,
            step = 5,
            valueLabel = "${settings.sharpenStrength}%",
            onValueChange = viewModel::setSharpenStrength,
            enabled = settings.upscalingMode == UpscalingMode.SHARPEN,
            disabledReason = stringResource(R.string.pref_sharpen_disabled_reason),
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_tone_mapping),
            options = listOf(
                ToneMappingMode.AUTO to R.string.pref_tone_auto,
                ToneMappingMode.GENTLE to R.string.pref_tone_gentle,
                ToneMappingMode.STRONG to R.string.pref_tone_strong,
            ),
            selected = settings.toneMapping,
            onSelect = viewModel::setToneMapping,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_hdr_output),
            checked = settings.hdrOutput,
            onCheckedChange = viewModel::setHdrOutput,
        )

        SettingsSwitchRow(
            title = stringResource(R.string.pref_sleep_fade),
            helper = stringResource(R.string.pref_sleep_fade_desc),
            checked = settings.sleepFade,
            onCheckedChange = viewModel::setSleepFade,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_screenshot_format),
            options = listOf(
                ScreenshotFormat.PNG to R.string.pref_screenshot_png,
                ScreenshotFormat.JPEG to R.string.pref_screenshot_jpeg,
            ),
            selected = settings.screenshotFormat,
            onSelect = viewModel::setScreenshotFormat,
        )
    }
}
