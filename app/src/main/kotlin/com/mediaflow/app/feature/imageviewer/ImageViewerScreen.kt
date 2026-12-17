package com.mediaflow.app.feature.imageviewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.drawable.AnimatedImageDrawable
import android.view.WindowManager
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.ErrorPanel
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.tokens.DesignTokens
import com.mediaflow.app.data.library.LoadedImage
import com.mediaflow.app.feature.dialogs.DeleteConfirmDialog
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/**
 * S08 Image viewer route matching Stitch 08-image-viewer with swipe, 1x-8x pinch zoom,
 * double-tap 2.5x, 90° rotation + save confirmation, animated GIF/WebP, details, delete, and slideshow.
 */
@Composable
fun ImageViewerRoute(
    startIdOrUri: String,
    orderedIdsOrUris: List<String>,
    startSlideshow: Boolean,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ImageViewerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(startIdOrUri, orderedIdsOrUris, startSlideshow) {
        viewModel.initialize(startIdOrUri, orderedIdsOrUris, startSlideshow)
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ImageViewerEffect.CloseViewer -> onBack()
                is ImageViewerEffect.LaunchShare -> context.startActivity(Intent.createChooser(effect.intent, null))
                is ImageViewerEffect.LaunchIntentSender -> {
                    intentSenderLauncher.launch(IntentSenderRequest.Builder(effect.intentSender).build())
                }
                is ImageViewerEffect.ShowMessage -> onShowMessage(context.getString(effect.messageRes))
            }
        }
    }

    // Keep screen awake while slideshow runs and stop slideshow when leaving the viewer.
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(state.isSlideshowRunning, activity) {
        if (state.isSlideshowRunning) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopSlideshow()
        }
    }

    ImageViewerScreen(
        state = state,
        onBack = onBack,
        onPageChanged = viewModel::selectIndex,
        onRetry = viewModel::retryLoad,
        onToggleBars = viewModel::toggleBars,
        onHideBars = viewModel::hideBars,
        onRotate = viewModel::rotate90,
        onShare = viewModel::shareCurrent,
        onDeleteClick = viewModel::requestDeleteCurrent,
        onMoreMenuChanged = viewModel::setMoreMenuExpanded,
        onToggleDetails = viewModel::toggleDetailsCard,
        onSaveRotationClick = viewModel::requestSaveRotation,
        onOpenSlideshowSheet = viewModel::openSlideshowSheet,
        onAdvanceSlideshow = viewModel::advanceSlideshow,
        onStopSlideshow = viewModel::stopSlideshow,
        modifier = modifier,
    )

    if (state.showSlideshowSheet) {
        SlideshowSheet(
            config = state.slideshowConfig,
            onConfigChange = viewModel::updateSlideshowConfig,
            onStartSlideshow = viewModel::startSlideshow,
            onDismiss = viewModel::dismissSlideshowSheet,
        )
    }

    if (state.showSaveRotationDialog) {
        SaveRotationConfirmDialog(
            onDismiss = viewModel::dismissSaveRotationDialog,
            onConfirm = viewModel::confirmSaveRotation,
        )
    }

    if (state.showDeleteDialog) {
        DeleteConfirmDialog(
            itemCount = 1,
            customTitle = stringResource(R.string.viewer_delete),
            onDismiss = viewModel::dismissDeleteDialog,
            onConfirmDelete = viewModel::confirmDeleteCurrent,
        )
    }
}

