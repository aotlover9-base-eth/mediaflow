package com.mediaflow.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.ResumeDao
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

/**
 * Room database for MediaFlow (schema v1). Any future schema change requires an explicit Migration.
 */
@Database(
    entities = [
        MediaItemEntity::class,
        ResumePositionEntity::class,
        HistoryEntryEntity::class,
        BookmarkEntity::class,
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        SkipMarkerEntity::class,
        NetworkShareEntity::class,
        NetworkLinkEntity::class,
        FolderGrantEntity::class,
        ContinueHiddenEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class MediaFlowDatabase : RoomDatabase() {
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun resumeDao(): ResumeDao
    abstract fun historyDao(): HistoryDao
}
