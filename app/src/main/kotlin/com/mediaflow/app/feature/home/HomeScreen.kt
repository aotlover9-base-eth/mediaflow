package com.mediaflow.app.feature.home

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.mediaflow.app.core.design.components.StatusBanner
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.library.VideoLibraryItem
import com.mediaflow.app.feature.fileinfo.VideoInfoSheet
import com.mediaflow.app.feature.permissions.MediaPermissionBanner
import com.mediaflow.app.feature.videos.VideoFilter

/**
 * S04 Home screen route matching Stitch 04-home with Continue Watching, Recently Added,
 * Favorites row, Playlists & History shortcuts, and S03 permission banner.
 */
@Composable
fun HomeRoute(
    onNavigateToVideosSearch: () -> Unit,
    onOpenPlayer: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToVideosFilter: (VideoFilter) -> Unit = { onNavigateToVideosSearch() },
    onNavigateToFolders: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenPlaylists: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasRequestedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasRequestedOnce = true
        viewModel.refreshPermissions(activity, hasRequestedOnce)
    }

    LaunchedEffect(viewModel) {
        viewModel.refreshPermissions(activity, hasRequestedOnce)
        viewModel.effects.collect { effect ->
            when (effect) {
                HomeEffect.NavigateToVideosSearch -> onNavigateToVideosSearch()
                is HomeEffect.NavigateToVideosFilter -> onNavigateToVideosFilter(effect.filter)
                HomeEffect.NavigateToFolders -> onNavigateToFolders()
                HomeEffect.OpenSettings -> onOpenSettings()
                HomeEffect.OpenPlaylists -> onOpenPlaylists()
                HomeEffect.OpenHistory -> onOpenHistory()
                HomeEffect.OpenPlayer -> onOpenPlayer()
                is HomeEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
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

    HomeScreen(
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
        modifier = modifier,
    )

    state.infoTarget?.let { target ->
        VideoInfoSheet(
            mediaId = target.id,
            fallbackUri = target.sourceUri,
            fallbackTitle = target.displayName,
            fallbackMime = target.mimeType,
            onDismiss = { viewModel.onEvent(HomeEvent.DismissInfo) },
            onShowMessage = onShowMessage,
        )
    }
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val gridColumns = if (LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = spacing.xl),
    ) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_app_logo),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onEvent(HomeEvent.SearchClicked) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.cd_search),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = { onEvent(HomeEvent.HistoryClicked) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = stringResource(R.string.home_history_shortcut),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = { onEvent(HomeEvent.SettingsClicked) },
                    modifier = Modifier.defaultMinSize(
                        minWidth = spacing.touchMin,
                        minHeight = spacing.touchMin,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (state.isOffline) {
            StatusBanner(
                icon = Icons.Rounded.CloudOff,
                message = stringResource(R.string.home_banner_offline),
                modifier = Modifier.padding(
                    horizontal = spacing.screenMargin,
                    vertical = spacing.sm,
                ),
            )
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

        when {
            state.isLoading -> {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.screenMargin),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    SkeletonPlaceholder(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        SkeletonPlaceholder(modifier = Modifier.weight(1f).height(128.dp))
                        SkeletonPlaceholder(modifier = Modifier.weight(1f).height(128.dp))
                    }
                }
            }

            state.hasMedia -> {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.screenMargin),
                    verticalArrangement = Arrangement.spacedBy(spacing.lg),
                ) {
                    if (state.continueWatching.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(spacing.md),
                                verticalArrangement = Arrangement.spacedBy(spacing.md),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.home_continue_watching),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.home_continue_count,
                                            state.totalContinueCount,
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                    val gap = spacing.sm
                                    val hasMoreThanGrid = state.continueWatching.size > gridColumns
                                    val cardWidth = if (hasMoreThanGrid) {
                                        ((maxWidth - gap * gridColumns) / (gridColumns + 0.18f))
                                            .coerceAtLeast(136.dp)
                                    } else {
                                        ((maxWidth - gap * (gridColumns - 1)) / gridColumns)
                                            .coerceAtLeast(136.dp)
                                    }
                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(gap),
                                    ) {
                                        items(
                                            items = state.continueWatching,
                                            key = { it.id },
                                        ) { item ->
                                            ContinueCard(
                                                item = item,
                                                isFavorite = item.id in state.favoriteIds,
                                                loadThumbnail = loadThumbnail,
                                                onClick = {
                                                    onEvent(HomeEvent.OpenVideo(item, state.continueWatching))
                                                },
                                                onAddToQueue = { onEvent(HomeEvent.AddToQueue(item)) },
                                                onToggleFavorite = { onEvent(HomeEvent.ToggleFavorite(item)) },
                                                onOpenInfo = { onEvent(HomeEvent.OpenInfo(item)) },
                                                onHideFromContinue = { onEvent(HomeEvent.HideFromContinue(item)) },
                                                onMarkWatched = { onEvent(HomeEvent.MarkAsWatched(item)) },
                                                modifier = Modifier.width(cardWidth),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.recentlyAdded.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.home_recently_added),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                    if (state.favorites.isEmpty()) {
                                        PlaylistsShortcutPill(
                                            onClick = { onEvent(HomeEvent.PlaylistsClicked) },
                                        )
                                    }
                                    Surface(
                                        shape = shapes.pill,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = spacing.touchMin)
                                            .clip(shapes.pill)
                                            .clickable { onEvent(HomeEvent.SeeAllClicked(VideoFilter.ALL)) },
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = spacing.md),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.home_see_all),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                }
                            }

                            state.recentlyAdded.chunked(gridColumns).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                ) {
                                    rowItems.forEach { item ->
                                        RecentVideoCard(
                                            item = item,
                                            isFavorite = item.id in state.favoriteIds,
                                            loadThumbnail = loadThumbnail,
                                            onClick = {
                                                onEvent(HomeEvent.OpenVideo(item, state.recentlyAdded))
                                            },
                                            onAddToQueue = { onEvent(HomeEvent.AddToQueue(item)) },
                                            onToggleFavorite = { onEvent(HomeEvent.ToggleFavorite(item)) },
                                            onOpenInfo = { onEvent(HomeEvent.OpenInfo(item)) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat((gridColumns - rowItems.size).coerceAtLeast(0)) {
                                        Box(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    if (state.favorites.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.home_favorites),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                    Surface(
                                        shape = shapes.pill,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = spacing.touchMin)
                                            .clip(shapes.pill)
                                            .clickable { onEvent(HomeEvent.SeeAllClicked(VideoFilter.FAVORITES)) },
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = spacing.md),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.home_see_all),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                    PlaylistsShortcutPill(
                                        onClick = { onEvent(HomeEvent.PlaylistsClicked) },
                                    )
                                }
                            }

                            state.favorites.chunked(gridColumns).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                ) {
                                    rowItems.forEach { item ->
                                        FavoriteCompactCard(
                                            item = item,
                                            onClick = { onEvent(HomeEvent.OpenVideo(item, state.favorites)) },
                                            onAddToQueue = { onEvent(HomeEvent.AddToQueue(item)) },
                                            onToggleFavorite = { onEvent(HomeEvent.ToggleFavorite(item)) },
                                            onOpenInfo = { onEvent(HomeEvent.OpenInfo(item)) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat((gridColumns - rowItems.size).coerceAtLeast(0)) {
                                        Box(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else if (state.recentlyAdded.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            PlaylistsShortcutPill(
                                onClick = { onEvent(HomeEvent.PlaylistsClicked) },
                            )
                        }
                    }
                }
            }

            state.permissionState == MediaPermissionState.GRANTED ||
                state.permissionState == MediaPermissionState.LIMITED -> {
                EmptyState(
                    icon = Icons.Rounded.VideoLibrary,
                    title = stringResource(R.string.home_empty_title),
                    body = stringResource(R.string.home_empty_body),
                    primaryLabel = stringResource(R.string.action_scan_again),
                    onPrimaryClick = { onEvent(HomeEvent.ScanAgainClicked) },
                    secondaryLabel = stringResource(R.string.action_add_folder),
                    onSecondaryClick = { onEvent(HomeEvent.AddFolderClicked) },
                )
            }
        }
    }
}

@Composable
private fun PlaylistsShortcutPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    Surface(
        shape = shapes.pill,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
            .defaultMinSize(minHeight = spacing.touchMin)
            .clip(shapes.pill)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = stringResource(R.string.home_playlists_shortcut),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueCard(
    item: VideoLibraryItem,
    isFavorite: Boolean,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenInfo: () -> Unit,
    onHideFromContinue: () -> Unit,
    onMarkWatched: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.id) {
        value = loadThumbnail(item)
    }
    var menuExpanded by remember { mutableStateOf(false) }

    val progress = if (item.durationMs > 0L) {
        (item.resumePositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val remainingMs = (item.durationMs - item.resumePositionMs).coerceAtLeast(0L)
    val minutesLeft = (remainingMs / 60_000L).toInt()
    val remainingLabel = if (remainingMs in 1L..59_999L) {
        stringResource(R.string.home_less_than_minute)
    } else {
        stringResource(R.string.home_minutes_left, minutesLeft)
    }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                ),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.24f)),
                    )
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        drawStopIndicator = {},
                        gapSize = 0.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    )
                }
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = remainingLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.videos_action_add_queue)) },
                onClick = {
                    menuExpanded = false
                    onAddToQueue()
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
                    onOpenInfo()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.home_hide_continue)) },
                onClick = {
                    menuExpanded = false
                    onHideFromContinue()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.home_mark_watched)) },
                onClick = {
                    menuExpanded = false
                    onMarkWatched()
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentVideoCard(
    item: VideoLibraryItem,
    isFavorite: Boolean,
    loadThumbnail: suspend (VideoLibraryItem) -> Bitmap?,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.id) {
        value = loadThumbnail(item)
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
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
                        .aspectRatio(16f / 9f)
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
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = Formatters.formatDuration(item.durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.videos_action_add_queue)) },
                onClick = {
                    menuExpanded = false
                    onAddToQueue()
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
                    onOpenInfo()
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteCompactCard(
    item: VideoLibraryItem,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin)
                .clip(MaterialTheme.shapes.extraLarge)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                ),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(
                modifier = Modifier.padding(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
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
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.videos_action_add_queue)) },
                onClick = {
                    menuExpanded = false
                    onAddToQueue()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.videos_action_unfavorite)) },
                onClick = {
                    menuExpanded = false
                    onToggleFavorite()
                },
            )
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.videos_action_info)) },
                onClick = {
                    menuExpanded = false
                    onOpenInfo()
                },
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
