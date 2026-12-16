package com.mediaflow.app.di

import android.content.Context
import androidx.room.Room
import com.mediaflow.app.data.db.MediaFlowDatabase
import com.mediaflow.app.data.db.daos.HistoryDao
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.daos.ResumeDao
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

    @Provides
    fun provideMediaItemDao(database: MediaFlowDatabase): MediaItemDao = database.mediaItemDao()

    @Provides
    fun provideResumeDao(database: MediaFlowDatabase): ResumeDao = database.resumeDao()

    @Provides
    fun provideHistoryDao(database: MediaFlowDatabase): HistoryDao = database.historyDao()
}
