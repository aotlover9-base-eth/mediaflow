package com.mediaflow.app.player.controller

/**
 * Determines when a video counts as finished and how saved resume positions apply.
 */
object ResumePolicy {
    const val DEFAULT_FINISHED_PERCENT = 95

    fun isFinished(positionMs: Long, durationMs: Long, finishedPercent: Int = DEFAULT_FINISHED_PERCENT): Boolean {
        if (durationMs <= 0L) return false
        val pct = (positionMs.coerceAtLeast(0L).toDouble() / durationMs.toDouble()) * 100.0
        return pct >= finishedPercent.coerceIn(80, 100)
    }

    fun resolveStartPosition(
        savedPositionMs: Long,
        durationMs: Long,
        finished: Boolean,
    ): Long {
        if (finished || savedPositionMs <= 0L) return 0L
        if (durationMs > 0L && savedPositionMs >= durationMs) return 0L
        return savedPositionMs
    }
}
