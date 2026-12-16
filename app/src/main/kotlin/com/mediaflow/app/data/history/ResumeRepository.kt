package com.mediaflow.app.data.history

import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.player.controller.ResumePolicy
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists per-video resume positions and finished status in Room.
 */
@Singleton
class ResumeRepository @Inject constructor(
    private val resumeDao: ResumeDao,
    private val dispatchers: DispatcherProvider,
) {
    suspend fun getResume(mediaId: String): ResumePositionEntity? = withContext(dispatchers.io) {
        resumeDao.getByMediaId(mediaId)
    }

    suspend fun getLatestResume(): ResumePositionEntity? = withContext(dispatchers.io) {
        resumeDao.getLatest()
    }

    suspend fun savePosition(
        mediaId: String,
        positionMs: Long,
        durationMs: Long,
        finishedPercent: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(dispatchers.io) {
        val finished = ResumePolicy.isFinished(positionMs, durationMs, finishedPercent)
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        resumeDao.upsert(
            ResumePositionEntity(
                mediaId = mediaId,
                positionMs = if (finished) 0L else clampedPos,
                durationMs = durationMs.coerceAtLeast(0L),
                updatedMs = nowMs,
                finished = finished,
            ),
        )
    }
}
