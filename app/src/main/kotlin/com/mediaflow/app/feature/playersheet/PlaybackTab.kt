package com.mediaflow.app.feature.playersheet

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.feature.player.AbLoopState
import com.mediaflow.app.feature.player.EngineCapabilitiesUi
import com.mediaflow.app.feature.player.SleepTimerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * S11 Playback tab: speed slider & presets, A-B repeat, frame step, sleep timer, and skip amount.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackTab(
    currentRate: Float,
    isPlaying: Boolean,
    abLoop: AbLoopState,
    sleepTimer: SleepTimerState,
    doubleTapSeconds: Int,
    capabilities: EngineCapabilitiesUi,
    onSetSpeed: (Float) -> Unit,
    onSetAbA: () -> Unit,
    onSetAbB: () -> Unit,
    onToggleAbLoop: (Boolean) -> Unit,
    onClearAbLoop: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSetDoubleTapSeconds: (Int) -> Unit,
    onShowDisabledReason: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val maxSpeed = if (capabilities.supportsSpeedAbove2xWithPitch) 4.0f else 2.0f
    val speedPresets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.playback_speed_range),
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2fx", currentRate),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(
                        onClick = { onSetSpeed(1.0f) },
                        enabled = kotlin.math.abs(currentRate - 1.0f) > 0.01f,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(text = stringResource(R.string.action_reset))
                    }
                }
            }

            Slider(
                value = currentRate.coerceIn(0.25f, maxSpeed),
                onValueChange = onSetSpeed,
                valueRange = 0.25f..maxSpeed,
                steps = ((maxSpeed - 0.25f) / 0.05f).toInt() - 1,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                speedPresets.forEach { preset ->
                    val enabled = preset <= 2.0f || capabilities.supportsSpeedAbove2xWithPitch
                    FilterChip(
                        selected = kotlin.math.abs(currentRate - preset) < 0.01f,
                        onClick = { onSetSpeed(preset) },
                        enabled = enabled,
                        label = { Text(text = formatRateLabel(preset)) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }

            if (!capabilities.supportsSpeedAbove2xWithPitch) {
                Text(
                    text = stringResource(R.string.playback_speed_above_2_disabled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.playback_ab_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                FilledTonalButton(
                    onClick = onSetAbA,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    val label = abLoop.pointAMs?.let { "A: ${Formatters.formatDuration(it)}" }
                        ?: stringResource(R.string.playback_set_a)
                    Text(text = label)
                }
                FilledTonalButton(
                    onClick = onSetAbB,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    val label = abLoop.pointBMs?.let { "B: ${Formatters.formatDuration(it)}" }
                        ?: stringResource(R.string.playback_set_b)
                    Text(text = label)
                }
                TextButton(
                    onClick = onClearAbLoop,
                    enabled = abLoop.pointAMs != null || abLoop.pointBMs != null,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(text = stringResource(R.string.playback_clear_ab))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchMin),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.playback_repeat_ab),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (!abLoop.canEnable) {
                        Text(
                            text = stringResource(R.string.playback_set_b_first),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = abLoop.enabled,
                    onCheckedChange = onToggleAbLoop,
                    enabled = abLoop.canEnable,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.playback_frame_step_title),
                style = MaterialTheme.typography.titleSmall,
            )
            val canStep = !isPlaying && capabilities.supportsFrameStep
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                RepeatableStepButton(
                    icon = Icons.Rounded.SkipPrevious,
                    label = stringResource(R.string.player_prev_frame),
                    enabled = canStep,
                    onStep = { onStepFrame(false) },
                    onDisabledClick = {
                        onShowDisabledReason(
                            if (!capabilities.supportsFrameStep) {
                                R.string.player_frame_step_unavailable
                            } else {
                                R.string.player_pause_to_step
                            },
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                RepeatableStepButton(
                    icon = Icons.Rounded.SkipNext,
                    label = stringResource(R.string.player_next_frame),
                    enabled = canStep,
                    onStep = { onStepFrame(true) },
                    onDisabledClick = {
                        onShowDisabledReason(
                            if (!capabilities.supportsFrameStep) {
                                R.string.player_frame_step_unavailable
                            } else {
                                R.string.player_pause_to_step
                            },
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (!capabilities.supportsFrameStep) {
                Text(
                    text = stringResource(R.string.player_frame_step_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (isPlaying) {
                Text(
                    text = stringResource(R.string.player_pause_to_step),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Surface(
            onClick = onOpenSleepTimer,
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.playback_sleep_timer_label),
                    style = MaterialTheme.typography.bodyMedium,
                )
                val timerText = when {
                    !sleepTimer.isActive -> stringResource(R.string.playback_sleep_off)
                    sleepTimer.endOfVideo -> stringResource(R.string.sleep_timer_end_of_video)
                    else -> Formatters.formatDuration(sleepTimer.remainingSeconds * 1_000L)
                }
                Text(
                    text = timerText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.playback_skip_amount),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                listOf(5, 10, 15, 30).forEach { seconds ->
                    FilterChip(
                        selected = doubleTapSeconds == seconds,
                        onClick = { onSetDoubleTapSeconds(seconds) },
                        label = { Text(text = "${seconds}s") },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }
        }
    }
}

@Composable
private fun RepeatableStepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onStep: () -> Unit,
    onDisabledClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val scope = rememberCoroutineScope()
    val currentOnStep by rememberUpdatedState(onStep)
    val currentOnDisabledClick by rememberUpdatedState(onDisabledClick)

    Surface(
        shape = CircleShape,
        color = if (enabled) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
        },
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier
            .defaultMinSize(minHeight = spacing.touchMin)
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = {
                        if (!enabled) {
                            if (tryAwaitRelease()) {
                                currentOnDisabledClick()
                            }
                            return@detectTapGestures
                        }
                        var didAutoRepeat = false
                        val repeatJob = scope.launch {
                            delay(500L)
                            didAutoRepeat = true
                            while (true) {
                                currentOnStep()
                                delay(250L)
                            }
                        }
                        val released = tryAwaitRelease()
                        repeatJob.cancel()
                        if (released && !didAutoRepeat) {
                            currentOnStep()
                        }
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun formatRateLabel(rate: Float): String {
    val formatted = if (rate % 1f == 0f) {
        "${rate.toInt()}.0"
    } else {
        String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.')
    }
    return "${formatted}x"
}
