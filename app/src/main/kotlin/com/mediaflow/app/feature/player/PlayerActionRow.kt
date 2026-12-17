package com.mediaflow.app.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import java.util.Locale

/**
 * S10 Player bottom action pills matching Stitch 10-player exports:
 * Lock, Aspect, Subs, Audio, Speed, Queue, Picture, Chapters, Screenshot, and active Sleep timer.
 */
@Composable
fun PlayerActionRow(
    rate: Float,
    hasCustomPicture: Boolean,
    hasCustomAspect: Boolean,
    hasChapters: Boolean,
    sleepTimer: SleepTimerState,
    supportsSnapshot: Boolean,
    onLock: () -> Unit,
    onOpenSheet: (PlayerSheetTab) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenChapters: () -> Unit,
    onScreenshot: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onShowDisabledReason: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val snapshotUnavailableMsg = stringResource(R.string.screenshot_disabled_reason)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val rowMinWidth = maxWidth
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .widthIn(min = rowMinWidth),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, androidx.compose.ui.Alignment.CenterHorizontally),
        ) {
        ActionPill(
            icon = Icons.Rounded.Lock,
            label = stringResource(R.string.player_lock),
            onClick = onLock,
        )
        ActionPill(
            icon = Icons.Rounded.AspectRatio,
            label = stringResource(R.string.player_aspect),
            highlighted = hasCustomAspect,
            onClick = { onOpenSheet(PlayerSheetTab.ASPECT) },
        )
        ActionPill(
            icon = Icons.Rounded.Subtitles,
            label = stringResource(R.string.player_subs),
            onClick = { onOpenSheet(PlayerSheetTab.SUBTITLES) },
        )
        ActionPill(
            icon = Icons.Rounded.Audiotrack,
            label = stringResource(R.string.player_audio),
            onClick = { onOpenSheet(PlayerSheetTab.AUDIO) },
        )
        ActionPill(
            icon = Icons.Rounded.Speed,
            label = formatActionSpeed(rate),
            highlighted = kotlin.math.abs(rate - 1.0f) > 0.01f,
            onClick = { onOpenSheet(PlayerSheetTab.PLAYBACK) },
        )
        ActionPill(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            label = stringResource(R.string.player_queue),
            onClick = onOpenQueue,
        )
        ActionPill(
            icon = Icons.Rounded.Tune,
            label = stringResource(R.string.player_picture),
            highlighted = hasCustomPicture,
            onClick = { onOpenSheet(PlayerSheetTab.PICTURE) },
        )
        if (hasChapters) {
            ActionPill(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                label = stringResource(R.string.player_chapters),
                onClick = onOpenChapters,
            )
        }
        ActionPill(
            icon = Icons.Rounded.PhotoCamera,
            label = stringResource(R.string.player_screenshot),
            enabled = supportsSnapshot,
            onDisabledClick = { onShowDisabledReason(snapshotUnavailableMsg) },
            onClick = onScreenshot,
        )
        if (sleepTimer.isActive) {
            val sleepLabel = if (sleepTimer.endOfVideo) {
                stringResource(R.string.sleep_timer_end_of_video)
            } else {
                Formatters.formatDuration(sleepTimer.remainingSeconds * 1_000L)
            }
            ActionPill(
                icon = Icons.Rounded.Bedtime,
                label = sleepLabel,
                highlighted = true,
                onClick = onOpenSleepTimer,
            )
        }
    }
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    onDisabledClick: (() -> Unit)? = null,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    FilledTonalButton(
        onClick = { if (enabled) onClick() else onDisabledClick?.invoke() },
        shape = shapes.pill,
        border = if (highlighted) {
            BorderStroke(0.5.dp, Color.White.copy(alpha = 0.45f))
        } else {
            null
        },
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = when {
                !enabled -> Color.Transparent
                highlighted -> Color.White.copy(alpha = 0.16f)
                else -> Color.Transparent
            },
            contentColor = when {
                !enabled -> Color.White.copy(alpha = 0.40f)
                highlighted -> Color.White
                else -> Color.White.copy(alpha = 0.92f)
            },
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.defaultMinSize(minHeight = 40.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(spacing.md),
        )
        Spacer(modifier = Modifier.width(spacing.xs))
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
    }
}

internal fun formatActionSpeed(rate: Float): String {
    val formatted = if (rate % 1f == 0f) {
        "${rate.toInt()}.0"
    } else {
        String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.')
    }
    return "${formatted}x"
}
