package com.mediaflow.app.di

import android.content.Context
import androidx.room.Room
import com.mediaflow.app.data.db.MediaFlowDatabase
import com.mediaflow.app.data.db.daos.BookmarkDao
import com.mediaflow.app.data.db.daos.ContinueHiddenDao
import com.mediaflow.app.data.db.daos.FavoriteDao
import com.mediaflow.app.data.db.daos.FolderGrantDao
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.NetworkLinkDao
import com.mediaflow.app.data.db.daos.NetworkShareDao
import com.mediaflow.app.data.db.daos.PlaylistDao
import com.mediaflow.app.data.db.daos.ResumeDao
import com.mediaflow.app.data.db.daos.SkipMarkerDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): MediaFlowDatabase = Room.databaseBuilder(
        context,
        MediaFlowDatabase::class.java,
        "mediaflow.db",
    ).build()

    @Provides fun provideMediaItemDao(db: MediaFlowDatabase): MediaItemDao = db.mediaItemDao()
    @Provides fun provideResumeDao(db: MediaFlowDatabase): ResumeDao = db.resumeDao()
    @Provides fun provideHistoryDao(db: MediaFlowDatabase): HistoryDao = db.historyDao()
    @Provides fun provideBookmarkDao(db: MediaFlowDatabase): BookmarkDao = db.bookmarkDao()
    @Provides fun provideFavoriteDao(db: MediaFlowDatabase): FavoriteDao = db.favoriteDao()
    @Provides fun providePlaylistDao(db: MediaFlowDatabase): PlaylistDao = db.playlistDao()
    @Provides fun provideSkipMarkerDao(db: MediaFlowDatabase): SkipMarkerDao = db.skipMarkerDao()
    @Provides fun provideNetworkShareDao(db: MediaFlowDatabase): NetworkShareDao = db.networkShareDao()
    @Provides fun provideNetworkLinkDao(db: MediaFlowDatabase): NetworkLinkDao = db.networkLinkDao()
    @Provides fun provideFolderGrantDao(db: MediaFlowDatabase): FolderGrantDao = db.folderGrantDao()
    @Provides fun provideContinueHiddenDao(db: MediaFlowDatabase): ContinueHiddenDao = db.continueHiddenDao()
}
