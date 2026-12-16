package com.mediaflow.app.player.controller

import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.player.engine.EngineType

/**
 * Single immutable playback state observed by S10 Player, MiniPlayerBar, MediaSession, and Notifications.
 */
data class PlaybackState(
    val queue: PlayQueue = PlayQueue(),
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val rate: Float = 1.0f,
    val volumePercent: Int = 100,
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float = 0f,
    val hdrType: String = "",
    val engineType: EngineType = EngineType.LIBVLC,
    val error: AppError? = null,
) {
    val currentItem: QueueItem?
        get() = queue.currentItem

    val hasNext: Boolean
        get() = queue.hasNext

    val remainingMs: Long
        get() = if (durationMs > 0L) (durationMs - positionMs).coerceAtLeast(0L) else -1L
}
