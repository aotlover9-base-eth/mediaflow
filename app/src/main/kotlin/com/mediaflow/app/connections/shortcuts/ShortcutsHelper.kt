package com.mediaflow.app.connections.shortcuts

import android.content.Intent

enum class ShortcutTarget {
    CONTINUE_WATCHING,
    VIDEOS,
    IMAGES,
    NETWORK,
}

/**
 * Resolves static launcher shortcut actions defined in res/xml/shortcuts.xml (prompt.md §16).
 */
object ShortcutsHelper {

    const val ACTION_CONTINUE_WATCHING = "com.mediaflow.app.shortcut.CONTINUE_WATCHING"
    const val ACTION_VIDEOS = "com.mediaflow.app.shortcut.VIDEOS"
    const val ACTION_IMAGES = "com.mediaflow.app.shortcut.IMAGES"
    const val ACTION_NETWORK = "com.mediaflow.app.shortcut.NETWORK"

    const val ID_CONTINUE_WATCHING = "continue_watching"
    const val ID_VIDEOS = "videos"
    const val ID_IMAGES = "images"
    const val ID_NETWORK = "network"

    fun resolveTarget(intent: Intent?): ShortcutTarget? = when (intent?.action) {
        ACTION_CONTINUE_WATCHING -> ShortcutTarget.CONTINUE_WATCHING
        ACTION_VIDEOS -> ShortcutTarget.VIDEOS
        ACTION_IMAGES -> ShortcutTarget.IMAGES
        ACTION_NETWORK -> ShortcutTarget.NETWORK
        else -> null
    }
}
