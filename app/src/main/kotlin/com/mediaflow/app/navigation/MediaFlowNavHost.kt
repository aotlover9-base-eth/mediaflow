package com.mediaflow.app.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mediaflow.app.feature.folders.FoldersRoute
import com.mediaflow.app.feature.home.HomeRoute
import com.mediaflow.app.feature.images.ImagesRoute
import com.mediaflow.app.feature.network.NetworkRoute
import com.mediaflow.app.feature.player.MiniPlayerBar
import com.mediaflow.app.feature.player.PlayerRoute
import com.mediaflow.app.feature.videos.VideosRoute
import com.mediaflow.app.player.controller.PlaybackController
import kotlinx.coroutines.launch

/**
 * Root navigation host managing the five-tab shell, persistent mini-player bar,
 * and full-screen S10 Player route.
 */
@Composable
fun MediaFlowNavHost(
    playbackController: PlaybackController,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isInPlayer = currentRoute == PLAYER_ROUTE

    val playbackState by playbackController.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { message ->
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val navigateToTab: (TopLevelRoute) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openPlayer: () -> Unit = {
        navController.navigate(PLAYER_ROUTE) {
            launchSingleTop = true
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = {
            if (!isInPlayer) {
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        bottomBar = {
            if (!isInPlayer) {
                Column {
                    MiniPlayerBar(
                        state = playbackState,
                        onExpand = openPlayer,
                        onTogglePlayPause = { playbackController.togglePlayPause() },
                    )
                    MediaFlowBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = navigateToTab,
                    )
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = if (isInPlayer) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
        }

        NavHost(
            navController = navController,
            startDestination = TopLevelRoute.Home.route,
            modifier = contentModifier,
        ) {
            composable(TopLevelRoute.Home.route) {
                HomeRoute(
                    onNavigateToVideosSearch = { navigateToTab(TopLevelRoute.Videos) },
                    onOpenPlayer = openPlayer,
                    onShowMessage = showMessage,
                )
            }
            composable(TopLevelRoute.Videos.route) {
                VideosRoute(
                    onOpenPlayer = openPlayer,
                    onShowMessage = showMessage,
                )
            }
            composable(TopLevelRoute.Images.route) {
                ImagesRoute(onShowMessage = showMessage)
            }
            composable(TopLevelRoute.Folders.route) {
                FoldersRoute(onShowMessage = showMessage)
            }
            composable(TopLevelRoute.Network.route) {
                NetworkRoute(onShowMessage = showMessage)
            }
            composable(PLAYER_ROUTE) {
                PlayerRoute(
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
