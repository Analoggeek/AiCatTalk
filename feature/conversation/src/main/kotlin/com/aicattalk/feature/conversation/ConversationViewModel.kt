package com.aicattalk.feature.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.designsystem.component.WaveformState
import com.aicattalk.core.model.CatIntentPlan
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.CloudUsage
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.InputMode
import com.aicattalk.core.model.MoodInterpretation
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.audio.AudioRecorder
import com.aicattalk.domain.audio.RecordingEvent
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.speech.SpeechRecognizerService
import com.aicattalk.domain.speech.SpeechResult
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.usecase.AnalyzeCatAudioUseCase
import com.aicattalk.domain.usecase.SpeakCatResponseUseCase
import com.aicattalk.domain.usecase.TranslateHumanToCatUseCase
import com.aicattalk.domain.storage.AudioStorageContract
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.delay

enum class TalkPhase { IDLE, LISTENING_HUMAN, THINKING, PLAYING_CAT, LISTENING_CAT, ANALYSING_CAT, DONE }

data class ConversationUiState(
    val conversationId: String = UUID.randomUUID().toString(),
    val phase: TalkPhase = TalkPhase.IDLE,
    val turns: List<ConversationTurn> = emptyList(),
    val interimText: String = "",
    val error: CatTalkError? = null,
    val handsFree: Boolean = false,
    val showMicIndicator: Boolean = false,
    val lastInterpretation: MoodInterpretation? = null,
    val lastClassification: SoundClassification? = null,
    val elapsedMs: Long = 0,
    val inputMode: InputMode = InputMode.SPEECH,
    val catName: String? = null
)

