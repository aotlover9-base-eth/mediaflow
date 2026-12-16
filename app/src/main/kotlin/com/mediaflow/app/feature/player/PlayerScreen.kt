package com.mediaflow.app.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.core.common.Formatters
import com.mediaflow.app.core.design.components.ErrorPanel
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.tokens.DesignTokens
import com.mediaflow.app.player.gestures.GestureOverlayState
import com.mediaflow.app.player.gestures.PlayerGestureCallbacks
import com.mediaflow.app.player.gestures.PlayerGestureConfig
import com.mediaflow.app.player.gestures.playerGestures
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * S10 Player route matching Stitch 10-player portrait & landscape designs.
 * Hosts SurfaceView, touch gestures, auto-hiding controls, speed sheet, and error/ended states.
 */
@Composable
fun PlayerRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { msg ->
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlayerEffect.ShowMessage -> showMessage(context.getString(effect.messageRes))
                is PlayerEffect.ApplyWindowBrightness -> {
                    activity?.window?.let { window ->
                        val lp = window.attributes
                        lp.screenBrightness = effect.brightness
                        window.attributes = lp
                    }
                }
            }
        }
    }

    // Hide system bars while inside S10 and restore brightness + system bars on exit.
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
            viewModel.onLeavingPlayerScreen()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        viewModel.onLeavingPlayerScreen()
        onBack()
    }

    PlayerScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBack = {
            viewModel.onLeavingPlayerScreen()
            onBack()
        },
        onAttachSurface = viewModel::attachSurface,
        onDetachSurface = viewModel::detachSurface,
        onSurfaceSizeChanged = viewModel::updateSurfaceSize,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeekTo = viewModel::seekTo,
        onSkipBy = viewModel::skipBy,
        onNext = viewModel::next,
        onPrevious = viewModel::previous,
        onRetry = viewModel::retry,
        onReplay = viewModel::replay,
        onSetSpeed = viewModel::setSpeed,
        onShowSpeedSheet = viewModel::showSpeedSheet,
        onResetZoom = viewModel::resetZoom,
        onShowDeferred = { resId -> viewModel.showDeferredFeatureMessage(resId) },
        onShowDisabledReason = { msg -> showMessage(msg) },
        gestureCallbacks = remember(viewModel) {
            object : PlayerGestureCallbacks {
                override fun currentPositionMs() = viewModel.uiState.value.playback.positionMs
                override fun durationMs() = viewModel.uiState.value.playback.durationMs
                override fun currentBrightness() = viewModel.currentBrightness()
                override fun currentVolumePercent() = viewModel.currentVolumePercent()
                override fun currentZoom() = viewModel.uiState.value.zoom
                override fun onSingleTap() = viewModel.onSingleTap()
                override fun onDoubleTapSkip(deltaSeconds: Int) = viewModel.onDoubleTapSkip(deltaSeconds)
                override fun onBrightnessDrag(brightness: Float) = viewModel.onBrightnessDrag(brightness)
                override fun onVolumeDrag(volumePercent: Int) = viewModel.onVolumeDrag(volumePercent)
                override fun onSeekPreview(targetMs: Long, deltaMs: Long) = viewModel.onSeekPreview(targetMs, deltaMs)
                override fun onSeekCommit(targetMs: Long) = viewModel.onSeekCommit(targetMs)
                override fun onSeekCancel() = viewModel.onSeekCancel()
                override fun onLongPressStart(speed: Float) = viewModel.onLongPressStart(speed)
                override fun onLongPressEnd() = viewModel.onLongPressEnd()
                override fun onZoomPan(zoom: Float, panDelta: Offset) = viewModel.onZoomPan(zoom, panDelta)
                override fun onGestureEnd() = viewModel.onGestureEnd()
            }
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    uiState: PlayerUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onAttachSurface: (SurfaceView) -> Unit,
    onDetachSurface: () -> Unit,
    onSurfaceSizeChanged: (Int, Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipBy: (Int) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onRetry: () -> Unit,
    onReplay: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onShowSpeedSheet: (Boolean) -> Unit,
    onResetZoom: () -> Unit,
    onShowDeferred: (Int) -> Unit,
    onShowDisabledReason: (String) -> Unit,
    gestureCallbacks: PlayerGestureCallbacks,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val playback = uiState.playback
    val item = playback.currentItem
    val gestureScope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val gestureConfig = PlayerGestureConfig(
        brightnessEnabled = uiState.settings.gestureBrightness,
        volumeEnabled = uiState.settings.gestureVolume,
        seekEnabled = uiState.settings.gestureSeek,
        doubleTapEnabled = uiState.settings.gestureDoubleTap,
        zoomEnabled = uiState.settings.gestureZoom,
        longPressEnabled = uiState.settings.gestureLongPress,
        sensitivity = uiState.settings.gestureSensitivity,
        doubleTapSeconds = uiState.settings.doubleTapSeconds,
        longPressSpeed = uiState.settings.longPressSpeed,
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = DesignTokens.Amoled.surface,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DesignTokens.Amoled.surface),
        ) {
            // Pure black stage + SurfaceView scaled/panned for pinch zoom
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        keepScreenOn = true
                        holder.addCallback(
                            object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    onAttachSurface(this@apply)
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    width: Int,
                                    height: Int,
                                ) {
                                    onSurfaceSizeChanged(width, height)
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    onDetachSurface()
                                }
                            },
                        )
                    }
                },
                update = { view ->
                    view.keepScreenOn = playback.isPlaying
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = uiState.zoom
                        scaleY = uiState.zoom
                        translationX = uiState.panOffset.x
                        translationY = uiState.panOffset.y
                    }
                    .playerGestures(
                        config = gestureConfig,
                        scope = gestureScope,
                        callbacks = gestureCallbacks,
                    ),
            )

            // Gesture Overlays (brightness, volume, seek, double-tap, 2x long press)
            GestureOverlays(
                overlay = uiState.gestureOverlay,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spacing.md),
            )

            // Reset zoom pill when zoomed
            if (uiState.zoom > 1.05f) {
                FilledTonalButton(
                    onClick = onResetZoom,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = spacing.xl)
                        .defaultMinSize(minHeight = spacing.touchMin),
                ) {
                    Text(
                        text = stringResource(R.string.player_reset_zoom),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            // Buffering / Loading Spinner
            if (playback.isLoading || playback.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Error panel
            val err = playback.error
            if (err != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(spacing.screenMargin),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        ErrorPanel(
                            title = stringResource(R.string.player_error_title, item?.title.orEmpty()),
                            message = stringResource(err.messageRes),
                            actionLabel = stringResource(R.string.action_retry),
                            onActionClick = onRetry,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onBack) {
                                Text(
                                    text = stringResource(R.string.action_close),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            // Ended overlay
            if (playback.isEnded && err == null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(spacing.lg),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Text(
                            text = stringResource(R.string.player_ended_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            Button(
                                onClick = onReplay,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Icon(imageVector = Icons.Rounded.Replay, contentDescription = null)
                                Spacer(modifier = Modifier.width(spacing.xs))
                                Text(text = stringResource(R.string.player_replay))
                            }
                            if (playback.hasNext) {
                                FilledTonalButton(
                                    onClick = onNext,
                                    shape = CircleShape,
                                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                                ) {
                                    Text(text = stringResource(R.string.player_next))
                                }
                            }
                            TextButton(
                                onClick = onBack,
                                modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                            ) {
                                Text(text = stringResource(R.string.action_close))
                            }
                        }
                    }
                }
            }

            // Auto-hiding Player Chrome (Top Bar, Center Transport, Bottom Seek + Action Pills)
            AnimatedVisibility(
                visible = uiState.controlsVisible && err == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top Bar
                    PlayerTopBar(
                        title = item?.title.orEmpty(),
                        subtitle = buildMetaSubtitle(playback.width, playback.height, playback.frameRate, playback.hdrType),
                        onBack = onBack,
                        onCast = { onShowDeferred(R.string.coming_soon_m6) },
                        onPip = { onShowDeferred(R.string.coming_soon_m3) },
                        onMore = { onShowDeferred(R.string.coming_soon_m2) },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = spacing.sm, vertical = spacing.sm),
                    )

                    // Center Transport Controls
                    val noNextMsg = stringResource(R.string.player_no_next)
                    val skipSec = uiState.settings.doubleTapSeconds
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) spacing.md else spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundControlButton(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.player_previous),
                            onClick = onPrevious,
                        )
                        RoundControlButton(
                            icon = Icons.Rounded.Replay10,
                            contentDescription = stringResource(R.string.player_skip_back, skipSec),
                            onClick = { onSkipBy(-skipSec) },
                        )
                        IconButton(
                            onClick = onTogglePlayPause,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape),
                        ) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (playback.isPlaying) R.string.player_pause else R.string.player_play,
                                ),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        RoundControlButton(
                            icon = Icons.Rounded.Forward10,
                            contentDescription = stringResource(R.string.player_skip_forward, skipSec),
                            onClick = { onSkipBy(skipSec) },
                        )
                        RoundControlButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = if (playback.hasNext) {
                                stringResource(R.string.player_next)
                            } else {
                                noNextMsg
                            },
                            enabled = playback.hasNext,
                            onDisabledClick = { onShowDisabledReason(noNextMsg) },
                            onClick = onNext,
                        )
                    }

                    // Bottom Seek Bar + Action Row
                    PlayerBottomBar(
                        positionMs = playback.positionMs,
                        durationMs = playback.durationMs,
                        rate = playback.rate,
                        onSeekTo = onSeekTo,
                        onSpeedClick = { onShowSpeedSheet(true) },
                        onDeferredClick = onShowDeferred,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = spacing.sm, vertical = spacing.sm),
                    )
                }
            }
        }

        if (uiState.speedSheetVisible) {
            ModalBottomSheet(
                onDismissRequest = { onShowSpeedSheet(false) },
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                SpeedPickerContent(
                    currentRate = playback.rate,
                    onSelectRate = onSetSpeed,
                    onClose = { onShowSpeedSheet(false) },
                )
            }
        }
    }
}

