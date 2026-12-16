package com.mediaflow.app.data.collections

import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.FavoriteDao
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.FavoriteEntity
import com.mediaflow.app.data.library.VideoLibraryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages favorited videos for S04 Home, S05 Videos, S10 Player, and S16 Favorites & Playlists.
 */
@Singleton
class FavoriteRepository @Inject constructor(
    private val favoriteDao: FavoriteDao,
    private val mediaItemDao: MediaItemDao,
    private val resumeDao: ResumeDao,
    private val historyDao: HistoryDao,
    private val dispatchers: DispatcherProvider,
) {
    fun observeFavoriteIds(): Flow<Set<String>> =
        favoriteDao.observeAll().map { list -> list.mapTo(HashSet()) { it.mediaId } }

    fun observeIsFavorite(mediaId: String): Flow<Boolean> =
        favoriteDao.observeIsFavorite(mediaId)

    fun observeFavoriteVideos(): Flow<List<VideoLibraryItem>> = combine(
        favoriteDao.observeAll(),
        mediaItemDao.observeVideos(),
        resumeDao.observeAll(),
        historyDao.observeLastPlayedTimes(),
    ) { favorites, videos, resumes, lastPlayed ->
        val videoById = videos.associateBy { it.id }
        val resumeById = resumes.associateBy { it.mediaId }
        val lastPlayedById = lastPlayed.associate { it.media_id to it.last_played }
        val nameCounts = videos.groupingBy { it.displayName.lowercase() }.eachCount()

        favorites.mapNotNull { fav ->
            val item = videoById[fav.mediaId] ?: return@mapNotNull null
            val resume = resumeById[item.id]
            VideoLibraryItem(
                id = item.id,
                sourceUri = item.sourceUri,
                displayName = item.displayName,
                folderName = item.folderName,
                durationMs = item.durationMs,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                width = item.width,
                height = item.height,
                dateAddedMs = item.dateAddedMs,
                dateModifiedMs = item.dateModifiedMs,
                resumePositionMs = resume?.positionMs ?: 0L,
                finished = resume?.finished ?: false,
                lastPlayedMs = lastPlayedById[item.id] ?: 0L,
                hasDuplicateName = (nameCounts[item.displayName.lowercase()] ?: 0) > 1,
            )
        }
    }

    suspend fun toggleFavorite(mediaId: String): AppResult<Boolean> = withContext(dispatchers.io) {
        try {
            val isCurrentlyFav = favoriteDao.observeIsFavorite(mediaId).first()
            if (isCurrentlyFav) {
                favoriteDao.delete(mediaId)
                AppResult.Success(false)
            } else {
                favoriteDao.insert(FavoriteEntity(mediaId = mediaId, addedMs = System.currentTimeMillis()))
                AppResult.Success(true)
            }
        } catch (t: Throwable) {
            LocalLog.e("FavoriteRepository", "Failed to toggle favorite", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun setFavorites(mediaIds: List<String>, isFavorite: Boolean): AppResult<Unit> = withContext(dispatchers.io) {
        if (mediaIds.isEmpty()) return@withContext AppResult.Success(Unit)
        try {
            if (isFavorite) {
                val now = System.currentTimeMillis()
                mediaIds.forEach { id ->
                    favoriteDao.insert(FavoriteEntity(mediaId = id, addedMs = now))
                }
            } else {
                favoriteDao.deleteByMediaIds(mediaIds)
            }
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("FavoriteRepository", "Failed to update favorites", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }
}