@HiltViewModel
class ConversationViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val speechRecognizer: SpeechRecognizerService,
    private val recorder: AudioRecorder,
    private val tts: TextToSpeechService,
    private val translate: TranslateHumanToCatUseCase,
    private val analyze: AnalyzeCatAudioUseCase,
    private val speak: SpeakCatResponseUseCase,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: CatProfileRepository,
    private val audioStorage: AudioStorageContract
) : ViewModel() {

    private val _state = MutableStateFlow(ConversationUiState())
    val state: StateFlow<ConversationUiState> = _state.asStateFlow()
    val waveform = WaveformState()

    private var settings = UserSettings()
    private var profile: CatProfile? = null
    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings = it }
        }
        viewModelScope.launch {
            profile = profileRepository.activeProfile()
            _state.update { it.copy(catName = profile?.name) }
        }
    }

    fun loadExisting(conversationId: String?) {
        if (conversationId.isNullOrBlank()) return
        _state.update { it.copy(conversationId = conversationId) }
        viewModelScope.launch {
            conversationRepository.observeTurnsForConversation(conversationId).collect { turns ->
                _state.update { it.copy(turns = turns) }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun toggleHandsFree() {
        val next = !_state.value.handsFree
        _state.update { it.copy(handsFree = next) }
        if (next && _state.value.phase == TalkPhase.IDLE) startHumanTurn()
    }

    /** Push-to-talk: the user holds/spoke, and we finish the turn. */
    fun onPushToTalk() {
        when (_state.value.phase) {
            TalkPhase.IDLE, TalkPhase.DONE -> startHumanTurn()
            TalkPhase.LISTENING_HUMAN -> finishHumanTurn()
            else -> Unit
        }
    }

    fun startHumanTurn() {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _state.update {
                it.copy(phase = TalkPhase.LISTENING_HUMAN, error = null, showMicIndicator = true, interimText = "")
            }
            when (val result = speechRecognizer.listenOnce(settings.speechInputLanguage)) {
                is SpeechResult.Success -> {
                    _state.update { it.copy(phase = TalkPhase.THINKING, interimText = result.text) }
                    handleHumanText(result.text)
                }
                SpeechResult.NoMatch -> _state.update {
                    it.copy(
                        phase = TalkPhase.DONE, showMicIndicator = false,
                        error = CatTalkError.SpeechNotRecognized
                    )
                }
                SpeechResult.PermissionDenied -> _state.update {
                    it.copy(phase = TalkPhase.DONE, showMicIndicator = false,
                        error = CatTalkError.MicPermissionDenied)
                }
                SpeechResult.RecognizerUnavailable -> _state.update {
                    it.copy(phase = TalkPhase.DONE, showMicIndicator = false,
                        error = CatTalkError.UnsupportedLanguage(settings.speechInputLanguage))
                }
                is SpeechResult.LanguageUnavailable -> _state.update {
                    it.copy(phase = TalkPhase.DONE, showMicIndicator = false,
                        error = CatTalkError.UnsupportedLanguage(result.language))
                }
                is SpeechResult.Error -> _state.update {
                    it.copy(phase = TalkPhase.DONE, showMicIndicator = false,
                        error = CatTalkError.SpeechNotRecognized)
                }
            }
        }
    }

    fun finishHumanTurn() {
        speechRecognizer.cancel()
        _state.update { it.copy(showMicIndicator = false) }
    }

    fun submitText(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(phase = TalkPhase.THINKING, interimText = text) }
            handleHumanText(text, InputMode.TYPED)
        }
    }

    private suspend fun handleHumanText(text: String, mode: InputMode = InputMode.SPEECH) {
        val outcome = translate(
            text = text,
            language = settings.interpretationLanguage,
            cloudConsent = settings.cloudConsentGranted,
            preferCloud = settings.cloudAiEnabled
        )
        persistHumanTurn(text, outcome.plan, outcome.aiRefined, mode)

        _state.update { it.copy(phase = TalkPhase.PLAYING_CAT) }
        speak(outcome.plan, settings)
        // Auto-advance to the cat's turn so the conversation flows.
        _state.update { it.copy(phase = TalkPhase.DONE, interimText = "", showMicIndicator = false) }
        if (_state.value.handsFree) startCatTurn()
    }

    private fun persistHumanTurn(text: String, plan: CatIntentPlan, aiRefined: Boolean, mode: InputMode) {
        viewModelScope.launch {
            conversationRepository.saveTurn(
                ConversationTurn(
                    conversationId = _state.value.conversationId,
                    direction = TurnDirection.HUMAN_TO_CAT,
                    catProfileId = profile?.id,
                    userText = text,
                    detectedIntent = plan.intent,
                    userLanguage = settings.interpretationLanguage.code,
                    vocalization = plan.vocalizations.firstOrNull(),
                    source = if (aiRefined) InterpretationSource.CLOUD_MODEL else InterpretationSource.RULE_BASED
                )
            )
            refreshTurns()
        }
    }

    fun startCatTurn() {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            waveform.clear()
            _state.update { it.copy(phase = TalkPhase.LISTENING_CAT, showMicIndicator = true, error = null) }
            val result = runCatching {
                recorder.record(
                    maxDurationMs = (settings.recordingMaxDurationSec * 1000L).coerceAtMost(12_000L),
                    silenceDetection = settings.autoSilenceDetection,
                    silenceThresholdDb = settings.silenceThresholdDb - (settings.microphoneSensitivity - 0.5f) * 16f,
                    silenceTailMs = settings.silenceTailMs
                ) { event ->
                    if (event is RecordingEvent.Progress) {
                        waveform.push(event.rmsDb)
                        _state.update { s -> s.copy(elapsedMs = event.elapsedMs) }
                    }
                }
            }.getOrNull()

            _state.update { it.copy(showMicIndicator = false) }
            if (result == null || result.samples.isEmpty()) {
                _state.update { it.copy(phase = TalkPhase.DONE, error = CatTalkError.EmptyAudio) }
                return@launch
            }

            // Persist only with explicit opt-in; the flag doubles as consent record.
            val savedRecording = audioStorage.saveRecording(
                samples = result.samples,
                sampleRate = result.sampleRate,
                conversationId = _state.value.conversationId,
                consentGiven = settings.saveRecordings
            )

            _state.update { it.copy(phase = TalkPhase.ANALYSING_CAT) }
            val analysis = analyze(
                samples = result.samples,
                sampleRate = result.sampleRate,
                language = settings.interpretationLanguage,
                catProfile = profile,
                recentMoods = _state.value.turns.mapNotNull { t -> t.mood }.takeLast(3),
                cloudConsent = settings.cloudConsentGranted,
                preferCloud = settings.cloudAiEnabled,
                recentContext = _state.value.turns.lastOrNull()?.userText,
                isPremium = settings.subscriptionTier == SubscriptionTier.PREMIUM,
                cloudUsageUsed = CloudUsage.usedInCurrentWindow(
                    settings, System.currentTimeMillis()
                )
            )
            if (analysis.cloudUsageCharged) {
                settingsRepository.update { current ->
                    val rolled = CloudUsage.recordUsage(current, System.currentTimeMillis())
                    current.copy(
                        usagePeriodStart = rolled.usagePeriodStart,
                        responsesUsedThisMonth = rolled.responsesUsedThisMonth
                    )
                }
            }

            _state.update {
                it.copy(
                    phase = TalkPhase.DONE,
                    lastInterpretation = analysis.interpretation,
                    lastClassification = analysis.classification,
                    error = when {
                        analysis.interpretation.mood == CatMood.UNKNOWN -> CatTalkError.LowConfidence
                        analysis.cloudError == "quota_exhausted" -> CatTalkError.RateLimited
                        else -> null
                    }
                )
            }

            conversationRepository.saveTurn(
                ConversationTurn(
                    conversationId = _state.value.conversationId,
                    direction = TurnDirection.CAT_TO_HUMAN,
                    catProfileId = profile?.id,
                    soundType = analysis.classification.soundType,
                    soundConfidence = analysis.classification.confidence,
                    mood = analysis.interpretation.mood,
                    moodConfidence = analysis.interpretation.confidence,
                    interpretation = analysis.interpretation.interpretation,
                    source = analysis.interpretation.source,
                    audioPath = savedRecording?.displayPath
                )
            )
            refreshTurns()

            analysis.interpretation.interpretation?.let { spoken ->
                tts.speak(spoken, settings.interpretationLanguage, settings.ttsSpeed)
            }
            if (_state.value.handsFree) {
                delay(600)
                startHumanTurn()
            }
        }
    }

    private suspend fun refreshTurns() {
        _state.update { s ->
            s.copy(turns = conversationRepository.lastTurns(40).reversed())
        }
    }

    /** Ends the cat recording now; the analysis coroutine continues with what it captured. */
    fun finishCatTurnEarly() {
        recorder.stop()
    }

    fun stopEverything() {
        speechRecognizer.cancel()
        recorder.stop()
        speak.stop()
        tts.stop()
        activeJob?.cancel()
        _state.update { it.copy(phase = TalkPhase.DONE, showMicIndicator = false) }
    }

    fun newConversation() {
        stopEverything()
        _state.update {
            ConversationUiState(catName = profile?.name, handsFree = false)
        }
    }

    override fun onCleared() {
        stopEverything()
        recorder.release()
        super.onCleared()
    }
}
