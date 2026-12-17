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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.mediaflow.app.core.design.components.StatusBanner
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.library.CustomFolder
import com.mediaflow.app.data.library.CustomFolderItem
import com.mediaflow.app.data.library.FolderEntry
import com.mediaflow.app.data.library.FolderGrantState
import com.mediaflow.app.data.library.SystemFolderEntry
import com.mediaflow.app.data.library.SystemMediaFile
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
                is FoldersEffect.ShowText -> onShowMessage(effect.message)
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

    if (state.showCreateCustomFolderDialog) {
        CustomFolderNameDialog(
            title = stringResource(R.string.folders_custom_create_title),
            initialName = "",
            confirmLabel = stringResource(R.string.folders_custom_new),
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            onConfirm = { name -> viewModel.onEvent(FoldersEvent.ConfirmCreateCustomFolder(name)) },
        )
    }

    state.renameCustomFolderTarget?.let { folder ->
        CustomFolderNameDialog(
            title = stringResource(R.string.folders_custom_rename_title),
            initialName = folder.name,
            confirmLabel = stringResource(R.string.videos_action_rename),
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            onConfirm = { name -> viewModel.onEvent(FoldersEvent.ConfirmRenameCustomFolder(name)) },
        )
    }

    state.deleteCustomFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
            title = { Text(stringResource(R.string.folders_custom_delete_title)) },
            text = { Text(stringResource(R.string.folders_custom_delete_body, folder.name)) },
            dismissButton = {
                TextButton(onClick = { viewModel.onEvent(FoldersEvent.DismissDialogs) }) {
                    Text(stringResource(R.string.action_close))
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.onEvent(FoldersEvent.ConfirmDeleteCustomFolder) }) {
                    Text(stringResource(R.string.videos_action_delete))
                }
            },
        )
    }

    if (state.showCustomMediaPicker) {
        AddMediaToCustomFolderSheet(
            allSystemMedia = state.allSystemMedia,
            alreadyAddedUris = state.entries.mapTo(HashSet()) { it.uri },
            onConfirm = { selected -> viewModel.onEvent(FoldersEvent.ConfirmAddMediaToCurrentCustomFolder(selected)) },
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
        )
    }

    state.customTargetItems?.let { itemsToAdd ->
        PickCustomFolderSheet(
            customFolders = state.customFolders,
            itemCount = itemsToAdd.size,
            onPickExisting = { folderId ->
                viewModel.onEvent(FoldersEvent.AssignItemsToCustomFolder(targetFolderId = folderId, newFolderName = null))
            },
            onCreateAndAdd = { newName ->
                viewModel.onEvent(FoldersEvent.AssignItemsToCustomFolder(targetFolderId = null, newFolderName = newName))
            },
            onDismiss = { viewModel.onEvent(FoldersEvent.DismissDialogs) },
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
    val shapes = LocalMediaFlowShapes.current

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = spacing.screenMargin,
                    end = spacing.screenMargin,
                    top = spacing.md,
                    bottom = spacing.xs,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.nav_folders),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            when (state.mode) {
                FoldersBrowserMode.SYSTEM -> {
                    FilledTonalButton(
                        onClick = { onEvent(FoldersEvent.AddFolderClicked) },
                        shape = shapes.pill,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(
                            text = stringResource(R.string.folders_add_external),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                FoldersBrowserMode.CUSTOM -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        if (state.isInCustomFolder) {
                            IconButton(
                                onClick = { onEvent(FoldersEvent.NewCustomFolderClicked) },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = spacing.touchMin,
                                    minHeight = spacing.touchMin,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = stringResource(R.string.folders_custom_new_subfolder),
                                )
                            }
                            Button(
                                onClick = { onEvent(FoldersEvent.OpenCustomMediaPickerClicked) },
                                shape = shapes.pill,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(spacing.xs))
                                Text(
                                    text = stringResource(R.string.folders_custom_add_files),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        } else {
                            Button(
                                onClick = { onEvent(FoldersEvent.NewCustomFolderClicked) },
                                shape = shapes.pill,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(spacing.xs))
                                Text(
                                    text = stringResource(R.string.folders_custom_new),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top 2-button mode switch: Device folders vs Custom path-only folders
        val segmentColors = SegmentedButtonDefaults.colors(
            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenMargin, vertical = spacing.xs),
        ) {
            SegmentedButton(
                selected = state.mode == FoldersBrowserMode.SYSTEM,
                onClick = { onEvent(FoldersEvent.SwitchMode(FoldersBrowserMode.SYSTEM)) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                colors = segmentColors,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.SdStorage,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = { Text(text = stringResource(R.string.folders_mode_system), maxLines = 1) },
            )
            SegmentedButton(
                selected = state.mode == FoldersBrowserMode.CUSTOM,
                onClick = { onEvent(FoldersEvent.SwitchMode(FoldersBrowserMode.CUSTOM)) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                colors = segmentColors,
                icon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = { Text(text = stringResource(R.string.folders_mode_custom), maxLines = 1) },
            )
        }

        if (state.mode == FoldersBrowserMode.CUSTOM) {
            if (!state.isAtRoot) {
                BreadcrumbBar(
                    breadcrumbs = state.breadcrumbs,
                    onSegmentClick = { idx -> onEvent(FoldersEvent.BreadcrumbClicked(idx)) },
                    modifier = Modifier.padding(
                        horizontal = spacing.screenMargin,
                        vertical = spacing.xs,
                    ),
                )
            } else {
                StatusBanner(
                    icon = Icons.Rounded.FolderSpecial,
                    message = stringResource(R.string.folders_custom_banner_note),
                    modifier = Modifier.padding(
                        horizontal = spacing.screenMargin,
                        vertical = spacing.xs,
                    ),
                )
            }

            if (state.visibleCustomFolders.isEmpty() && state.entries.isEmpty()) {
                if (state.isAtRoot) {
                    EmptyState(
                        icon = Icons.Rounded.FolderSpecial,
                        title = stringResource(R.string.folders_custom_empty_title),
                        body = stringResource(R.string.folders_custom_empty_body),
                        primaryLabel = stringResource(R.string.folders_custom_new),
                        onPrimaryClick = { onEvent(FoldersEvent.NewCustomFolderClicked) },
                    )
                } else {
                    EmptyState(
                        icon = Icons.Rounded.FolderOpen,
                        title = stringResource(R.string.folders_custom_inside_empty_title),
                        body = stringResource(R.string.folders_custom_inside_empty_body),
                        primaryLabel = stringResource(R.string.folders_custom_add_files),
                        onPrimaryClick = { onEvent(FoldersEvent.OpenCustomMediaPickerClicked) },
                    )
                }
            } else {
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
                    items(state.visibleCustomFolders, key = { "cf_${it.id}" }) { folder ->
                        val subfolderCount = state.customFolders.count { it.parentId == folder.id }
                        CustomFolderRow(
                            folder = folder,
                            subfolderCount = subfolderCount,
                            onClick = { onEvent(FoldersEvent.CustomFolderClicked(folder)) },
                            onPlayAll = { onEvent(FoldersEvent.PlayCustomFolderVideosClicked(folder)) },
                            onRename = { onEvent(FoldersEvent.RenameCustomFolderClicked(folder)) },
                            onDelete = { onEvent(FoldersEvent.DeleteCustomFolderClicked(folder)) },
                        )
                    }
                    items(state.entries, key = { "ci_${it.uri}" }) { entry ->
                        FolderEntryRow(
                            entry = entry,
                            isFavorite = entry.id in state.favoriteIds,
                            isCustomReference = true,
                            onClick = { onEvent(FoldersEvent.EntryClicked(entry)) },
                            onAddToQueue = { onEvent(FoldersEvent.AddToQueueClicked(entry)) },
                            onAddToPlaylist = { onEvent(FoldersEvent.AddToPlaylistClicked(entry)) },
                            onAddToCustomFolder = { onEvent(FoldersEvent.SaveFileToCustomClicked(entry)) },
                            onRemoveFromCustomFolder = { onEvent(FoldersEvent.RemoveCustomItemClicked(entry)) },
                            onToggleFavorite = { onEvent(FoldersEvent.ToggleFavoriteClicked(entry)) },
                            onInfo = { onEvent(FoldersEvent.InfoClicked(entry)) },
                            onRename = {},
                            onShare = { onEvent(FoldersEvent.ShareClicked(entry)) },
                            onDelete = {},
                        )
                    }
                }
            }
            return
        }

        if (state.isAtRoot) {
            StorageSummaryCard(
                freeBytes = state.storageSummary.freeBytes,
                usedFraction = state.storageSummary.usedFraction,
                folderCount = state.systemTotalFolderCount + state.grants.size,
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
        if (revokedGrant != null && !state.isAtRoot) {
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
            state.isLoading && state.entries.isEmpty() && state.systemSubfolders.isEmpty() -> {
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

            !state.hasFolders && state.isAtRoot -> {
                EmptyState(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.folders_empty_title),
                    body = stringResource(R.string.folders_empty_body),
                    primaryLabel = stringResource(R.string.action_add_folder),
                    onPrimaryClick = { onEvent(FoldersEvent.AddFolderClicked) },
                )
            }

            state.systemSubfolders.isEmpty() && state.entries.isEmpty() && (!state.isAtRoot || state.grants.isEmpty()) -> {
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
                    if (state.isAtRoot && revokedGrant != null) {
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

                    if (state.isInSystemTree) {
                        items(state.systemSubfolders, key = { "sys_${it.relativePath}" }) { sysFolder ->
                            SystemFolderRow(
                                folder = sysFolder,
                                onClick = { onEvent(FoldersEvent.SystemFolderClicked(sysFolder)) },
                                onPlayAll = { onEvent(FoldersEvent.PlaySystemFolderVideosClicked(sysFolder)) },
                                onSaveToCustom = { onEvent(FoldersEvent.SaveSystemFolderToCustomClicked(sysFolder)) },
                            )
                        }
                    }

                    items(state.entries, key = { "ent_${it.id}_${it.uri}" }) { entry ->
                        FolderEntryRow(
                            entry = entry,
                            isFavorite = entry.id in state.favoriteIds,
                            isCustomReference = false,
                            onClick = { onEvent(FoldersEvent.EntryClicked(entry)) },
                            onAddToQueue = { onEvent(FoldersEvent.AddToQueueClicked(entry)) },
                            onAddToPlaylist = { onEvent(FoldersEvent.AddToPlaylistClicked(entry)) },
                            onAddToCustomFolder = { onEvent(FoldersEvent.SaveFileToCustomClicked(entry)) },
                            onRemoveFromCustomFolder = {},
                            onToggleFavorite = { onEvent(FoldersEvent.ToggleFavoriteClicked(entry)) },
                            onInfo = { onEvent(FoldersEvent.InfoClicked(entry)) },
                            onRename = { onEvent(FoldersEvent.RenameClicked(entry)) },
                            onShare = { onEvent(FoldersEvent.ShareClicked(entry)) },
                            onDelete = { onEvent(FoldersEvent.DeleteClicked(entry)) },
                        )
                    }

                    if (state.isAtRoot && state.grants.isNotEmpty()) {
                        item(key = "external_header") {
                            Text(
                                text = stringResource(R.string.folders_external_header),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = spacing.sm, bottom = spacing.xs),
                            )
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

                    if (state.hasMore) {
                        item(key = "load_more") {
                            FilledTonalButton(
                                onClick = { onEvent(FoldersEvent.LoadMoreClicked) },
                                shape = shapes.pill,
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
    val shapes = LocalMediaFlowShapes.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        TextButton(
            onClick = { onSegmentClick(-1) },
            shape = shapes.pill,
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
                    shape = shapes.pill,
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
                    shape = shapes.pill,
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
    isCustomReference: Boolean,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAddToCustomFolder: () -> Unit,
    onRemoveFromCustomFolder: () -> Unit,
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
                        if (!isCustomReference) {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.folders_custom_add_to)) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToCustomFolder()
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.folders_custom_remove_item)) },
                                onClick = {
                                    menuExpanded = false
                                    onRemoveFromCustomFolder()
                                },
                            )
                        }
                        if (!isCustomReference && entry.canRename) {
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
                        if (!isCustomReference && entry.canDelete) {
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

@Composable
private fun SystemFolderRow(
    folder: SystemFolderEntry,
    onClick: () -> Unit,
    onPlayAll: () -> Unit,
    onSaveToCustom: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    val videoLabel = if (folder.videoCount == 1) {
        stringResource(R.string.folders_system_video_one)
    } else {
        stringResource(R.string.folders_system_video_count, folder.videoCount)
    }
    val imageLabel = if (folder.imageCount == 1) {
        stringResource(R.string.folders_system_image_one)
    } else {
        stringResource(R.string.folders_system_image_count, folder.imageCount)
    }
    val countLabel = when {
        folder.videoCount > 0 && folder.imageCount > 0 -> "$videoLabel · $imageLabel"
        folder.videoCount > 0 -> videoLabel
        else -> imageLabel
    }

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
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                    if (folder.videoCount > 0) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.folders_play_all)) },
                            onClick = {
                                menuExpanded = false
                                onPlayAll()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.folders_custom_save_branch)) },
                        onClick = {
                            menuExpanded = false
                            onSaveToCustom()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomFolderRow(
    folder: CustomFolder,
    subfolderCount: Int,
    onClick: () -> Unit,
    onPlayAll: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    val subtitle = if (subfolderCount > 0) {
        stringResource(R.string.folders_custom_counts, subfolderCount, folder.items.size)
    } else {
        stringResource(R.string.folders_custom_paths_only, folder.items.size)
    }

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
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderSpecial,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.folders_play_all)) },
                        onClick = {
                            menuExpanded = false
                            onPlayAll()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.videos_action_rename)) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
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

@Composable
private fun CustomFolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = text.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 60) text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.folders_custom_name_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty(),
            ) {
                Text(confirmLabel)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMediaToCustomFolderSheet(
    allSystemMedia: List<SystemMediaFile>,
    alreadyAddedUris: Set<String>,
    onConfirm: (List<CustomFolderItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var search by remember { mutableStateOf("") }
    var selectedUris by remember { mutableStateOf(emptySet<String>()) }

    val available = remember(allSystemMedia, alreadyAddedUris, search) {
        val q = search.trim()
        allSystemMedia.filter { file ->
            file.uri !in alreadyAddedUris &&
                (q.isEmpty() || file.name.contains(q, ignoreCase = true) || file.relativePath.contains(q, ignoreCase = true))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = shapes.bottomSheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.folders_custom_picker_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Button(
                    onClick = {
                        val picked = available
                            .filter { it.uri in selectedUris }
                            .map { it.toCustomFolderItem() }
                        onConfirm(picked)
                    },
                    enabled = selectedUris.isNotEmpty(),
                    shape = shapes.pill,
                ) {
                    Text(stringResource(R.string.folders_custom_picker_confirm, selectedUris.size))
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(stringResource(R.string.folders_custom_picker_search)) },
                singleLine = true,
                shape = shapes.pill,
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                items(available, key = { it.uri }) { file ->
                    val checked = file.uri in selectedUris
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (checked) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .clickable {
                                selectedUris = if (checked) {
                                    selectedUris - file.uri
                                } else {
                                    selectedUris + file.uri
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = file.relativePath.trimEnd('/').ifBlank { "Storage" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickCustomFolderSheet(
    customFolders: List<CustomFolder>,
    itemCount: Int,
    onPickExisting: (String) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newName by remember { mutableStateOf("") }
    val trimmed = newName.trim()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = shapes.bottomSheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.folders_custom_select_target),
                style = MaterialTheme.typography.headlineSmall,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 60) newName = it },
                    label = { Text(stringResource(R.string.folders_custom_new)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onCreateAndAdd(trimmed) },
                    enabled = trimmed.isNotEmpty(),
                    shape = shapes.pill,
                ) {
                    Text(stringResource(R.string.folders_custom_picker_confirm, itemCount))
                }
            }

            if (customFolders.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    items(customFolders, key = { it.id }) { folder ->
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .clickable { onPickExisting(folder.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderSpecial,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.folders_custom_paths_only, folder.items.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
