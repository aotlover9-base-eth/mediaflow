package com.mediaflow.app.core.common

import java.util.Locale
import kotlin.math.abs

/**
 * Pure formatting helpers for durations and byte sizes across player and library UIs.
 */
object Formatters {

    /**
     * Formats milliseconds into mm:ss or h:mm:ss, returning "--:--" when duration is unknown.
     */
    fun formatDuration(durationMs: Long): String {
        if (durationMs < 0L) return "--:--"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Formats remaining playback time with a leading minus sign for right-hand seek labels.
     */
    fun formatRemaining(remainingMs: Long): String {
        if (remainingMs < 0L) return "--:--"
        return "-" + formatDuration(abs(remainingMs))
    }

    /**
     * Formats a byte count into human-readable B, KB, MB, or GB units.
     */
    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
