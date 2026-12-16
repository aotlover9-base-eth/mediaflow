package com.mediaflow.app.navigation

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
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mediaflow.app.feature.folders.FoldersRoute
import com.mediaflow.app.feature.home.HomeRoute
import com.mediaflow.app.feature.images.ImagesRoute
import com.mediaflow.app.feature.network.NetworkRoute
import com.mediaflow.app.feature.videos.VideosRoute
import kotlinx.coroutines.launch

/**
 * Root navigation host managing the five-tab shell and snackbar notifications.
 * Pressing Back on another tab returns to Home; pressing Back on Home exits the app.
 */
@Composable
fun MediaFlowNavHost(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            MediaFlowBottomBar(
                currentRoute = currentRoute,
                onNavigate = navigateToTab,
            )
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelRoute.Home.route,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            composable(TopLevelRoute.Home.route) {
                HomeRoute(
                    onNavigateToVideosSearch = { navigateToTab(TopLevelRoute.Videos) },
                    onShowMessage = showMessage,
                )
            }
            composable(TopLevelRoute.Videos.route) {
                VideosRoute(onShowMessage = showMessage)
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
        }
    }
}
