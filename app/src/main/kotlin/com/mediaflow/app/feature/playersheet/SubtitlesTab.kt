package com.mediaflow.app.feature.playersheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.feature.player.SubtitleColorOption
import com.mediaflow.app.feature.player.SubtitleEncoding
import com.mediaflow.app.feature.player.SubtitleFont
import com.mediaflow.app.feature.player.SubtitleStyleState
import com.mediaflow.app.feature.player.SubtitleTrackUi
import kotlin.math.roundToInt

/**
 * S11 Subtitles tab: embedded/external tracks, image-sub disabled notice, delay, encoding, and full styling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitlesTab(
    tracks: List<SubtitleTrackUi>,
    forcedSubs: Boolean,
    subtitleDelayMs: Int,
    encoding: SubtitleEncoding,
    style: SubtitleStyleState,
    supportsExternalSubtitles: Boolean,
    supportsSubtitleDelay: Boolean,
    onSelectTrack: (Int) -> Unit,
    onPickSubtitleFile: () -> Unit,
    onSetForcedSubs: (Boolean) -> Unit,
    onAdjustDelay: (Int) -> Unit,
    onResetDelay: () -> Unit,
    onSetEncoding: (SubtitleEncoding) -> Unit,
    onUpdateStyle: ((SubtitleStyleState) -> SubtitleStyleState) -> Unit,
    onResetStyle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val noneSelected = tracks.none { it.isSelected }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = stringResource(R.string.subs_tracks_title),
            style = MaterialTheme.typography.titleSmall,
        )

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            SubtitleTrackRow(
                title = stringResource(R.string.subs_off),
                subtitle = null,
                selected = noneSelected,
                enabled = true,
                onClick = { onSelectTrack(-1) },
            )

            tracks.forEach { track ->
                val badges = buildList {
                    if (track.language.isNotBlank()) add(track.language)
                    if (track.format.isNotBlank()) add(track.format)
                    if (track.isDefault) add(stringResource(R.string.subs_default_badge))
                    if (track.isForced) add(stringResource(R.string.subs_forced_badge))
                }.joinToString(" • ")
                val disabledReason = if (track.isImageSubtitle) {
                    stringResource(R.string.subs_image_unsupported)
                } else {
                    badges.ifBlank { null }
                }
                SubtitleTrackRow(
                    title = track.label,
                    subtitle = disabledReason,
                    selected = track.isSelected,
                    enabled = !track.isImageSubtitle,
                    onClick = { onSelectTrack(track.id) },
                )
            }
        }

        if (supportsExternalSubtitles) {
            FilledTonalButton(
                onClick = onPickSubtitleFile,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(imageVector = Icons.Rounded.Subtitles, contentDescription = null)
                Text(
                    text = stringResource(R.string.subs_load_file),
                    modifier = Modifier.padding(start = spacing.sm),
                )
            }
        }

        SwitchRow(
            label = stringResource(R.string.subs_forced_toggle),
            checked = forcedSubs,
            onCheckedChange = onSetForcedSubs,
        )

        if (supportsSubtitleDelay) {
            DelayStepperRow(
                label = stringResource(R.string.subs_delay),
                delayMs = subtitleDelayMs,
                minMs = -60_000,
                maxMs = 60_000,
                decreaseContentDescription = stringResource(R.string.subs_delay_decrease),
                increaseContentDescription = stringResource(R.string.subs_delay_increase),
                onAdjust = onAdjustDelay,
                onReset = onResetDelay,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.subs_encoding),
                style = MaterialTheme.typography.titleSmall,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                SubtitleEncoding.entries.forEach { enc ->
                    val label = enc.labelRes?.let { stringResource(it) } ?: enc.rawLabel
                    FilterChip(
                        selected = encoding == enc,
                        onClick = { onSetEncoding(enc) },
                        label = { Text(text = label) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subs_styling),
                    style = MaterialTheme.typography.titleSmall,
                )
                TextButton(
                    onClick = onResetStyle,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(text = stringResource(R.string.subs_reset_style))
                }
            }

            SwitchRow(
                label = stringResource(R.string.subs_override_ass),
                checked = style.overrideAss,
                onCheckedChange = { checked ->
                    onUpdateStyle { it.copy(overrideAss = checked) }
                },
            )

            Text(
                text = stringResource(R.string.subs_font),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                SubtitleFont.entries.forEach { font ->
                    FilterChip(
                        selected = style.font == font,
                        onClick = { onUpdateStyle { it.copy(font = font) } },
                        label = { Text(text = stringResource(font.labelRes)) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }

            Text(
                text = stringResource(R.string.subs_size, style.textSizeSp),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = style.textSizeSp.toFloat(),
                onValueChange = { v -> onUpdateStyle { it.copy(textSizeSp = v.roundToInt()) } },
                valueRange = 12f..48f,
            )

            ColorSwatchRow(
                label = stringResource(R.string.subs_text_color),
                selected = style.textColor,
                onSelect = { color -> onUpdateStyle { it.copy(textColor = color) } },
            )

            ColorSwatchRow(
                label = stringResource(R.string.subs_outline_color),
                selected = style.outlineColor,
                onSelect = { color -> onUpdateStyle { it.copy(outlineColor = color) } },
            )

            Text(
                text = stringResource(R.string.subs_outline_width, style.outlineWidthDp),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = style.outlineWidthDp.toFloat(),
                onValueChange = { v -> onUpdateStyle { it.copy(outlineWidthDp = v.roundToInt()) } },
                valueRange = 0f..4f,
                steps = 3,
            )

            SwitchRow(
                label = stringResource(R.string.subs_shadow),
                checked = style.shadowEnabled,
                onCheckedChange = { checked ->
                    onUpdateStyle { it.copy(shadowEnabled = checked) }
                },
            )

            Text(
                text = stringResource(R.string.subs_bg_opacity, style.backgroundOpacityPercent),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = style.backgroundOpacityPercent.toFloat(),
                onValueChange = { v ->
                    onUpdateStyle { it.copy(backgroundOpacityPercent = v.roundToInt()) }
                },
                valueRange = 0f..100f,
            )

            Text(
                text = stringResource(R.string.subs_vertical_pos, style.verticalPositionPercent),
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = style.verticalPositionPercent.toFloat(),
                onValueChange = { v ->
                    onUpdateStyle { it.copy(verticalPositionPercent = v.roundToInt()) }
                },
                valueRange = 0f..100f,
            )
        }
    }
}

@Composable
private fun SubtitleTrackRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
            selected -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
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
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            if (selected) {
                Icon(imageVector = Icons.Rounded.CheckCircle, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ColorSwatchRow(
    label: String,
    selected: SubtitleColorOption,
    onSelect: (SubtitleColorOption) -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.touchMin),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            SubtitleColorOption.entries.forEach { option ->
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.RadioButton,
                            onClickLabel = option.name.lowercase(),
                            onClick = { onSelect(option) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(spacing.xl)
                            .clip(CircleShape)
                            .background(Color(option.argb))
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = CircleShape,
                            ),
                    )
                }
            }
        }
    }
}
