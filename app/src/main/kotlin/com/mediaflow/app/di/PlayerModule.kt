package com.mediaflow.app.di

import com.mediaflow.app.player.engine.PlaybackEngine
import com.mediaflow.app.player.engine.libvlc.LibVlcEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerModule {

    @Binds
    @Singleton
    abstract fun bindDefaultPlaybackEngine(impl: LibVlcEngine): PlaybackEngine
}
