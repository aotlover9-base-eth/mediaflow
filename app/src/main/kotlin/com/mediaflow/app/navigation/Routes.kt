package com.mediaflow.app.navigation

import android.net.Uri
import androidx.annotation.StringRes
import com.mediaflow.app.R
import com.mediaflow.app.feature.videos.VideoFilter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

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
        val tabRoutes: Set<String> = tabs.mapTo(HashSet()) { it.route }
    }
}

/**
 * Route patterns and builders for all secondary screens in MediaFlowNavHost.
 */
object Routes {
    const val PLAYER = PLAYER_ROUTE
    const val IMAGE_VIEWER_PREFIX = "imageviewer"
    const val IMAGE_VIEWER_PATTERN = "imageviewer?token={token}&start={start}&slideshow={slideshow}"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST_DETAIL_PREFIX = "playlist/"
    const val PLAYLIST_DETAIL_PATTERN = "playlist/{playlistId}"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val APP_LOCK_SETUP = "security/applock"
    const val UPDATE_PREFIX = "update"
    const val UPDATE_PATTERN = "update?check={check}"
    const val ABOUT = "about"
    const val LICENSES_PREFIX = "licenses/"
    const val LICENSES_PATTERN = "licenses/{initialTab}"

    fun imageViewer(
        token: Long,
        startIdOrUri: String,
        startSlideshow: Boolean,
    ): String = "imageviewer?token=$token&start=${Uri.encode(startIdOrUri)}&slideshow=$startSlideshow"

    fun playlistDetail(playlistId: Long): String = "playlist/$playlistId"

    fun update(startCheckImmediately: Boolean = false): String =
        "update?check=$startCheckImmediately"

    fun licenses(initialTab: Int = 0): String = "licenses/${initialTab.coerceIn(0, 1)}"
}

/**
 * One-time navigation or feedback commands dispatched from MainActivity (intents, shortcuts, widget).
 */
sealed interface ExternalNavCommand {
    data object OpenPlayer : ExternalNavCommand
    data class OpenImageViewer(
        val startIdOrUri: String,
        val orderedIdsOrUris: List<String>,
        val startSlideshow: Boolean = false,
    ) : ExternalNavCommand
    data class OpenTab(
        val tab: TopLevelRoute,
        val videoFilter: VideoFilter? = null,
    ) : ExternalNavCommand
    data class ShowMessage(val message: String) : ExternalNavCommand
}

data class ImageViewerNavPayload(
    val startIdOrUri: String,
    val orderedIdsOrUris: List<String>,
    val startSlideshow: Boolean,
)

/**
 * Bounded in-memory payload store for passing large ordered image lists to ImageViewerRoute
 * without overflowing Binder/navigation route argument limits.
 */
object ImageViewerNavStore {
    private const val MAX_ENTRIES = 8
    private val nextToken = AtomicLong(1L)
    private val payloads = ConcurrentHashMap<Long, ImageViewerNavPayload>()

    fun put(
        startIdOrUri: String,
        orderedIdsOrUris: List<String>,
        startSlideshow: Boolean,
    ): Long {
        val token = nextToken.getAndIncrement()
        payloads[token] = ImageViewerNavPayload(
            startIdOrUri = startIdOrUri,
            orderedIdsOrUris = orderedIdsOrUris,
            startSlideshow = startSlideshow,
        )
        if (payloads.size > MAX_ENTRIES) {
            val oldestKey = payloads.keys.minOrNull()
            if (oldestKey != null && oldestKey != token) {
                payloads.remove(oldestKey)
            }
        }
        return token
    }

    fun get(token: Long): ImageViewerNavPayload? = payloads[token]
}
