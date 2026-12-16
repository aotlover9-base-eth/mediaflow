package com.mediaflow.app.data.collections

import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.PlaylistDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.entities.PlaylistEntity
import com.mediaflow.app.data.db.entities.PlaylistItemEntity
import com.mediaflow.app.data.library.VideoLibraryItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val createdMs: Long,
    val sortIndex: Int,
    val videoCount: Int,
)

data class PlaylistEntry(
    val itemRowId: Long,
    val playlistId: Long,
    val position: Int,
    val video: VideoLibraryItem,
)

enum class PlaylistNameError {
    EMPTY,
    TOO_LONG,
    DUPLICATE,
}

sealed interface PlaylistNameValidation {
    data object Valid : PlaylistNameValidation
    data class Invalid(val error: PlaylistNameError) : PlaylistNameValidation
}

/**
 * Manages custom playlists, uniqueness/length validation (1..60 chars), membership, and reordering.
 */
@Singleton
class PlaylistRepository @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val mediaItemDao: MediaItemDao,
    private val resumeDao: ResumeDao,
    private val historyDao: HistoryDao,
    private val dispatchers: DispatcherProvider,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePlaylists(): Flow<List<PlaylistSummary>> =
        playlistDao.observePlaylists().flatMapLatest { playlists ->
            if (playlists.isEmpty()) {
                flowOf(emptyList())
            } else {
                val countFlows = playlists.map { pl ->
                    playlistDao.observeItems(pl.id).map { items ->
                        PlaylistSummary(
                            id = pl.id,
                            name = pl.name,
                            createdMs = pl.createdMs,
                            sortIndex = pl.sortIndex,
                            videoCount = items.size,
                        )
                    }
                }
                combine(countFlows) { array -> array.toList() }
            }
        }

    fun observePlaylistEntries(playlistId: Long): Flow<List<PlaylistEntry>> = combine(
        playlistDao.observeItems(playlistId),
        mediaItemDao.observeVideos(),
        resumeDao.observeAll(),
        historyDao.observeLastPlayedTimes(),
    ) { entries, videos, resumes, lastPlayed ->
        val videoById = videos.associateBy { it.id }
        val resumeById = resumes.associateBy { it.mediaId }
        val lastPlayedById = lastPlayed.associate { it.media_id to it.last_played }
        val nameCounts = videos.groupingBy { it.displayName.lowercase() }.eachCount()

        entries.mapNotNull { row ->
            val item = videoById[row.mediaId] ?: return@mapNotNull null
            val resume = resumeById[item.id]
            PlaylistEntry(
                itemRowId = row.id,
                playlistId = row.playlistId,
                position = row.position,
                video = VideoLibraryItem(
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
                ),
            )
        }
    }

    suspend fun createPlaylist(name: String): AppResult<Long> = withContext(dispatchers.io) {
        val trimmed = name.trim()
        try {
            val existing = playlistDao.observePlaylists().first()
            when (val validation = validateName(trimmed, existing.map { it.name })) {
                is PlaylistNameValidation.Invalid -> return@withContext AppResult.Failure(
                    AppError.Unsupported(validation.error.name),
                )
                PlaylistNameValidation.Valid -> Unit
            }
            val nextSortIndex = (existing.maxOfOrNull { it.sortIndex } ?: -1) + 1
            val id = playlistDao.insertPlaylist(
                PlaylistEntity(
                    name = trimmed,
                    createdMs = System.currentTimeMillis(),
                    sortIndex = nextSortIndex,
                ),
            )
            AppResult.Success(id)
        } catch (t: Throwable) {
            LocalLog.e("PlaylistRepository", "Failed to create playlist", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String): AppResult<Unit> = withContext(dispatchers.io) {
        val trimmed = newName.trim()
        try {
            val existing = playlistDao.observePlaylists().first()
            val currentName = existing.firstOrNull { it.id == playlistId }?.name
            when (val validation = validateName(trimmed, existing.map { it.name }, currentName)) {
                is PlaylistNameValidation.Invalid -> return@withContext AppResult.Failure(
                    AppError.Unsupported(validation.error.name),
                )
                PlaylistNameValidation.Valid -> Unit
            }
            playlistDao.renamePlaylist(playlistId, trimmed)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("PlaylistRepository", "Failed to rename playlist $playlistId", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun deletePlaylist(playlistId: Long): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            playlistDao.deletePlaylist(playlistId)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("PlaylistRepository", "Failed to delete playlist $playlistId", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun addItems(playlistId: Long, mediaIds: List<String>): AppResult<Int> = withContext(dispatchers.io) {
        if (mediaIds.isEmpty()) return@withContext AppResult.Success(0)
        try {
            val currentItems = playlistDao.observeItems(playlistId).first()
            val existingIds = currentItems.mapTo(HashSet()) { it.mediaId }
            val toAdd = mediaIds.distinct().filter { it !in existingIds }
            if (toAdd.isEmpty()) return@withContext AppResult.Success(0)

            var nextPos = playlistDao.maxPosition(playlistId) + 1
            val entities = toAdd.map { mediaId ->
                PlaylistItemEntity(
                    playlistId = playlistId,
                    mediaId = mediaId,
                    position = nextPos++,
                )
            }
            playlistDao.insertItems(entities)
            AppResult.Success(entities.size)
        } catch (t: Throwable) {
            LocalLog.e("PlaylistRepository", "Failed to add items to playlist $playlistId", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun removeItem(playlistId: Long, mediaId: String): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            playlistDao.removeItem(playlistId, mediaId)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("PlaylistRepository", "Failed to remove item from playlist $playlistId", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun moveItem(playlistId: Long, fromIndex: Int, toIndex: Int): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            val items = playlistDao.observeItems(playlistId).first().toMutableList()
            if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) {
                return@withContext AppResult.Success(Unit)
            }
            val moved = items.removeAt(fromIndex)
            items.add(toIndex, moved)
            val reindexed = items.mapIndexed { idx, row ->
                row.copy(id = 0L, position = idx)
            }
            playlistDao.clearPlaylistItems(playlistId)
            playlistDao.insertItems(reindexed)
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            LocalLog.e("PlaylistRepository", "Failed to reorder playlist $playlistId", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    companion object {
        const val MIN_NAME_LENGTH = 1
        const val MAX_NAME_LENGTH = 60

        fun validateName(
            candidate: String,
            existingNames: Collection<String>,
            currentName: String? = null,
        ): PlaylistNameValidation {
            val trimmed = candidate.trim()
            if (trimmed.length < MIN_NAME_LENGTH) {
                return PlaylistNameValidation.Invalid(PlaylistNameError.EMPTY)
            }
            if (trimmed.length > MAX_NAME_LENGTH) {
                return PlaylistNameValidation.Invalid(PlaylistNameError.TOO_LONG)
            }
            val duplicate = existingNames.any { existing ->
                existing.equals(trimmed, ignoreCase = true) &&
                    (currentName == null || !existing.equals(currentName, ignoreCase = true))
            }
            if (duplicate) {
                return PlaylistNameValidation.Invalid(PlaylistNameError.DUPLICATE)
            }
            return PlaylistNameValidation.Valid
        }
    }
}
