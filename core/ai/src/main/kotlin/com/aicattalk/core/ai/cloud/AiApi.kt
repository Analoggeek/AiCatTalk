package com.aicattalk.core.ai.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Minimal OpenAI-compatible `/chat/completions` contract. Works unchanged with
 * OpenAI, Azure OpenAI (route path adjusted), OpenRouter, Groq, Together,
 * Mistral, Ollama (openai-compatible endpoint), LM Studio and vLLM — the user
 * supplies base URL, model and key in Settings.
 */
@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.2,
    @SerialName("max_tokens") val maxTokens: Int = 320,
    @SerialName("response_format") val responseFormat: ResponseFormat? = ResponseFormat("json_object")
)

@Serializable
data class ChatMessage(val role: String, val content: String)

@Serializable
data class ResponseFormat(val type: String)

@Serializable
data class ChatCompletionResponse(
    val id: String? = null,
    val model: String? = null,
    val choices: List<Choice> = emptyList(),
    val error: ApiErrorBody? = null
) {
    @Serializable
    data class Choice(
        val index: Int = 0,
        val message: ChatMessage? = null,
        @SerialName("finish_reason") val finishReason: String? = null
    )
}

@Serializable
data class ApiErrorBody(val message: String? = null, val type: String? = null, val code: String? = null)

/**
 * Strict JSON schema the model must answer with. Parsed with `ignoreUnknownKeys`
 * and then passed through [com.aicattalk.domain.interpretation.AiResponseValidator].
 */
@Serializable
data class CatInterpretationJson(
    @SerialName("sound_type") val soundType: String,
    @SerialName("possible_mood") val possibleMood: String,
    val interpretation: String,
    val confidence: Float,
    val alternative: String? = null,
    @SerialName("suggested_action") val suggestedAction: String,
    val explanation: String? = null
)

@Serializable
data class HumanIntentJson(
    val intent: String,
    val confidence: Float,
    val language: String? = null
)
