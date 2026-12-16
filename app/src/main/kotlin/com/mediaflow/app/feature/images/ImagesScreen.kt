package com.mediaflow.app.feature.images

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import com.mediaflow.app.core.design.components.EmptyState
import com.mediaflow.app.core.design.components.SkeletonPlaceholder
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.permissions.MediaPermissionState
import com.mediaflow.app.core.permissions.PermissionHelper
import com.mediaflow.app.data.library.ImageGrouping
import com.mediaflow.app.data.library.ImageLibraryItem
import com.mediaflow.app.data.library.ImageSortOption
import com.mediaflow.app.feature.permissions.MediaPermissionBanner

/**
 * S07 Images screen route matching Stitch 07-images grouped grid, search, sort, and slideshow launch.
 */
@Composable
fun ImagesRoute(
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenImageViewer: (imageId: String, orderedIds: List<String>, startSlideshow: Boolean) -> Unit = { _, _, _ -> },
    onNavigateToFolders: () -> Unit = {},
    viewModel: ImagesViewModel = hiltViewModel(),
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
                is ImagesEffect.OpenViewer -> {
                    onOpenImageViewer(effect.imageId, effect.orderedIds, effect.startSlideshow)
                }
                ImagesEffect.NavigateToFolders -> onNavigateToFolders()
                is ImagesEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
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

    ImagesScreen(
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
}

@Composable
fun ImagesScreen(
    state: ImagesUiState,
    loadThumbnail: suspend (ImageLibraryItem) -> Bitmap?,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onEvent: (ImagesEvent) -> Unit,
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
                text = stringResource(R.string.nav_images),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { onEvent(ImagesEvent.SlideshowClicked) },
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Slideshow,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(
                        text = stringResource(R.string.action_slideshow),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Box {
                    IconButton(
                        onClick = { onEvent(ImagesEvent.SortMenuExpandedChanged(true)) },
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
                        onDismissRequest = { onEvent(ImagesEvent.SortMenuExpandedChanged(false)) },
                    ) {
                        ImageSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(text = stringResource(option.labelRes())) },
                                leadingIcon = {
                                    if (state.sortOption == option) {
                                        Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                                    } else {
                                        Spacer(modifier = Modifier.size(24.dp))
                                    }
                                },
                                onClick = { onEvent(ImagesEvent.SortSelected(option)) },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.images_group_by_folder)) },
                            leadingIcon = {
                                if (state.grouping == ImageGrouping.FOLDER) {
                                    Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                                } else {
                                    Spacer(modifier = Modifier.size(24.dp))
                                }
                            },
                            onClick = { onEvent(ImagesEvent.GroupingSelected(ImageGrouping.FOLDER)) },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.images_group_by_month)) },
                            leadingIcon = {
                                if (state.grouping == ImageGrouping.MONTH) {
                                    Icon(imageVector = Icons.Rounded.Check, contentDescription = null)
                                } else {
                                    Spacer(modifier = Modifier.size(24.dp))
                                }
                            },
                            onClick = { onEvent(ImagesEvent.GroupingSelected(ImageGrouping.MONTH)) },
                        )
                    }
                }
            }
        }

        val focusManager = LocalFocusManager.current
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { onEvent(ImagesEvent.SearchChanged(it)) },
            placeholder = {
                Text(
                    text = stringResource(R.string.images_search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                )
            },
            trailingIcon = if (state.searchQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { onEvent(ImagesEvent.ClearSearchClicked) },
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
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenMargin, vertical = spacing.sm)
                .defaultMinSize(minHeight = spacing.touchMin),
        )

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
            state.isScanning && !state.hasImages -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenMargin, vertical = spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    repeat(3) {
                        SkeletonPlaceholder(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f),
                        )
                    }
                }
            }

            !state.hasImages && state.searchQuery.isNotBlank() -> {
                EmptyState(
                    icon = Icons.Rounded.Search,
                    title = stringResource(R.string.images_search_empty, state.searchQuery),
                    body = stringResource(R.string.images_empty_body),
                    primaryLabel = stringResource(R.string.action_clear_filter),
                    onPrimaryClick = { onEvent(ImagesEvent.ClearSearchClicked) },
                )
            }

            !state.hasImages &&
                (state.permissionState == MediaPermissionState.GRANTED || state.permissionState == MediaPermissionState.LIMITED) -> {
                EmptyState(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = stringResource(R.string.images_empty_title),
                    body = stringResource(R.string.images_empty_body),
                    primaryLabel = stringResource(R.string.action_scan_again),
                    onPrimaryClick = { onEvent(ImagesEvent.ScanAgainClicked) },
                    secondaryLabel = stringResource(R.string.action_add_folder),
                    onSecondaryClick = { onEvent(ImagesEvent.AddFolderClicked) },
                )
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(
                        start = spacing.screenMargin,
                        end = spacing.screenMargin,
                        bottom = spacing.lg,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    state.groups.forEach { group ->
                        item(
                            key = "grp_${group.title}",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = spacing.sm, bottom = spacing.xs),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = group.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stringResource(R.string.images_photo_count, group.items.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }

                        items(
                            items = group.items,
                            key = { it.id },
                        ) { item ->
                            ImageGridTile(
                                item = item,
                                loadThumbnail = loadThumbnail,
                                onClick = { onEvent(ImagesEvent.ImageClicked(item)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageGridTile(
    item: ImageLibraryItem,
    loadThumbnail: suspend (ImageLibraryItem) -> Bitmap?,
    onClick: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val bitmap by produceState<Bitmap?>(initialValue = null, item.id, item.dateModifiedMs) {
        value = loadThumbnail(item)
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                    ),
                ),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = item.displayName,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item.badgeLabel?.let { badge ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = 2.dp),
                )
            }
        }
    }
}

private fun ImageSortOption.labelRes(): Int = when (this) {
    ImageSortOption.NAME -> R.string.images_sort_name
    ImageSortOption.DATE_ADDED -> R.string.images_sort_date_added
    ImageSortOption.DATE_MODIFIED -> R.string.images_sort_date_modified
    ImageSortOption.SIZE -> R.string.images_sort_size
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
