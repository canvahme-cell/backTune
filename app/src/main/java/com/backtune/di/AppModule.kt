package com.backtune.di

import com.backtune.core.DefaultDispatcherProvider
import com.backtune.core.DispatcherProvider
import com.backtune.extraction.RoutingStreamExtractor
import com.backtune.extraction.StreamExtractor
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindStreamExtractor(impl: RoutingStreamExtractor): StreamExtractor

    companion object {
        @Provides
        @Singleton
        fun provideDispatcherProvider(): DispatcherProvider = DefaultDispatcherProvider()
    }
}
