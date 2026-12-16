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
import com.mediaflow.app.data.prefs.GestureSensitivity
import com.mediaflow.app.feature.settings.SettingsViewModel

/**
 * S22 Gestures section covering all nine gesture keys in prompt.md §15.
 */
@Composable
fun GesturesSettingsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.pref_gesture_brightness),
            checked = settings.gestureBrightness,
            onCheckedChange = viewModel::setGestureBrightness,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.pref_gesture_volume),
            checked = settings.gestureVolume,
            onCheckedChange = viewModel::setGestureVolume,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.pref_gesture_seek),
            checked = settings.gestureSeek,
            onCheckedChange = viewModel::setGestureSeek,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.pref_gesture_double_tap),
            checked = settings.gestureDoubleTap,
            onCheckedChange = viewModel::setGestureDoubleTap,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.pref_gesture_zoom),
            checked = settings.gestureZoom,
            onCheckedChange = viewModel::setGestureZoom,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.pref_gesture_long_press),
            checked = settings.gestureLongPress,
            onCheckedChange = viewModel::setGestureLongPress,
        )

        SettingsSegmentedRow(
            title = stringResource(R.string.pref_gesture_sensitivity),
            options = listOf(
                GestureSensitivity.LOW to R.string.pref_sensitivity_low,
                GestureSensitivity.MEDIUM to R.string.pref_sensitivity_medium,
                GestureSensitivity.HIGH to R.string.pref_sensitivity_high,
            ),
            selected = settings.gestureSensitivity,
            onSelect = viewModel::setGestureSensitivity,
        )

        SettingsChipRow(
            title = stringResource(R.string.pref_double_tap_seconds),
            options = listOf(5 to "5 s", 10 to "10 s", 15 to "15 s", 30 to "30 s"),
            selected = settings.doubleTapSeconds,
            onSelect = viewModel::setDoubleTapSeconds,
            enabled = settings.gestureDoubleTap,
            disabledReason = stringResource(R.string.pref_double_tap_disabled_reason),
        )

        SettingsChipRow(
            title = stringResource(R.string.pref_long_press_speed),
            options = listOf(1.5f to "1.5x", 2.0f to "2.0x", 3.0f to "3.0x"),
            selected = settings.longPressSpeed,
            onSelect = viewModel::setLongPressSpeed,
            enabled = settings.gestureLongPress,
            disabledReason = stringResource(R.string.pref_long_press_disabled_reason),
        )
    }
}
