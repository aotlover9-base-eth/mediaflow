package com.mediaflow.app.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mediaflow.app.BuildConfig
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.data.network.LinkRepository
import com.mediaflow.app.data.network.LinkValidationResult
import com.mediaflow.app.data.network.LinkValidator
import com.mediaflow.app.data.prefs.AppSettings
import com.mediaflow.app.data.prefs.PlayerStyle
import com.mediaflow.app.feature.about.AboutScreen
import com.mediaflow.app.feature.about.LicensesScreen
import com.mediaflow.app.feature.folders.FoldersRoute
import com.mediaflow.app.feature.history.HistoryRoute
import com.mediaflow.app.feature.home.HomeRoute
import com.mediaflow.app.feature.images.ImagesRoute
import com.mediaflow.app.feature.imageviewer.ImageViewerRoute
import com.mediaflow.app.feature.lock.LockRoute
import com.mediaflow.app.feature.network.AddLinkSheet
import com.mediaflow.app.feature.network.LinkFormState
import com.mediaflow.app.feature.network.NetworkRoute
import com.mediaflow.app.feature.onboarding.OnboardingRoute
import com.mediaflow.app.feature.player.MiniPlayerBar
import com.mediaflow.app.feature.player.PlayerRoute
import com.mediaflow.app.feature.playlists.PlaylistDetailRoute
import com.mediaflow.app.feature.playlists.PlaylistsRoute
import com.mediaflow.app.feature.security.AppLockSetupRoute
import com.mediaflow.app.feature.settings.SettingsRoute
import com.mediaflow.app.feature.update.UpdateRoute
import com.mediaflow.app.feature.videos.VideoFilter
import com.mediaflow.app.feature.videos.VideosRoute
import com.mediaflow.app.feature.whatsnew.WhatsNewScreen
import com.mediaflow.app.player.controller.PlaybackController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * Root navigation host managing S01 Lock overlay, S02 Onboarding gate, S25 What's new gate,
 * the five-tab shell, persistent mini-player bar, S10 Player, S08 ImageViewer, and S16-S26 screens.
 */
@Composable
fun MediaFlowNavHost(
    playbackController: PlaybackController,
    settings: AppSettings,
    linkRepository: LinkRepository,
    isLocked: Boolean,
    onUnlocked: () -> Unit,
    onMarkWhatsNewSeen: () -> Unit,
    modifier: Modifier = Modifier,
    externalCommands: Flow<ExternalNavCommand> = emptyFlow(),
    onCurrentRouteChanged: (String?) -> Unit = {},
    loadThumbnail: (suspend (String, String) -> Bitmap?)? = null,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val showWhatsNew = settings.onboardingDone && settings.lastSeenVersion != BuildConfig.VERSION_NAME

    Box(modifier = modifier.fillMaxSize()) {
        when {
            !settings.onboardingDone -> {
                LaunchedEffect(Unit) { onCurrentRouteChanged("onboarding") }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    OnboardingRoute(
                        onFinished = {},
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                            .navigationBarsPadding(),
                    )
                }
            }

            showWhatsNew -> {
                LaunchedEffect(Unit) { onCurrentRouteChanged("whatsnew") }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    WhatsNewScreen(
                        onDismiss = onMarkWhatsNewSeen,
                        versionName = BuildConfig.VERSION_NAME,
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                            .navigationBarsPadding(),
                    )
                }
            }

            else -> {
                MainShellNavHost(
                    playbackController = playbackController,
                    settings = settings,
                    linkRepository = linkRepository,
                    externalCommands = externalCommands,
                    onCurrentRouteChanged = onCurrentRouteChanged,
                    loadThumbnail = loadThumbnail,
                )
            }
        }

        if (isLocked) {
            BackHandler(enabled = true) {
                activity?.moveTaskToBack(true)
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                LockRoute(
                    onUnlocked = onUnlocked,
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                        .navigationBarsPadding(),
                )
            }
        }
    }
}

