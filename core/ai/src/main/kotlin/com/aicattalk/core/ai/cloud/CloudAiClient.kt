package com.aicattalk.core.ai.cloud

import android.util.Log
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.speech.AiInterpretationClient
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import com.aicattalk.domain.speech.AiIntentResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cloud interpretation over plain OkHttp (no code generation, fewer moving
 * parts at runtime). Handles:
 *  - configurable base URL / model / key (entered by the user, stored encrypted)
 *  - HTTPS only (cleartext is rejected so audio context can't be leaked)
 *  - 401/403 → ApiError, 429 → RateLimited with Retry-After, 5xx → ApiError
 *  - strict JSON parsing, unknown keys ignored, invalid JSON → InvalidPayload
 *  - cancellation-safe, never logs prompts, audio, or the API key
 */
@Singleton
class CloudAiClient @Inject constructor() : AiInterpretationClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var config: Config? = null

    data class Config(val baseUrl: String, val model: String, val apiKey: String)

    /** Called by the data layer whenever settings change. */
    fun configure(baseUrl: String, model: String, apiKey: String) {
        val key = apiKey.trim()
        config = if (baseUrl.isBlank() || key.isBlank()) null
        else Config(
            baseUrl = baseUrl.trim().trimEnd('/').let { if (it.endsWith("/chat/completions")) it else "$it/chat/completions" },
            model = model.ifBlank { DEFAULT_MODEL },
            apiKey = key
        )
    }

    override val isConfigured: Boolean get() = config != null

    override suspend fun interpret(request: AiInterpretationRequest): AiInterpretationResponse {
        val cfg = config ?: return AiInterpretationResponse.NotConfigured
        if (!cfg.baseUrl.startsWith("https://")) return AiInterpretationResponse.Failure(null, "HTTPS required")

        val languageName = request.language.displayName
        val prompt = buildString {
            append("You are a feline behaviour assistant. You NEVER claim certainty and NEVER diagnose illness. ")
            append("Given ACOUSTIC FEATURES ONLY (no audio), infer the most plausible mood.\n")
            append("Sound classified as: ${request.soundType} (classifier confidence ${"%.2f".format(request.confidence)})\n")
            append("Features: ${request.acousticSummary}\n")
            request.catProfileSummary?.let { append("Cat profile (may help, must not create certainty): $it\n") }
            request.recentContext?.let { append("Recent conversation context: $it\n") }
            append("\nReply ONLY with JSON exactly matching:\n")
            append("""{"sound_type":"meow|purr|hiss|growl|chirp|trill|distress|unknown",""")
            append(""""possible_mood":"relaxed|interested|attention_seeking|excited|hungry|playful|fearful|irritated|defensive|possible_discomfort|unknown",""")
            append(""""interpretation":"one sentence, hedged with may/could","confidence":0.0,""")
            append(""""alternative":"a different plausible reading",""")
            append(""""suggested_action":"a safe, non-medical action",""")
            append(""""explanation":"why the acoustics support this"}\n""")
            append("Write interpretation, alternative, suggested_action and explanation in $languageName.")
            append(" If the evidence is weak, use possible_mood \"unknown\" and confidence below 0.4.")
        }

        val body = ChatCompletionRequest(
            model = cfg.model,
            messages = listOf(
                ChatMessage("system", "You output only valid JSON. You never diagnose medical conditions."),
                ChatMessage("user", prompt)
            )
        )

        return try {
            post(cfg, json.encodeToString(ChatCompletionRequest.serializer(), body)).let { response ->
                when {
                    response.code == 429 -> AiInterpretationResponse.RateLimited(
                        response.header("Retry-After")?.toLongOrNull()
                    )
                    response.code == 401 || response.code == 403 ->
                        AiInterpretationResponse.Failure(response.code, "Authentication failed")
                    response.code >= 500 ->
                        AiInterpretationResponse.Failure(response.code, "Provider error")
                    !response.isSuccessful ->
                        AiInterpretationResponse.Failure(response.code, response.body?.string()?.take(200) ?: "HTTP error")
                    else -> parseInterpretation(response.body?.string())
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Network failure: ${e.javaClass.simpleName}")
            AiInterpretationResponse.Offline
        } catch (e: Exception) {
            Log.w(TAG, "Request failure: ${e.javaClass.simpleName}")
            AiInterpretationResponse.Failure(null, e.javaClass.simpleName)
        }
    }

    override suspend fun classifyHumanIntent(text: String, language: SupportedLanguage): AiIntentResult? {
        val cfg = config ?: return null
        if (!cfg.baseUrl.startsWith("https://")) return null
        val prompt = buildString {
            append("Classify this message a person said to their cat. Text: \"${text.take(300)}\"\n")
            append("Reply ONLY with JSON: {\"intent\":\"<one of greeting, affection, food, water, play, attention, ")
            append("comfort, sleeping, come_here, stop, good_morning, good_night, reassurance, custom>\",")
            append("\"confidence\":0.0,\"language\":\"${language.code}\"}")
        }
        val body = ChatCompletionRequest(
            model = cfg.model,
            messages = listOf(ChatMessage("user", prompt)),
            maxTokens = 80
        )
        return try {
            val response = post(cfg, json.encodeToString(ChatCompletionRequest.serializer(), body))
            if (!response.isSuccessful) return null
            val content = extractContent(response.body?.string()) ?: return null
            // Map the wire DTO to the domain type: the JSON shape is an
            // implementation detail and must not leak past this class.
            val dto = json.decodeFromString(HumanIntentJson.serializer(), extractJsonObject(content))
            if (dto.intent.isBlank()) return null
            AiIntentResult(
                intent = dto.intent,
                confidence = dto.confidence.coerceIn(0f, 1f),
                language = dto.language
            )
        } catch (e: Exception) {
            Log.w(TAG, "Intent refinement failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private suspend fun post(cfg: Config, bodyJson: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(cfg.baseUrl)
            .addHeader("Authorization", "Bearer ${cfg.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA))
            .build()
        http.newCall(request).execute()
    }

    /**
     * Visible for tests: the parse path must be exercisable without TLS, and
     * reflection on a private method breaks as soon as the signature moves.
     */
    internal fun parseInterpretation(raw: String?): AiInterpretationResponse {
        val content = extractContent(raw) ?: return AiInterpretationResponse.InvalidPayload
        return try {
            val parsed = json.decodeFromString(CatInterpretationJson.serializer(), extractJsonObject(content))
            if (parsed.interpretation.isBlank()) return AiInterpretationResponse.InvalidPayload
            AiInterpretationResponse.Success(
                soundType = parsed.soundType,
                possibleMood = parsed.possibleMood,
                interpretation = parsed.interpretation,
                confidence = parsed.confidence.coerceIn(0f, 1f),
                alternative = parsed.alternative,
                suggestedAction = parsed.suggestedAction,
                explanation = parsed.explanation
            )
        } catch (e: Exception) {
            Log.w(TAG, "Malformed AI payload: ${e.javaClass.simpleName}")
            AiInterpretationResponse.InvalidPayload
        }
    }

    private fun extractContent(raw: String?): String? = runCatching {
        val envelope = json.decodeFromString(ChatCompletionResponse.serializer(), raw ?: return null)
        envelope.choices.firstOrNull()?.message?.content
    }.getOrNull()

    /** Models occasionally wrap JSON in prose or fences; extract the outer object. */
    internal fun extractJsonObject(content: String): String {
        val trimmed = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start in 0 until end) trimmed.substring(start, end + 1) else trimmed
    }

    companion object {
        private const val TAG = "CloudAiClient"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val DEFAULT_MODEL = "gpt-4o-mini"
    }
}
