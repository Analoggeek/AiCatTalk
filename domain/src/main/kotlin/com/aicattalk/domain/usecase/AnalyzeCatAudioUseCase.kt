package com.aicattalk.domain.usecase

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.MoodInterpretation
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.audio.CatSoundClassifier
import com.aicattalk.domain.audio.FeatureExtractor
import com.aicattalk.domain.interpretation.AiResponseValidator
import com.aicattalk.domain.interpretation.RuleBasedInterpreter
import com.aicattalk.domain.speech.AiInterpretationClient
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import javax.inject.Inject

/**
 * The cat → human pipeline.
 *
 *   raw PCM ─► feature extraction ─► classification ─┬─► cloud AI (optional, consented)
 *                                                    └─► rule-based interpretation (always)
 *
 * Design rules enforced here:
 *  - If the classifier is not confident, we return an "unclear" result. We never
 *    invent meaning from noise.
 *  - Cloud output is validated and its confidence clamped to acoustic evidence.
 *  - Any cloud failure degrades to the offline interpretation, and the returned
 *    `source` says exactly where the result came from.
 */
class AnalyzeCatAudioUseCase @Inject constructor(
    private val featureExtractor: FeatureExtractor,
    private val classifier: CatSoundClassifier,
    private val ruleInterpreter: RuleBasedInterpreter,
    private val validator: AiResponseValidator,
    private val cloudClient: AiInterpretationClient
) {
    data class Result(
        val classification: SoundClassification,
        val features: AcousticFeatures,
        val interpretation: MoodInterpretation,
        val cloudAttempted: Boolean,
        val cloudError: String? = null,
        /** True when a cloud call was actually made and should be counted. */
        val cloudUsageCharged: Boolean = false
    )

    suspend operator fun invoke(
        samples: ShortArray,
        sampleRate: Int,
        language: SupportedLanguage,
        catProfile: CatProfile?,
        recentMoods: List<CatMood>,
        cloudConsent: Boolean,
        preferCloud: Boolean,
        recentContext: String? = null,
        /** Tier, so the free monthly cloud cap can be applied. */
        isPremium: Boolean = false,
        /** Usage snapshot; the caller persists whatever [Result.cloudUsageCharged] says. */
        cloudUsageUsed: Int = 0,
        nowMillis: Long = System.currentTimeMillis()
    ): Result {
        val features = featureExtractor.extract(samples, sampleRate)
        val classification = classifier.classify(features, samples, sampleRate)

        // Baseline: always available, always honest about its source.
        val local = ruleInterpreter.interpret(classification, features, language, catProfile, recentMoods)

        if (!preferCloud || !cloudConsent || !cloudClient.isConfigured) {
            return Result(classification, features, local, cloudAttempted = false)
        }
        // Free accounts get a fixed number of cloud refinements per 30-day window.
        // Enforced here rather than in a screen, so every entry point obeys it.
        if (!isPremium && cloudUsageUsed >= FreeTierLimits.CLOUD_RESPONSES_PER_MONTH) {
            return Result(
                classification, features, local, cloudAttempted = false,
                cloudError = "quota_exhausted"
            )
        }
        // Do not bother the cloud when we already know the audio is unclear.
        if (classification.soundType == com.aicattalk.core.model.CatSoundType.UNKNOWN ||
            classification.confidence < SoundClassification.CONFIDENCE_UNCERTAIN_THRESHOLD
        ) {
            return Result(classification, features, local, cloudAttempted = false)
        }

        val request = AiInterpretationRequest(
            soundType = classification.soundType.name,
            confidence = classification.confidence,
            acousticSummary = features.summarize(),
            durationMs = features.durationMs,
            language = language,
            catProfileSummary = catProfile?.let {
                "name=${it.name}; ageMonths=${it.ageMonths ?: "unknown"}; personality=${it.personality.label}; " +
                    "behavior=${it.knownBehavior.take(120)}"
            },
            recentContext = recentContext
        )

        return when (val response = runCatching { cloudClient.interpret(request) }.getOrElse {
            AiInterpretationResponse.Failure(null, it.message ?: "Network error")
        }) {
            is AiInterpretationResponse.Success -> {
                val validation = validator.validate(
                    raw = AiResponseValidator.RawAiInterpretation(
                        soundType = response.soundType,
                        possibleMood = response.possibleMood,
                        interpretation = response.interpretation,
                        confidence = response.confidence,
                        alternative = response.alternative,
                        suggestedAction = response.suggestedAction,
                        explanation = response.explanation
                    ),
                    classifierConfidence = classification.confidence,
                    classifierSoundType = classification.soundType,
                    language = language.code
                )
                when (validation) {
                    is AiResponseValidator.Result.Valid -> Result(
                        classification, features,
                        // Preserve the rule engine's alternatives so the user still sees
                        // competing hypotheses, but attribute the text to the cloud.
                        validation.interpretation.copy(
                            alternatives = local.alternatives,
                            veterinaryAdvice = local.veterinaryAdvice ?: validation.interpretation.veterinaryAdvice,
                            isDistressFlagged = local.isDistressFlagged || validation.interpretation.isDistressFlagged
                        ),
                        cloudAttempted = true, cloudUsageCharged = true
                    )
                    is AiResponseValidator.Result.Rejected -> Result(
                        classification, features, local, cloudAttempted = true,
                        cloudError = "Model response rejected by validator: ${validation.reason}",
                        cloudUsageCharged = true
                    )
                }
            }
            is AiInterpretationResponse.RateLimited -> Result(
                classification, features, local, cloudAttempted = true,
                cloudError = "rate_limited", cloudUsageCharged = true
            )
            is AiInterpretationResponse.Failure -> Result(
                classification, features, local, cloudAttempted = true,
                cloudError = response.message, cloudUsageCharged = true
            )
            AiInterpretationResponse.NotConfigured -> Result(classification, features, local, false)
            AiInterpretationResponse.InvalidPayload -> Result(
                classification, features, local, cloudAttempted = true,
                cloudError = "invalid_payload", cloudUsageCharged = true
            )
            AiInterpretationResponse.Offline -> Result(
                classification, features, local, cloudAttempted = true, cloudError = "offline"
            )
        }
    }
}
