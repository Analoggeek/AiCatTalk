package com.aicattalk.data.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.speech.SpeechRecognizerService
import com.aicattalk.domain.speech.SpeechResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Speech-to-text via the platform [SpeechRecognizer] (Google app / on-device
 * recogniser). This is a real STT integration — no fake transcripts.
 *
 * Behaviour:
 *  · Per-language availability is checked against the installed recogniser.
 *  · Errors (no match, network, busy, audio, client) are mapped to typed results
 *    so the ViewModel can show exact recovery actions.
 *  · A timeout guards against recognisers that never deliver a final result.
 */
@Singleton
class AndroidSpeechRecognizerService @Inject constructor(
    @ApplicationContext private val context: Context
) : SpeechRecognizerService {

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var active: SpeechRecognizer? = null

    override fun isAvailable(language: SupportedLanguage): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    override suspend fun listenOnce(language: SupportedLanguage, timeoutMs: Long): SpeechResult =
        withContext(Dispatchers.Main) {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                return@withContext SpeechResult.RecognizerUnavailable
            }
            cancel()
            val recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
                ?: return@withContext SpeechResult.RecognizerUnavailable
            active = recognizer

            // The continuation type is explicit: with the two early
            // `return@withContext SpeechResult.RecognizerUnavailable` paths above,
            // inference otherwise narrows `cont` to that subtype and the generic
            // `finish(SpeechResult)` call no longer type-checks.
            suspendCancellableCoroutine<SpeechResult> { cont ->
                var finished = false
                fun finish(result: SpeechResult) {
                    if (finished) return
                    finished = true
                    main.removeCallbacksAndMessages(null)
                    runCatching { recognizer.destroy() }
                    active = null
                    if (cont.isActive) cont.resume(result)
                }

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onError(error: Int) {
                        finish(
                            when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH,
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechResult.NoMatch
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechResult.PermissionDenied
                                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                                    SpeechResult.LanguageUnavailable(language)
                                else -> SpeechResult.Error(error, describe(error))
                            }
                        )
                    }

                    override fun onResults(results: Bundle?) {
                        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                        val text = list?.firstOrNull()?.trim().orEmpty()
                        if (text.isEmpty()) {
                            finish(SpeechResult.NoMatch)
                        } else {
                            finish(
                                SpeechResult.Success(
                                    text = text,
                                    confidence = confidences?.firstOrNull()?.coerceIn(0f, 1f) ?: 0.7f,
                                    languageTag = results?.getString(RecognizerIntent.EXTRA_LANGUAGE) ?: language.localeTag
                                )
                            )
                        }
                    }
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechRecognizerLocale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechRecognizerLocale)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400)
                }

                runCatching { recognizer.startListening(intent) }
                    .onFailure { finish(SpeechResult.RecognizerUnavailable) }

                main.postDelayed({
                    if (!finished) {
                        runCatching { recognizer.cancel() }
                        finish(SpeechResult.NoMatch)
                    }
                }, timeoutMs)

                cont.invokeOnCancellation {
                    runCatching { recognizer.cancel() }
                    runCatching { recognizer.destroy() }
                    active = null
                }
            }
        }

    override fun cancel() {
        main.post {
            runCatching { active?.cancel() }
            runCatching { active?.destroy() }
            active = null
        }
    }

    private fun describe(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error"
        SpeechRecognizer.ERROR_CLIENT -> "Recogniser client error"
        SpeechRecognizer.ERROR_NETWORK -> "Network error during recognition"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Recognition network timeout"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recogniser busy"
        SpeechRecognizer.ERROR_SERVER -> "Recognition server error"
        else -> "Recognition failed ($code)"
    }.also { Log.d(TAG, it) }

    companion object { private const val TAG = "SpeechRecognizer" }
}
