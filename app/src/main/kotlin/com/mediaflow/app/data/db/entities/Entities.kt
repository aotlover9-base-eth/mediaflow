package com.mediaflow.app.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "media_items")
data class MediaItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_uri") val sourceUri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "folder_name") val folderName: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "frame_rate") val frameRate: Float,
    @ColumnInfo(name = "video_codec") val videoCodec: String,
    @ColumnInfo(name = "audio_codec") val audioCodec: String,
    @ColumnInfo(name = "hdr_type") val hdrType: String,
    @ColumnInfo(name = "date_added_ms") val dateAddedMs: Long,
    @ColumnInfo(name = "date_modified_ms") val dateModifiedMs: Long,
    @ColumnInfo(name = "last_seen_ms") val lastSeenMs: Long,
    @ColumnInfo(name = "is_missing") val isMissing: Boolean = false,
)

@Entity(tableName = "resume_positions")
data class ResumePositionEntity(
    @PrimaryKey @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "updated_ms") val updatedMs: Long,
    val finished: Boolean,
)

@Entity(
    tableName = "history_entries",
    indices = [Index(value = ["media_id"]), Index(value = ["started_ms"])],
)
data class HistoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "started_ms") val startedMs: Long,
    @ColumnInfo(name = "ended_ms") val endedMs: Long,
    @ColumnInfo(name = "last_position_ms") val lastPositionMs: Long,
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["media_id"])],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    val label: String,
    @ColumnInfo(name = "thumbnail_path") val thumbnailPath: String?,
    @ColumnInfo(name = "created_ms") val createdMs: Long,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "added_ms") val addedMs: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "created_ms") val createdMs: Long,
    @ColumnInfo(name = "sort_index") val sortIndex: Int,
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["playlist_id"]), Index(value = ["media_id"])],
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "media_id") val mediaId: String,
    val position: Int,
)

@Entity(tableName = "skip_markers")
data class SkipMarkerEntity(
    @PrimaryKey @ColumnInfo(name = "media_id") val mediaId: String,
    @ColumnInfo(name = "intro_start_ms") val introStartMs: Long?,
    @ColumnInfo(name = "intro_end_ms") val introEndMs: Long?,
    @ColumnInfo(name = "credits_start_ms") val creditsStartMs: Long?,
)

@Entity(tableName = "network_shares")
data class NetworkShareEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "share_type") val shareType: String,
    val host: String,
    val port: Int,
    @ColumnInfo(name = "share_path") val sharePath: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val username: String?,
    @ColumnInfo(name = "password_cipher") val passwordCipher: String?,
    @ColumnInfo(name = "password_iv") val passwordIv: String?,
    @ColumnInfo(name = "created_ms") val createdMs: Long,
)

@Entity(tableName = "network_links")
data class NetworkLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val url: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "link_kind") val linkKind: String,
    @ColumnInfo(name = "allow_untrusted_cert") val allowUntrustedCert: Boolean = false,
    @ColumnInfo(name = "created_ms") val createdMs: Long,
)

@Entity(tableName = "folder_grants")
data class FolderGrantEntity(
    @PrimaryKey @ColumnInfo(name = "tree_uri") val treeUri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "added_ms") val addedMs: Long,
)

@Entity(tableName = "continue_hidden")
data class ContinueHiddenEntity(
    @PrimaryKey @ColumnInfo(name = "media_id") val mediaId: String,
)