@Composable
private fun PlayerTopBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onCast: () -> Unit,
    onPip: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                IconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCast,
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cast,
                        contentDescription = stringResource(R.string.player_cast),
                    )
                }
                IconButton(
                    onClick = onPip,
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = stringResource(R.string.player_pip),
                    )
                }
                IconButton(
                    onClick = onMore,
                    modifier = Modifier.defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin),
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

@Composable
private fun RoundControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    onDisabledClick: (() -> Unit)? = null,
) {
    val spacing = LocalMediaFlowSpacing.current
    IconButton(
        onClick = { if (enabled) onClick() else onDisabledClick?.invoke() },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(
                alpha = if (enabled) 0.90f else 0.45f,
            ),
            contentColor = MaterialTheme.colorScheme.onSurface.copy(
                alpha = if (enabled) 1f else 0.45f,
            ),
        ),
        modifier = Modifier
            .defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin)
            .clip(CircleShape),
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

@Composable
private fun PlayerBottomBar(
    positionMs: Long,
    durationMs: Long,
    rate: Float,
    onSeekTo: (Long) -> Unit,
    onSpeedClick: () -> Unit,
    onDeferredClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val duration = durationMs.coerceAtLeast(0L)
    val currentFraction = if (duration > 0L) {
        (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val shownFraction = if (isScrubbing) scrubFraction else currentFraction
    val shownPosMs = if (isScrubbing && duration > 0L) (scrubFraction * duration).toLong() else positionMs
    val shownRemainingMs = if (duration > 0L) (duration - shownPosMs).coerceAtLeast(0L) else -1L

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
    ) {
        Column(
            modifier = Modifier.padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Slider(
                value = shownFraction,
                onValueChange = { value ->
                    isScrubbing = true
                    scrubFraction = value
                },
                onValueChangeFinished = {
                    if (duration > 0L) {
                        onSeekTo((scrubFraction * duration).toLong())
                    }
                    isScrubbing = false
                },
                enabled = duration > 0L,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
            )

            // Time labels always read left to right: elapsed on left, remaining on right.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = Formatters.formatDuration(shownPosMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Formatters.formatRemaining(shownRemainingMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                ActionPill(
                    icon = Icons.Rounded.Lock,
                    label = stringResource(R.string.player_lock),
                    onClick = { onDeferredClick(R.string.coming_soon_m3) },
                )
                ActionPill(
                    icon = Icons.Rounded.AspectRatio,
                    label = stringResource(R.string.player_aspect),
                    onClick = { onDeferredClick(R.string.coming_soon_m2) },
                )
                ActionPill(
                    icon = Icons.Rounded.Subtitles,
                    label = stringResource(R.string.player_subs),
                    onClick = { onDeferredClick(R.string.coming_soon_m3) },
                )
                ActionPill(
                    icon = Icons.Rounded.Audiotrack,
                    label = stringResource(R.string.player_audio),
                    onClick = { onDeferredClick(R.string.coming_soon_m3) },
                )
                ActionPill(
                    icon = Icons.Rounded.Speed,
                    label = formatSpeedLabel(rate),
                    highlighted = rate != 1.0f,
                    onClick = onSpeedClick,
                )
                ActionPill(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = stringResource(R.string.player_queue),
                    onClick = { onDeferredClick(R.string.coming_soon_m3) },
                )
                ActionPill(
                    icon = Icons.Rounded.Tune,
                    label = stringResource(R.string.player_picture),
                    highlighted = true,
                    onClick = { onDeferredClick(R.string.coming_soon_m2) },
                )
            }
        }
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    val spacing = LocalMediaFlowSpacing.current
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            contentColor = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        ),
        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(spacing.xs))
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun GestureOverlays(
    overlay: GestureOverlayState,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    Box(modifier = modifier) {
        overlay.brightnessPercent?.let { pct ->
            VerticalGestureMeter(
                icon = Icons.Rounded.Brightness6,
                percent = pct,
                maxPercent = 100,
                label = "$pct%",
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }

        overlay.volumePercent?.let { pct ->
            val label = if (overlay.volumeMayDistort) {
                stringResource(R.string.player_volume_may_distort, pct)
            } else {
                "$pct%"
            }
            VerticalGestureMeter(
                icon = Icons.Rounded.VolumeUp,
                percent = pct,
                maxPercent = 200,
                label = label,
                accent = if (overlay.volumeMayDistort) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            overlay.longPressSpeed?.let { speed ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(
                        text = formatSpeedLabel(speed),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }

            overlay.doubleTapTotalSeconds?.let { sec ->
                val text = if (sec >= 0) "+${sec}s" else "${sec}s"
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.95f),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }

            overlay.seekTargetMs?.let { target ->
                val deltaSec = ((overlay.seekDeltaMs ?: 0L) / 1000L).toInt()
                val sign = if (deltaSec >= 0) "+" else ""
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.95f),
                ) {
                    Text(
                        text = "${Formatters.formatDuration(target)} (${sign}${deltaSec}s)",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalGestureMeter(
    icon: ImageVector,
    percent: Int,
    maxPercent: Int,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val fillFraction = (percent.toFloat() / maxPercent.toFloat()).coerceIn(0f, 1f)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
    ) {
        Column(
            modifier = Modifier.padding(spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Box(
                modifier = Modifier
                    .width(8.dp)
                    .height(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fillFraction)
                        .clip(CircleShape)
                        .background(accent),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedPickerContent(
    currentRate: Float,
    onSelectRate: (Float) -> Unit,
    onClose: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val presets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg)
            .padding(bottom = spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.player_speed),
                style = MaterialTheme.typography.headlineSmall,
            )
            TextButton(onClick = { onSelectRate(1.0f) }) {
                Text(text = stringResource(R.string.action_reset))
            }
        }

        Text(
            text = String.format(Locale.US, "%.2fx", currentRate),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )

        Slider(
            value = currentRate,
            onValueChange = onSelectRate,
            valueRange = 0.25f..4.0f,
            steps = 74,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = kotlin.math.abs(currentRate - preset) < 0.01f,
                    onClick = { onSelectRate(preset) },
                    label = { Text(text = formatSpeedLabel(preset)) },
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
                )
            }
        }

        Button(
            onClick = onClose,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchMin),
        ) {
            Text(text = stringResource(R.string.action_close))
        }
    }
}

private fun formatSpeedLabel(rate: Float): String {
    val formatted = if (rate % 1f == 0f) {
        "${rate.toInt()}.0"
    } else {
        String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.')
    }
    return "${formatted}x"
}

private fun buildMetaSubtitle(width: Int, height: Int, fps: Float, hdr: String): String {
    val parts = mutableListOf<String>()
    if (width >= 3840 || height >= 2160) {
        parts += "4K"
    } else if (height > 0) {
        parts += "${height}p"
    }
    if (hdr.isNotBlank()) parts += hdr
    if (fps > 0f) parts += "${fps.toInt()} fps"
    return parts.joinToString(", ")
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
