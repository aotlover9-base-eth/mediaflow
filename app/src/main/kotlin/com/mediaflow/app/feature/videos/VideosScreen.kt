package com.mediaflow.app.feature.videos

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.components.SkeletonPlaceholder
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.data.prefs.VideoSortOption
import com.mediaflow.app.feature.dialogs.DeleteConfirmDialog
import com.mediaflow.app.feature.dialogs.RenameDialog
import com.mediaflow.app.feature.fileinfo.VideoInfoSheet
import com.mediaflow.app.feature.permissions.MediaPermissionBanner
import com.mediaflow.app.feature.playlists.AddToPlaylistSheet

/**
 * S05 Videos screen route matching Stitch 05-videos grid/list layouts, recent searches,
 * multi-select bar, item action menu, and S03 permission banners.
 */
@Composable
fun VideosRoute(
    onOpenPlayer: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onNavigateToFolders: () -> Unit = {},
    initialFilter: VideoFilter? = null,
    focusSearch: Boolean = false,
    onConsumeInitialFilter: () -> Unit = {},
    onConsumeFocusSearch: () -> Unit = {},
    onSelectionModeChanged: (Boolean) -> Unit = {},
    viewModel: VideosViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasRequestedOnce by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasRequestedOnce = true
        viewModel.refreshPermissions(activity, hasRequestedOnce)
    }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    BackHandler(enabled = state.isSelectionMode) {
        viewModel.onEvent(VideosEvent.ClearSelectionClicked)
    }

    LaunchedEffect(state.isSelectionMode) {
        onSelectionModeChanged(state.isSelectionMode)
    }

    LaunchedEffect(initialFilter) {
        if (initialFilter != null) {
            viewModel.setInitialFilter(initialFilter)
            onConsumeInitialFilter()
        }
    }

    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            runCatching { searchFocusRequester.requestFocus() }
            onConsumeFocusSearch()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.refreshPermissions(activity, hasRequestedOnce)
        viewModel.effects.collect { effect ->
            when (effect) {
                VideosEffect.OpenPlayer -> onOpenPlayer()
                VideosEffect.OpenSettings -> onOpenSettings()
                VideosEffect.NavigateToFolders -> onNavigateToFolders()
                is VideosEffect.LaunchShare -> context.startActivity(Intent.createChooser(effect.intent, null))
                is VideosEffect.LaunchIntentSender -> {
                    intentSenderLauncher.launch(IntentSenderRequest.Builder(effect.intentSender).build())
                }
                is VideosEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions(activity, hasRequestedOnce)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    VideosScreen(
        state = state,
        loadThumbnail = viewModel::loadThumbnail,
        onRequestPermissions = {
            permissionLauncher.launch(PermissionHelper.requiredMediaPermissions())
        },
        onOpenAppSettings = {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            )
            context.startActivity(intent)
        },
        onEvent = viewModel::onEvent,
        searchFocusRequester = searchFocusRequester,
        modifier = modifier,
    )

    state.infoTarget?.let { target ->
        VideoInfoSheet(
            mediaId = target.id,
            fallbackUri = target.sourceUri,
            fallbackTitle = target.displayName,
            fallbackMime = target.mimeType,
            onDismiss = { viewModel.onEvent(VideosEvent.DismissDialogs) },
            onShowMessage = onShowMessage,
        )
    }

    state.renameTarget?.let { target ->
        val siblings = state.videos
            .filter { it.folderName.equals(target.folderName, ignoreCase = true) }
            .map { it.displayName }
        RenameDialog(
            currentFullName = target.displayName,
            siblingNames = siblings,
            onDismiss = { viewModel.onEvent(VideosEvent.DismissDialogs) },
            onConfirmRename = { newBase -> viewModel.onEvent(VideosEvent.ConfirmRename(newBase)) },
        )
    }

    if (state.deleteTargets.isNotEmpty()) {
        DeleteConfirmDialog(
            itemCount = state.deleteTargets.size,
            onDismiss = { viewModel.onEvent(VideosEvent.DismissDialogs) },
            onConfirmDelete = { viewModel.onEvent(VideosEvent.ConfirmDelete) },
        )
    }

    state.playlistTargetIds?.let { ids ->
        AddToPlaylistSheet(
            mediaIds = ids,
            onDismiss = { viewModel.onEvent(VideosEvent.DismissDialogs) },
            onAdded = { name ->
                onShowMessage(context.getString(R.string.playlists_added_count, name))
            },
        )
    }
}

