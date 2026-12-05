package com.aicattalk.feature.translator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.designsystem.component.WaveformState
import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.CloudUsage
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.MoodInterpretation
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.storage.AudioStorageContract
import com.aicattalk.domain.audio.AudioRecorder
import com.aicattalk.domain.audio.CatSoundClassifier
import com.aicattalk.domain.audio.RecordingEvent
import com.aicattalk.domain.audio.RecordingFailure
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.usecase.AnalyzeCatAudioUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class CatToHumanUiState(
    val isRecording: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isSpeaking: Boolean = false,
    val elapsedMs: Long = 0,
    val speechDetected: Boolean = false,
    val classification: SoundClassification? = null,
    val features: AcousticFeatures? = null,
    val interpretation: MoodInterpretation? = null,
    val error: CatTalkError? = null,
    val modelAvailable: Boolean = false,
    val usedCloud: Boolean = false,
    val conversationId: String = UUID.randomUUID().toString(),
    val savedAudioPath: String? = null
)

@HiltViewModel
class CatToHumanViewModel @Inject constructor(
    private val recorder: AudioRecorder,
    private val classifier: CatSoundClassifier,
    private val analyzeUseCase: AnalyzeCatAudioUseCase,
    private val settingsRepository: SettingsRepository,
    private val profileRepository: CatProfileRepository,
    private val conversationRepository: ConversationRepository,
    private val audioStorage: AudioStorageContract,
    private val tts: TextToSpeechService
) : ViewModel() {

    private val _state = MutableStateFlow(
        CatToHumanUiState(modelAvailable = classifier.isTrainedModelAvailable)
    )
    val state: StateFlow<CatToHumanUiState> = _state.asStateFlow()

    val waveform = WaveformState()
    private var settings = UserSettings()
    private var profile: CatProfile? = null

    init {
        viewModelScope.launch { settingsRepository.settings.collect { settings = it } }
        viewModelScope.launch { profile = profileRepository.activeProfile() }
    }

    fun reset() {
        _state.update {
            it.copy(
                classification = null, features = null, interpretation = null,
                error = null, elapsedMs = 0, speechDetected = false,
                conversationId = UUID.randomUUID().toString(), savedAudioPath = null
            )
        }
        waveform.clear()
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun startRecording() {
        if (_state.value.isRecording) return
        waveform.clear()
        _state.update { it.copy(isRecording = true, error = null, elapsedMs = 0, speechDetected = false) }
        viewModelScope.launch {
            try {
                val result = recorder.record(
                    maxDurationMs = settings.recordingMaxDurationSec * 1000L,
                    silenceDetection = settings.autoSilenceDetection,
                    // Sensitivity slider nudges the threshold: higher sensitivity = lower floor.
                    silenceThresholdDb = settings.silenceThresholdDb - (settings.microphoneSensitivity - 0.5f) * 16f,
                    silenceTailMs = settings.silenceTailMs
                ) { event ->
                    when (event) {
                        is RecordingEvent.Progress -> {
                            waveform.push(event.rmsDb)
                            _state.update {
                                it.copy(elapsedMs = event.elapsedMs, speechDetected = event.speechDetected)
                            }
                        }
                        RecordingEvent.AutoStoppedBySilence,
                        is RecordingEvent.Started, is RecordingEvent.Finished -> Unit
                        is RecordingEvent.Failed -> Unit
                    }
                }
                _state.update { it.copy(isRecording = false) }
                if (result.samples.isEmpty() || result.durationMs < MIN_USABLE_MS) {
                    _state.update { it.copy(error = CatTalkError.EmptyAudio) }
                    return@launch
                }
                analyze(result.samples, result.sampleRate)
            } catch (e: SecurityException) {
                _state.update { it.copy(isRecording = false, error = CatTalkError.MicPermissionDenied) }
            } catch (e: Exception) {
                val reason = (e as? com.aicattalk.domain.audio.RecordingAbortedException)?.failure
                _state.update {
                    it.copy(
                        isRecording = false,
                        error = when (reason) {
                            RecordingFailure.EMPTY_AUDIO -> CatTalkError.EmptyAudio
                            RecordingFailure.TOO_NOISY -> CatTalkError.TooNoisy
                            RecordingFailure.PERMISSION_DENIED -> CatTalkError.MicPermissionDenied
                            RecordingFailure.NO_MICROPHONE -> CatTalkError.NoMicrophone
                            RecordingFailure.INITIALIZATION_FAILED -> CatTalkError.NoMicrophone
                            else -> CatTalkError.RecordingInterrupted
                        }
                    )
                }
            }
        }
    }

    fun stopRecording() = recorder.stop()

    private fun analyze(samples: ShortArray, sampleRate: Int) {
        viewModelScope.launch {
            _state.update { it.copy(isAnalyzing = true) }
            val recentMoods = runCatching {
                conversationRepository.lastTurns(6)
                    .filter { it.direction == TurnDirection.CAT_TO_HUMAN }
                    .mapNotNull { it.mood }
            }.getOrDefault(emptyList())

            val result = analyzeUseCase(
                samples = samples,
                sampleRate = sampleRate,
                language = settings.interpretationLanguage,
                catProfile = profile,
                recentMoods = recentMoods,
                cloudConsent = settings.cloudConsentGranted,
                preferCloud = settings.cloudAiEnabled,
                recentContext = runCatching {
                    conversationRepository.lastTurns(3).firstOrNull()?.userText
                }.getOrNull(),
                isPremium = settings.subscriptionTier == SubscriptionTier.PREMIUM,
                // Roll an expired window over before reading it, so the cap cannot
                // stay "used up" forever if the app is never opened for a month.
                cloudUsageUsed = CloudUsage.usedInCurrentWindow(settings, System.currentTimeMillis()),
                nowMillis = System.currentTimeMillis()
            )

            // Charge only a call that actually reached the network, and charge it
            // exactly once - the use case reports that per attempt.
            if (result.cloudUsageCharged) {
                settingsRepository.update { current ->
                    val rolled = CloudUsage.recordUsage(current, System.currentTimeMillis())
                    current.copy(
                        usagePeriodStart = rolled.usagePeriodStart,
                        responsesUsedThisMonth = rolled.responsesUsedThisMonth
                    )
                }
            }

            // Save audio only when the user explicitly enabled it.
            val saved = audioStorage.saveRecording(
                samples = samples,
                sampleRate = sampleRate,
                conversationId = _state.value.conversationId,
                consentGiven = settings.saveRecordings
            )

            _state.update {
                it.copy(
                    isAnalyzing = false,
                    classification = result.classification,
                    features = result.features,
                    interpretation = result.interpretation,
                    usedCloud = result.interpretation.source == InterpretationSource.CLOUD_MODEL,
                    savedAudioPath = saved?.displayPath,
                    error = when {
                        result.interpretation.mood == CatMood.UNKNOWN -> CatTalkError.LowConfidence
                        // The monthly cloud cap is not silent: the owner is told why the
                        // reading is on-device, and how to remove the limit.
                        result.cloudError == "quota_exhausted" -> CatTalkError.RateLimited
                        else -> null
                    }
                )
            }

            runCatching {
                conversationRepository.saveTurn(
                    ConversationTurn(
                        conversationId = _state.value.conversationId,
                        direction = TurnDirection.CAT_TO_HUMAN,
                        catProfileId = profile?.id,
                        soundType = result.classification.soundType,
                        soundConfidence = result.classification.confidence,
                        mood = result.interpretation.mood,
                        moodConfidence = result.interpretation.confidence,
                        interpretation = result.interpretation.interpretation,
                        source = result.interpretation.source,
                        audioPath = saved?.displayPath
                    )
                )
            }

            // Speak the interpretation in the user's language.
            val spoken = result.interpretation.interpretation
            if (spoken != null) {
                _state.update { it.copy(isSpeaking = true) }
                tts.speak(spoken, settings.interpretationLanguage, settings.ttsSpeed)
                _state.update { it.copy(isSpeaking = false) }
            }
        }
    }

    fun speakInterpretation() {
        val text = _state.value.interpretation?.interpretation ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSpeaking = true) }
            tts.speak(text, settings.appLanguage, settings.ttsSpeed)
            _state.update { it.copy(isSpeaking = false) }
        }
    }

    fun stopSpeaking() {
        tts.stop()
        _state.update { it.copy(isSpeaking = false) }
    }

    override fun onCleared() {
        recorder.release()
        classifier.release()
        tts.stop()
        super.onCleared()
    }

    companion object {
        private const val MIN_USABLE_MS = 250L
    }
}
