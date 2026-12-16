package com.mediaflow.app.player.controller

enum class SleepTimerMode {
    OFF,
    DURATION,
    END_OF_VIDEO,
}

data class ClampedSleepMinutes(
    val minutes: Int,
    val wasClamped: Boolean,
)

/**
 * Pure sleep timer state supporting duration presets, custom 1..720m clamping,
 * end-of-video mode, real-time countdown, and 10-second fade-out (prompt.md §10.4, S19).
 */
data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val totalMs: Long = 0L,
    val remainingMs: Long = 0L,
    val fadeOutEnabled: Boolean = true,
) {
    val isActive: Boolean
        get() = mode != SleepTimerMode.OFF

    /**
     * Linear volume scale (0f..1f) during the final 10 seconds when [fadeOutEnabled] is on.
     */
    val fadeVolumeFactor: Float
        get() {
            if (!fadeOutEnabled || mode != SleepTimerMode.DURATION) return 1.0f
            if (remainingMs <= 0L) return 0.0f
            if (remainingMs >= FADE_WINDOW_MS) return 1.0f
            return (remainingMs.toFloat() / FADE_WINDOW_MS.toFloat()).coerceIn(0f, 1f)
        }

    fun tickOneSecond(): SleepTimerState {
        if (mode != SleepTimerMode.DURATION) return this
        val next = (remainingMs - TICK_INTERVAL_MS).coerceAtLeast(0L)
        return copy(remainingMs = next)
    }

    companion object {
        const val MIN_MINUTES = 1
        const val MAX_MINUTES = 720
        const val FADE_WINDOW_MS = 10_000L
        const val TICK_INTERVAL_MS = 1_000L

        val PRESET_MINUTES: List<Int> = listOf(15, 30, 45, 60, 90, 120)

        fun clampMinutes(minutes: Int): ClampedSleepMinutes {
            val clamped = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)
            return ClampedSleepMinutes(minutes = clamped, wasClamped = clamped != minutes)
        }

        fun forDuration(minutes: Int, fadeOutEnabled: Boolean): Pair<SleepTimerState, ClampedSleepMinutes> {
            val clamped = clampMinutes(minutes)
            val totalMs = clamped.minutes * 60_000L
            return SleepTimerState(
                mode = SleepTimerMode.DURATION,
                totalMs = totalMs,
                remainingMs = totalMs,
                fadeOutEnabled = fadeOutEnabled,
            ) to clamped
        }

        fun forEndOfVideo(fadeOutEnabled: Boolean): SleepTimerState = SleepTimerState(
            mode = SleepTimerMode.END_OF_VIDEO,
            totalMs = 0L,
            remainingMs = 0L,
            fadeOutEnabled = fadeOutEnabled,
        )
    }
}
