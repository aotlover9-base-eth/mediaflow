package com.mediaflow.app.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediaflow.app.R
import com.mediaflow.app.connections.cast.CastController
import com.mediaflow.app.connections.cast.CastSheet
import com.mediaflow.app.core.design.theme.LocalMediaFlowShapes
import com.mediaflow.app.core.design.theme.LocalMediaFlowSpacing
import com.mediaflow.app.core.design.tokens.DesignTokens
import com.mediaflow.app.data.files.ColorMatrixOverride
import com.mediaflow.app.feature.bookmarks.BookmarksSheet
import com.mediaflow.app.feature.chapters.ChaptersSheet
import com.mediaflow.app.feature.fileinfo.VideoInfoSheet
import com.mediaflow.app.feature.playersheet.PlayerSettingsSheet
import com.mediaflow.app.feature.queue.QueueSheet
import com.mediaflow.app.feature.sleeptimer.SleepTimerDialog
import com.mediaflow.app.feature.snackbars.ScreenshotSnackbar
import com.mediaflow.app.player.gestures.PlayerGestureCallbacks
import com.mediaflow.app.player.gestures.PlayerGestureConfig
import com.mediaflow.app.player.gestures.playerGestures
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * S10 Player route matching Stitch 10-player portrait, landscape, PiP, and locked designs.
 */
