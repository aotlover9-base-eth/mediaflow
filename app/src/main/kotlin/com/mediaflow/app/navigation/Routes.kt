package com.mediaflow.app.navigation

import androidx.annotation.StringRes
import com.mediaflow.app.R

const val PLAYER_ROUTE = "player"

/**
 * Top-level navigation routes for MediaFlow's five primary tabs.
 */
sealed class TopLevelRoute(
    val route: String,
    @StringRes val labelRes: Int,
) {
    data object Home : TopLevelRoute("home", R.string.nav_home)
    data object Videos : TopLevelRoute("videos", R.string.nav_videos)
    data object Images : TopLevelRoute("images", R.string.nav_images)
    data object Folders : TopLevelRoute("folders", R.string.nav_folders)
    data object Network : TopLevelRoute("network", R.string.nav_network)

    companion object {
        val tabs: List<TopLevelRoute> = listOf(Home, Videos, Images, Folders, Network)
    }
}
