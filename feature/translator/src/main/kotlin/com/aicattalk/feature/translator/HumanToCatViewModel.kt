package com.aicattalk.feature.translator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.model.CatIntentPlan
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.speech.SpeechRecognizerService
import com.aicattalk.domain.speech.SpeechResult
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.usecase.SpeakCatResponseUseCase
import com.aicattalk.domain.usecase.TranslateHumanToCatUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class HumanToCatUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val isPlaying: Boolean = false,
    val isSpeaking: Boolean = false,
    val transcript: String = "",
    val plan: CatIntentPlan? = null,
    val error: CatTalkError? = null,
    val listeningHint: String = "",
    val playedAssets: List<String> = emptyList(),
    val showPermissionRationale: Boolean = false,
    val conversationId: String = UUID.randomUUID().toString()
)

@HiltViewModel
class HumanToCatViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val speechRecognizer: SpeechRecognizerService,
    private val translateUseCase: TranslateHumanToCatUseCase,
    private val speakUseCase: SpeakCatResponseUseCase,
    private val conversationRepository: ConversationRepository,
    private val profileRepository: CatProfileRepository,
    private val tts: TextToSpeechService
) : ViewModel() {

    private val _state = MutableStateFlow(HumanToCatUiState())
    val state: StateFlow<HumanToCatUiState> = _state.asStateFlow()

    private var listenJob: Job? = null
    private var catProfile: CatProfile? = null
    private var settings: UserSettings = UserSettings()

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings = it }
        }
        viewModelScope.launch {
            catProfile = profileRepository.activeProfile()
        }
    }

    fun onPermissionDenied() {
        _state.update { it.copy(error = CatTalkError.MicPermissionDenied, isListening = false) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun dismissRationale() = _state.update { it.copy(showPermissionRationale = false) }

    /** Called by the UI once RECORD_AUDIO has been granted. */
    fun startListening() {
        if (_state.value.isListening) return
        _state.update { it.copy(isListening = true, error = null, transcript = "", plan = null, listeningHint = "Listening…") }
        listenJob?.cancel()
        listenJob = viewModelScope.launch {
            when (val result = speechRecognizer.listenOnce(settings.speechInputLanguage)) {
                is SpeechResult.Success -> {
                    _state.update { it.copy(isListening = false, transcript = result.text) }
                    translate(result.text)
                }
                SpeechResult.NoMatch -> _state.update {
                    it.copy(isListening = false, error = CatTalkError.SpeechNotRecognized)
                }
                SpeechResult.PermissionDenied -> onPermissionDenied()
                SpeechResult.RecognizerUnavailable -> _state.update {
                    it.copy(isListening = false, error = CatTalkError.UnsupportedLanguage(settings.speechInputLanguage))
                }
                is SpeechResult.LanguageUnavailable -> _state.update {
                    it.copy(isListening = false, error = CatTalkError.UnsupportedLanguage(result.language))
                }
                is SpeechResult.Error -> _state.update {
                    it.copy(isListening = false, error = CatTalkError.SpeechNotRecognized)
                }
            }
        }
    }

    fun stopListening() {
        speechRecognizer.cancel()
        listenJob?.cancel()
        _state.update { it.copy(isListening = false) }
    }

    fun onTranscriptChanged(text: String) = _state.update { it.copy(transcript = text) }

    /** Typed input path — works offline and without the recogniser. */
    fun submitTyped(text: String) {
        if (text.isBlank()) return
        _state.update { it.copy(transcript = text) }
        translate(text)
    }

    private fun translate(text: String) {
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, error = null) }
            val outcome = translateUseCase(
                text = text,
                language = settings.interpretationLanguage,
                cloudConsent = settings.cloudConsentGranted,
                preferCloud = settings.cloudAiEnabled
            )
            val plan = outcome.plan
            _state.update { it.copy(isProcessing = false, plan = plan) }

            // Persist the turn; audio is intentionally not stored for speech input.
            runCatching {
                conversationRepository.saveTurn(
                    ConversationTurn(
                        conversationId = _state.value.conversationId,
                        direction = TurnDirection.HUMAN_TO_CAT,
                        catProfileId = catProfile?.id,
                        userText = text,
                        detectedIntent = plan.intent,
                        userLanguage = settings.interpretationLanguage.code,
                        vocalization = plan.vocalizations.firstOrNull(),
                        source = if (outcome.aiRefined) com.aicattalk.core.model.InterpretationSource.CLOUD_MODEL
                        else com.aicattalk.core.model.InterpretationSource.RULE_BASED
                    )
                )
            }

            playPlan(plan)
        }
    }

    fun playPlan(plan: CatIntentPlan? = null) {
        // `return` is not allowed inside a default argument, so the fallback is
        // resolved in the body instead.
        val resolved = plan ?: _state.value.plan ?: return
        viewModelScope.launch {
            _state.update { it.copy(isPlaying = true) }
            val outcome = speakUseCase(resolved, settings)
            _state.update {
                it.copy(
                    isPlaying = false,
                    playedAssets = outcome.playedAssetIds,
                    error = if (!outcome.success) CatTalkError.PlaybackFailure else it.error
                )
            }
            // Speak the human-readable gloss so the user knows what was "said".
            // Language: the gloss is written in the interpretation language, so TTS
            // must use that one or it will mispronounce the text.
            _state.update { it.copy(isSpeaking = true) }
            runCatching { tts.speak(resolved.displayText, settings.interpretationLanguage, settings.ttsSpeed) }
            _state.update { it.copy(isSpeaking = false) }
        }
    }

    fun stopPlayback() {
        speakUseCase.stop()
        tts.stop()
        _state.update { it.copy(isPlaying = false, isSpeaking = false) }
    }

    fun newConversation() {
        stopPlayback()
        _state.update {
            it.copy(conversationId = UUID.randomUUID().toString(), transcript = "", plan = null, error = null)
        }
    }

    /** Re-plays the current sentence with a locally-classified intent (offline). */
    fun replayOffline() {
        val text = _state.value.transcript
        if (text.isBlank()) return
        viewModelScope.launch {
            val outcome = translateUseCase(text, settings.interpretationLanguage, cloudConsent = false, preferCloud = false)
            _state.update { it.copy(plan = outcome.plan) }
            playPlan(outcome.plan)
        }
    }

    /** Converts the current plan's intent into the chip label shown in the UI. */
    fun intentLabel(): String = _state.value.plan?.intent?.displayName ?: "—"

    override fun onCleared() {
        speechRecognizer.cancel()
        speakUseCase.stop()
        tts.stop()
        super.onCleared()
    }
}
