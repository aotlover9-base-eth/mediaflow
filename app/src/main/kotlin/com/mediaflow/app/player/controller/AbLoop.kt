package com.mediaflow.app.player.controller

/**
 * Pure A-B repeat loop state (prompt.md §10.4).
 * Automatically swaps A and B if B is set before A, and blocks enabling until both points exist.
 */
data class AbLoopState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val enabled: Boolean = false,
) {
    val canEnable: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs

    fun withPointA(positionMs: Long): AbLoopState {
        val clamped = positionMs.coerceAtLeast(0L)
        val b = pointBMs
        return if (b != null && clamped > b) {
            copy(pointAMs = b, pointBMs = clamped)
        } else {
            copy(pointAMs = clamped)
        }
    }

    fun withPointB(positionMs: Long): AbLoopState {
        val clamped = positionMs.coerceAtLeast(0L)
        val a = pointAMs
        return if (a != null && clamped < a) {
            copy(pointAMs = clamped, pointBMs = a)
        } else {
            copy(pointBMs = clamped)
        }
    }

    fun withEnabled(enable: Boolean): AbLoopState =
        if (enable && !canEnable) this else copy(enabled = enable)

    fun clear(): AbLoopState = AbLoopState()

    /**
     * Returns [pointAMs] when playback reaches or passes [pointBMs] while enabled, else null.
     */
    fun loopTargetFor(currentPositionMs: Long): Long? {
        if (!enabled || !canEnable) return null
        val a = pointAMs ?: return null
        val b = pointBMs ?: return null
        return if (currentPositionMs >= b) a else null
    }
}
