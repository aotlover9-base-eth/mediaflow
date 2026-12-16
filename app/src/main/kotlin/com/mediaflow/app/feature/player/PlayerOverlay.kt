package com.mediaflow.app.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.ErrorPanel
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.core.design.tokens.DesignTokens
import com.mediaflow.app.player.controller.PlaybackState
import com.mediaflow.app.player.gestures.GestureOverlayState
import kotlinx.coroutines.delay

/**
 * S10 overlays over the video stage: audio-only artwork, gesture feedback, reset zoom,
 * skip intro/credits pills, locked-mode unlock hold, sleep countdown badge, resume prompt,
 * error panel, and ended/auto-play overlay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerOverlay(
    uiState: PlayerUiState,
    onResetZoom: () -> Unit,
    onSkipIntro: () -> Unit,
    onSkipCredits: () -> Unit,
    onUnlock: () -> Unit,
    onConfirmResume: () -> Unit,
    onStartOver: () -> Unit,
    onRetry: () -> Unit,
    onTryOtherEngine: () -> Unit,
    onOpenFileInfo: () -> Unit,
    onReportProblem: () -> Unit,
    onCloseErrorOrEnded: () -> Unit,
    onReplay: () -> Unit,
    onNext: () -> Unit,
    onCancelAutoPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val playback: PlaybackState = uiState.playback
    val item = playback.currentItem
    val err = playback.error

    Box(modifier = modifier.fillMaxSize()) {
        // Audio-only neutral artwork placeholder
        if (uiState.isAudioOnly && err == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(spacing.xxl * 3)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = stringResource(R.string.player_audio_only),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(spacing.xxl),
                )
            }
        }

        // Gesture Overlays
        GestureFeedbackOverlay(
            overlay = uiState.gestureOverlay,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = spacing.md),
        )

        // Reset zoom pill when zoomed > 1.05x
        if (uiState.zoom > 1.05f && !uiState.isLocked) {
            FilledTonalButton(
                onClick = onResetZoom,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = spacing.xl)
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(
                    text = stringResource(R.string.player_reset_zoom),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        // Subtle live sleep-timer countdown chip when controls are hidden
        if (uiState.sleepTimer.isActive && !uiState.controlsVisible && !uiState.isLocked) {
            val sleepText = if (uiState.sleepTimer.endOfVideo) {
                stringResource(R.string.sleep_timer_end_of_video)
            } else {
                Formatters.formatDuration(uiState.sleepTimer.remainingSeconds * 1_000L)
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(spacing.md),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        modifier = Modifier.size(spacing.md),
                    )
                    Text(text = sleepText, style = MediaFlowMonoStyle)
                }
            }
        }

        // Skip Intro / Skip Credits pills
        if (!uiState.isLocked && err == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(
                        end = spacing.md,
                        bottom = if (uiState.controlsVisible) spacing.xxl * 3 else spacing.lg,
                    ),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                AnimatedVisibility(visible = uiState.skipMarkers.showSkipIntroPill, enter = fadeIn(), exit = fadeOut()) {
                    FilledTonalButton(
                        onClick = onSkipIntro,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = Icons.Rounded.FastForward, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(text = stringResource(R.string.player_skip_intro))
                    }
                }
                AnimatedVisibility(visible = uiState.skipMarkers.showSkipCreditsPill, enter = fadeIn(), exit = fadeOut()) {
                    FilledTonalButton(
                        onClick = onSkipCredits,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = Icons.Rounded.FastForward, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(text = stringResource(R.string.player_skip_credits))
                    }
                }
            }
        }

        // Locked mode pill (1s press-and-hold to unlock)
        if (uiState.isLocked) {
            LockedUnlockPill(
                hintVisible = uiState.unlockHintVisible,
                onUnlock = onUnlock,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = spacing.xl),
            )
        }

        // Loading / Buffering spinner
        if ((playback.isLoading || playback.isBuffering) && err == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // Ask-to-resume prompt
        val resumePos = uiState.resumePromptPositionMs
        if (resumePos != null && err == null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(spacing.lg),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Text(
                        text = stringResource(R.string.player_resume_prompt_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(
                            R.string.player_resume_prompt_body,
                            Formatters.formatDuration(resumePos),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                    ) {
                        TextButton(
                            onClick = onStartOver,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(text = stringResource(R.string.player_start_over))
                        }
                        Button(
                            onClick = onConfirmResume,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(text = stringResource(R.string.player_resume_action))
                        }
                    }
                }
            }
        }

        // Error panel with Retry, Try other engine, File info, Report a problem, Close
        if (err != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DesignTokens.Amoled.surface.copy(alpha = 0.78f))
                    .padding(spacing.screenMargin),
                contentAlignment = Alignment.Center,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    ErrorPanel(
                        title = stringResource(R.string.player_error_title, item?.title.orEmpty()),
                        message = stringResource(err.messageRes),
                        actionLabel = stringResource(R.string.action_retry),
                        onActionClick = onRetry,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        FilledTonalButton(
                            onClick = onTryOtherEngine,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(text = stringResource(R.string.player_try_other_engine))
                        }
                        FilledTonalButton(
                            onClick = onOpenFileInfo,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(text = stringResource(R.string.action_open_file_info))
                        }
                        TextButton(
                            onClick = onReportProblem,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(
                                text = stringResource(R.string.player_report_problem),
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                            )
                        }
                        TextButton(
                            onClick = onCloseErrorOrEnded,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Text(
                                text = stringResource(R.string.action_close),
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Ended / Auto-play next countdown overlay
        val countdownSec = uiState.autoPlayCountdownSeconds
        if ((playback.isEnded || countdownSec != null) && err == null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(spacing.lg),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            ) {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Text(
                        text = if (countdownSec != null) {
                            stringResource(R.string.player_autoplay_countdown, countdownSec)
                        } else {
                            stringResource(R.string.player_ended_title)
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Button(
                            onClick = onReplay,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                        ) {
                            Icon(imageVector = Icons.Rounded.Replay, contentDescription = null)
                            Spacer(modifier = Modifier.width(spacing.xs))
                            Text(text = stringResource(R.string.player_replay))
                        }
                        if (playback.hasNext) {
                            FilledTonalButton(
                                onClick = onNext,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(text = stringResource(R.string.player_next))
                            }
                        }
                        if (countdownSec != null) {
                            TextButton(
                                onClick = onCancelAutoPlay,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(text = stringResource(R.string.player_cancel))
                            }
                        } else {
                            TextButton(
                                onClick = onCloseErrorOrEnded,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(text = stringResource(R.string.action_close))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedUnlockPill(
    hintVisible: Boolean,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var isHolding by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isHolding) {
        if (isHolding) {
            val steps = 20
            for (i in 1..steps) {
                delay(50L)
                holdProgress = i / steps.toFloat()
            }
            isHolding = false
            holdProgress = 0f
            onUnlock()
        } else {
            holdProgress = 0f
        }
    }

    AnimatedVisibility(
        visible = hintVisible || isHolding,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .defaultMinSize(minHeight = spacing.touchMin)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isHolding = true
                            tryAwaitRelease()
                            isHolding = false
                        },
                    )
                },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.player_screen_locked),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.player_unlock_hint),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (isHolding) {
                    LinearProgressIndicator(
                        progress = { holdProgress },
                        modifier = Modifier.width(spacing.xxl * 3),
                    )
                }
            }
        }
    }
}

@Composable
private fun GestureFeedbackOverlay(
    overlay: GestureOverlayState,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Box(modifier = modifier) {
        overlay.brightnessPercent?.let { pct ->
            VerticalGestureMeter(
                icon = Icons.Rounded.Brightness6,
                percent = pct,
                maxPercent = 100,
                label = "$pct%",
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }

        overlay.volumePercent?.let { pct ->
            val label = if (overlay.volumeMayDistort) {
                stringResource(R.string.player_volume_may_distort, pct)
            } else {
                "$pct%"
            }
            VerticalGestureMeter(
                icon = Icons.Rounded.VolumeUp,
                percent = pct,
                maxPercent = 200,
                label = label,
                accent = if (overlay.volumeMayDistort) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            overlay.longPressSpeed?.let { speed ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(
                        text = formatActionSpeed(speed),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }

            overlay.doubleTapTotalSeconds?.let { sec ->
                val text = if (sec >= 0) "+${sec}s" else "${sec}s"
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.95f),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }

            overlay.seekTargetMs?.let { target ->
                val deltaSec = ((overlay.seekDeltaMs ?: 0L) / 1_000L).toInt()
                val sign = if (deltaSec >= 0) "+" else ""
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.95f),
                ) {
                    Text(
                        text = "${Formatters.formatDuration(target)} (${sign}${deltaSec}s)",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalGestureMeter(
    icon: ImageVector,
    percent: Int,
    maxPercent: Int,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val fillFraction = (percent.toFloat() / maxPercent.toFloat()).coerceIn(0f, 1f)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
    ) {
        Column(
            modifier = Modifier.padding(spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(spacing.md),
            )
            Box(
                modifier = Modifier
                    .width(spacing.sm)
                    .height(spacing.xxl + spacing.xl)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fillFraction)
                        .clip(CircleShape)
                        .background(accent),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
