package com.aicattalk.core.model

import kotlinx.serialization.Serializable

/**
 * One classified vocalisation with calibrated confidence.
 *
 * [confidence] is the probability reported by the classifier (or a damped
 * score from a fallback). The UI must treat low confidence as "unclear" and
 * must never present a low-confidence hypothesis as a translation.
 */
@Serializable
data class SoundClassification(
    val soundType: CatSoundType,
    val confidence: Float,
    val alternatives: List<WeightedSound> = emptyList(),
    val features: AcousticFeatures? = null,
    val modelVersion: String = "unknown"
) {
    val isConfident: Boolean get() = confidence >= CONFIDENCE_DISPLAY_THRESHOLD
    val isUncertain: Boolean get() = confidence < CONFIDENCE_UNCERTAIN_THRESHOLD

    companion object {
        /** Above this the UI shows an interpretation (still labelled "possible"). */
        const val CONFIDENCE_DISPLAY_THRESHOLD = 0.45f
        /** Below this the app says "uncertain, try again" instead of guessing. */
        const val CONFIDENCE_UNCERTAIN_THRESHOLD = 0.30f
    }
}

@Serializable
data class WeightedSound(val soundType: CatSoundType, val confidence: Float)

/**
 * The complete interpretation shown to the user.
 *
 * Deliberately conservative: [isConfident] false means the UI shows a
 * "couldn't tell — try recording again" state and [interpretation] is null.
 */
@Serializable
data class MoodInterpretation(
    val mood: CatMood,
    val confidence: Float,
    val interpretation: String?,
    val alternative: String? = null,
    val explanation: String,
    val suggestedAction: String,
    val source: InterpretationSource,
    val alternatives: List<WeightedMood> = emptyList(),
    val isDistressFlagged: Boolean = false,
    val veterinaryAdvice: String? = null
) {
    val isConfident: Boolean get() = confidence >= SoundClassification.CONFIDENCE_DISPLAY_THRESHOLD && interpretation != null
}

@Serializable
data class WeightedMood(val mood: CatMood, val confidence: Float, val label: String? = null)
