package com.mediaflow.app.data.history

import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.entities.HistoryEntryEntity
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Records playback history entries after 5 seconds of active playback and closes them on pause/end.
 */
@Singleton
class HistoryRepository @Inject constructor(
    private val historyDao: HistoryDao,
    private val dispatchers: DispatcherProvider,
) {
    suspend fun startEntry(
        mediaId: String,
        positionMs: Long,
        startedMs: Long = System.currentTimeMillis(),
    ): Long = withContext(dispatchers.io) {
        historyDao.insert(
            HistoryEntryEntity(
                mediaId = mediaId,
                startedMs = startedMs,
                endedMs = startedMs,
                lastPositionMs = positionMs,
            ),
        )
    }

    suspend fun closeEntry(
        entryId: Long,
        lastPositionMs: Long,
        endedMs: Long = System.currentTimeMillis(),
    ) = withContext(dispatchers.io) {
        historyDao.updateEnd(
            id = entryId,
            endedMs = endedMs,
            lastPositionMs = lastPositionMs.coerceAtLeast(0L),
        )
    }
}
