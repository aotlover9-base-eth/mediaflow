package com.mediaflow.app.feature.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.theme.MediaFlowMonoStyle
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.player.controller.PlayQueue
import com.mediaflow.app.player.controller.QueueItem
import com.mediaflow.app.player.controller.RepeatMode

/**
 * S12 Queue bottom sheet: current item, drag-to-reorder list, remove, add videos, shuffle, repeat, and clear.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    queue: PlayQueue,
    shuffleEnabled: Boolean,
    libraryVideos: List<VideoLibraryItem>,
    onJumpToIndex: (Int) -> Unit,
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onAddVideo: (video: VideoLibraryItem, playNext: Boolean) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onClearQueue: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    var showAddPicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = shapes.bottomSheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.queue_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val countText = if (queue.items.size == 1) {
                        stringResource(R.string.queue_count_single)
                    } else {
                        stringResource(R.string.queue_count_plural, queue.items.size)
                    }
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (queue.items.isNotEmpty()) {
                    TextButton(
                        onClick = onClearQueue,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(
                            text = stringResource(R.string.queue_clear),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            if (showAddPicker) {
                QueueVideoPicker(
                    videos = libraryVideos,
                    onAddVideo = { video, playNext ->
                        onAddVideo(video, playNext)
                        showAddPicker = false
                    },
                    onCancel = { showAddPicker = false },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    FilledTonalButton(
                        onClick = onToggleShuffle,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (shuffleEnabled) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (shuffleEnabled) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = Icons.Rounded.Shuffle, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(text = stringResource(R.string.queue_shuffle))
                    }

                    val (repeatIcon, repeatLabelRes) = when (queue.repeatMode) {
                        RepeatMode.OFF -> Icons.Rounded.Repeat to R.string.queue_repeat_off
                        RepeatMode.ALL -> Icons.Rounded.Repeat to R.string.queue_repeat_all
                        RepeatMode.ONE -> Icons.Rounded.RepeatOne to R.string.queue_repeat_one
                    }
                    FilledTonalButton(
                        onClick = onCycleRepeat,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (queue.repeatMode != RepeatMode.OFF) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (queue.repeatMode != RepeatMode.OFF) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = repeatIcon, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(text = stringResource(repeatLabelRes))
                    }
                }

                FilledTonalButton(
                    onClick = { showAddPicker = true },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Icon(imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(text = stringResource(R.string.queue_add_videos))
                }

                if (queue.items.isEmpty()) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = stringResource(R.string.queue_title),
                        body = stringResource(R.string.queue_empty),
                        primaryLabel = stringResource(R.string.queue_add_videos),
                        onPrimaryClick = { showAddPicker = true },
                    )
                } else {
                    val currentItem = queue.currentItem
                    val occurrenceCounts = mutableMapOf<String, Int>()
                    val keyedUpcoming = queue.items.mapIndexedNotNull { idx, item ->
                        val count = (occurrenceCounts[item.mediaId] ?: 0) + 1
                        occurrenceCounts[item.mediaId] = count
                        if (idx == queue.currentIndex) null else Triple(idx, item, "${item.mediaId}#$count")
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        if (currentItem != null) {
                            item(key = "current_${currentItem.mediaId}") {
                                QueueRow(
                                    item = currentItem,
                                    isCurrent = true,
                                    canMoveUp = false,
                                    canMoveDown = false,
                                    onSelect = { onJumpToIndex(queue.currentIndex) },
                                    onDragSwap = {},
                                    onMoveUp = {},
                                    onMoveDown = {},
                                    onRemove = { onRemoveItem(queue.currentIndex) },
                                )
                            }
                        }

                        itemsIndexed(
                            items = keyedUpcoming,
                            key = { _, entry -> entry.third },
                        ) { listPos, (queueIdx, item, _) ->
                            val prevTarget = keyedUpcoming.getOrNull(listPos - 1)?.first
                            val nextTarget = keyedUpcoming.getOrNull(listPos + 1)?.first
                            QueueRow(
                                item = item,
                                isCurrent = false,
                                canMoveUp = prevTarget != null,
                                canMoveDown = nextTarget != null,
                                onSelect = { onJumpToIndex(queueIdx) },
                                onDragSwap = { direction ->
                                    val target = if (direction < 0) prevTarget else nextTarget
                                    if (target != null) {
                                        onMoveItem(queueIdx, target)
                                    }
                                },
                                onMoveUp = { if (prevTarget != null) onMoveItem(queueIdx, prevTarget) },
                                onMoveDown = { if (nextTarget != null) onMoveItem(queueIdx, nextTarget) },
                                onRemove = { onRemoveItem(queueIdx) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    isCurrent: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onDragSwap: (Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val rowThresholdPx = with(LocalDensity.current) { spacing.xxl.toPx() }
    var dragAccumulator by remember { mutableFloatStateOf(0f) }
    val currentCanMoveUp by rememberUpdatedState(canMoveUp)
    val currentCanMoveDown by rememberUpdatedState(canMoveDown)
    val currentOnDragSwap by rememberUpdatedState(onDragSwap)

    Surface(
        onClick = onSelect,
        shape = MaterialTheme.shapes.large,
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = if (isCurrent) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.touchMin),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (!isCurrent) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.queue_drag_handle, item.title),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin)
                            .padding(spacing.sm)
                            .pointerInput(item.mediaId) {
                                detectDragGestures(
                                    onDragEnd = { dragAccumulator = 0f },
                                    onDragCancel = { dragAccumulator = 0f },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragAccumulator += dragAmount.y
                                        if (dragAccumulator <= -rowThresholdPx && currentCanMoveUp) {
                                            dragAccumulator = 0f
                                            currentOnDragSwap(-1)
                                        } else if (dragAccumulator >= rowThresholdPx && currentCanMoveDown) {
                                            dragAccumulator = 0f
                                            currentOnDragSwap(1)
                                        }
                                    },
                                )
                            },
                    )
                }

                Box(
                    modifier = Modifier
                        .size(width = spacing.xxl, height = spacing.xl)
                        .clip(MaterialTheme.shapes.small)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                    MaterialTheme.colorScheme.secondaryContainer,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (isCurrent) {
                        Text(
                            text = stringResource(R.string.queue_now_playing),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = Formatters.formatDuration(item.durationMs),
                        style = MediaFlowMonoStyle,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isCurrent) {
                    if (canMoveUp) {
                        IconButton(
                            onClick = onMoveUp,
                            modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = stringResource(R.string.queue_move_up, item.title),
                            )
                        }
                    }
                    if (canMoveDown) {
                        IconButton(
                            onClick = onMoveDown,
                            modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = stringResource(R.string.queue_move_down, item.title),
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.queue_remove_item, item.title),
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueVideoPicker(
    videos: List<VideoLibraryItem>,
    onAddVideo: (video: VideoLibraryItem, playNext: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.queue_picker_title),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(
                onClick = onCancel,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Text(text = stringResource(R.string.action_close))
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            items(items = videos, key = { it.id }) { video ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = spacing.sm),
                        ) {
                            Text(
                                text = video.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = Formatters.formatDuration(video.durationMs),
                                style = MediaFlowMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            FilledTonalButton(
                                onClick = { onAddVideo(video, true) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(
                                    text = stringResource(R.string.queue_play_next),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = { onAddVideo(video, false) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = spacing.sm, vertical = spacing.xs),
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(spacing.xs))
                                Text(
                                    text = stringResource(R.string.queue_append),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
