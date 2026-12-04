package com.aicattalk.feature.translator

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.ConversationSummary
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.HistoryFilter
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.MoodInterpretation
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.UserSettings
import com.aicattalk.core.model.WeightedSound
import com.aicattalk.domain.audio.AudioRecorder
import com.aicattalk.domain.audio.CatSoundClassifier
import com.aicattalk.domain.audio.FeatureExtractor
import com.aicattalk.domain.audio.RecordingAbortedException
import com.aicattalk.domain.audio.RecordingFailure
import com.aicattalk.domain.audio.RecordingResult
import com.aicattalk.domain.interpretation.AiResponseValidator
import com.aicattalk.domain.interpretation.RuleBasedInterpreter
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.speech.AiInterpretationClient
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import com.aicattalk.domain.speech.AiIntentResult
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.speech.TtsResult
import com.aicattalk.domain.storage.AudioStorageContract
import com.aicattalk.domain.usecase.AnalyzeCatAudioUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Cat → Human screen behaviour, with the real interpreter and validator
 * (pure Kotlin) and fakes only for hardware, storage and network.
 */
class CatToHumanViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val features = AcousticFeatures(
        durationMs = 900, sampleRate = 44_100, rmsEnergy = 0.28f, peakAmplitude = 0.8f,
        fundamentalHz = 620f, pitchVariation = 0.14f, spectralCentroidHz = 1_100f,
        spectralBandwidthHz = 800f, zeroCrossingRate = 0.10f, mfcc = List(13) { 0f },
        voicedRatio = 0.92f, burstCount = 1, energyVariation = 0.11f
    )

    private val meow = SoundClassification(
        soundType = CatSoundType.MEOW,
        confidence = 0.78f,
        alternatives = listOf(WeightedSound(CatSoundType.PURR, 0.12f)),
        features = features,
        modelVersion = "test"
    )

    // ------------------------------------------------------------------ fakes

    private class StubExtractor(private val f: AcousticFeatures) : FeatureExtractor {
        override fun extract(samples: ShortArray, sampleRate: Int) = f
    }

    private class StubClassifier(private val c: SoundClassification) : CatSoundClassifier {
        override val modelVersion = c.modelVersion
        override val isTrainedModelAvailable = false
        override suspend fun classify(
            features: AcousticFeatures,
            samples: ShortArray,
            sampleRate: Int
        ) = c
        override fun release() = Unit
    }

    private class FakeRecorder(
        private val result: RecordingResult? = null,
        private val failure: RecordingFailure? = null
    ) : AudioRecorder {
        var stopCalled = false
        override fun isRecording() = false
        override suspend fun record(
            maxDurationMs: Long,
            silenceDetection: Boolean,
            silenceThresholdDb: Float,
            silenceTailMs: Int,
            onEvent: (com.aicattalk.domain.audio.RecordingEvent) -> Unit
        ): RecordingResult {
            if (failure != null) throw RecordingAbortedException(failure)
            return result ?: throw RecordingAbortedException(RecordingFailure.EMPTY_AUDIO)
        }
        override fun stop() { stopCalled = true }
        override fun release() = Unit
    }

    private class FakeStorage(private val consent: Boolean) : AudioStorageContract {
        val savedCount = mutableListOf<Boolean>()
        override fun saveRecording(
            samples: ShortArray,
            sampleRate: Int,
            conversationId: String,
            consentGiven: Boolean
        ): AudioStorageContract.SavedRecording? {
            savedCount += consentGiven
            return if (consentGiven && consent) {
                AudioStorageContract.SavedRecording(File("/tmp/x.wav"), "/tmp/x.wav")
            } else null
        }
        override fun totalBytes() = 0L
        override fun clearAllRecordings() = 0
        override fun clearCache() = 0L
        override fun cacheSizeBytes() = 0L
        override fun exportSummary(content: String, catName: String?, language: SupportedLanguage) =
            File("/tmp/export.txt")
        override fun exists(path: String) = false
    }

    private class FakeTts : TextToSpeechService {
        val spoken = mutableListOf<String>()
        override suspend fun speak(text: String, language: SupportedLanguage, rate: Float): TtsResult {
            spoken += text
            return TtsResult.Spoken
        }
        override suspend fun isLanguageInstalled(language: SupportedLanguage) = true
        override fun stop() = Unit
        override fun release() = Unit
    }

    private class FakeConversations : ConversationRepository {
        val saved = mutableListOf<ConversationTurn>()
        override fun observeRecentTurns(limit: Int) = flowOf(emptyList<ConversationTurn>())
        override fun observeSummaries(limit: Int) = flowOf(emptyList<ConversationSummary>())
        override fun observeTurnsForConversation(conversationId: String) =
            flowOf(emptyList<ConversationTurn>())
        override suspend fun search(filter: HistoryFilter) = emptyList<ConversationTurn>()
        override suspend fun saveTurn(turn: ConversationTurn): Long {
            saved += turn
            return saved.size.toLong()
        }
        override suspend fun toggleFavorite(id: Long, favorite: Boolean) = Unit
        override suspend fun deleteTurn(id: Long) = Unit
        override suspend fun deleteConversation(conversationId: String) = Unit
        override suspend fun clearAll() = Unit
        override suspend fun countTurns() = saved.size
        override suspend fun lastTurns(limit: Int) = saved.takeLast(limit)
    }

    private class FakeProfiles : CatProfileRepository {
        override fun observeProfiles() = flowOf(emptyList<CatProfile>())
        override fun observeActiveProfile() = flowOf<CatProfile?>(null)
        override suspend fun activeProfile(): CatProfile? = null
        override suspend fun getById(id: Long): CatProfile? = null
        override suspend fun upsert(profile: CatProfile) = 1L
        override suspend fun delete(id: Long) = Unit
        override suspend fun setActive(id: Long) = Unit
    }

    private class FakeSettings(private val value: UserSettings = UserSettings()) : SettingsRepository {
        private val state = MutableStateFlow(value)
        override val settings: Flow<UserSettings> = state
        override suspend fun current() = state.value
        override suspend fun update(transform: (UserSettings) -> UserSettings) {
            state.value = transform(state.value)
        }
        override suspend fun setApiKey(key: String) = Unit
        override suspend fun hasApiKey() = false
        override suspend fun apiKey(): String? = null
        override suspend fun clearApiKey() = Unit
    }

    private class OfflineAi : AiInterpretationClient {
        override val isConfigured = false
        override suspend fun interpret(request: AiInterpretationRequest) =
            AiInterpretationResponse.NotConfigured
        override suspend fun classifyHumanIntent(text: String, language: SupportedLanguage):
            AiIntentResult? = null
    }

    private fun viewModel(
        recorder: AudioRecorder,
        classification: SoundClassification = meow,
        storage: AudioStorageContract = FakeStorage(consent = false),
        settings: UserSettings = UserSettings(),
        tts: FakeTts = FakeTts(),
        conversations: FakeConversations = FakeConversations()
    ) = CatToHumanViewModel(
        recorder = recorder,
        classifier = StubClassifier(classification),
        analyzeUseCase = AnalyzeCatAudioUseCase(
            StubExtractor(features), StubClassifier(classification),
            RuleBasedInterpreter(), AiResponseValidator(), OfflineAi()
        ),
        settingsRepository = FakeSettings(settings),
        profileRepository = FakeProfiles(),
        conversationRepository = conversations,
        audioStorage = storage,
        tts = tts
    )

    private fun result(samples: Int = 44_100, ms: Long = 1000) =
        RecordingResult(ShortArray(samples) { 1000 }, 44_100, ms)

    // ------------------------------------------------------------------ tests

    @Test
    fun `recording produces an interpretation and persists the turn`() = runTest(dispatcher) {
        val conversations = FakeConversations()
        val vm = viewModel(FakeRecorder(result()), conversations = conversations)

        vm.startRecording()
        advanceUntilIdle()

        val state = vm.state.value
        assertThat(state.isRecording).isFalse()
        assertThat(state.isAnalyzing).isFalse()
        assertThat(state.classification?.soundType).isEqualTo(CatSoundType.MEOW)
        assertThat(state.interpretation?.mood).isNotNull()
        assertThat(state.interpretation?.source).isEqualTo(InterpretationSource.RULE_BASED)
        assertThat(conversations.saved).hasSize(1)
        assertThat(conversations.saved.first().direction)
            .isEqualTo(com.aicattalk.core.model.TurnDirection.CAT_TO_HUMAN)
    }

    @Test
    fun `no audio saved unless the user opted in`() = runTest(dispatcher) {
        val storage = FakeStorage(consent = false)
        val vm = viewModel(FakeRecorder(result()), storage = storage)
        vm.startRecording()
        advanceUntilIdle()
        assertThat(storage.savedCount).containsExactly(false)
        assertThat(vm.state.value.savedAudioPath).isNull()
    }

    @Test
    fun `audio is saved when the opt-in setting is on`() = runTest(dispatcher) {
        val storage = FakeStorage(consent = true)
        val vm = viewModel(
            FakeRecorder(result()), storage = storage,
            settings = UserSettings(saveRecordings = true)
        )
        vm.startRecording()
        advanceUntilIdle()
        assertThat(vm.state.value.savedAudioPath).isNotNull()
    }

    @Test
    fun `silent capture reports empty audio and never invents a mood`() =
        runTest(dispatcher) {
            val vm = viewModel(FakeRecorder(result(samples = 2_000, ms = 45)))
            vm.startRecording()
            advanceUntilIdle()
            assertThat(vm.state.value.error).isEqualTo(CatTalkError.EmptyAudio)
            assertThat(vm.state.value.interpretation).isNull()
        }

    @Test
    fun `recorder permission failure maps to the typed error`() = runTest(dispatcher) {
        val vm = viewModel(FakeRecorder(failure = RecordingFailure.PERMISSION_DENIED))
        vm.startRecording()
        advanceUntilIdle()
        assertThat(vm.state.value.error).isEqualTo(CatTalkError.MicPermissionDenied)
        assertThat(vm.state.value.isRecording).isFalse()
    }

    @Test
    fun `too-noisy capture maps to its own error`() = runTest(dispatcher) {
        val vm = viewModel(FakeRecorder(failure = RecordingFailure.TOO_NOISY))
        vm.startRecording()
        advanceUntilIdle()
        assertThat(vm.state.value.error).isEqualTo(CatTalkError.TooNoisy)
    }

    @Test
    fun `low confidence classification yields Unknown and no interpretation text`() =
        runTest(dispatcher) {
            val unsure = meow.copy(confidence = 0.18f)
            val conversations = FakeConversations()
            val vm = viewModel(
                FakeRecorder(result()), classification = unsure, conversations = conversations
            )
            vm.startRecording()
            advanceUntilIdle()
            assertThat(vm.state.value.interpretation?.mood).isEqualTo(CatMood.UNKNOWN)
            assertThat(vm.state.value.error).isEqualTo(CatTalkError.LowConfidence)
            assertThat(vm.state.value.classification?.confidence).isLessThan(0.3f)
            // The audio WAS analysed, so the attempt is recorded - but with no
            // invented interpretation text.
            assertThat(conversations.saved).hasSize(1)
            assertThat(conversations.saved.first().interpretation).isNull()
            assertThat(conversations.saved.first().mood).isEqualTo(CatMood.UNKNOWN)
        }

    @Test
    fun `model availability is reported honestly`() = runTest(dispatcher) {
        val vm = viewModel(FakeRecorder(result()))
        assertThat(vm.state.value.modelAvailable).isFalse()
    }

    @Test
    fun `stopRecording forwards to the recorder`() = runTest(dispatcher) {
        val recorder = FakeRecorder(result())
        val vm = viewModel(recorder)
        vm.stopRecording()
        assertThat(recorder.stopCalled).isTrue()
    }
}