@Composable
fun PlayerRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenFileInfo: (String) -> Unit = {},
    onOpenBookmarks: (String) -> Unit = {},
    onOpenCast: () -> Unit = {},
    onSaveToNetwork: (String) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val componentActivity = activity as? ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.addExternalSubtitleUri(uri)
        }
    }

    val showMessage: (String) -> Unit = { msg ->
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlayerEffect.ShowMessage -> {
                    val text = if (effect.formatArg != null) {
                        context.getString(effect.messageRes, effect.formatArg)
                    } else {
                        context.getString(effect.messageRes)
                    }
                    showMessage(text)
                }

                is PlayerEffect.ApplyWindowBrightness -> {
                    activity?.window?.let { window ->
                        val lp = window.attributes
                        lp.screenBrightness = effect.brightness
                        window.attributes = lp
                    }
                }

                is PlayerEffect.ApplySessionOrientation -> {
                    activity?.requestedOrientation = when (effect.orientation) {
                        SessionOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        SessionOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        SessionOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                }

                PlayerEffect.RequestPipMode -> {
                    val act = activity ?: return@collect
                    val playback = viewModel.uiState.value.playback
                    viewModel.pipController.enterPip(
                        activity = act,
                        isPlaying = playback.isPlaying,
                        autoEnterEnabled = viewModel.uiState.value.settings.pipOnHome,
                        videoWidth = playback.width,
                        videoHeight = playback.height,
                    )
                }

                is PlayerEffect.OpenExternalUri -> {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        if (effect.mimeType.isNotBlank()) {
                            setDataAndType(effect.uri, effect.mimeType)
                        } else {
                            data = effect.uri
                        }
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(intent) }
                }

                is PlayerEffect.ShareUri -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = effect.mimeType
                        putExtra(Intent.EXTRA_STREAM, effect.uri)
                        putExtra(Intent.EXTRA_SUBJECT, effect.title)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, effect.title)
                    runCatching { context.startActivity(chooser) }
                }
            }
        }
    }

    // Keep Android 12+ PiP params updated for Home auto-enter and video aspect ratio.
    LaunchedEffect(
        uiState.playback.width,
        uiState.playback.height,
        uiState.playback.isPlaying,
        uiState.settings.pipOnHome,
    ) {
        activity?.let { act ->
            viewModel.pipController.updateParams(
                activity = act,
                isPlaying = uiState.playback.isPlaying,
                autoEnterEnabled = uiState.settings.pipOnHome,
                videoWidth = uiState.playback.width,
                videoHeight = uiState.playback.height,
            )
        }
    }

    // Apply initial autoRotate preference for this session and restore on leave.
    LaunchedEffect(uiState.settings.autoRotate, uiState.sessionOrientation) {
        if (uiState.sessionOrientation == SessionOrientation.AUTO) {
            activity?.requestedOrientation = if (uiState.settings.autoRotate) {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LOCKED
            }
        }
    }

    DisposableEffect(componentActivity) {
        val pipListener = Consumer<PictureInPictureModeChangedInfo> { info ->
            viewModel.setPipMode(info.isInPictureInPictureMode)
        }
        componentActivity?.addOnPictureInPictureModeChangedListener(pipListener)

        val pipReceiver = viewModel.pipController.registerActionReceiver(
            context = context,
            onPrevious = viewModel::previous,
            onTogglePlayPause = viewModel::togglePlayPause,
            onNext = viewModel::next,
        )

        onDispose {
            componentActivity?.removeOnPictureInPictureModeChangedListener(pipListener)
            viewModel.pipController.unregisterActionReceiver(context, pipReceiver)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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

    BackHandler(enabled = !uiState.isLocked) {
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
        onPreviousChapter = viewModel::previousChapter,
        onNextChapter = viewModel::nextChapter,
        onStepFrame = viewModel::stepFrame,
        onRetry = viewModel::retry,
        onReplay = viewModel::replay,
        onTryOtherEngine = viewModel::tryOtherEngine,
        onLock = viewModel::lockScreen,
        onUnlock = viewModel::unlockScreen,
        onCycleOrientation = viewModel::cycleOrientation,
        onRequestPip = viewModel::requestPip,
        onOpenCast = {
            viewModel.openCastSheet()
        },
        onCloseCastSheet = viewModel::closeCastSheet,
        onOpenFileInfo = {
            viewModel.openVideoInfoSheet()
        },
        onCloseVideoInfoSheet = viewModel::closeVideoInfoSheet,
        onColorMatrixOverrideChanged = viewModel::setColorMatrixOverride,
        onOpenBookmarks = {
            viewModel.openBookmarksSheet()
        },
        onCloseBookmarksSheet = viewModel::closeBookmarksSheet,
        onAddBookmark = { viewModel.addBookmarkAtCurrentPosition() },
        onScreenshot = viewModel::captureScreenshot,
        onToggleFavorite = viewModel::toggleFavorite,
        onShareMedia = viewModel::shareCurrentMedia,
        onSaveToNetwork = {
            uiState.playback.currentItem?.uri?.toString()?.let(onSaveToNetwork)
        },
        onMarkIntroStart = viewModel::markIntroStart,
        onMarkIntroEnd = viewModel::markIntroEnd,
        onMarkCreditsStart = viewModel::markCreditsStart,
        onClearMarkers = viewModel::clearSkipMarkers,
        onSkipIntro = viewModel::skipIntro,
        onSkipCredits = viewModel::skipCredits,
        onResetZoom = viewModel::resetZoom,
        onConfirmResume = viewModel::confirmResumeFromPrompt,
        onStartOver = viewModel::startOverFromPrompt,
        onReportProblem = viewModel::reportProblem,
        onCancelAutoPlay = viewModel::cancelAutoPlayCountdown,
        onOpenSheet = viewModel::openSettingsSheet,
        onCloseSheet = viewModel::closeSettingsSheet,
        onOpenQueueSheet = { viewModel.setQueueSheetVisible(true) },
        onCloseQueueSheet = { viewModel.setQueueSheetVisible(false) },
        onOpenChaptersSheet = { viewModel.setChaptersSheetVisible(true) },
        onCloseChaptersSheet = { viewModel.setChaptersSheetVisible(false) },
        onOpenSleepTimer = { viewModel.setSleepTimerDialogVisible(true) },
        onCloseSleepTimer = { viewModel.setSleepTimerDialogVisible(false) },
        onShowDisabledReason = { msg -> showMessage(msg) },
        onPickSubtitleFile = {
            subtitlePickerLauncher.launch(arrayOf("*/*"))
        },
        castController = viewModel.castController,
        viewModel = viewModel,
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
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onReplay: () -> Unit,
    onTryOtherEngine: () -> Unit,
    onLock: () -> Unit,
    onUnlock: () -> Unit,
    onCycleOrientation: () -> Unit,
    onRequestPip: () -> Unit,
    onOpenCast: () -> Unit,
    onCloseCastSheet: () -> Unit,
    onOpenFileInfo: () -> Unit,
    onCloseVideoInfoSheet: () -> Unit,
    onColorMatrixOverrideChanged: (ColorMatrixOverride) -> Unit,
    onOpenBookmarks: () -> Unit,
    onCloseBookmarksSheet: () -> Unit,
    onAddBookmark: () -> Unit,
    onScreenshot: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShareMedia: () -> Unit,
    onSaveToNetwork: () -> Unit,
    onMarkIntroStart: () -> Unit,
    onMarkIntroEnd: () -> Unit,
    onMarkCreditsStart: () -> Unit,
    onClearMarkers: () -> Unit,
    onSkipIntro: () -> Unit,
    onSkipCredits: () -> Unit,
    onResetZoom: () -> Unit,
    onConfirmResume: () -> Unit,
    onStartOver: () -> Unit,
    onReportProblem: () -> Unit,
    onCancelAutoPlay: () -> Unit,
    onOpenSheet: (PlayerSheetTab) -> Unit,
    onCloseSheet: () -> Unit,
    onOpenQueueSheet: () -> Unit,
    onCloseQueueSheet: () -> Unit,
    onOpenChaptersSheet: () -> Unit,
    onCloseChaptersSheet: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onCloseSleepTimer: () -> Unit,
    onShowDisabledReason: (String) -> Unit,
    onPickSubtitleFile: () -> Unit,
    castController: CastController,
    viewModel: PlayerViewModel,
    gestureCallbacks: PlayerGestureCallbacks,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val playback = uiState.playback
    val item = playback.currentItem
    val gestureScope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var activeSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }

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
        isLocked = uiState.isLocked,
    )

    val videoSurface: @Composable () -> Unit = {
        val aspect = uiState.aspectState
        val flipX = if (aspect.flipHorizontal) -1f else 1f
        val flipY = if (aspect.flipVertical) -1f else 1f
        // Engines with native rotation/flip/zoom/pan (e.g. libmpv) apply transforms in the video pipeline;
        // applying them again on the View layer would double-transform the frame.
        val applyViewTransform = !playback.capabilities.supportsRotationAndFlip
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    keepScreenOn = true
                    activeSurfaceView = this
                    holder.addCallback(
                        object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                activeSurfaceView = this@apply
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
                                if (activeSurfaceView === this@apply) {
                                    activeSurfaceView = null
                                }
                                onDetachSurface()
                            }
                        },
                    )
                }
            },
            update = { view ->
                view.keepScreenOn = playback.isPlaying
                activeSurfaceView = view
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (applyViewTransform) {
                        scaleX = uiState.zoom * flipX
                        scaleY = uiState.zoom * flipY
                        rotationZ = aspect.rotationDegrees.toFloat()
                        translationX = uiState.panOffset.x
                        translationY = uiState.panOffset.y
                    } else {
                        scaleX = 1f
                        scaleY = 1f
                        rotationZ = 0f
                        translationX = 0f
                        translationY = 0f
                    }
                }
                .playerGestures(
                    config = gestureConfig,
                    scope = gestureScope,
                    callbacks = gestureCallbacks,
                ),
        )
    }

    if (uiState.isPipMode) {
        PipLayout(
            isAudioOnly = uiState.isAudioOnly,
            videoContent = videoSurface,
            modifier = modifier,
        )
        return
    }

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
            videoSurface()

            PlayerOverlay(
                uiState = uiState,
                onResetZoom = onResetZoom,
                onSkipIntro = onSkipIntro,
                onSkipCredits = onSkipCredits,
                onUnlock = onUnlock,
                onConfirmResume = onConfirmResume,
                onStartOver = onStartOver,
                onRetry = onRetry,
                onTryOtherEngine = onTryOtherEngine,
                onOpenFileInfo = onOpenFileInfo,
                onReportProblem = onReportProblem,
                onCloseErrorOrEnded = onBack,
                onReplay = onReplay,
                onNext = onNext,
                onCancelAutoPlay = onCancelAutoPlay,
            )

            // Auto-hiding Player Chrome (Top Bar, Center Transport, Bottom Seek + Action Pills)
            AnimatedVisibility(
                visible = uiState.controlsVisible && !uiState.isLocked && playback.error == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.displayCutout.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
                        ),
                ) {
                    // Subtle transparent gradient scrims keep video visible while controls stay crisp.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.72f),
                                        Color.Black.copy(alpha = 0.28f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(if (isLandscape) 156.dp else 188.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.48f),
                                        Color.Black.copy(alpha = 0.84f),
                                    ),
                                ),
                            ),
                    )

                    val hasMarkers = uiState.skipMarkers.introStartMs != null ||
                        uiState.skipMarkers.introEndMs != null ||
                        uiState.skipMarkers.creditsStartMs != null

                    PlayerTopBar(
                        title = item?.title.orEmpty(),
                        subtitle = buildMetaSubtitle(
                            playback.width,
                            playback.height,
                            playback.frameRate,
                            playback.hdrType,
                        ),
                        sessionOrientation = uiState.sessionOrientation,
                        isFavorite = uiState.isFavorite,
                        isNetworkLink = uiState.isNetworkLink,
                        hasMarkers = hasMarkers,
                        supportsSnapshot = uiState.capabilities.supportsSnapshot,
                        onBack = onBack,
                        onCycleOrientation = onCycleOrientation,
                        onCast = onOpenCast,
                        onPip = onRequestPip,
                        onOpenInfo = onOpenFileInfo,
                        onOpenBookmarks = onOpenBookmarks,
                        onAddBookmark = onAddBookmark,
                        onOpenChapters = onOpenChaptersSheet,
                        onScreenshot = onScreenshot,
                        onOpenSleepTimer = onOpenSleepTimer,
                        onMarkIntroStart = onMarkIntroStart,
                        onMarkIntroEnd = onMarkIntroEnd,
                        onMarkCreditsStart = onMarkCreditsStart,
                        onClearMarkers = onClearMarkers,
                        onShare = onShareMedia,
                        onToggleFavorite = onToggleFavorite,
                        onSaveToNetwork = onSaveToNetwork,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(
                                WindowInsets.statusBars.union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            )
                            .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    )

                    // Center Transport Row (Previous/Next video, Skip, Play/Pause; Frame & Chapter step when paused)
                    CenterTransportRow(
                        isPlaying = playback.isPlaying,
                        isLiveStream = uiState.isLiveStream,
                        hasNext = playback.hasNext,
                        hasChapters = uiState.chapters.isNotEmpty(),
                        canStepFrames = !playback.isPlaying && uiState.capabilities.supportsFrameStep,
                        skipSeconds = uiState.settings.doubleTapSeconds,
                        isLandscape = isLandscape,
                        onPreviousChapter = onPreviousChapter,
                        onNextChapter = onNextChapter,
                        onPrevious = onPrevious,
                        onSkipBack = { onSkipBy(-uiState.settings.doubleTapSeconds) },
                        onStepFrame = onStepFrame,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipForward = { onSkipBy(uiState.settings.doubleTapSeconds) },
                        onNext = onNext,
                        onShowDisabledReason = onShowDisabledReason,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    // Bottom Seek Bar + Translucent Action Pills (no heavy opaque card over video)
                    val hasCustomPicture = uiState.pictureFilters != PictureFiltersState()
                    val hasCustomAspect = uiState.aspectState != AspectTransformState() || uiState.zoom > 1.01f
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        SeekBar(
                            positionMs = playback.positionMs,
                            durationMs = playback.durationMs,
                            isLiveStream = uiState.isLiveStream,
                            chapters = uiState.chapters,
                            activeChapterIndex = uiState.activeChapterIndex,
                            abLoop = uiState.abLoop,
                            onSeekTo = onSeekTo,
                            onScrubbingChanged = viewModel::onScrubbingChanged,
                        )

                        PlayerActionRow(
                            rate = playback.rate,
                            hasCustomPicture = hasCustomPicture,
                            hasCustomAspect = hasCustomAspect,
                            hasChapters = uiState.chapters.isNotEmpty(),
                            sleepTimer = uiState.sleepTimer,
                            supportsSnapshot = uiState.capabilities.supportsSnapshot,
                            onLock = onLock,
                            onOpenSheet = onOpenSheet,
                            onOpenQueue = onOpenQueueSheet,
                            onOpenChapters = onOpenChaptersSheet,
                            onScreenshot = onScreenshot,
                            onOpenSleepTimer = onOpenSleepTimer,
                            onShowDisabledReason = onShowDisabledReason,
                        )
                    }
                }
            }

            // S20 Screenshot Snackbar
            ScreenshotSnackbar(
                state = uiState.screenshotSnackbar,
                onOpen = viewModel::openScreenshot,
                onShare = viewModel::shareScreenshot,
                onRetry = viewModel::captureScreenshot,
                onDismiss = viewModel::dismissScreenshotSnackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = spacing.md,
                        end = spacing.md,
                        top = spacing.md,
                        bottom = if (uiState.controlsVisible && !uiState.isLocked) {
                            if (isLandscape) 128.dp else 148.dp
                        } else {
                            spacing.md
                        },
                    ),
            )
        }

        // S11 Player Settings Sheet
        uiState.activeSheetTab?.let { tab ->
            PlayerSettingsSheet(
                activeTab = tab,
                uiState = uiState,
                onSelectTab = onOpenSheet,
                onDismiss = onCloseSheet,
                onSelectPicturePreset = viewModel::selectPicturePreset,
                onUpdateFilter = viewModel::updatePictureFilter,
                onResetAllPicture = viewModel::resetAllPictureFilters,
                onSavePictureAsDefault = viewModel::savePictureSettingsAsDefault,
                onSelectToneMapping = viewModel::setToneMapping,
                onSetHdrOutput = viewModel::setHdrOutput,
                onSetColorRange = viewModel::setColorRange,
                onSelectUpscaling = viewModel::setUpscalingMode,
                onSetSharpenStrength = viewModel::setSharpenStrength,
                onSetMotionSmoothing = viewModel::setMotionSmoothing,
                onSelectAspectMode = viewModel::selectAspectMode,
                onSetCustomAspect = viewModel::setCustomAspectRatio,
                onSelectCropMode = viewModel::setCropMode,
                onToggleCrop = viewModel::toggleCrop,
                onSetZoom = viewModel::setZoom,
                onRotate = viewModel::rotateVideo,
                onFlipHorizontal = viewModel::toggleFlipHorizontal,
                onFlipVertical = viewModel::toggleFlipVertical,
                onResetAspectTransforms = viewModel::resetAspectTransforms,
                onSelectAudioTrack = viewModel::selectAudioTrack,
                onSetVolumeBoost = viewModel::setVolumeBoostPercent,
                onSetKeepBoost = viewModel::setKeepVolumeBoost,
                onSetLoudnessNorm = viewModel::setLoudnessNormalization,
                onAdjustAudioDelay = viewModel::adjustAudioDelay,
                onResetAudioDelay = viewModel::resetAudioDelay,
                onSelectSubtitleTrack = viewModel::selectSubtitleTrack,
                onPickSubtitleFile = onPickSubtitleFile,
                onSetForcedSubs = viewModel::setForcedSubtitles,
                onAdjustSubtitleDelay = viewModel::adjustSubtitleDelay,
                onResetSubtitleDelay = viewModel::resetSubtitleDelay,
                onSetSubtitleEncoding = viewModel::setSubtitleEncoding,
                onUpdateSubtitleStyle = viewModel::updateSubtitleStyle,
                onResetSubtitleStyle = viewModel::resetSubtitleStyle,
                onSetSpeed = viewModel::setSpeed,
                onSetAbA = viewModel::setAbPointA,
                onSetAbB = viewModel::setAbPointB,
                onToggleAbLoop = viewModel::toggleAbLoop,
                onClearAbLoop = viewModel::clearAbLoop,
                onStepFrame = viewModel::stepFrame,
                onOpenSleepTimer = {
                    onCloseSheet()
                    onOpenSleepTimer()
                },
                onSetDoubleTapSeconds = viewModel::setDoubleTapSeconds,
                onSwitchEngine = viewModel::switchEngine,
                onShowDisabledReason = viewModel::showDisabledReason,
            )
        }

        // S12 Queue Sheet
        if (uiState.queueSheetVisible) {
            QueueSheet(
                queue = uiState.queue,
                shuffleEnabled = uiState.shuffleEnabled,
                libraryVideos = uiState.libraryVideos,
                onJumpToIndex = viewModel::jumpToQueueIndex,
                onMoveItem = viewModel::moveQueueItem,
                onRemoveItem = viewModel::removeQueueItem,
                onAddVideo = viewModel::addVideoToQueue,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onClearQueue = viewModel::clearQueue,
                onDismiss = onCloseQueueSheet,
            )
        }

        // S13 Chapters Sheet
        if (uiState.chaptersSheetVisible) {
            ChaptersSheet(
                chapters = uiState.chapters,
                activeChapterIndex = uiState.activeChapterIndex,
                onSelectChapter = viewModel::jumpToChapter,
                onAddBookmarkInstead = onAddBookmark,
                onDismiss = onCloseChaptersSheet,
            )
        }

        // S19 Sleep Timer Dialog
        if (uiState.sleepTimerDialogVisible) {
            SleepTimerDialog(
                state = uiState.sleepTimer,
                onSelectPresetMinutes = { minutes ->
                    viewModel.startSleepTimerMinutes(minutes, presetMinutes = minutes)
                },
                onSelectEndOfVideo = viewModel::startSleepTimerEndOfVideo,
                onSetCustomMinutes = { minutes ->
                    viewModel.startSleepTimerMinutes(minutes, presetMinutes = null)
                },
                onToggleFadeOut = viewModel::setSleepTimerFadeOut,
                onCancelTimer = viewModel::cancelSleepTimer,
                onDismiss = onCloseSleepTimer,
            )
        }

        // Cast Sheet (DLNA/UPnP)
        if (uiState.castSheetVisible) {
            CastSheet(
                castController = castController,
                currentItem = item,
                onDismiss = onCloseCastSheet,
            )
        }

        // S14 Bookmarks Sheet
        if (uiState.bookmarksSheetVisible && item != null) {
            BookmarksSheet(
                mediaId = item.mediaId,
                currentPositionMs = playback.positionMs,
                onJumpToPosition = onSeekTo,
                onDismiss = onCloseBookmarksSheet,
                captureThumbnail = { captureSurfaceBitmap(activeSurfaceView) },
            )
        }

        // S15 Video Info Sheet
        if (uiState.videoInfoSheetVisible && item != null) {
            VideoInfoSheet(
                mediaId = item.mediaId,
                onDismiss = onCloseVideoInfoSheet,
                onShowMessage = onShowDisabledReason,
                fallbackUri = item.uri.toString(),
                fallbackTitle = item.title,
                fallbackMime = item.mimeType,
                liveAudioTracks = uiState.audioTracks.map { track ->
                    listOf(track.label, track.language, track.codec)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                },
                liveSubtitleTracks = uiState.subtitleTracks.map { track ->
                    listOf(track.label, track.language, track.format)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                },
                liveChapterCount = uiState.chapters.size.takeIf { it > 0 },
                onColorMatrixOverrideChanged = onColorMatrixOverrideChanged,
                onDeleted = {
                    onCloseVideoInfoSheet()
                    onBack()
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CenterTransportRow(
    isPlaying: Boolean,
    isLiveStream: Boolean,
    hasNext: Boolean,
    hasChapters: Boolean,
    canStepFrames: Boolean,
    skipSeconds: Int,
    isLandscape: Boolean,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onPrevious: () -> Unit,
    onSkipBack: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipForward: () -> Unit,
    onNext: () -> Unit,
    onShowDisabledReason: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalMediaFlowSpacing.current
    val noNextMsg = stringResource(R.string.player_no_next)
    val playSize = if (isLandscape) spacing.xxl + spacing.sm else spacing.xxl + spacing.xs

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (isLandscape) spacing.lg else spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundControlButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.player_previous),
                onClick = onPrevious,
            )
            if (!isLiveStream) {
                RoundControlButton(
                    icon = Icons.Rounded.Replay10,
                    contentDescription = stringResource(R.string.player_skip_back, skipSeconds),
                    onClick = onSkipBack,
                )
            }
            Surface(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.44f),
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier.size(playSize),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (isPlaying) R.string.player_pause else R.string.player_play,
                        ),
                        modifier = Modifier.size(spacing.xl),
                    )
                }
            }
            if (!isLiveStream) {
                RoundControlButton(
                    icon = Icons.Rounded.Forward10,
                    contentDescription = stringResource(R.string.player_skip_forward, skipSeconds),
                    onClick = onSkipForward,
                )
            }
            RoundControlButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = if (hasNext) {
                    stringResource(R.string.player_next)
                } else {
                    noNextMsg
                },
                enabled = hasNext,
                onDisabledClick = { onShowDisabledReason(noNextMsg) },
                onClick = onNext,
            )
        }

        val showFrameStep = !isPlaying && !isLiveStream
        val showChapterStep = hasChapters && !isPlaying && !isLiveStream && !isLandscape
        if (showFrameStep || showChapterStep) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                if (showChapterStep) {
                    CompactStepPill(
                        icon = Icons.Rounded.FastRewind,
                        label = stringResource(R.string.player_prev_chapter_short),
                        contentDescription = stringResource(R.string.player_prev_chapter),
                        onClick = onPreviousChapter,
                    )
                }
                if (showFrameStep) {
                    HoldableFrameStepButton(
                        icon = Icons.Rounded.ChevronLeft,
                        label = stringResource(R.string.player_frame_step_back_short),
                        contentDescription = stringResource(R.string.player_prev_frame),
                        enabled = canStepFrames,
                        leadingIcon = true,
                        onStep = { onStepFrame(false) },
                    )
                    HoldableFrameStepButton(
                        icon = Icons.Rounded.ChevronRight,
                        label = stringResource(R.string.player_frame_step_forward_short),
                        contentDescription = stringResource(R.string.player_next_frame),
                        enabled = canStepFrames,
                        leadingIcon = false,
                        onStep = { onStepFrame(true) },
                    )
                }
                if (showChapterStep) {
                    CompactStepPill(
                        icon = Icons.Rounded.FastForward,
                        label = stringResource(R.string.player_next_chapter_short),
                        contentDescription = stringResource(R.string.player_next_chapter),
                        onClick = onNextChapter,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactStepPill(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    Surface(
        onClick = onClick,
        shape = shapes.pill,
        color = Color.Black.copy(alpha = 0.52f),
        contentColor = Color.White,
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.22f)),
        modifier = Modifier.defaultMinSize(minHeight = spacing.touchMin),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(spacing.md),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
            )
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
            containerColor = Color.Transparent,
            contentColor = Color.White.copy(alpha = if (enabled) 0.96f else 0.42f),
        ),
        modifier = Modifier
            .defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin)
            .clip(CircleShape),
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

