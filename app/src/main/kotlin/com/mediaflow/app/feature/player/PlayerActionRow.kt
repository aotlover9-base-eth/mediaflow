package com.mediaflow.app.feature.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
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
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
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

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true,
) {
    val spacing = LocalMediaFlowSpacing.current
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = when {
                !enabled -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f)
                highlighted -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            contentColor = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        ),
        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(spacing.md),
        )
        Spacer(modifier = Modifier.width(spacing.xs))
        Text(text = label, style = MaterialTheme.typography.labelMedium)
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
