package com.mediaflow.app.feature.playersheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.feature.player.AudioTrackUi
import kotlin.math.roundToInt

/**
 * S11 Audio tab: track selection, volume boost (0..200%), keep boost, loudness normalization, and delay.
 */
@Composable
fun AudioTab(
    tracks: List<AudioTrackUi>,
    volumePercent: Int,
    keepVolumeBoost: Boolean,
    loudnessNormalization: Boolean,
    audioDelayMs: Int,
    supportsAudioDelay: Boolean,
    onSelectTrack: (Int) -> Unit,
    onSetVolumeBoost: (Int) -> Unit,
    onSetKeepBoost: (Boolean) -> Unit,
    onSetLoudnessNorm: (Boolean) -> Unit,
    onAdjustDelay: (Int) -> Unit,
    onResetDelay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = stringResource(R.string.audio_tracks_title),
            style = MaterialTheme.typography.titleSmall,
        )

        if (tracks.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Text(
                    text = stringResource(R.string.audio_no_tracks),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(spacing.md),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                tracks.forEach { track ->
                    val meta = listOf(track.language, track.codec, track.channels)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    val title = if (meta.isNotBlank()) "${track.label} ($meta)" else track.label
                    Surface(
                        onClick = { onSelectTrack(track.id) },
                        shape = MaterialTheme.shapes.small,
                        color = if (track.isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        contentColor = if (track.isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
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
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (track.isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.audio_volume_boost, volumePercent),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (volumePercent > 100) {
                    Text(
                        text = stringResource(R.string.audio_may_distort),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Slider(
                value = volumePercent.toFloat(),
                onValueChange = { onSetVolumeBoost(it.roundToInt()) },
                valueRange = 0f..200f,
            )
        }

        SwitchRow(
            label = stringResource(R.string.audio_keep_boost),
            checked = keepVolumeBoost,
            onCheckedChange = onSetKeepBoost,
        )

        SwitchRow(
            label = stringResource(R.string.audio_loudness_norm),
            checked = loudnessNormalization,
            onCheckedChange = onSetLoudnessNorm,
        )

        if (supportsAudioDelay) {
            DelayStepperRow(
                label = stringResource(R.string.audio_delay),
                delayMs = audioDelayMs,
                minMs = -5_000,
                maxMs = 5_000,
                decreaseContentDescription = stringResource(R.string.audio_delay_decrease),
                increaseContentDescription = stringResource(R.string.audio_delay_increase),
                onAdjust = onAdjustDelay,
                onReset = onResetDelay,
            )
        }
    }
}

@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.touchMin),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
internal fun DelayStepperRow(
    label: String,
    delayMs: Int,
    minMs: Int,
    maxMs: Int,
    decreaseContentDescription: String,
    increaseContentDescription: String,
    onAdjust: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.audio_delay_ms, delayMs),
                style = MediaFlowMonoStyle,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = { onAdjust(-50) },
                enabled = delayMs > minMs,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin)
                    .semantics { contentDescription = decreaseContentDescription },
            ) {
                Text(text = stringResource(R.string.audio_delay_minus))
            }
            TextButton(
                onClick = onReset,
                enabled = delayMs != 0,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(text = stringResource(R.string.action_reset))
            }
            FilledTonalButton(
                onClick = { onAdjust(50) },
                enabled = delayMs < maxMs,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = spacing.touchMin)
                    .semantics { contentDescription = increaseContentDescription },
            ) {
                Text(text = stringResource(R.string.audio_delay_plus))
            }
        }
    }
}
