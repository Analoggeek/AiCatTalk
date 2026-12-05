package com.aicattalk.core.ai.di

import com.aicattalk.core.ai.classifier.SignalHeuristicClassifier
import com.aicattalk.core.ai.classifier.TfliteCatSoundClassifier
import com.aicattalk.core.ai.cloud.CloudAiClient
import com.aicattalk.core.ai.connections.ConnectivityMonitor
import com.aicattalk.domain.audio.CatSoundClassifier
import com.aicattalk.domain.connectivity.ConnectivityMonitor as ConnectivityMonitorContract
import com.aicattalk.domain.speech.AiInterpretationClient
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AiBindingsModule {
    @Binds
    @Singleton
    abstract fun bindClassifier(impl: TfliteCatSoundClassifier): CatSoundClassifier

    @Binds
    @Singleton
    abstract fun bindAiClient(impl: CloudAiClient): AiInterpretationClient

    @Binds
    @Singleton
    abstract fun bindConnectivity(impl: ConnectivityMonitor): ConnectivityMonitorContract
}

