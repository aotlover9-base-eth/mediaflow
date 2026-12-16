package com.mediaflow.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersTest {

    @Test
    fun formatDuration_formatsMinutesSecondsAndHours() {
        assertEquals("--:--", Formatters.formatDuration(-1L))
        assertEquals("00:00", Formatters.formatDuration(0L))
        assertEquals("04:12", Formatters.formatDuration(252_000L))
        assertEquals("1:05:09", Formatters.formatDuration(3_909_000L))
    }

    @Test
    fun formatRemaining_prefixesMinusSign() {
        assertEquals("--:--", Formatters.formatRemaining(-5L))
        assertEquals("-01:30", Formatters.formatRemaining(90_000L))
    }

    @Test
    fun formatBytes_scalesUnitsCleanly() {
        assertEquals("0 B", Formatters.formatBytes(-10L))
        assertEquals("512 B", Formatters.formatBytes(512L))
        assertEquals("1.5 KB", Formatters.formatBytes(1536L))
        assertEquals("2.0 MB", Formatters.formatBytes(2L * 1024L * 1024L))
        assertEquals("1.50 GB", Formatters.formatBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun appResult_mapAndFoldPreserveValuesAndErrors() {
        val success: AppResult<Int> = AppResult.Success(21)
        val mapped = success.map { it * 2 }
        assertTrue(mapped is AppResult.Success && mapped.data == 42)

        val failure: AppResult<Int> = AppResult.Failure(AppError.NetworkTimeout())
        val folded = failure.fold(
            onSuccess = { "ok" },
            onFailure = { it.suggestedAction.name },
        )
        assertEquals("Retry", folded)
    }
}
