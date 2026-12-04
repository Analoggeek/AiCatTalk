package com.aicattalk.core.audio.di

import com.aicattalk.core.audio.dsp.FeatureExtractorImpl
import com.aicattalk.core.audio.playback.AudioPlayerImpl
import com.aicattalk.core.audio.record.AudioRecorderImpl
import com.aicattalk.domain.audio.AudioPlayer
import com.aicattalk.domain.audio.AudioRecorder
import com.aicattalk.domain.audio.FeatureExtractor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AudioModule {
    @Binds @Singleton
    abstract fun bindRecorder(impl: AudioRecorderImpl): AudioRecorder

    @Binds @Singleton
    abstract fun bindPlayer(impl: AudioPlayerImpl): AudioPlayer

    @Binds @Singleton
    abstract fun bindFeatureExtractor(impl: FeatureExtractorImpl): FeatureExtractor
}
