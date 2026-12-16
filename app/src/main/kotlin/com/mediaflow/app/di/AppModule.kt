package com.mediaflow.app.di

import com.mediaflow.app.core.common.AppDispatchers
import com.mediaflow.app.core.common.DispatcherProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindDispatcherProvider(impl: AppDispatchers): DispatcherProvider
}
