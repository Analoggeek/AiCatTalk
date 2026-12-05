package com.aicattalk.domain.usecase

import com.aicattalk.core.model.CatIntentPlan
import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.intent.CatResponsePlanner
import com.aicattalk.domain.intent.IntentClassifier
import com.aicattalk.domain.speech.AiInterpretationClient
import javax.inject.Inject

/**
 * Sentence → intent → cat response plan.
 *
 * Order of operations is important:
 * 1. Offline rule-based intent (always runs; instant, deterministic).
 * 2. If cloud AI is configured AND consent was granted AND online, ask the
 *    model to refine; its answer is only accepted if confidence improves and
 *    the returned intent is a known category.
 * 3. Build the response plan from the validated intent.
 */
class TranslateHumanToCatUseCase @Inject constructor(
    private val intentClassifier: IntentClassifier,
    private val planner: CatResponsePlanner,
    private val cloudClient: AiInterpretationClient
) {
    data class Outcome(
        val plan: CatIntentPlan,
        val aiRefined: Boolean,
        val aiAvailable: Boolean
    )

    suspend operator fun invoke(
        text: String,
        language: SupportedLanguage,
        cloudConsent: Boolean,
        preferCloud: Boolean
    ): Outcome {
        val local = intentClassifier.classify(text, language)
        var intent = local.intent
        var confidence = local.confidence
        var refined = false
        var available = false

        if (preferCloud && cloudConsent && cloudClient.isConfigured && text.isNotBlank()) {
            when (val result = runCatching { cloudClient.classifyHumanIntent(text, language) }.getOrNull()) {
                null -> Unit
                else -> {
                    available = true
                    val cloudIntent = HumanIntent.fromNameOrNull(result.intent)
                    // Never let the cloud override a confident local match with a vaguer one.
                    if (cloudIntent != null && result.confidence > confidence + 0.05f) {
                        intent = cloudIntent
                        confidence = result.confidence.coerceIn(0f, 0.97f)
                        refined = true
                    }
                }
            }
        }

        val plan = planner.plan(text, intent, confidence, language)
        return Outcome(plan = plan, aiRefined = refined, aiAvailable = available)
    }

    /** Exposed for the UI to preview classification while the user is still typing. */
    fun classifyOnly(text: String, language: SupportedLanguage) = intentClassifier.classify(text, language)
}