@Composable
fun ImageViewerScreen(
    state: ImageViewerUiState,
    onBack: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onRetry: () -> Unit,
    onToggleBars: () -> Unit,
    onHideBars: () -> Unit,
    onRotate: () -> Unit,
    onShare: () -> Unit,
    onDeleteClick: () -> Unit,
    onMoreMenuChanged: (Boolean) -> Unit,
    onToggleDetails: () -> Unit,
    onSaveRotationClick: () -> Unit,
    onOpenSlideshowSheet: () -> Unit,
    onAdvanceSlideshow: () -> Int,
    onStopSlideshow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val pageCount = state.images.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(
        initialPage = state.currentIndex.coerceIn(0, pageCount - 1),
        pageCount = { pageCount },
    )

    var currentZoom by remember { mutableFloatStateOf(1f) }
    var currentPan by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(state.currentIndex) {
        currentZoom = 1f
        currentPan = Offset.Zero
        if (pagerState.currentPage != state.currentIndex && state.currentIndex in 0 until pageCount) {
            if (state.slideshowConfig.transition == SlideshowTransition.NONE) {
                pagerState.scrollToPage(state.currentIndex)
            } else {
                pagerState.animateScrollToPage(state.currentIndex)
            }
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != state.currentIndex) {
            onPageChanged(pagerState.currentPage)
        }
    }

    // Auto-hide top and bottom bars after 3 seconds of inactivity.
    LaunchedEffect(state.barsVisible, state.showMoreMenu, state.showDetailsCard, state.isSlideshowRunning) {
        if (state.barsVisible && !state.showMoreMenu && !state.showDetailsCard && !state.isSlideshowRunning) {
            delay(3_000L)
            onHideBars()
        }
    }

    // Slideshow timer advancing through images at the chosen interval.
    LaunchedEffect(state.isSlideshowRunning, state.slideshowConfig, state.currentIndex) {
        if (state.isSlideshowRunning) {
            delay(state.slideshowConfig.intervalSeconds * 1000L)
            onAdvanceSlideshow()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DesignTokens.Amoled.surface),
    ) {
        val loadedStatic = state.loadedImage as? LoadedImage.Static
        val loadedAnimated = state.loadedImage as? LoadedImage.Animated
        val sourceW = when {
            loadedStatic != null -> loadedStatic.bitmap.width.toFloat()
            loadedAnimated != null -> loadedAnimated.width.toFloat()
            else -> (state.currentImage?.width ?: 0).toFloat()
        }
        val sourceH = when {
            loadedStatic != null -> loadedStatic.bitmap.height.toFloat()
            loadedAnimated != null -> loadedAnimated.height.toFloat()
            else -> (state.currentImage?.height ?: 0).toFloat()
        }
        val rotatedQuarterTurn = (state.rotationDegrees % 180) != 0
        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()

        // Fitted box size before rotation, and compensation scale when rotated 90°/270°
        val baseFitScale = if (cw > 0f && ch > 0f && sourceW > 0f && sourceH > 0f) {
            minOf(cw / sourceW, ch / sourceH)
        } else {
            1f
        }
        val drawnW = if (sourceW > 0f && baseFitScale > 0f) sourceW * baseFitScale else cw
        val drawnH = if (sourceH > 0f && baseFitScale > 0f) sourceH * baseFitScale else ch
        val rotationFitMultiplier = if (rotatedQuarterTurn && drawnW > 0f && drawnH > 0f && cw > 0f && ch > 0f) {
            minOf(cw / drawnH, ch / drawnW)
        } else {
            1f
        }
        val visualBaseW = if (rotatedQuarterTurn) drawnH * rotationFitMultiplier else drawnW
        val visualBaseH = if (rotatedQuarterTurn) drawnW * rotationFitMultiplier else drawnH
        val fillShortEdgeZoom = if (visualBaseW > 0f && visualBaseH > 0f && cw > 0f && ch > 0f) {
            maxOf(cw / visualBaseW, ch / visualBaseH)
        } else {
            1f
        }
        val maxAllowedZoom = maxOf(8f, fillShortEdgeZoom * 2.5f).coerceAtMost(24f)
        val doubleTapTargetZoom = if (fillShortEdgeZoom > 2.2f) {
            fillShortEdgeZoom.coerceAtMost(maxAllowedZoom)
        } else {
            2.5f
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentZoom <= 1.02f && !state.isSlideshowRunning,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it },
        ) { pageIndex ->
            val isCurrent = pageIndex == state.currentIndex
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isCurrent, doubleTapTargetZoom) {
                        if (!isCurrent) return@pointerInput
                        detectTapGestures(
                            onDoubleTap = {
                                if (currentZoom > 1.05f) {
                                    currentZoom = 1f
                                    currentPan = Offset.Zero
                                } else {
                                    currentZoom = doubleTapTargetZoom
                                    currentPan = Offset.Zero
                                }
                            },
                            onTap = { onToggleBars() },
                        )
                    }
                    .pointerInput(isCurrent, maxAllowedZoom, visualBaseW, visualBaseH, containerSize) {
                        if (!isCurrent) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val shouldHandle = pressedCount >= 2 || currentZoom > 1.02f
                                if (shouldHandle) {
                                    val nextZoom = (currentZoom * zoomChange).coerceIn(1f, maxAllowedZoom)
                                    currentZoom = nextZoom
                                    currentPan = if (nextZoom <= 1.02f) {
                                        Offset.Zero
                                    } else {
                                        val effectiveW = if (visualBaseW > 0f) visualBaseW else containerSize.width.toFloat()
                                        val effectiveH = if (visualBaseH > 0f) visualBaseH else containerSize.height.toFloat()
                                        val maxX = ((effectiveW * nextZoom - containerSize.width) / 2f).coerceAtLeast(0f)
                                        val maxY = ((effectiveH * nextZoom - containerSize.height) / 2f).coerceAtLeast(0f)
                                        Offset(
                                            x = (currentPan.x + panChange.x).coerceIn(-maxX, maxX),
                                            y = (currentPan.y + panChange.y).coerceIn(-maxY, maxY),
                                        )
                                    }
                                    if (pressedCount >= 2 || panChange != Offset.Zero || zoomChange != 1f) {
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    !isCurrent -> CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    )
                    state.isDecoding -> CircularProgressIndicator()
                    state.decodeErrorRes != null -> {
                        ErrorPanel(
                            title = stringResource(state.decodeErrorRes),
                            message = state.currentImage?.displayName.orEmpty(),
                            actionLabel = stringResource(R.string.action_retry),
                            onActionClick = onRetry,
                            modifier = Modifier.padding(spacing.screenMargin),
                        )
                    }
                    state.loadedImage is LoadedImage.Animated -> {
                        val animated = state.loadedImage.drawable
                        AndroidView(
                            factory = { ctx ->
                                ImageView(ctx).apply {
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                }
                            },
                            update = { iv ->
                                iv.setImageDrawable(animated)
                                (animated as? AnimatedImageDrawable)?.start()
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val combinedScale = currentZoom * rotationFitMultiplier
                                    scaleX = combinedScale
                                    scaleY = combinedScale
                                    translationX = currentPan.x
                                    translationY = currentPan.y
                                    rotationZ = state.rotationDegrees.toFloat()
                                },
                        )
                    }
                    state.loadedImage is LoadedImage.Static -> {
                        Image(
                            bitmap = state.loadedImage.bitmap.asImageBitmap(),
                            contentDescription = state.currentImage?.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val combinedScale = currentZoom * rotationFitMultiplier
                                    scaleX = combinedScale
                                    scaleY = combinedScale
                                    translationX = currentPan.x
                                    translationY = currentPan.y
                                    rotationZ = state.rotationDegrees.toFloat()
                                },
                        )
                    }
                }
            }
        }

        // Top bar.
        AnimatedVisibility(
            visible = state.barsVisible && !state.isSlideshowRunning,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = spacing.xs, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                            text = state.currentImage?.displayName.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.viewer_share),
                            )
                        }
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.defaultMinSize(
                                minWidth = spacing.touchMin,
                                minHeight = spacing.touchMin,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.viewer_delete),
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { onMoreMenuChanged(true) },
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
                            DropdownMenu(
                                expanded = state.showMoreMenu,
                                onDismissRequest = { onMoreMenuChanged(false) },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.viewer_details)) },
                                    onClick = onToggleDetails,
                                )
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.viewer_save_rotation)) },
                                    onClick = onSaveRotationClick,
                                )
                            }
                        }
                    }
                }
            }
        }

        BackHandler(enabled = state.showDetailsCard && !state.isSlideshowRunning) {
            onToggleDetails()
        }

        // Image details card (no location or camera EXIF at standard level).
        val currentEntry = state.currentImage
        if (state.showDetailsCard && currentEntry != null && !state.isSlideshowRunning) {
            val formattedDate = remember(currentEntry.dateAddedMs) {
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(currentEntry.dateAddedMs))
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.screenMargin)
                    .padding(bottom = spacing.xxl + spacing.xl)
                    .fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(spacing.md),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Text(
                        text = stringResource(R.string.viewer_details),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.viewer_detail_name, currentEntry.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            R.string.viewer_detail_size,
                            Formatters.formatBytes(currentEntry.sizeBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            R.string.viewer_detail_dimensions,
                            currentEntry.width,
                            currentEntry.height,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.viewer_detail_date, formattedDate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Bottom bar.
        AnimatedVisibility(
            visible = state.barsVisible && !state.isSlideshowRunning,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = spacing.screenMargin, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onRotate,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Rounded.RotateRight, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(
                            text = stringResource(R.string.viewer_rotate),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = onOpenSlideshowSheet,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = Icons.Rounded.Slideshow, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(
                            text = stringResource(R.string.action_slideshow),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = onShare,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Icon(imageVector = Icons.Rounded.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(
                            text = stringResource(R.string.videos_action_share),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Floating Stop pill when slideshow is running.
        if (state.isSlideshowRunning) {
            Button(
                onClick = onStopSlideshow,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = spacing.lg)
                    .defaultMinSize(minHeight = spacing.touchMin),
            ) {
                Icon(imageVector = Icons.Rounded.Stop, contentDescription = null)
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(text = stringResource(R.string.viewer_stop_slideshow))
            }
        }
    }
}

@Composable
private fun SaveRotationConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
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
                    text = stringResource(R.string.viewer_save_rotation_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = stringResource(R.string.viewer_save_rotation_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                        onClick = onConfirm,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                    ) {
                        Text(text = stringResource(R.string.viewer_save))
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
