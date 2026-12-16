package com.mediaflow.app.data.db.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.mediaflow.app.data.db.entities.BookmarkEntity
import com.mediaflow.app.data.db.entities.ContinueHiddenEntity
import com.mediaflow.app.data.db.entities.FavoriteEntity
import com.mediaflow.app.data.db.entities.FolderGrantEntity
import com.mediaflow.app.data.db.entities.HistoryEntryEntity
import com.mediaflow.app.data.db.entities.MediaItemEntity
import com.mediaflow.app.data.db.entities.NetworkLinkEntity
import com.mediaflow.app.data.db.entities.NetworkShareEntity
import com.mediaflow.app.data.db.entities.PlaylistEntity
import com.mediaflow.app.data.db.entities.PlaylistItemEntity
import com.mediaflow.app.data.db.entities.ResumePositionEntity
import com.mediaflow.app.data.db.entities.SkipMarkerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {

    @Query("SELECT * FROM media_items WHERE is_missing = 0 AND mime_type LIKE 'video/%'")
    fun observeVideos(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE is_missing = 0 AND mime_type LIKE 'image/%'")
    fun observeImages(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE source_type = :sourceType")
    suspend fun getBySourceType(sourceType: String): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Query("UPDATE media_items SET display_name = :newName WHERE id = :id")
    suspend fun updateDisplayName(id: String, newName: String)

    @Query("UPDATE media_items SET is_missing = 1 WHERE id IN (:ids)")
    suspend fun markMissing(ids: List<String>)

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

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

    @Query("DELETE FROM resume_positions WHERE media_id IN (:mediaIds)")
    suspend fun deleteByMediaIds(mediaIds: List<String>)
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

    @Query("DELETE FROM history_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history_entries WHERE media_id IN (:mediaIds)")
    suspend fun deleteByMediaIds(mediaIds: List<String>)

    @Query("DELETE FROM history_entries")
    suspend fun clearAll()
}

data class LastPlayedProjection(
    val media_id: String,
    val last_played: Long,
)

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks WHERE media_id = :mediaId ORDER BY position_ms ASC")
    fun observeForMedia(mediaId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("UPDATE bookmarks SET label = :label WHERE id = :id")
    suspend fun rename(id: Long, label: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE media_id IN (:mediaIds)")
    suspend fun deleteByMediaIds(mediaIds: List<String>)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}

@Dao
interface FavoriteDao {

    @Query("SELECT * FROM favorites ORDER BY added_ms DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE media_id = :mediaId)")
    fun observeIsFavorite(mediaId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE media_id = :mediaId")
    suspend fun delete(mediaId: String)

    @Query("DELETE FROM favorites WHERE media_id IN (:mediaIds)")
    suspend fun deleteByMediaIds(mediaIds: List<String>)
}

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlists ORDER BY sort_index ASC, created_ms DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :newName WHERE id = :id")
    suspend fun renamePlaylist(id: Long, newName: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT * FROM playlist_items WHERE playlist_id = :playlistId ORDER BY position ASC")
    fun observeItems(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlist_id = :playlistId AND media_id = :mediaId")
    suspend fun removeItem(playlistId: Long, mediaId: String)

    @Query("DELETE FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun clearPlaylistItems(playlistId: Long)

    @Query("DELETE FROM playlist_items WHERE media_id IN (:mediaIds)")
    suspend fun deleteMediaFromAll(mediaIds: List<String>)
}

@Dao
interface SkipMarkerDao {

    @Query("SELECT * FROM skip_markers WHERE media_id = :mediaId LIMIT 1")
    fun observeForMedia(mediaId: String): Flow<SkipMarkerEntity?>

    @Query("SELECT * FROM skip_markers WHERE media_id = :mediaId LIMIT 1")
    suspend fun getForMedia(mediaId: String): SkipMarkerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(marker: SkipMarkerEntity)

    @Query("DELETE FROM skip_markers WHERE media_id = :mediaId")
    suspend fun deleteForMedia(mediaId: String)
}

@Dao
interface NetworkShareDao {

    @Query("SELECT * FROM network_shares ORDER BY created_ms DESC")
    fun observeAll(): Flow<List<NetworkShareEntity>>

    @Query("SELECT * FROM network_shares WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NetworkShareEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(share: NetworkShareEntity): Long

    @Query("UPDATE network_shares SET password_cipher = NULL, password_iv = NULL WHERE id = :id")
    suspend fun clearPassword(id: Long)

    @Query("DELETE FROM network_shares WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface NetworkLinkDao {

    @Query("SELECT * FROM network_links ORDER BY created_ms DESC")
    fun observeAll(): Flow<List<NetworkLinkEntity>>

    @Query("SELECT * FROM network_links WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NetworkLinkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(link: NetworkLinkEntity): Long

    @Query("DELETE FROM network_links WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FolderGrantDao {

    @Query("SELECT * FROM folder_grants ORDER BY added_ms DESC")
    fun observeAll(): Flow<List<FolderGrantEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(grant: FolderGrantEntity)

    @Query("DELETE FROM folder_grants WHERE tree_uri = :treeUri")
    suspend fun delete(treeUri: String)
}

@Dao
interface ContinueHiddenDao {

    @Query("SELECT media_id FROM continue_hidden")
    fun observeHiddenIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun hide(entry: ContinueHiddenEntity)

    @Query("DELETE FROM continue_hidden WHERE media_id = :mediaId")
    suspend fun unhide(mediaId: String)
}
