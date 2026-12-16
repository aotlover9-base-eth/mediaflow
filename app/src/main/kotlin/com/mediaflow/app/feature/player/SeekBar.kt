package com.mediaflow.app.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle

/**
 * S10 SeekBar matching Stitch 10-player exports:
 * chapter ticks, A-B markers, scrub preview time, active chapter/loop badges, LIVE chip, and LTR time labels.
 */
@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    isLiveStream: Boolean,
    chapters: List<ChapterItem>,
    activeChapterIndex: Int,
    abLoop: AbLoopState,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val duration = durationMs.coerceAtLeast(0L)
    val currentFraction = if (duration > 0L) {
        (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val shownFraction = if (isScrubbing) scrubFraction else currentFraction
    val shownPosMs = if (isScrubbing && duration > 0L) (scrubFraction * duration).toLong() else positionMs
    val shownRemainingMs = if (duration > 0L) (duration - shownPosMs).coerceAtLeast(0L) else -1L

    val activeChapter = chapters.getOrNull(activeChapterIndex)

    // Keep seek bar and time labels left-to-right even in RTL locales (prompt.md §10.10 & §20).
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (isScrubbing || abLoop.enabled || activeChapter != null || isLiveStream) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        if (isScrubbing) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) {
                                Text(
                                    text = Formatters.formatDuration(shownPosMs),
                                    style = MediaFlowMonoStyle,
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
                                )
                            }
                        }
                        if (isLiveStream) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.player_live),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        if (abLoop.enabled) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.player_ab_loop_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
                                )
                            }
                        }
                        if (activeChapter != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = activeChapter.title.ifBlank {
                                        stringResource(R.string.chapters_default_name, activeChapterIndex + 1)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
                                )
                            }
                        }
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
            ) {
                val trackWidth = maxWidth
                if (duration > 0L) {
                    // A and B marker pills above track
                    abLoop.pointAMs?.let { aMs ->
                        val frac = (aMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        MarkerPill(
                            label = "A",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (trackWidth - spacing.md) * frac),
                        )
                    }
                    abLoop.pointBMs?.let { bMs ->
                        val frac = (bMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        MarkerPill(
                            label = "B",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (trackWidth - spacing.md) * frac),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (abLoop.pointAMs != null || abLoop.pointBMs != null) spacing.md else 0.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Slider(
                        value = if (isLiveStream) 1f else shownFraction,
                        onValueChange = { value ->
                            if (!isLiveStream && duration > 0L) {
                                isScrubbing = true
                                scrubFraction = value
                            }
                        },
                        onValueChangeFinished = {
                            if (!isLiveStream && duration > 0L) {
                                onSeekTo((scrubFraction * duration).toLong())
                            }
                            isScrubbing = false
                        },
                        enabled = !isLiveStream && duration > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            disabledThumbColor = MaterialTheme.colorScheme.primary,
                            disabledActiveTrackColor = MaterialTheme.colorScheme.primary,
                            disabledInactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    )

                    // Chapter tick marks overlaid cleanly across the track
                    if (duration > 0L && chapters.isNotEmpty()) {
                        chapters.forEach { chapter ->
                            if (chapter.startMs > 0L && chapter.startMs < duration) {
                                val frac = (chapter.startMs.toFloat() / duration.toFloat()).coerceIn(0.02f, 0.98f)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .offset(x = 10.dp + (trackWidth - 20.dp) * frac)
                                        .width(2.dp)
                                        .height(spacing.sm)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)),
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (isLiveStream) stringResource(R.string.player_live) else Formatters.formatDuration(shownPosMs),
                    style = MediaFlowMonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (isLiveStream) Formatters.formatDuration(positionMs) else Formatters.formatRemaining(shownRemainingMs),
                    style = MediaFlowMonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MarkerPill(
    label: String,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.tertiary,
        contentColor = MaterialTheme.colorScheme.onTertiary,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = spacing.xs),
        )
    }
}