@Composable
private fun HoldableFrameStepButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    enabled: Boolean,
    leadingIcon: Boolean,
    onStep: () -> Unit,
) {
    val spacing = LocalMediaFlowSpacing.current
    val shapes = LocalMediaFlowShapes.current
    val scope = rememberCoroutineScope()
    val currentOnStep by rememberUpdatedState(onStep)

    Surface(
        shape = shapes.pill,
        color = Color.Black.copy(alpha = if (enabled) 0.52f else 0.28f),
        contentColor = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = if (enabled) 0.22f else 0.1f)),
        modifier = Modifier
            .defaultMinSize(minWidth = spacing.touchMin, minHeight = spacing.touchMin)
            .clip(shapes.pill)
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = {
                        var didAutoRepeat = false
                        val repeatJob = if (enabled) {
                            scope.launch {
                                delay(500L)
                                didAutoRepeat = true
                                while (true) {
                                    currentOnStep()
                                    delay(250L)
                                }
                            }
                        } else {
                            null
                        }
                        val released = tryAwaitRelease()
                        repeatJob?.cancel()
                        if (released && !didAutoRepeat) {
                            currentOnStep()
                        }
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (leadingIcon) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(spacing.md),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
            )
            if (!leadingIcon) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(spacing.md),
                )
            }
        }
    }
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

private suspend fun captureSurfaceBitmap(surfaceView: SurfaceView?): Bitmap? {
    if (surfaceView == null ||
        surfaceView.width <= 0 ||
        surfaceView.height <= 0 ||
        !surfaceView.holder.surface.isValid
    ) {
        return null
    }
    val thumbW = surfaceView.width.coerceAtMost(320)
    val thumbH = ((surfaceView.height.toFloat() / surfaceView.width.toFloat()) * thumbW)
        .toInt()
        .coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { cont ->
        runCatching {
            PixelCopy.request(
                surfaceView,
                bitmap,
                { copyResult ->
                    if (!cont.isActive) {
                        bitmap.recycle()
                    } else if (copyResult == PixelCopy.SUCCESS) {
                        cont.resume(bitmap)
                    } else {
                        bitmap.recycle()
                        cont.resume(null)
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }.onFailure {
            bitmap.recycle()
            if (cont.isActive) cont.resume(null)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
