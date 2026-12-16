package com.mediaflow.app.player.controller

import android.net.Uri

data class QueueItem(
    val mediaId: String,
    val uri: Uri,
    val title: String,
    val mimeType: String = "video/*",
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
)

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

/**
 * Pure value model managing ordered queue items and Previous/Next rules (prompt.md §10.7).
 */
data class PlayQueue(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val repeatMode: RepeatMode = RepeatMode.OFF,
) {
    val currentItem: QueueItem?
        get() = items.getOrNull(currentIndex)

    val hasNext: Boolean
        get() = when {
            items.isEmpty() || currentIndex < 0 -> false
            repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE -> true
            else -> currentIndex < items.lastIndex
        }

    fun nextIndex(): Int? {
        if (items.isEmpty() || currentIndex < 0) return null
        return when (repeatMode) {
            RepeatMode.ONE -> currentIndex
            RepeatMode.ALL -> (currentIndex + 1) % items.size
            RepeatMode.OFF -> if (currentIndex < items.lastIndex) currentIndex + 1 else null
        }
    }

    /**
     * Previous restarts the current item if more than 3 seconds have played, or if at the start.
     */
    fun previousIndexOrRestart(currentPositionMs: Long): PreviousAction {
        if (items.isEmpty() || currentIndex < 0) return PreviousAction.None
        if (currentPositionMs > RESTART_THRESHOLD_MS || currentIndex == 0) {
            return PreviousAction.RestartCurrent
        }
        return PreviousAction.GoToIndex(currentIndex - 1)
    }

    companion object {
        const val RESTART_THRESHOLD_MS = 3_000L
    }
}

sealed interface PreviousAction {
    data object None : PreviousAction
    data object RestartCurrent : PreviousAction
    data class GoToIndex(val index: Int) : PreviousAction
}
