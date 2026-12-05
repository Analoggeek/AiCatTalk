package com.aicattalk.data.speech

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.speech.TextToSpeechService
import com.aicattalk.domain.speech.TtsResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Android TTS in the user's chosen language.
 *
 * Handles: engine initialisation, per-utterance completion callbacks, language
 * availability checks (offers the system "install voice data" prompt when a
 * language is missing) and rate limiting. Failures are typed, never silent.
 */
@Singleton
class AndroidTtsService @Inject constructor(
    @ApplicationContext private val context: Context
) : TextToSpeechService {

    private var engine: TextToSpeech? = null
    @Volatile private var ready = false
    @Volatile private var initialisationFailed = false
    @Volatile private var preferredVoiceName: String? = null

    private suspend fun ensureEngine(): Boolean {
        if (ready && engine != null) return true
        if (initialisationFailed) return false
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(INIT_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    val tts = TextToSpeech(context) { status ->
                        ready = status == TextToSpeech.SUCCESS
                        initialisationFailed = !ready
                        if (cont.isActive) cont.resume(ready)
                    }
                    engine = tts
                    cont.invokeOnCancellation { runCatching { tts.shutdown() } }
                }
            } ?: false.also {
                initialisationFailed = true
                Log.w(TAG, "TTS engine did not initialise within ${INIT_TIMEOUT_MS}ms")
            }
        }
    }

    override suspend fun speak(text: String, language: SupportedLanguage, rate: Float): TtsResult {
        if (text.isBlank()) return TtsResult.Spoken
        if (!ensureEngine()) return TtsResult.Unavailable
        val tts = engine ?: return TtsResult.Unavailable

        return withContext(Dispatchers.Main) {
            val locale = Locale.forLanguageTag(language.localeTag)
            val available = tts.isLanguageAvailable(locale)
            if (available == TextToSpeech.LANG_MISSING_DATA) return@withContext TtsResult.LanguageMissing(language)

            tts.language = locale
            tts.setSpeechRate(rate.coerceIn(0.5f, 2f))
            preferredVoiceName?.let { name ->
                tts.voices?.firstOrNull { it.name == name }?.let { tts.voice = it }
            }

            val utteranceId = "cattalk-${UUID.randomUUID()}"
            // Some engines never fire a callback (seen on older OEM builds). Without
            // a timeout `speak` would suspend forever and leave the UI stuck in a
            // "speaking" state, so bound the wait by the text length.
            val timeout = (MIN_SPEAK_TIMEOUT_MS + text.length * MS_PER_CHAR).coerceAtMost(MAX_SPEAK_TIMEOUT_MS)
            val result = withTimeoutOrNull(timeout) {
                suspendCancellableCoroutine<TtsResult> { cont ->
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) {
                            if (id == utteranceId && cont.isActive) cont.resume(TtsResult.Spoken)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            if (id == utteranceId && cont.isActive) cont.resume(TtsResult.Failed("TTS synthesis error"))
                        }
                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId && cont.isActive) {
                                cont.resume(TtsResult.Failed("TTS error code $errorCode"))
                            }
                        }
                    })
                    val params = Bundle()
                    val code = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                    if (code != TextToSpeech.SUCCESS) {
                        if (cont.isActive) cont.resume(TtsResult.Failed("speak() returned $code"))
                    }
                    cont.invokeOnCancellation { runCatching { tts.stop() } }
                }
            } ?: TtsResult.Failed("TTS callback timed out after ${timeout}ms").also {
                Log.w(TAG, "TTS engine did not report completion within ${timeout}ms")
                runCatching { tts.stop() }
            }
            result
        }.let { res ->
            if (res is TtsResult.Failed) Log.w(TAG, res.message)
            res
        }
    }

    override suspend fun isLanguageInstalled(language: SupportedLanguage): Boolean {
        if (!ensureEngine()) return false
        val tts = engine ?: return false
        return withContext(Dispatchers.Main) {
            tts.isLanguageAvailable(Locale.forLanguageTag(language.localeTag)) >= TextToSpeech.LANG_AVAILABLE
        }
    }

    /** Launches the system dialog to install missing voice data. */
    fun requestVoiceData(language: SupportedLanguage) {
        runCatching {
            engine?.setLanguage(Locale.forLanguageTag(language.localeTag))
            engine?.let {
                val intent = android.content.Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }
    }

    fun setPreferredVoice(name: String?) { preferredVoiceName = name }

    override fun stop() {
        runCatching { engine?.stop() }
    }

    override fun release() {
        runCatching { engine?.shutdown() }
        engine = null
        ready = false
        initialisationFailed = false
    }

    private companion object {
        const val TAG = "AndroidTts"
        const val INIT_TIMEOUT_MS = 5_000L
        private const val MIN_SPEAK_TIMEOUT_MS = 3_000L
        private const val MS_PER_CHAR = 120L
        private const val MAX_SPEAK_TIMEOUT_MS = 20_000L
    }
}
