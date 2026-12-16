package com.mediaflow.app.data.db.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mediaflow.app.data.db.entities.HistoryEntryEntity
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {

    @Query("SELECT * FROM media_items WHERE is_missing = 0 AND mime_type LIKE 'video/%'")
    fun observeVideos(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE source_type = :sourceType")
    suspend fun getBySourceType(sourceType: String): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Query("UPDATE media_items SET is_missing = 1 WHERE id IN (:ids)")
    suspend fun markMissing(ids: List<String>)

    @Query("DELETE FROM media_items WHERE is_missing = 1 AND source_type = :sourceType")
    suspend fun deleteMissingForSource(sourceType: String)
}

@Dao
interface ResumeDao {

    @Query("SELECT * FROM resume_positions")
    fun observeAll(): Flow<List<ResumePositionEntity>>

    @Query("SELECT * FROM resume_positions WHERE media_id = :mediaId LIMIT 1")
    suspend fun getByMediaId(mediaId: String): ResumePositionEntity?

    @Query(
        """
        SELECT * FROM resume_positions
        WHERE finished = 0 AND position_ms > 0
          AND media_id NOT IN (SELECT media_id FROM continue_hidden)
        ORDER BY updated_ms DESC
        LIMIT 10
        """,
    )
    fun observeContinueWatching(): Flow<List<ResumePositionEntity>>

    @Query("SELECT * FROM resume_positions ORDER BY updated_ms DESC LIMIT 1")
    suspend fun getLatest(): ResumePositionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ResumePositionEntity)
}

@Dao
interface HistoryDao {

    @Query("SELECT * FROM history_entries ORDER BY started_ms DESC")
    fun observeAll(): Flow<List<HistoryEntryEntity>>

    @Query("SELECT DISTINCT media_id FROM history_entries")
    fun observeWatchedMediaIds(): Flow<List<String>>

    @Query("SELECT media_id, MAX(started_ms) AS last_played FROM history_entries GROUP BY media_id")
    fun observeLastPlayedTimes(): Flow<List<LastPlayedProjection>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntryEntity): Long

    @Query("UPDATE history_entries SET ended_ms = :endedMs, last_position_ms = :lastPositionMs WHERE id = :id")
    suspend fun updateEnd(id: Long, endedMs: Long, lastPositionMs: Long)
}

data class LastPlayedProjection(
    val media_id: String,
    val last_played: Long,
)
