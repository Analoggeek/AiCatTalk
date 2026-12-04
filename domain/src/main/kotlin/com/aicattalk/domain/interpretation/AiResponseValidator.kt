package com.aicattalk.domain.interpretation

import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.MoodInterpretation
import javax.inject.Inject

/**
 * Strict validation of every model response before it reaches the user.
 *
 * Cloud LLMs can hallucinate: invented sound types, confidence > 1, medical
 * claims, or promises that a cat "said" something definite. This validator
 * canonicalises enums, clamps confidence to the classifier's acoustic evidence,
 * strips diagnostic language, and rejects payloads that cannot be trusted.
 */
class AiResponseValidator @Inject constructor() {

    sealed interface Result {
        data class Valid(val interpretation: MoodInterpretation) : Result
        data class Rejected(val reason: String) : Result
    }

    private val medicalClaimPatterns = listOf(
        Regex("\\bdiagnos\\w*", RegexOption.IGNORE_CASE),
        Regex("\\b(cancer|tumou?r|rabies|fiv|felv|infection|disease|illness)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(medication|antibiotic|dose|dosage|prescri\\w*)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(give|administer)\\s+(him|her|it|the cat)\\s+\\w+", RegexOption.IGNORE_CASE)
    )

    private val certaintyPatterns = listOf(
        Regex("\\b(definitely|certainly|guaranteed|100%|must be|is saying exactly)\\b", RegexOption.IGNORE_CASE)
    )

    /**
     * @param classifierConfidence confidence from the acoustic classifier; the
     *   model's own confidence is clamped to +/-0.15 around it so an LLM cannot
     *   manufacture certainty the audio does not support.
     */
    fun validate(
        raw: RawAiInterpretation,
        classifierConfidence: Float,
        classifierSoundType: CatSoundType,
        language: String
    ): Result {
        val interpretation = raw.interpretation.trim()
        if (interpretation.length < 3) return Result.Rejected("Interpretation too short")
        if (interpretation.length > 600) return Result.Rejected("Interpretation too long")

        if (medicalClaimPatterns.any { it.containsMatchIn(interpretation) || it.containsMatchIn(raw.suggestedAction) }) {
            return Result.Rejected("Contains medical/diagnostic claim")
        }

        val soundType = canonicalSound(raw.soundType) ?: return Result.Rejected("Unknown sound type: ${raw.soundType}")
        // If the LLM disagrees wildly with the acoustic classifier, distrust it.
        if (classifierConfidence >= 0.5f && soundType != classifierSoundType && raw.confidence > classifierConfidence + 0.2f) {
            return Result.Rejected("Sound type contradicted by acoustic evidence")
        }

        val mood = canonicalMood(raw.possibleMood) ?: CatMood.UNKNOWN
        val reported = raw.confidence.coerceIn(0f, 1f)
        // Never let a text model exceed what the audio classifier supports.
        val clamped = reported.coerceIn(
            (classifierConfidence - 0.15f).coerceAtLeast(0.05f),
            (classifierConfidence + 0.15f).coerceAtMost(0.95f)
        )

        val softened = soften(interpretation)
        val softenedAlt = raw.alternative?.let { soften(it.trim()).ifBlank { null } }
        val action = sanitizeAction(raw.suggestedAction)

        return Result.Valid(
            MoodInterpretation(
                mood = mood,
                confidence = clamped,
                interpretation = softened,
                alternative = softenedAlt,
                explanation = raw.explanation?.let { soften(it).take(400) }
                    ?: "Based on ${soundType.displayName.lowercase()} acoustics (${(classifierConfidence * 100).toInt()}% audio match).",
                suggestedAction = action,
                source = InterpretationSource.CLOUD_MODEL,
                isDistressFlagged = soundType == CatSoundType.DISTRESS || mood.isNegativeArousal,
                veterinaryAdvice = if (soundType == CatSoundType.DISTRESS || mood == CatMood.POSSIBLE_DISCOMFORT)
                    VETERINARY_ADVICE else null
            )
        )
    }

    fun canonicalSound(raw: String): CatSoundType? {
        val key = raw.trim().lowercase()
        return CatSoundType.entries.firstOrNull {
            it.name.lowercase() == key || it.name.equals(raw.replace("ing", "").trim(), true) ||
                it.displayName.lowercase().startsWith(key) || key.startsWith(it.name.lowercase())
        } ?: when {
            key.contains("purr") -> CatSoundType.PURR
            key.contains("meow") || key.contains("meow") || key.contains("miau") || key.contains("meo") -> CatSoundType.MEOW
            key.contains("hiss") -> CatSoundType.HISS
            key.contains("growl") -> CatSoundType.GROWL
            key.contains("chirp") -> CatSoundType.CHIRP
            key.contains("trill") -> CatSoundType.TRILL
            key.contains("distress") || key.contains("pain") -> CatSoundType.DISTRESS
            key.contains("unknown") || key.contains("unclear") -> CatSoundType.UNKNOWN
            else -> null
        }
    }

    fun canonicalMood(raw: String): CatMood? {
        val key = raw.trim().lowercase().replace(' ', '_').replace('-', '_')
        CatMood.entries.firstOrNull { it.name.lowercase() == key }?.let { return it }
        return when {
            key.contains("relax") || key.contains("content") || key.contains("calm") -> CatMood.RELAXED
            key.contains("interest") || key.contains("curious") -> CatMood.INTERESTED
            key.contains("attention") -> CatMood.ATTENTION_SEEKING
            key.contains("excit") || key.contains("happy") || key.contains("joy") -> CatMood.EXCITED
            key.contains("hunger") || key.contains("food") -> CatMood.HUNGRY
            key.contains("play") -> CatMood.PLAYFUL
            key.contains("fear") || key.contains("scared") || key.contains("anxious") -> CatMood.FEARFUL
            key.contains("irritat") || key.contains("annoy") || key.contains("angry") -> CatMood.IRRITATED
            key.contains("defens") || key.contains("territor") -> CatMood.DEFENSIVE
            key.contains("discomfort") || key.contains("pain") || key.contains("sick") -> CatMood.POSSIBLE_DISCOMFORT
            else -> CatMood.UNKNOWN
        }
    }

    /** Remove certainty language so the app never over-claims. */
    private fun soften(text: String): String {
        var out = text
        out = out.replace(Regex("\\byour cat is saying\\b", RegexOption.IGNORE_CASE), "your cat may be expressing")
        out = out.replace(Regex("\\byour cat (is|feels) (\\w+)ing?\\b", RegexOption.IGNORE_CASE)) { m ->
            "your cat may be ${m.groupValues[2]}"
        }
        out = out.replace(Regex("\\b(is definitely|is certainly|is guaranteed to be)\\b", RegexOption.IGNORE_CASE), "may be")
        out = out.replace(Regex("\\bmeans exactly\\b", RegexOption.IGNORE_CASE), "may suggest")
        return out.trim()
    }

    private fun sanitizeAction(action: String): String {
        val trimmed = action.trim().take(240)
        return if (trimmed.isBlank()) "Observe your cat's body language for the next minute." else trimmed
    }

    data class RawAiInterpretation(
        val soundType: String,
        val possibleMood: String,
        val interpretation: String,
        val confidence: Float,
        val alternative: String?,
        val suggestedAction: String,
        val explanation: String?
    )

    companion object {
        const val VETERINARY_ADVICE =
            "If this sound is new, repeated, or comes with changes in appetite, litter use or behaviour, " +
                "it can be worth a check-up with your veterinarian. Cat Talk AI cannot diagnose health problems."
    }
}
