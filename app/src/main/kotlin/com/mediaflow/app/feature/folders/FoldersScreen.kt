package com.mediaflow.app.feature.folders

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.components.ErrorPanel
import com.mediaflow.app.core.design.components.SkeletonPlaceholder
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.library.FolderEntry
import com.mediaflow.app.data.library.FolderGrantState
import com.mediaflow.app.feature.dialogs.DeleteConfirmDialog
import com.mediaflow.app.feature.dialogs.RenameDialog
import com.mediaflow.app.feature.fileinfo.VideoInfoSheet
import com.mediaflow.app.feature.playlists.AddToPlaylistSheet

/**
 * S06 Folders screen route matching Stitch 06-folders with SAF grants, breadcrumbs,
 * revoked grant banner, paging at 200 entries, and file context actions.
 */
@Composable
fun FoldersRoute(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenPlayer: () -> Unit = {},
    onOpenImageViewer: (imageId: String, orderedUris: List<String>) -> Unit = { _, _ -> },
    viewModel: FoldersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val treeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            viewModel.onEvent(FoldersEvent.FolderTreeGranted(uri))
        }
    }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    BackHandler(enabled = !state.isAtRoot) {
        viewModel.onEvent(FoldersEvent.NavigateUp)
    }

    LaunchedEffect(viewModel) {
        viewModel.refreshStorageAndGrants()
        viewModel.effects.collect { effect ->
            when (effect) {
                FoldersEffect.LaunchTreePicker -> treeLauncher.launch(null)
                FoldersEffect.OpenPlayer -> onOpenPlayer()
                is FoldersEffect.OpenImageViewer -> onOpenImageViewer(effect.imageId, effect.orderedUris)
                is FoldersEffect.LaunchShare -> context.startActivity(Intent.createChooser(effect.intent, null))
                is FoldersEffect.LaunchIntentSender -> {
                    intentSenderLauncher.launch(IntentSenderRequest.Builder(effect.intentSender).build())
                }
                is FoldersEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
            }
        }
    }

    FoldersScreen(
        state = state,
        onEvent = viewModel::onEvent,
        modifier = modifier,
    )

    state.infoTarget?.let { target ->
        VideoInfoSheet(
            mediaId = target.id,
            fallbackUri = target.uri,
            fallbackTitle = target.name,
            fallbackMime = target.mimeType,
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            onShowMessage = onShowMessage,
        )
    }

    state.renameTarget?.let { target ->
        RenameDialog(
            currentFullName = target.name,
            siblingNames = state.entries.map { it.name },
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            onConfirmRename = { newBase -> viewModel.onEvent(FoldersEvent.ConfirmRename(newBase)) },
        )
    }

    state.deleteTarget?.let { _ ->
        DeleteConfirmDialog(
            itemCount = 1,
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            onConfirmDelete = { viewModel.onEvent(FoldersEvent.ConfirmDelete) },
        )
    }

    state.playlistTargetIds?.let { ids ->
        AddToPlaylistSheet(
            mediaIds = ids,
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            onAdded = { name ->
                onShowMessage(context.getString(R.string.playlists_added_count, name))
            },
        )
    }
}

