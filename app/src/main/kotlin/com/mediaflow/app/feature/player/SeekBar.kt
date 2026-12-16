package com.mediaflow.app.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
 * S10 sleek translucent seek bar: slim 4dp track, crisp circular thumb, chapter ticks,
 * A-B markers, scrub preview time, active chapter badge, LIVE chip, and LTR time labels.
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
    onScrubbingChanged: (Boolean) -> Unit = {},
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
    val currentOnSeekTo by rememberUpdatedState(onSeekTo)
    val currentOnScrubbingChanged by rememberUpdatedState(onScrubbingChanged)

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
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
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
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        if (abLoop.enabled) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.player_ab_loop_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                                )
                            }
                        }
                        if (activeChapter != null) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White,
                            ) {
                                Text(
                                    text = activeChapter.title.ifBlank {
                                        stringResource(R.string.chapters_default_name, activeChapterIndex + 1)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
            ) {
                val totalWidth = maxWidth
                val thumbSize = if (isScrubbing) 18.dp else 14.dp
                val halfThumb = thumbSize / 2
                val usableTrackWidth = (totalWidth - thumbSize).coerceAtLeast(1.dp)

                if (duration > 0L) {
                    // A and B marker pills above track
                    abLoop.pointAMs?.let { aMs ->
                        val frac = (aMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        MarkerPill(
                            label = "A",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (totalWidth - spacing.md) * frac),
                        )
                    }
                    abLoop.pointBMs?.let { bMs ->
                        val frac = (bMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        MarkerPill(
                            label = "B",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (totalWidth - spacing.md) * frac),
                        )
                    }
                }

                val seekEnabled = !isLiveStream && duration > 0L
                val fractionForRender = if (isLiveStream) 1f else shownFraction

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (abLoop.pointAMs != null || abLoop.pointBMs != null) spacing.md else 0.dp)
                        .defaultMinSize(minHeight = spacing.touchMin)
                        .pointerInput(seekEnabled, duration) {
                            if (!seekEnabled) return@pointerInput
                            detectTapGestures { offset ->
                                val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                                currentOnSeekTo((frac * duration).toLong())
                            }
                        }
                        .pointerInput(seekEnabled, duration) {
                            if (!seekEnabled) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isScrubbing = true
                                    currentOnScrubbingChanged(true)
                                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                    scrubFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                                },
                                onDragEnd = {
                                    if (duration > 0L) {
                                        currentOnSeekTo((scrubFraction * duration).toLong())
                                    }
                                    isScrubbing = false
                                    currentOnScrubbingChanged(false)
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                    currentOnScrubbingChanged(false)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                    scrubFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                                },
                            )
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // Inactive slim 4dp track
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = halfThumb)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f)),
                    )

                    // Active slim 4dp progress track
                    Box(
                        modifier = Modifier
                            .padding(start = halfThumb)
                            .width(usableTrackWidth * fractionForRender)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )

                    // Subtle chapter ticks centered along the slim 4dp track
                    if (duration > 0L && chapters.isNotEmpty()) {
                        chapters.forEach { chapter ->
                            if (chapter.startMs > 0L && chapter.startMs < duration) {
                                val frac = (chapter.startMs.toFloat() / duration.toFloat()).coerceIn(0.02f, 0.98f)
                                Box(
                                    modifier = Modifier
                                        .offset(x = halfThumb + usableTrackWidth * frac - 1.dp)
                                        .width(2.dp)
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.65f)),
                                )
                            }
                        }
                    }

                    // Crisp circular scrub thumb
                    if (seekEnabled) {
                        Box(
                            modifier = Modifier
                                .offset(x = usableTrackWidth * fractionForRender)
                                .size(thumbSize)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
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
                    color = Color.White.copy(alpha = 0.9f),
                )
                Text(
                    text = if (isLiveStream) Formatters.formatDuration(positionMs) else Formatters.formatRemaining(shownRemainingMs),
                    style = MediaFlowMonoStyle,
                    color = Color.White.copy(alpha = 0.9f),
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