@Composable
fun VideosScreen(
    state: VideosUiState,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onEvent: (VideosEvent) -> Unit,
    modifier: Modifier = Modifier,
    searchFocusRequester: FocusRequester = remember { FocusRequester() },
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (state.isSelectionMode) {
                SelectionTopBar(
                    selectedCount = state.selectedIds.size,
                    onSelectAll = { onEvent(VideosEvent.SelectAllClicked) },
                    onClearSelection = { onEvent(VideosEvent.ClearSelectionClicked) },
                )
            } else {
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
                        text = stringResource(R.string.nav_videos),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { onEvent(VideosEvent.ToggleLayoutClicked) },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = if (state.isGridView) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = stringResource(R.string.action_toggle_layout),
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { onEvent(VideosEvent.SortMenuExpandedChanged(true)) },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                                modifier = Modifier.defaultMinSize(
                                    minWidth = spacing.touchMin,
                                    minHeight = spacing.touchMin,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.action_sort),
                                )
                            }

                            DropdownMenu(
                                expanded = state.sortMenuExpanded,
                                onDismissRequest = { onEvent(VideosEvent.SortMenuExpandedChanged(false)) },
                            ) {
                                VideoSortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(text = stringResource(option.labelRes())) },
                                        leadingIcon = {
                                            if (state.sortOption == option) {
                                                Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                                            } else {
                                                Spacer(modifier = Modifier.size(24.dp))
                                            }
                                        },
                                        onClick = { onEvent(VideosEvent.SortSelected(option)) },
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { onEvent(VideosEvent.ToggleSelectionModeClicked) },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = stringResource(R.string.videos_select_multiple),
                            )
                        }

                        IconButton(
                            onClick = { onEvent(VideosEvent.SettingsClicked) },
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { onEvent(VideosEvent.SearchChanged(it)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.videos_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = if (state.searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { onEvent(VideosEvent.SearchChanged("")) },
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onEvent(VideosEvent.SearchSubmitted) }),
                shape = shapes.pill,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenMargin)
                    .defaultMinSize(minHeight = spacing.touchMin)
                    .focusRequester(searchFocusRequester),
            )

            if (state.recentSearches.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = spacing.screenMargin, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.videos_recent_searches),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.recentSearches.forEach { query ->
                        Surface(
                            shape = shapes.pill,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .defaultMinSize(minHeight = spacing.touchMin)
                                .clip(shapes.pill)
                                .clickable { onEvent(VideosEvent.RecentSearchClicked(query)) },
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = spacing.md),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = query,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = { onEvent(VideosEvent.ClearRecentSearchesClicked) },
                        shape = shapes.pill,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(
                            text = stringResource(R.string.videos_clear_recent),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenMargin, vertical = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                VideoFilter.entries.forEach { filter ->
                    val selected = state.selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { onEvent(VideosEvent.FilterSelected(filter)) },
                        label = {
                            Text(
                                text = stringResource(filter.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                        leadingIcon = if (selected) {
                            { Icon(imageVector = Icons.Rounded.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        border = null,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    )
                }
            }

            MediaPermissionBanner(
                state = state.permissionState,
                onRequestPermissions = onRequestPermissions,
                onOpenAppSettings = onOpenAppSettings,
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.xs,
                ),
            )

            val bottomContentPadding = if (state.isSelectionMode) 96.dp else spacing.lg

            when {
                state.isScanning && state.videos.isEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenMargin),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        SkeletonPlaceholder(modifier = Modifier.weight(1f).height(140.dp))
                        SkeletonPlaceholder(modifier = Modifier.weight(1f).height(140.dp))
                    }
                }

                state.videos.isEmpty() && state.searchQuery.isNotBlank() -> {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = stringResource(R.string.videos_search_empty, state.searchQuery),
                        body = stringResource(R.string.videos_empty_body),
                        primaryLabel = stringResource(R.string.action_clear_filter),
                        onPrimaryClick = { onEvent(VideosEvent.ClearFilterClicked) },
                    )
                }

                state.videos.isEmpty() && state.selectedFilter != VideoFilter.ALL && state.totalLibraryCount > 0 -> {
                    EmptyState(
                        icon = Icons.Rounded.VideoLibrary,
                        title = stringResource(R.string.videos_filter_empty),
                        body = stringResource(R.string.videos_empty_body),
                        primaryLabel = stringResource(R.string.action_clear_filter),
                        onPrimaryClick = { onEvent(VideosEvent.ClearFilterClicked) },
                    )
                }

                state.videos.isEmpty() &&
                    (state.permissionState == MediaPermissionState.GRANTED || state.permissionState == MediaPermissionState.LIMITED) -> {
                    EmptyState(
                        icon = Icons.Rounded.VideoLibrary,
                        title = stringResource(R.string.videos_empty_title),
                        body = stringResource(R.string.videos_empty_body),
                        primaryLabel = stringResource(R.string.action_scan_again),
                        onPrimaryClick = { onEvent(VideosEvent.ScanAgainClicked) },
                        secondaryLabel = stringResource(R.string.action_add_folder),
                        onSecondaryClick = { onEvent(VideosEvent.AddFolderClicked) },
                    )
                }

                state.isGridView -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(
                            start = spacing.screenMargin,
                            end = spacing.screenMargin,
                            bottom = bottomContentPadding,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = state.videos,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            VideoGridCard(
                                item = item,
                                isFavorite = item.id in state.favoriteIds,
                                isSelectionMode = state.isSelectionMode,
                                isSelected = item.id in state.selectedIds,
                                showThumbnails = state.showThumbnails,
                                loadThumbnail = loadThumbnail,
                                onClick = { onEvent(VideosEvent.VideoClicked(index)) },
                                onLongPress = { onEvent(VideosEvent.VideoLongPressed(item)) },
                                onAddToQueue = { onEvent(VideosEvent.ItemQueueClicked(item)) },
                                onAddToPlaylist = { onEvent(VideosEvent.ItemPlaylistClicked(item)) },
                                onToggleFavorite = { onEvent(VideosEvent.ItemFavoriteClicked(item)) },
                                onInfo = { onEvent(VideosEvent.ItemInfoClicked(item)) },
                                onRename = { onEvent(VideosEvent.ItemRenameClicked(item)) },
                                onShare = { onEvent(VideosEvent.ItemShareClicked(item)) },
                                onDelete = { onEvent(VideosEvent.ItemDeleteClicked(item)) },
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = spacing.screenMargin,
                            end = spacing.screenMargin,
                            bottom = bottomContentPadding,
                        ),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = state.videos,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            VideoListRow(
                                item = item,
                                isFavorite = item.id in state.favoriteIds,
                                isSelectionMode = state.isSelectionMode,
                                isSelected = item.id in state.selectedIds,
                                showThumbnails = state.showThumbnails,
                                loadThumbnail = loadThumbnail,
                                onClick = { onEvent(VideosEvent.VideoClicked(index)) },
                                onLongPress = { onEvent(VideosEvent.VideoLongPressed(item)) },
                                onAddToQueue = { onEvent(VideosEvent.ItemQueueClicked(item)) },
                                onAddToPlaylist = { onEvent(VideosEvent.ItemPlaylistClicked(item)) },
                                onToggleFavorite = { onEvent(VideosEvent.ItemFavoriteClicked(item)) },
                                onInfo = { onEvent(VideosEvent.ItemInfoClicked(item)) },
                                onRename = { onEvent(VideosEvent.ItemRenameClicked(item)) },
                                onShare = { onEvent(VideosEvent.ItemShareClicked(item)) },
                                onDelete = { onEvent(VideosEvent.ItemDeleteClicked(item)) },
                            )
                        }
                    }
                }
            }
        }

        if (state.isSelectionMode) {
            SelectionBar(
                selectedCount = state.selectedIds.size,
                onPlay = { onEvent(VideosEvent.SelectionPlayClicked) },
                onAddToQueue = { onEvent(VideosEvent.SelectionQueueClicked) },
                onAddToPlaylist = { onEvent(VideosEvent.SelectionPlaylistClicked) },
                onFavorite = { onEvent(VideosEvent.SelectionFavoriteClicked) },
                onShare = { onEvent(VideosEvent.SelectionShareClicked) },
                onDelete = { onEvent(VideosEvent.SelectionDeleteClicked) },
                onInfo = { onEvent(VideosEvent.SelectionInfoClicked) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGridCard(
    item: VideoLibraryItem,
    isFavorite: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showThumbnails: Boolean,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.id, showThumbnails) {
        value = if (showThumbnails) loadThumbnail(item) else null
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = MaterialTheme.shapes.large,
                        )
                    } else {
                        Modifier
                    },
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongPress,
                ),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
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
                        Text(
                            text = item.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "V",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    item.qualityBadge?.let { badge ->
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                            )
                        }
                    }

                    if (isSelectionMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f)
                                    },
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
                    ) {
                        Text(
                            text = Formatters.formatDuration(item.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = if (item.hasDuplicateName) {
                            "${item.folderName} • ${Formatters.formatBytes(item.sizeBytes)}"
                        } else {
                            "${Formatters.formatBytes(item.sizeBytes)} • ${item.containerLabel}"
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!isSelectionMode) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                            )
                        }
                    }
                }
            }
        }

        VideoItemContextMenu(
            expanded = menuExpanded,
            isFavorite = isFavorite,
            onDismiss = { menuExpanded = false },
            onPlay = onClick,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleFavorite = onToggleFavorite,
            onInfo = onInfo,
            onRename = onRename,
            onShare = onShare,
            onDelete = onDelete,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoListRow(
    item: VideoLibraryItem,
    isFavorite: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showThumbnails: Boolean,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.id, showThumbnails) {
        value = if (showThumbnails) loadThumbnail(item) else null
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin)
                .clip(MaterialTheme.shapes.large)
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = MaterialTheme.shapes.large,
                        )
                    } else {
                        Modifier
                    },
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongPress,
                ),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(
                modifier = Modifier.padding(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Box(
                    modifier = Modifier
                        .width(80.dp)
                        .height(56.dp)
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
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
                    ) {
                        Text(
                            text = Formatters.formatDuration(item.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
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
                    val subtitle = if (item.hasDuplicateName) {
                        "${item.folderName} • ${Formatters.formatBytes(item.sizeBytes)}"
                    } else {
                        "${Formatters.formatBytes(item.sizeBytes)} • ${item.containerLabel}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.defaultMinSize(
                            minWidth = spacing.touchMin,
                            minHeight = spacing.touchMin,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                        )
                    }
                }
            }
        }

        VideoItemContextMenu(
            expanded = menuExpanded,
            isFavorite = isFavorite,
            onDismiss = { menuExpanded = false },
            onPlay = onClick,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleFavorite = onToggleFavorite,
            onInfo = onInfo,
            onRename = onRename,
            onShare = onShare,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun VideoItemContextMenu(
    expanded: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_play)) },
            onClick = {
                onDismiss()
                onPlay()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_add_queue)) },
            onClick = {
                onDismiss()
                onAddToQueue()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_add_playlist)) },
            onClick = {
                onDismiss()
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
                onDismiss()
                onToggleFavorite()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_info)) },
            onClick = {
                onDismiss()
                onInfo()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_rename)) },
            onClick = {
                onDismiss()
                onRename()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_share)) },
            onClick = {
                onDismiss()
                onShare()
            },
        )
        DropdownMenuItem(
            text = { Text(text = stringResource(R.string.videos_action_delete)) },
            onClick = {
                onDismiss()
                onDelete()
            },
        )
    }
}

private fun VideoSortOption.labelRes(): Int = when (this) {
    VideoSortOption.NAME -> R.string.videos_sort_name
    VideoSortOption.DATE_ADDED -> R.string.videos_sort_date_added
    VideoSortOption.DATE_MODIFIED -> R.string.videos_sort_date_modified
    VideoSortOption.DURATION -> R.string.videos_sort_duration
    VideoSortOption.SIZE -> R.string.videos_sort_size
    VideoSortOption.LAST_PLAYED -> R.string.videos_sort_last_played
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