@Composable
fun FoldersScreen(
    state: FoldersUiState,
    onEvent: (FoldersEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = spacing.screenMargin,
                    end = spacing.screenMargin,
                    top = spacing.md,
                    bottom = spacing.sm,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.nav_folders),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (state.hasFolders || !state.isAtRoot) {
                Button(
                    onClick = { onEvent(FoldersEvent.AddFolderClicked) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(
                        text = stringResource(R.string.action_add_folder),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        if (state.isAtRoot) {
            StorageSummaryCard(
                freeBytes = state.storageSummary.freeBytes,
                usedFraction = state.storageSummary.usedFraction,
                folderCount = state.grants.size,
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.xs,
                ),
            )
        } else {
            BreadcrumbBar(
                breadcrumbs = state.breadcrumbs,
                onSegmentClick = { idx -> onEvent(FoldersEvent.BreadcrumbClicked(idx)) },
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.xs,
                ),
            )
        }

        val revokedGrant = state.currentRevokedGrant
        if (revokedGrant != null && (!state.isAtRoot || state.isCurrentGrantRevoked)) {
            ErrorPanel(
                title = stringResource(R.string.folders_revoked_title),
                message = stringResource(R.string.folders_revoked_body),
                actionLabel = stringResource(R.string.folders_grant_again),
                onActionClick = { onEvent(FoldersEvent.RegrantClicked(revokedGrant.grant.treeUri)) },
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.sm,
                ),
            )
            return
        }

        when {
            !state.hasFolders && state.isAtRoot -> {
                EmptyState(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.folders_empty_title),
                    body = stringResource(R.string.folders_empty_body),
                    primaryLabel = stringResource(R.string.action_add_folder),
                    onPrimaryClick = { onEvent(FoldersEvent.AddFolderClicked) },
                )
            }

            state.isAtRoot -> {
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
                    if (revokedGrant != null) {
                        item(key = "revoked_banner") {
                            ErrorPanel(
                                title = stringResource(R.string.folders_revoked_title),
                                message = stringResource(R.string.folders_revoked_body),
                                actionLabel = stringResource(R.string.folders_grant_again),
                                onActionClick = {
                                    onEvent(FoldersEvent.RegrantClicked(revokedGrant.grant.treeUri))
                                },
                                modifier = Modifier.padding(bottom = spacing.sm),
                            )
                        }
                    }

                    items(state.grants, key = { it.grant.treeUri }) { grantState ->
                        RootGrantRow(
                            grantState = grantState,
                            onClick = { onEvent(FoldersEvent.GrantClicked(grantState)) },
                            onPlayAll = { onEvent(FoldersEvent.PlayFolderVideosClicked(grantState)) },
                            onRegrant = { onEvent(FoldersEvent.RegrantClicked(grantState.grant.treeUri)) },
                            onRemove = { onEvent(FoldersEvent.RemoveGrantClicked(grantState.grant.treeUri)) },
                        )
                    }
                }
            }

            state.isLoading && state.entries.isEmpty() -> {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.screenMargin, vertical = spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    repeat(4) {
                        SkeletonPlaceholder(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp),
                        )
                    }
                }
            }

            state.entries.isEmpty() -> {
                EmptyState(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.folders_empty_folder_title),
                    body = stringResource(R.string.folders_empty_folder_body),
                    primaryLabel = stringResource(R.string.action_add_folder),
                    onPrimaryClick = { onEvent(FoldersEvent.AddFolderClicked) },
                )
            }

            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = spacing.screenMargin,
                        end = spacing.screenMargin,
                        top = spacing.xs,
                        bottom = spacing.lg,
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.entries, key = { it.id }) { entry ->
                        FolderEntryRow(
                            entry = entry,
                            isFavorite = entry.id in state.favoriteIds,
                            onClick = { onEvent(FoldersEvent.EntryClicked(entry)) },
                            onAddToQueue = { onEvent(FoldersEvent.AddToQueueClicked(entry)) },
                            onAddToPlaylist = { onEvent(FoldersEvent.AddToPlaylistClicked(entry)) },
                            onToggleFavorite = { onEvent(FoldersEvent.ToggleFavoriteClicked(entry)) },
                            onInfo = { onEvent(FoldersEvent.InfoClicked(entry)) },
                            onRename = { onEvent(FoldersEvent.RenameClicked(entry)) },
                            onShare = { onEvent(FoldersEvent.ShareClicked(entry)) },
                            onDelete = { onEvent(FoldersEvent.DeleteClicked(entry)) },
                        )
                    }

                    if (state.hasMore) {
                        item(key = "load_more") {
                            FilledTonalButton(
                                onClick = { onEvent(FoldersEvent.LoadMoreClicked) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.sm)
                                    .defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.folders_load_more,
                                        state.entries.size,
                                        state.totalCount,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageSummaryCard(
    freeBytes: Long,
    usedFraction: Float,
    folderCount: Int,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Icon(imageVector = Icons.Rounded.SdStorage, contentDescription = null)
                    Text(
                        text = stringResource(R.string.folders_local_storage),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Text(
                    text = stringResource(R.string.folders_free_space, Formatters.formatBytes(freeBytes)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            LinearProgressIndicator(
                progress = { usedFraction },
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            )
            Text(
                text = stringResource(R.string.folders_indexed_count, folderCount),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun BreadcrumbBar(
    breadcrumbs: List<BreadcrumbSegment>,
    onSegmentClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        TextButton(
            onClick = { onSegmentClick(-1) },
            shape = CircleShape,
            modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
        ) {
            Text(text = stringResource(R.string.folders_root))
        }

        breadcrumbs.forEachIndexed { index, segment ->
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val isLast = index == breadcrumbs.lastIndex
            if (isLast) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Text(
                        text = segment.title,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                    )
                }
            } else {
                TextButton(
                    onClick = { onSegmentClick(index) },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(text = segment.title)
                }
            }
        }
    }
}

@Composable
private fun RootGrantRow(
    grantState: FolderGrantState,
    onClick: () -> Unit,
    onPlayAll: () -> Unit,
    onRegrant: () -> Unit,
    onRemove: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.touchMin)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(
                            if (grantState.isRevoked) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (grantState.isRevoked) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = grantState.grant.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (grantState.isRevoked) {
                        Text(
                            text = stringResource(R.string.folders_revoked_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.folders_options_cd),
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    if (grantState.isRevoked) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.folders_grant_again)) },
                            onClick = {
                                menuExpanded = false
                                onRegrant()
                            },
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.folders_play_all)) },
                            onClick = {
                                menuExpanded = false
                                onPlayAll()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.folders_remove_grant)) },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderEntryRow(
    entry: FolderEntry,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = spacing.touchMin)
            .clip(MaterialTheme.shapes.extraLarge)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (!entry.isDirectory) menuExpanded = true },
            ),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                val icon = when {
                    entry.isDirectory -> Icons.Rounded.Folder
                    entry.isVideo -> Icons.Rounded.Movie
                    entry.isImage -> Icons.Rounded.Image
                    else -> Icons.Rounded.InsertDriveFile
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(
                            if (entry.isDirectory) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (entry.isDirectory) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!entry.isDirectory && entry.sizeBytes > 0L) {
                        Text(
                            text = Formatters.formatBytes(entry.sizeBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!entry.isDirectory) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.defaultMinSize(
                            minWidth = spacing.touchMin,
                            minHeight = spacing.touchMin,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.folders_file_options_cd),
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.videos_action_play)) },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            },
                        )
                        if (entry.isVideo) {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.videos_action_add_queue)) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToQueue()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.videos_action_add_playlist)) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToPlaylist()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(
                                            if (isFavorite) R.string.videos_action_unfavorite else R.string.videos_action_favorite,
                                        ),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleFavorite()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.videos_action_info)) },
                                onClick = {
                                    menuExpanded = false
                                    onInfo()
                                },
                            )
                        }
                        if (entry.canRename) {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.videos_action_rename)) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.videos_action_share)) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            },
                        )
                        if (entry.canDelete) {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.videos_action_delete)) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
