package com.mediaflow.app.feature.history

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.components.StatusBanner
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.feature.dialogs.DeleteConfirmDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * S17 History route matching Stitch 17-history with day grouping, pause switch, and clear all.
 */
@Composable
fun HistoryRoute(
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onBrowseVideos: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                HistoryEffect.OpenPlayer -> onOpenPlayer()
                HistoryEffect.NavigateToVideos -> onBrowseVideos()
            }
        }
    }

    HistoryScreen(
        state = state,
        loadThumbnail = viewModel::loadThumbnail,
        onBack = onBack,
        onPauseChanged = viewModel::setHistoryPaused,
        onClearAll = viewModel::clearAll,
        onDeleteEntry = viewModel::deleteEntry,
        onItemClick = viewModel::openHistoryItem,
        onBrowseVideos = viewModel::browseVideos,
        modifier = modifier,
    )
}

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    loadThumbnail: suspend (HistoryRowItem) -> Bitmap?,
    onBack: () -> Unit,
    onPauseChanged: (Boolean) -> Unit,
    onClearAll: () -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onItemClick: (HistoryRowItem) -> Unit,
    onBrowseVideos: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var showClearDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = spacing.sm,
                    end = spacing.screenMargin,
                    top = spacing.md,
                    bottom = spacing.sm,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
                Text(
                    text = stringResource(R.string.history_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (state.groups.isNotEmpty()) {
                FilledTonalButton(
                    onClick = { showClearDialog = true },
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.history_clear_all),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenMargin, vertical = spacing.xs),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchMin)
                    .padding(horizontal = spacing.md, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.history_pause_switch),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(
                    checked = state.isHistoryPaused,
                    onCheckedChange = onPauseChanged,
                )
            }
        }

        if (state.isHistoryPaused) {
            StatusBanner(
                icon = Icons.Rounded.PauseCircleOutline,
                message = stringResource(R.string.history_paused_banner),
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.xs,
                ),
            )
        }

        if (state.groups.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.history_empty_title),
                body = stringResource(R.string.history_empty_body),
                primaryLabel = stringResource(R.string.history_browse_videos),
                onPrimaryClick = onBrowseVideos,
            )
        } else {
            val todayLabel = stringResource(R.string.images_today)
            val yesterdayLabel = stringResource(R.string.images_yesterday)
            val nowMs = remember { System.currentTimeMillis() }

            LazyColumn(
                contentPadding = PaddingValues(
                    start = spacing.screenMargin,
                    end = spacing.screenMargin,
                    top = spacing.sm,
                    bottom = spacing.lg,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                modifier = Modifier.fillMaxSize(),
            ) {
                state.groups.forEach { group ->
                    item(key = "hdr_${group.dayKey}") {
                        Text(
                            text = HistoryViewModel.formatDayHeader(
                                dayStartMs = group.dayKey,
                                nowMs = nowMs,
                                todayLabel = todayLabel,
                                yesterdayLabel = yesterdayLabel,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = spacing.sm, bottom = spacing.xs),
                        )
                    }
                    items(
                        items = group.items,
                        key = { it.entryId },
                    ) { row ->
                        HistoryEntryRow(
                            item = row,
                            loadThumbnail = loadThumbnail,
                            onClick = { onItemClick(row) },
                            onDelete = { onDeleteEntry(row.entryId) },
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        DeleteConfirmDialog(
            customTitle = stringResource(R.string.history_clear_confirm_title),
            customMessage = stringResource(R.string.history_clear_confirm_body),
            onDismiss = { showClearDialog = false },
            onConfirmDelete = {
                onClearAll()
                showClearDialog = false
            },
        )
    }
}

@Composable
private fun HistoryEntryRow(
    item: HistoryRowItem,
    loadThumbnail: suspend (HistoryRowItem) -> Bitmap?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.mediaId, item.sourceUri) {
        value = loadThumbnail(item)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.touchMin)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(enabled = !item.isMissing, onClick = onClick),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(44.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = MaterialTheme.shapes.medium,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!item.isMissing && item.durationMs > 0L) {
                        LinearProgressIndicator(
                            progress = { item.progressFraction },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (item.isMissing) {
                            stringResource(R.string.history_file_not_found)
                        } else {
                            item.title
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (item.isMissing) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val timeText = remember(item.startedMs) {
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.startedMs))
                    }
                    val statusText = when {
                        item.isMissing -> stringResource(R.string.history_file_not_found)
                        item.isFinished -> stringResource(R.string.history_finished)
                        else -> stringResource(
                            R.string.history_watched_to,
                            Formatters.formatDuration(item.lastPositionMs),
                        )
                    }
                    Text(
                        text = "$timeText \u2022 $statusText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.defaultMinSize(
                    minWidth = spacing.touchMin,
                    minHeight = spacing.touchMin,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.history_remove_entry),
                )
            }
        }
    }
}
