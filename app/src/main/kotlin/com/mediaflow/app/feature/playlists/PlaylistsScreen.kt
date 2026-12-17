package com.mediaflow.app.feature.playlists

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.data.collections.PlaylistNameError
import com.mediaflow.app.data.collections.PlaylistNameValidation
import com.mediaflow.app.data.collections.PlaylistRepository
import com.mediaflow.app.data.collections.PlaylistSummary
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.feature.dialogs.DeleteConfirmDialog

/**
 * S16 Favorites and Playlists route matching Stitch 16-favorites-and-playlists.
 */
@Composable
fun PlaylistsRoute(
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenPlaylistDetail: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialTab: CollectionsTab = CollectionsTab.FAVORITES,
    viewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(initialTab) {
        viewModel.selectTab(initialTab)
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                PlaylistsEffect.OpenPlayer -> onOpenPlayer()
                is PlaylistsEffect.OpenPlaylistDetail -> onOpenPlaylistDetail(effect.playlistId)
                is PlaylistsEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
            }
        }
    }

    PlaylistsScreen(
        state = state,
        loadThumbnail = viewModel::loadThumbnail,
        onBack = onBack,
        onSelectTab = viewModel::selectTab,
        onPlayAllFavorites = { viewModel.playVideos(state.favorites, shuffle = false) },
        onShuffleFavorites = { viewModel.playVideos(state.favorites, shuffle = true) },
        onPlayFavoriteAt = { idx -> viewModel.playVideos(state.favorites, startIndex = idx) },
        onUnfavorite = viewModel::removeFromFavorites,
        onOpenPlaylist = viewModel::openPlaylistDetail,
        onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
        onRenamePlaylist = viewModel::renamePlaylist,
        onDeletePlaylist = viewModel::deletePlaylist,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    state: PlaylistsUiState,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onBack: () -> Unit,
    onSelectTab: (CollectionsTab) -> Unit,
    onPlayAllFavorites: () -> Unit,
    onShuffleFavorites: () -> Unit,
    onPlayFavoriteAt: (Int) -> Unit,
    onUnfavorite: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }
    var deletingPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }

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
                    text = stringResource(R.string.playlists_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (state.selectedTab == CollectionsTab.PLAYLISTS) {
                Button(
                    onClick = { showCreateDialog = true },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.playlists_create),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        PrimaryTabRow(selectedTabIndex = state.selectedTab.ordinal) {
            CollectionsTab.entries.forEach { tab ->
                Tab(
                    selected = state.selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                    text = { Text(text = stringResource(tab.labelRes)) },
                )
            }
        }

        when (state.selectedTab) {
            CollectionsTab.FAVORITES -> {
                if (state.favorites.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.FavoriteBorder,
                        title = stringResource(R.string.playlists_tab_favorites),
                        body = stringResource(R.string.playlists_empty_favorites),
                        primaryLabel = stringResource(R.string.history_browse_videos),
                        onPrimaryClick = onBack,
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = spacing.screenMargin,
                                    end = spacing.screenMargin,
                                    top = spacing.md,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            FilledTonalButton(
                                onClick = onPlayAllFavorites,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(spacing.xs))
                                Text(text = stringResource(R.string.playlists_play_all))
                            }
                            FilledTonalButton(
                                onClick = onShuffleFavorites,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Icon(imageVector = Icons.Rounded.Shuffle, contentDescription = null)
                                Spacer(modifier = Modifier.width(spacing.xs))
                                Text(text = stringResource(R.string.playlists_shuffle))
                            }
                        }

                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = spacing.screenMargin,
                                end = spacing.screenMargin,
                                bottom = spacing.lg,
                            ),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(
                                items = state.favorites,
                                key = { _, item -> item.id },
                            ) { index, item ->
                                FavoriteVideoRow(
                                    item = item,
                                    loadThumbnail = loadThumbnail,
                                    onClick = { onPlayFavoriteAt(index) },
                                    onUnfavorite = { onUnfavorite(item.id) },
                                )
                            }
                        }
                    }
                }
            }

            CollectionsTab.PLAYLISTS -> {
                if (state.playlists.isEmpty()) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        title = stringResource(R.string.playlists_tab_playlists),
                        body = stringResource(R.string.playlists_empty_playlists),
                        primaryLabel = stringResource(R.string.playlists_new),
                        onPrimaryClick = { showCreateDialog = true },
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = spacing.screenMargin,
                            end = spacing.screenMargin,
                            top = spacing.md,
                            bottom = spacing.lg,
                        ),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(state.playlists, key = { it.id }) { playlist ->
                            PlaylistRow(
                                playlist = playlist,
                                onClick = { onOpenPlaylist(playlist.id) },
                                onRename = { renamingPlaylist = playlist },
                                onDelete = { deletingPlaylist = playlist },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.playlists_new),
            initialName = "",
            existingNames = state.playlists.map { it.name },
            currentName = null,
            confirmLabel = stringResource(R.string.playlists_create),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreateDialog = false
            },
        )
    }

    renamingPlaylist?.let { target ->
        PlaylistNameDialog(
            title = stringResource(R.string.playlists_rename_title),
            initialName = target.name,
            existingNames = state.playlists.map { it.name },
            currentName = target.name,
            confirmLabel = stringResource(R.string.dialog_rename_action),
            onDismiss = { renamingPlaylist = null },
            onConfirm = { newName ->
                onRenamePlaylist(target.id, newName)
                renamingPlaylist = null
            },
        )
    }

    deletingPlaylist?.let { target ->
        DeleteConfirmDialog(
            customTitle = stringResource(R.string.playlists_delete_title),
            customMessage = stringResource(R.string.playlists_delete_body),
            onDismiss = { deletingPlaylist = null },
            onConfirmDelete = {
                onDeletePlaylist(target.id)
                deletingPlaylist = null
            },
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: PlaylistSummary,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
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
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.playlists_video_count, playlist.videoCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRename,
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.playlists_rename_title),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.playlists_delete_title),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteVideoRow(
    item: VideoLibraryItem,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onClick: () -> Unit,
    onUnfavorite: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.id) {
        value = loadThumbnail(item)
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
            modifier = Modifier.padding(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceContainer,
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                        ),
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
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${Formatters.formatDuration(item.durationMs)} • ${item.folderName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onUnfavorite,
                modifier = Modifier.defaultMinSize(
                    minWidth = spacing.touchMin,
                    minHeight = spacing.touchMin,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = stringResource(R.string.videos_action_unfavorite),
                    tint = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
fun PlaylistNameDialog(
    title: String,
    initialName: String,
    existingNames: Collection<String>,
    currentName: String?,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    var name by remember(initialName) { mutableStateOf(initialName) }
    var hasEdited by remember(initialName) { mutableStateOf(false) }
    val validation = remember(name, existingNames, currentName) {
        PlaylistRepository.validateName(name, existingNames, currentName)
    }
    val errorText = when (validation) {
        PlaylistNameValidation.Valid -> null
        is PlaylistNameValidation.Invalid -> when (validation.error) {
            PlaylistNameError.EMPTY -> if (hasEdited) stringResource(R.string.playlists_error_empty) else null
            PlaylistNameError.TOO_LONG -> stringResource(R.string.playlists_error_length)
            PlaylistNameError.DUPLICATE -> stringResource(R.string.playlists_error_duplicate)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            hasEdited = true
                            name = it
                        },
                        label = { Text(text = stringResource(R.string.playlists_name_hint)) },
                        isError = errorText != null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (errorText != null) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(text = stringResource(R.string.dialog_cancel))
                    }
                    Button(
                        onClick = { onConfirm(name.trim()) },
                        enabled = validation == PlaylistNameValidation.Valid,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(text = confirmLabel)
                    }
                }
            }
        }
    }
}

