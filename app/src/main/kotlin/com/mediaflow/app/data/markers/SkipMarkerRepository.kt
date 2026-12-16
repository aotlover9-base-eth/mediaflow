package com.mediaflow.app.data.markers

import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.data.db.daos.SkipMarkerDao
import com.mediaflow.app.data.db.entities.SkipMarkerEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class SkipMarkerKind {
    INTRO,
    CREDITS,
}

data class SkipMarkers(
    val mediaId: String,
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val creditsStartMs: Long? = null,
) {
    val hasAnyMarker: Boolean
        get() = introStartMs != null || introEndMs != null || creditsStartMs != null

    val hasValidIntro: Boolean
        get() = introStartMs != null && introEndMs != null && introEndMs > introStartMs

    fun isInIntro(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs in 1 until MIN_VIDEO_DURATION_MS) return false
        val start = introStartMs ?: return false
        val end = introEndMs ?: return false
        if (end <= start) return false
        return positionMs in start until end
    }

    fun isInCredits(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs in 1 until MIN_VIDEO_DURATION_MS) return false
        val start = creditsStartMs ?: return false
        if (durationMs > 0L && positionMs >= durationMs) return false
        return positionMs >= start
    }

    fun activeKindAt(positionMs: Long, durationMs: Long): SkipMarkerKind? = when {
        isInIntro(positionMs, durationMs) -> SkipMarkerKind.INTRO
        isInCredits(positionMs, durationMs) -> SkipMarkerKind.CREDITS
        else -> null
    }

    companion object {
        const val MIN_VIDEO_DURATION_MS = 30_000L
    }
}

/**
 * Persists and evaluates per-video intro and credits skip markers in Room (prompt.md §10.8).
 */
@Singleton
class SkipMarkerRepository @Inject constructor(
    private val skipMarkerDao: SkipMarkerDao,
    private val dispatchers: DispatcherProvider,
) {
    fun observeMarkers(mediaId: String): Flow<SkipMarkers?> =
        skipMarkerDao.observeForMedia(mediaId).map { it?.toDomain() }

    suspend fun getMarkers(mediaId: String): SkipMarkers? = withContext(dispatchers.io) {
        skipMarkerDao.getForMedia(mediaId)?.toDomain()
    }

    suspend fun setIntroStart(mediaId: String, positionMs: Long): SkipMarkers = withContext(dispatchers.io) {
        val current = skipMarkerDao.getForMedia(mediaId)
        val clamped = positionMs.coerceAtLeast(0L)
        val nextEnd = current?.introEndMs?.takeIf { it > clamped }
        val entity = SkipMarkerEntity(
            mediaId = mediaId,
            introStartMs = clamped,
            introEndMs = nextEnd,
            creditsStartMs = current?.creditsStartMs,
        )
        skipMarkerDao.upsert(entity)
        entity.toDomain()
    }

    suspend fun setIntroEnd(mediaId: String, positionMs: Long): SkipMarkers = withContext(dispatchers.io) {
        val current = skipMarkerDao.getForMedia(mediaId)
        val clamped = positionMs.coerceAtLeast(0L)
        val start = current?.introStartMs?.takeIf { it < clamped } ?: 0L
        val entity = SkipMarkerEntity(
            mediaId = mediaId,
            introStartMs = start,
            introEndMs = clamped,
            creditsStartMs = current?.creditsStartMs,
        )
        skipMarkerDao.upsert(entity)
        entity.toDomain()
    }

    suspend fun setCreditsStart(mediaId: String, positionMs: Long): SkipMarkers = withContext(dispatchers.io) {
        val current = skipMarkerDao.getForMedia(mediaId)
        val clamped = positionMs.coerceAtLeast(0L)
        val entity = SkipMarkerEntity(
            mediaId = mediaId,
            introStartMs = current?.introStartMs,
            introEndMs = current?.introEndMs,
            creditsStartMs = clamped,
        )
        skipMarkerDao.upsert(entity)
        entity.toDomain()
    }

    suspend fun clearMarkers(mediaId: String) = withContext(dispatchers.io) {
        skipMarkerDao.deleteForMedia(mediaId)
    }

    private fun SkipMarkerEntity.toDomain(): SkipMarkers = SkipMarkers(
        mediaId = mediaId,
        introStartMs = introStartMs,
        introEndMs = introEndMs,
        creditsStartMs = creditsStartMs,
    )
}
