package com.mediaflow.app.feature.sleeptimer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.feature.player.SleepTimerState

/**
 * S19 Sleep timer dialog: 15-120m presets, End of video, custom 1-720m with clamping, fade switch, and live countdown.
 */
@Composable
fun SleepTimerDialog(
    state: SleepTimerState,
    onSelectPresetMinutes: (Int) -> Unit,
    onSelectEndOfVideo: () -> Unit,
    onSetCustomMinutes: (Int) -> Unit,
    onToggleFadeOut: (Boolean) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val presets = listOf(15, 30, 45, 60, 90, 120)
    var customInput by remember { mutableStateOf("") }
    var feedbackRes by remember { mutableStateOf<Int?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier.padding(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.sleep_timer_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.isActive) {
                        val badgeText = if (state.endOfVideo) {
                            stringResource(R.string.sleep_timer_end_of_video)
                        } else {
                            stringResource(
                                R.string.sleep_timer_left,
                                Formatters.formatDuration(state.remainingSeconds * 1_000L),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ) {
                            Text(
                                text = badgeText,
                                style = MediaFlowMonoStyle,
                                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                            )
                        }
                    }
                }

                // 3x2 preset grid matching Stitch 19-sleep-timer-dialog.html
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    presets.chunked(3).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            rowPresets.forEach { minutes ->
                                val selected = state.isActive &&
                                    !state.endOfVideo &&
                                    state.selectedPresetMinutes == minutes
                                FilledTonalButton(
                                    onClick = {
                                        feedbackRes = null
                                        onSelectPresetMinutes(minutes)
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainer
                                        },
                                        contentColor = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = spacing.touchMin),
                                    contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
                                ) {
                                    Text(
                                        text = stringResource(R.string.sleep_timer_minutes_preset, minutes),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }

                FilledTonalButton(
                    onClick = {
                        feedbackRes = null
                        onSelectEndOfVideo()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (state.isActive && state.endOfVideo) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (state.isActive && state.endOfVideo) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.sleep_timer_end_of_video),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = customInput,
                            onValueChange = {
                                customInput = it.filter(Char::isDigit).take(4)
                                feedbackRes = null
                            },
                            label = { Text(text = stringResource(R.string.sleep_timer_custom_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val parsed = customInput.toIntOrNull()
                                when {
                                    parsed == null -> feedbackRes = R.string.sleep_timer_invalid
                                    parsed < 1 || parsed > 720 -> {
                                        val clamped = parsed.coerceIn(1, 720)
                                        customInput = clamped.toString()
                                        feedbackRes = R.string.sleep_timer_clamped
                                        onSetCustomMinutes(clamped)
                                    }
                                    else -> {
                                        feedbackRes = null
                                        onSetCustomMinutes(parsed)
                                    }
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(text = stringResource(R.string.sleep_timer_set))
                        }
                    }

                    feedbackRes?.let { resId ->
                        Text(
                            text = stringResource(resId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = spacing.touchMin),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.sleep_timer_fade_out),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.fadeOutEnabled,
                        onCheckedChange = onToggleFadeOut,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (state.isActive) {
                        Arrangement.SpaceBetween
                    } else {
                        Arrangement.End
                    },
                ) {
                    if (state.isActive) {
                        TextButton(
                            onClick = onCancelTimer,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(
                                text = stringResource(R.string.sleep_timer_cancel),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(text = stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}