/**
 * Reusable modal bottom sheet for adding selected media items to an existing or new playlist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    mediaIds: List<String>,
    onDismiss: () -> Unit,
    onAdded: (playlistName: String) -> Unit,
    viewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalMediaFlowSpacing.current
    var showCreate by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg, vertical = spacing.sm)
                .padding(bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.playlists_add_to_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                FilledTonalButton(
                    onClick = { showCreate = true },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(text = stringResource(R.string.playlists_new))
                }
            }

            if (state.playlists.isEmpty()) {
                Text(
                    text = stringResource(R.string.playlists_empty_playlists),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = spacing.md),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    items(state.playlists, key = { it.id }) { playlist ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = spacing.touchMin)
                                .clip(MaterialTheme.shapes.large)
                                .clickable {
                                    viewModel.addMediaToPlaylist(playlist.id, mediaIds)
                                    onAdded(playlist.name)
                                    onDismiss()
                                },
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.playlists_video_count, playlist.videoCount),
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

    if (showCreate) {
        PlaylistNameDialog(
            title = stringResource(R.string.playlists_new),
            initialName = "",
            existingNames = state.playlists.map { it.name },
            currentName = null,
            confirmLabel = stringResource(R.string.playlists_create),
            onDismiss = { showCreate = false },
            onConfirm = { newName ->
                viewModel.createPlaylist(newName, pendingMediaIds = mediaIds)
                showCreate = false
                onAdded(newName)
                onDismiss()
            },
        )
    }
}
