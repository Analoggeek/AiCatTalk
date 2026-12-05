package com.aicattalk.data.di

import com.aicattalk.data.billing.BillingRepositoryImpl
import com.aicattalk.data.repository.CatalogPlaybackAdapter
import com.aicattalk.data.repository.CatProfileRepositoryImpl
import com.aicattalk.data.repository.ConversationRepositoryImpl
import com.aicattalk.data.repository.SettingsRepositoryImpl
import com.aicattalk.data.repository.SoundLibraryRepositoryImpl
import com.aicattalk.data.speech.AndroidSpeechRecognizerService
import com.aicattalk.data.speech.AndroidTtsService
import com.aicattalk.data.storage.AudioStorage
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.repository.SoundLibraryRepository
import com.aicattalk.domain.repository.SubscriptionRepository
import com.aicattalk.domain.speech.SpeechRecognizerService
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.storage.AudioStorageContract
import com.aicattalk.domain.usecase.PlaybackCatalog
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindingsModule {

    @Binds @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds @Singleton
    abstract fun bindCatProfileRepository(impl: CatProfileRepositoryImpl): CatProfileRepository

    @Binds @Singleton
    abstract fun bindConversationRepository(impl: ConversationRepositoryImpl): ConversationRepository

    @Binds @Singleton
    abstract fun bindSoundLibraryRepository(impl: SoundLibraryRepositoryImpl): SoundLibraryRepository

    @Binds @Singleton
    abstract fun bindSubscriptionRepository(impl: BillingRepositoryImpl): SubscriptionRepository

    @Binds @Singleton
    abstract fun bindSpeechRecognizer(impl: AndroidSpeechRecognizerService): SpeechRecognizerService

    @Binds @Singleton
    abstract fun bindTts(impl: AndroidTtsService): TextToSpeechService

    @Binds @Singleton
    abstract fun bindAudioStorage(impl: AudioStorage): AudioStorageContract

    @Binds @Singleton
    abstract fun bindPlaybackCatalog(impl: CatalogPlaybackAdapter): PlaybackCatalog
}
