package com.mediaflow.app.feature.videos

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.mediaflow.app.R
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing

/**
 * Top bar shown during S05 multi-select mode with selected count, Select all, and Close.
 */
@Composable
fun SelectionTopBar(
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.screenMargin, vertical = spacing.xs),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onClearSelection,
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.videos_clear_selection),
                    )
                }
                Text(
                    text = stringResource(R.string.videos_selected_count, selectedCount),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            TextButton(
                onClick = onSelectAll,
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(imageVector = Icons.Rounded.SelectAll, contentDescription = null)
                Text(
                    text = stringResource(R.string.videos_select_all),
                    modifier = Modifier.padding(start = spacing.xs),
                )
            }
        }
    }
}

/**
 * Bottom multi-select action bar for S05 Videos matching Stitch 05-videos.
 * Info is enabled only when exactly one item is selected.
 */
@Composable
fun SelectionBar(
    selectedCount: Int,
    onPlay: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val hasSelection = selectedCount > 0
    val singleSelected = selectedCount == 1

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.screenMargin, vertical = spacing.sm),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        tonalElevation = spacing.xs,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionActionItem(
                icon = Icons.Rounded.PlayArrow,
                label = stringResource(R.string.videos_action_play),
                enabled = hasSelection,
                onClick = onPlay,
            )
            SelectionActionItem(
                icon = Icons.Rounded.QueuePlayNext,
                label = stringResource(R.string.videos_action_queue),
                enabled = hasSelection,
                onClick = onAddToQueue,
            )
            SelectionActionItem(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = stringResource(R.string.videos_action_playlist),
                enabled = hasSelection,
                onClick = onAddToPlaylist,
            )
            SelectionActionItem(
                icon = Icons.Rounded.Favorite,
                label = stringResource(R.string.videos_action_favorite),
                enabled = hasSelection,
                onClick = onFavorite,
            )
            SelectionActionItem(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.videos_action_share),
                enabled = hasSelection,
                onClick = onShare,
            )
            SelectionActionItem(
                icon = Icons.Rounded.Delete,
                label = stringResource(R.string.videos_action_delete),
                enabled = hasSelection,
                onClick = onDelete,
            )
            SelectionActionItem(
                icon = Icons.Rounded.Info,
                label = stringResource(R.string.videos_action_info),
                enabled = singleSelected,
                onClick = onInfo,
            )
        }
    }
}

@Composable
private fun SelectionActionItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin)
            .clip(CircleShape)
            .alpha(if (enabled) 1f else 0.4f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(imageVector = icon, contentDescription = label)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}
