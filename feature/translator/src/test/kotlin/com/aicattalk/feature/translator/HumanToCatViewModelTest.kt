package com.aicattalk.feature.translator

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.ConnectionState
import com.aicattalk.core.model.ConversationSummary
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.HistoryFilter
import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SoundAsset
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.audio.AudioPlayer
import com.aicattalk.domain.audio.PlaybackRequest
import com.aicattalk.domain.intent.CatResponsePlanner
import com.aicattalk.domain.intent.IntentClassifier
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.speech.AiInterpretationClient
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import com.aicattalk.domain.speech.AiIntentResult
import com.aicattalk.domain.speech.SpeechRecognizerService
import com.aicattalk.domain.speech.SpeechResult
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.speech.TtsResult
import com.aicattalk.domain.usecase.PlaybackCatalog
import com.aicattalk.domain.usecase.PlayedAsset
import com.aicattalk.domain.usecase.SpeakCatResponseUseCase
import com.aicattalk.domain.usecase.TranslateHumanToCatUseCase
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

/**
 * Collaborator-level test for the human→cat screen.
 *
 * Hand-written fakes (no mocking framework) so the file doubles as documentation
 * of exactly which contracts the screen depends on. Every fake implements the
 * real interface from `domain`, so an API rename breaks this test at compile
 * time — which is the point.
 */
class HumanToCatViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ------------------------------------------------------------------ fakes

    private class FakeSettings(
        initial: UserSettings = UserSettings()
    ) : SettingsRepository {
        private val state = MutableStateFlow(initial)
        override val settings: Flow<UserSettings> = state
        override suspend fun current(): UserSettings = state.value
        override suspend fun update(transform: (UserSettings) -> UserSettings) {
            state.value = transform(state.value)
        }
        override suspend fun setApiKey(key: String) = Unit
        override suspend fun hasApiKey() = false
        override suspend fun apiKey(): String? = null
        override suspend fun clearApiKey() = Unit
    }

    private class FakeSpeech(private val result: SpeechResult) : SpeechRecognizerService {
        override fun isAvailable(language: SupportedLanguage) = true
        override suspend fun listenOnce(language: SupportedLanguage, timeoutMs: Long) = result
        override fun cancel() = Unit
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
        override suspend fun lastTurns(limit: Int) = saved.reversed().take(limit)
    }

    private class FakeProfiles : CatProfileRepository {
        override fun observeProfiles() = flowOf(emptyList<CatProfile>())
        override fun observeActiveProfile() = flowOf<CatProfile?>(null)
        override suspend fun activeProfile(): CatProfile? = null
        override suspend fun getById(id: Long): CatProfile? = null
        override suspend fun upsert(profile: CatProfile): Long = 1L
        override suspend fun delete(id: Long) = Unit
        override suspend fun setActive(id: Long) = Unit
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

    private class FakeCatalog : PlaybackCatalog {
        override fun pickRotating(
            vocalization: CatVocalization,
            previousAssetId: String?,
            seed: Int
        ) = PlayedAsset("clip-$seed", "cat_sounds/clip-$seed.wav")
    }

    private class FakePlayer : AudioPlayer {
        val sequences = mutableListOf<List<PlaybackRequest>>()
        override suspend fun playAsset(
            assetPath: String,
            volume: Float,
            speed: Float,
            pitchFactor: Float
        ): Boolean = true
        override suspend fun playFile(path: String, volume: Float, speed: Float): Boolean = true
        override suspend fun playSequence(
            requests: List<PlaybackRequest>,
            volume: Float,
            speed: Float
        ) {
            sequences += requests
        }
        override fun stop() = Unit
        override fun release() = Unit
    }

    private class OfflineAi : AiInterpretationClient {
        override val isConfigured = false
        override suspend fun interpret(request: AiInterpretationRequest) =
            AiInterpretationResponse.NotConfigured
        override suspend fun classifyHumanIntent(text: String, language: SupportedLanguage):
            AiIntentResult? = null
    }

    private fun viewModel(
        speech: SpeechRecognizerService = FakeSpeech(SpeechResult.NoMatch),
        conversations: FakeConversations = FakeConversations(),
        tts: FakeTts = FakeTts(),
        player: FakePlayer = FakePlayer(),
        settings: UserSettings = UserSettings()
    ): HumanToCatViewModel = HumanToCatViewModel(
        settingsRepository = FakeSettings(settings),
        speechRecognizer = speech,
        translateUseCase = TranslateHumanToCatUseCase(
            IntentClassifier(),
            CatResponsePlanner(),
            OfflineAi()
        ),
        speakUseCase = SpeakCatResponseUseCase(player, FakeCatalog()),
        conversationRepository = conversations,
        profileRepository = FakeProfiles(),
        tts = tts
    )

    // ------------------------------------------------------------------ tests

    @Test
    fun `typed sentence produces a plan, plays audio and speaks the gloss`() =
        runTest(dispatcher) {
            val conversations = FakeConversations()
            val tts = FakeTts()
            val player = FakePlayer()
            val vm = viewModel(conversations = conversations, tts = tts, player = player)

            vm.submitTyped("let's play")
            advanceUntilIdle()

            val state = vm.state.value
            assertThat(state.plan?.intent).isEqualTo(HumanIntent.PLAY)
            assertThat(state.error).isNull()
            assertThat(state.isProcessing).isFalse()
            assertThat(state.isPlaying).isFalse()
            // PLAY is a two-vocalisation recipe (excited chirp → playful meow), so a
            // single typed sentence yields ONE sequence containing every clip.
            assertThat(player.sequences).hasSize(1)
            val planned = state.plan?.vocalizations.orEmpty()
            assertThat(planned).isNotEmpty()
            assertThat(player.sequences.single()).hasSize(planned.size)
            assertThat(state.playedAssets).hasSize(planned.size)
            assertThat(tts.spoken).hasSize(1)
            assertThat(conversations.saved).hasSize(1)
            assertThat(conversations.saved.first().userText).isEqualTo("let's play")
        }

    @Test
    fun `recognition failure surfaces a recoverable error and stops listening`() =
        runTest(dispatcher) {
            val vm = viewModel(speech = FakeSpeech(SpeechResult.NoMatch))
            vm.startListening()
            advanceUntilIdle()
            assertThat(vm.state.value.error).isEqualTo(CatTalkError.SpeechNotRecognized)
            assertThat(vm.state.value.isListening).isFalse()
        }

    @Test
    fun `permission denial maps to the microphone error`() = runTest(dispatcher) {
        val vm = viewModel(speech = FakeSpeech(SpeechResult.PermissionDenied))
        vm.startListening()
        advanceUntilIdle()
        assertThat(vm.state.value.error).isEqualTo(CatTalkError.MicPermissionDenied)
        assertThat(vm.state.value.isListening).isFalse()
    }

    @Test
    fun `blank typed input is ignored`() = runTest(dispatcher) {
        val player = FakePlayer()
        val vm = viewModel(player = player)
        vm.submitTyped("   ")
        advanceUntilIdle()
        assertThat(vm.state.value.plan).isNull()
        assertThat(player.sequences).isEmpty()
    }

    @Test
    fun `new conversation resets the transcript but keeps history`() =
        runTest(dispatcher) {
            val conversations = FakeConversations()
            val vm = viewModel(conversations = conversations)
            vm.submitTyped("hello")
            advanceUntilIdle()
            val firstId = vm.state.value.conversationId

            vm.newConversation()

            assertThat(vm.state.value.transcript).isEmpty()
            assertThat(vm.state.value.plan).isNull()
            assertThat(vm.state.value.conversationId).isNotEqualTo(firstId)
            assertThat(conversations.saved).hasSize(1)
        }

    @Test
    fun `cloud enabled but unconsented still resolves offline`() = runTest(dispatcher) {
        // Design invariant: enabling cloud AI is not consent. Until the privacy
        // switch is on, the use case must never reach the network - and the local
        // intent path must still produce a usable plan.
        val vm = viewModel(settings = UserSettings(cloudAiEnabled = true, cloudConsentGranted = false))
        vm.submitTyped("are you hungry?")
        advanceUntilIdle()
        assertThat(vm.state.value.plan?.intent).isEqualTo(HumanIntent.FOOD)
        assertThat(vm.state.value.plan?.vocalizations).isNotEmpty()
        assertThat(vm.state.value.error).isNull()
    }

    @Test
    fun `cloud consent on a broken client still yields a plan and no error banner`() =
        runTest(dispatcher) {
            val vm = viewModel(
                settings = UserSettings(cloudAiEnabled = true, cloudConsentGranted = true)
            )
            vm.submitTyped("good morning")
            advanceUntilIdle()
            assertThat(vm.state.value.plan?.intent).isEqualTo(HumanIntent.GOOD_MORNING)
            assertThat(vm.state.value.error).isNull()
        }
}
