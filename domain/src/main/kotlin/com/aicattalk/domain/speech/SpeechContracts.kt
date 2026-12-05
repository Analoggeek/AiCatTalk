package com.aicattalk.domain.speech

import com.aicattalk.core.model.SupportedLanguage

/** One speech-recognition attempt. Implemented with Android SpeechRecognizer. */
sealed interface SpeechResult {
    data class Success(val text: String, val confidence: Float, val languageTag: String) : SpeechResult
    data object NoMatch : SpeechResult
    data object PermissionDenied : SpeechResult
    data object RecognizerUnavailable : SpeechResult
    data class LanguageUnavailable(val language: SupportedLanguage) : SpeechResult
    data class Error(val code: Int, val message: String) : SpeechResult
}

/** Text-to-speech in the user's selected language. */
sealed interface TtsResult {
    data object Spoken : TtsResult
    data object Unavailable : TtsResult
    data class LanguageMissing(val language: SupportedLanguage) : TtsResult
    data class Failed(val message: String) : TtsResult
}

interface SpeechRecognizerService {
    /** Returns true if a recogniser is installed for [language]. */
    fun isAvailable(language: SupportedLanguage): Boolean
    /**
     * Listens until silence. Must be called on the main thread; the app shows a
     * visible listening indicator while this runs.
     */
    suspend fun listenOnce(language: SupportedLanguage, timeoutMs: Long = 12_000): SpeechResult
    fun cancel()
}

interface TextToSpeechService {
    suspend fun speak(text: String, language: SupportedLanguage, rate: Float = 1f): TtsResult
    suspend fun isLanguageInstalled(language: SupportedLanguage): Boolean
    fun stop()
    fun release()
}

/** Cloud / local language model client for mood interpretation. */
interface AiInterpretationClient {
    val isConfigured: Boolean
    suspend fun interpret(request: AiInterpretationRequest): AiInterpretationResponse
    suspend fun classifyHumanIntent(text: String, language: SupportedLanguage): AiIntentResult?
}

data class AiInterpretationRequest(
    val soundType: String,
    val confidence: Float,
    val acousticSummary: String,
    val durationMs: Long,
    val language: SupportedLanguage,
    val catProfileSummary: String?,
    val recentContext: String?
)

data class AiIntentResult(val intent: String, val confidence: Float, val language: String?)

sealed interface AiInterpretationResponse {
    data class Success(
        val soundType: String,
        val possibleMood: String,
        val interpretation: String,
        val confidence: Float,
        val alternative: String?,
        val suggestedAction: String,
        val explanation: String?
    ) : AiInterpretationResponse
    data class Failure(val httpStatus: Int?, val message: String) : AiInterpretationResponse
    data class RateLimited(val retryAfterSeconds: Long?) : AiInterpretationResponse
    data object NotConfigured : AiInterpretationResponse
    data object InvalidPayload : AiInterpretationResponse
    data object Offline : AiInterpretationResponse
}
