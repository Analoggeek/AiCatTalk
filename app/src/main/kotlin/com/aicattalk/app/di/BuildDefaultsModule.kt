package com.aicattalk.app.di

import com.aicattalk.app.BuildConfig
import com.aicattalk.domain.config.BuildTimeAiDefaults
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object BuildDefaultsModule {
    @Provides
    @Singleton
    fun provideAiDefaults(): BuildTimeAiDefaults = object : BuildTimeAiDefaults {
        override val aiBaseUrl: String get() = BuildConfig.DEFAULT_AI_BASE_URL
        override val aiModel: String get() = BuildConfig.DEFAULT_AI_MODEL
    }
}
