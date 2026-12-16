package com.mediaflow.app.player.controller

import android.net.Uri
import kotlin.random.Random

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
 * Pure value model managing ordered queue items, shuffle/restore, reorder, add/playNext,
 * and Previous/Next rules (prompt.md §10.7, S12).
 */
data class PlayQueue(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val originalItems: List<QueueItem> = items,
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

    /**
     * Shuffles only items after [currentIndex]; turning shuffle off restores [originalItems]
     * while keeping the active item selected.
     */
    fun withShuffle(enabled: Boolean, random: Random = Random.Default): PlayQueue {
        if (enabled == shuffleEnabled) return this
        if (items.isEmpty()) return copy(shuffleEnabled = enabled)

        return if (enabled) {
            val savedOriginal = if (originalItems.size == items.size) originalItems else items
            if (currentIndex !in items.indices || currentIndex >= items.lastIndex) {
                copy(shuffleEnabled = true, originalItems = savedOriginal)
            } else {
                val head = items.subList(0, currentIndex + 1)
                val tail = items.subList(currentIndex + 1, items.size).shuffled(random)
                copy(
                    items = head + tail,
                    shuffleEnabled = true,
                    originalItems = savedOriginal,
                )
            }
        } else {
            val active = currentItem
            val restored = originalItems.ifEmpty { items }
            val restoredIndex = if (active != null) {
                restored.indexOfFirst { it.mediaId == active.mediaId }.takeIf { it >= 0 } ?: 0
            } else {
                -1
            }
            copy(
                items = restored,
                currentIndex = restoredIndex,
                shuffleEnabled = false,
                originalItems = restored,
            )
        }
    }

    fun addItems(newItems: List<QueueItem>): PlayQueue {
        if (newItems.isEmpty()) return this
        val updatedItems = items + newItems
        val updatedOriginal = originalItems + newItems
        val nextIndex = if (currentIndex < 0) 0 else currentIndex
        return copy(
            items = updatedItems,
            currentIndex = nextIndex,
            originalItems = updatedOriginal,
        )
    }

    fun playNext(item: QueueItem): PlayQueue {
        if (items.isEmpty() || currentIndex !in items.indices) {
            return PlayQueue(
                items = listOf(item),
                currentIndex = 0,
                repeatMode = repeatMode,
                shuffleEnabled = shuffleEnabled,
                originalItems = listOf(item),
            )
        }
        val insertIndex = (currentIndex + 1).coerceAtMost(items.size)
        val updatedItems = items.toMutableList().apply { add(insertIndex, item) }
        val activeId = currentItem?.mediaId
        val origInsertIdx = if (activeId != null) {
            val pos = originalItems.indexOfFirst { it.mediaId == activeId }
            if (pos >= 0) pos + 1 else originalItems.size
        } else {
            originalItems.size
        }
        val updatedOriginal = originalItems.toMutableList().apply { add(origInsertIdx, item) }
        return copy(items = updatedItems, originalItems = updatedOriginal)
    }

    fun removeAt(index: Int): PlayQueue {
        if (index !in items.indices) return this
        val removed = items[index]
        val updatedItems = items.toMutableList().apply { removeAt(index) }
        val updatedOriginal = originalItems.toMutableList().apply {
            val origIdx = indexOfFirst { it.mediaId == removed.mediaId }
            if (origIdx >= 0) removeAt(origIdx)
        }
        val nextIndex = when {
            updatedItems.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(updatedItems.lastIndex)
            else -> currentIndex
        }
        return copy(
            items = updatedItems,
            currentIndex = nextIndex,
            originalItems = updatedOriginal,
        )
    }

    fun reorder(fromIndex: Int, toIndex: Int): PlayQueue {
        if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) {
            return this
        }
        val updatedItems = items.toMutableList()
        val moved = updatedItems.removeAt(fromIndex)
        updatedItems.add(toIndex, moved)

        val nextIndex = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        val updatedOriginal = if (shuffleEnabled) originalItems else updatedItems
        return copy(
            items = updatedItems,
            currentIndex = nextIndex,
            originalItems = updatedOriginal,
        )
    }

    fun clear(): PlayQueue = PlayQueue(repeatMode = repeatMode, shuffleEnabled = false)

    fun withRepeatMode(mode: RepeatMode): PlayQueue = copy(repeatMode = mode)

    companion object {
        const val RESTART_THRESHOLD_MS = 3_000L
    }
}

sealed interface PreviousAction {
    data object None : PreviousAction
    data object RestartCurrent : PreviousAction
    data class GoToIndex(val index: Int) : PreviousAction
}