@Composable
private fun MainShellNavHost(
    playbackController: PlaybackController,
    settings: AppSettings,
    linkRepository: LinkRepository,
    externalCommands: Flow<ExternalNavCommand>,
    onCurrentRouteChanged: (String?) -> Unit,
    loadThumbnail: (suspend (String, String) -> Bitmap?)? = null,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val isTopLevelTab = currentRoute in TopLevelRoute.tabRoutes
    val isInPlayer = currentRoute == Routes.PLAYER
    val isInImageViewer = currentRoute?.startsWith(Routes.IMAGE_VIEWER_PREFIX) == true
    val isImmersive = isInPlayer || isInImageViewer

    val context = LocalContext.current
    val playbackState by playbackController.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var pendingVideosFilter by remember { mutableStateOf<VideoFilter?>(null) }
    var pendingVideosFocusSearch by remember { mutableStateOf(false) }
    var isVideosSelectionMode by remember { mutableStateOf(false) }

    var saveToNetworkForm by remember { mutableStateOf<LinkFormState?>(null) }

    LaunchedEffect(currentRoute) {
        onCurrentRouteChanged(currentRoute)
    }

    val showMessage: (String) -> Unit = { message ->
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val navigateToTab: (TopLevelRoute) -> Unit = { tab ->
        if (tab != TopLevelRoute.Videos) {
            pendingVideosFocusSearch = false
        }
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToVideos: (VideoFilter?, Boolean) -> Unit = { filter, focusSearch ->
        pendingVideosFilter = filter
        pendingVideosFocusSearch = focusSearch
        navigateToTab(TopLevelRoute.Videos)
    }

    val openPlayer: () -> Unit = {
        navController.navigate(Routes.PLAYER) {
            launchSingleTop = true
        }
    }

    val openLibraryPlayer: () -> Unit = {
        if (settings.playerStyle != PlayerStyle.MINI_PLAYER) {
            openPlayer()
        }
    }

    val openImageViewer: (String, List<String>, Boolean) -> Unit = { startId, ordered, slideshow ->
        val token = ImageViewerNavStore.put(
            startIdOrUri = startId,
            orderedIdsOrUris = ordered,
            startSlideshow = slideshow,
        )
        navController.navigate(Routes.imageViewer(token, startId, slideshow)) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(settings.showNetworkTab, currentRoute) {
        if (!settings.showNetworkTab && currentRoute == TopLevelRoute.Network.route) {
            navigateToTab(TopLevelRoute.Home)
        }
    }

    LaunchedEffect(externalCommands) {
        externalCommands.collect { command ->
            when (command) {
                ExternalNavCommand.OpenPlayer -> openPlayer()
                is ExternalNavCommand.OpenImageViewer -> openImageViewer(
                    command.startIdOrUri,
                    command.orderedIdsOrUris,
                    command.startSlideshow,
                )
                is ExternalNavCommand.OpenTab -> {
                    if (command.tab == TopLevelRoute.Videos && command.videoFilter != null) {
                        navigateToVideos(command.videoFilter, false)
                    } else if (command.tab != TopLevelRoute.Network || settings.showNetworkTab) {
                        navigateToTab(command.tab)
                    }
                }
                is ExternalNavCommand.ShowMessage -> showMessage(command.message)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            if (!isInPlayer) {
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        bottomBar = {
            val showBottomChrome = isTopLevelTab &&
                !(currentRoute == TopLevelRoute.Videos.route && isVideosSelectionMode)
            if (showBottomChrome) {
                Column {
                    MiniPlayerBar(
                        state = playbackState,
                        onExpand = openPlayer,
                        onTogglePlayPause = { playbackController.togglePlayPause() },
                        loadThumbnail = loadThumbnail,
                    )
                    MediaFlowBottomBar(
                        currentRoute = currentRoute,
                        showNetworkTab = settings.showNetworkTab,
                        onNavigate = { tab ->
                            if (tab == TopLevelRoute.Videos) {
                                pendingVideosFocusSearch = false
                            }
                            navigateToTab(tab)
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = when {
            isImmersive -> Modifier.fillMaxSize()
            isTopLevelTab -> Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                .padding(bottom = innerPadding.calculateBottomPadding())
            else -> Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                .navigationBarsPadding()
        }

        NavHost(
            navController = navController,
            startDestination = TopLevelRoute.Home.route,
            modifier = contentModifier,
        ) {
            composable(TopLevelRoute.Home.route) {
                HomeRoute(
                    onNavigateToVideosSearch = { navigateToVideos(VideoFilter.ALL, true) },
                    onOpenPlayer = openLibraryPlayer,
                    onShowMessage = showMessage,
                    onNavigateToVideosFilter = { filter -> navigateToVideos(filter, false) },
                    onNavigateToFolders = { navigateToTab(TopLevelRoute.Folders) },
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                    },
                    onOpenPlaylists = {
                        navController.navigate(Routes.PLAYLISTS) { launchSingleTop = true }
                    },
                    onOpenHistory = {
                        navController.navigate(Routes.HISTORY) { launchSingleTop = true }
                    },
                )
            }

            composable(TopLevelRoute.Videos.route) {
                DisposableEffect(Unit) {
                    onDispose {
                        pendingVideosFocusSearch = false
                        isVideosSelectionMode = false
                    }
                }
                VideosRoute(
                    onOpenPlayer = openLibraryPlayer,
                    onShowMessage = showMessage,
                    onOpenSettings = {
                        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                    },
                    onNavigateToFolders = { navigateToTab(TopLevelRoute.Folders) },
                    initialFilter = pendingVideosFilter,
                    focusSearch = pendingVideosFocusSearch,
                    onConsumeInitialFilter = { pendingVideosFilter = null },
                    onConsumeFocusSearch = { pendingVideosFocusSearch = false },
                    onSelectionModeChanged = { isVideosSelectionMode = it },
                )
            }

            composable(TopLevelRoute.Images.route) {
                ImagesRoute(
                    onShowMessage = showMessage,
                    onOpenImageViewer = openImageViewer,
                    onNavigateToFolders = { navigateToTab(TopLevelRoute.Folders) },
                )
            }

            composable(TopLevelRoute.Folders.route) {
                FoldersRoute(
                    onShowMessage = showMessage,
                    onOpenPlayer = openLibraryPlayer,
                    onOpenImageViewer = { imageId, orderedUris ->
                        openImageViewer(imageId, orderedUris, false)
                    },
                )
            }

            composable(TopLevelRoute.Network.route) {
                NetworkRoute(
                    onShowMessage = showMessage,
                    onOpenPlayer = openLibraryPlayer,
                )
            }

            composable(Routes.PLAYER) {
                PlayerRoute(
                    onBack = { navController.popBackStack() },
                    onOpenFileInfo = {},
                    onOpenBookmarks = {},
                    onOpenCast = {},
                    onSaveToNetwork = { uriString ->
                        val parsed = runCatching { Uri.parse(uriString) }.getOrNull()
                        val valid = (LinkValidator.validate(uriString) as? LinkValidationResult.Valid)
                        saveToNetworkForm = LinkFormState(
                            url = uriString,
                            displayName = parsed?.host.orEmpty(),
                            detectedKind = valid?.kind ?: LinkValidator.detectKind(uriString),
                        )
                    },
                )
            }

            composable(
                route = Routes.IMAGE_VIEWER_PATTERN,
                arguments = listOf(
                    navArgument("token") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("start") { type = NavType.StringType; defaultValue = "" },
                    navArgument("slideshow") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val token = entry.arguments?.getLong("token") ?: -1L
                val encodedStart = entry.arguments?.getString("start").orEmpty()
                val startSlideshowArg = entry.arguments?.getBoolean("slideshow") ?: false
                val payload = ImageViewerNavStore.get(token)
                val startIdOrUri = payload?.startIdOrUri ?: Uri.decode(encodedStart)
                val ordered = payload?.orderedIdsOrUris ?: listOfNotNull(startIdOrUri.takeIf { it.isNotBlank() })
                val startSlideshow = payload?.startSlideshow ?: startSlideshowArg

                ImageViewerRoute(
                    startIdOrUri = startIdOrUri,
                    orderedIdsOrUris = ordered,
                    startSlideshow = startSlideshow,
                    onBack = { navController.popBackStack() },
                    onShowMessage = showMessage,
                )
            }

            composable(Routes.PLAYLISTS) {
                PlaylistsRoute(
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = openLibraryPlayer,
                    onOpenPlaylistDetail = { playlistId ->
                        navController.navigate(Routes.playlistDetail(playlistId)) {
                            launchSingleTop = true
                        }
                    },
                    onShowMessage = showMessage,
                )
            }

            composable(
                route = Routes.PLAYLIST_DETAIL_PATTERN,
                arguments = listOf(navArgument("playlistId") { type = NavType.LongType }),
            ) { entry ->
                val playlistId = entry.arguments?.getLong("playlistId") ?: 0L
                PlaylistDetailRoute(
                    playlistId = playlistId,
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = openLibraryPlayer,
                    onShowMessage = showMessage,
                )
            }

            composable(Routes.HISTORY) {
                HistoryRoute(
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = openLibraryPlayer,
                    onBrowseVideos = { navigateToVideos(null, false) },
                )
            }

            composable(Routes.SETTINGS) {
                SettingsRoute(
                    onBack = { navController.popBackStack() },
                    onOpenPinSetup = {
                        navController.navigate(Routes.APP_LOCK_SETUP) { launchSingleTop = true }
                    },
                    onOpenUpdates = {
                        navController.navigate(Routes.update(startCheckImmediately = true)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenAbout = {
                        navController.navigate(Routes.ABOUT) { launchSingleTop = true }
                    },
                    onShowMessage = showMessage,
                )
            }

            composable(Routes.APP_LOCK_SETUP) {
                AppLockSetupRoute(
                    onBack = { navController.popBackStack() },
                )
            }

            composable(
                route = Routes.UPDATE_PATTERN,
                arguments = listOf(
                    navArgument("check") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val startCheck = entry.arguments?.getBoolean("check") ?: false
                UpdateRoute(
                    onBack = { navController.popBackStack() },
                    startCheckImmediately = startCheck,
                )
            }

            composable(Routes.ABOUT) {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                    onOpenLicenses = { initialTab ->
                        navController.navigate(Routes.licenses(initialTab)) {
                            launchSingleTop = true
                        }
                    },
                    onShowMessage = showMessage,
                )
            }

            composable(
                route = Routes.LICENSES_PATTERN,
                arguments = listOf(
                    navArgument("initialTab") { type = NavType.IntType; defaultValue = 0 },
                ),
            ) { entry ->
                val initialTab = entry.arguments?.getInt("initialTab") ?: 0
                LicensesScreen(
                    onBack = { navController.popBackStack() },
                    initialTab = initialTab,
                )
            }
        }
    }

    saveToNetworkForm?.let { form ->
        AddLinkSheet(
            state = form,
            globalAllowUntrustedCerts = settings.allowUntrustedCerts,
            onUpdate = { transform ->
                saveToNetworkForm = saveToNetworkForm?.let { current ->
                    val updated = transform(current)
                    val detected = if (updated.url != current.url) {
                        (LinkValidator.validate(updated.url) as? LinkValidationResult.Valid)?.kind
                    } else {
                        updated.detectedKind
                    }
                    updated.copy(
                        detectedKind = detected,
                        validationError = null,
                        submitError = null,
                    )
                }
            },
            onPaste = { pasted ->
                saveToNetworkForm = saveToNetworkForm?.let { current ->
                    val detected = (LinkValidator.validate(pasted) as? LinkValidationResult.Valid)?.kind
                    current.copy(
                        url = pasted,
                        detectedKind = detected,
                        validationError = null,
                        submitError = null,
                    )
                }
            },
            onSave = {
                val currentForm = saveToNetworkForm ?: return@AddLinkSheet
                when (val validation = LinkValidator.validate(currentForm.url)) {
                    is LinkValidationResult.Invalid -> {
                        saveToNetworkForm = currentForm.copy(validationError = validation.reason)
                    }
                    is LinkValidationResult.Valid -> {
                        coroutineScope.launch {
                            when (
                                val res = linkRepository.saveLink(
                                    url = validation.normalizedUrl,
                                    displayName = currentForm.displayName,
                                    allowUntrustedCert = currentForm.allowUntrustedCert,
                                )
                            ) {
                                is AppResult.Success -> {
                                    saveToNetworkForm = null
                                }
                                is AppResult.Failure -> {
                                    saveToNetworkForm = currentForm.copy(submitError = res.error)
                                    showMessage(context.getString(res.error.messageRes))
                                }
                            }
                        }
                    }
                }
            },
            onDismiss = { saveToNetworkForm = null },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
