package com.mediaflow.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdateManifestUrl

/**
 * Provides update manifest endpoint configuration for S24 manual update checks.
 */
@Module
@InstallIn(SingletonComponent::class)
object UpdateModule {

    @Provides
    @Singleton
    @UpdateManifestUrl
    fun provideManifestUrl(): String =
        "https://raw.githubusercontent.com/aotlover9-base-eth/mediaflow/main/update/latest.json"
}
