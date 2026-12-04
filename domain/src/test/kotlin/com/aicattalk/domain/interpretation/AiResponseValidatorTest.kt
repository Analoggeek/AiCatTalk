package com.aicattalk.domain.interpretation

import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.InterpretationSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AiResponseValidatorTest {

    private val validator = AiResponseValidator()

    private fun raw(
        interpretation: String = "Your cat may be asking for attention.",
        mood: String = "attention_seeking",
        sound: String = "meow",
        confidence: Float = 0.9f,
        action: String = "Offer a short play session."
    ) = AiResponseValidator.RawAiInterpretation(
        soundType = sound, possibleMood = mood, interpretation = interpretation,
        confidence = confidence, alternative = "It may want food.",
        suggestedAction = action, explanation = "Steady mid-range fundamental."
    )

    @Test
    fun `valid response passes and is attributed to cloud`() {
        val result = validator.validate(raw(), 0.7f, CatSoundType.MEOW, "en")
        assertThat(result).isInstanceOf(AiResponseValidator.Result.Valid::class.java)
        val v = (result as AiResponseValidator.Result.Valid).interpretation
        assertThat(v.source).isEqualTo(InterpretationSource.CLOUD_MODEL)
        assertThat(v.mood).isEqualTo(CatMood.ATTENTION_SEEKING)
    }

    @Test
    fun `confidence is clamped to acoustic evidence`() {
        // Model claims 0.99 with a 0.5 classifier → must be capped near 0.65
        val result = validator.validate(raw(confidence = 0.99f), 0.5f, CatSoundType.MEOW, "en")
        val v = (result as AiResponseValidator.Result.Valid).interpretation
        assertThat(v.confidence).isAtMost(0.66f)
        assertThat(v.confidence).isAtLeast(0.34f)
    }

    @Test
    fun `medical diagnosis claims are rejected`() {
        val bad = listOf(
            "Your cat definitely has cancer.",
            "This sound means an infection — give antibiotics.",
            "I can diagnose feline diabetes from this meow."
        )
        bad.forEach { text ->
            val r = validator.validate(raw(interpretation = text), 0.6f, CatSoundType.MEOW, "en")
            assertThat(r).isInstanceOf(AiResponseValidator.Result.Rejected::class.java)
        }
    }

    @Test
    fun `unknown sound type is rejected`() {
        val r = validator.validate(raw(sound = "bagpipes"), 0.6f, CatSoundType.MEOW, "en")
        assertThat(r).isInstanceOf(AiResponseValidator.Result.Rejected::class.java)
    }

    @Test
    fun `contradicting acoustic evidence at high confidence is rejected`() {
        // Classifier says purr at 0.8; model claims hiss at 0.99 → contradiction
        val r = validator.validate(
            raw(sound = "hiss", confidence = 0.99f), 0.8f, CatSoundType.PURR, "en"
        )
        assertThat(r).isInstanceOf(AiResponseValidator.Result.Rejected::class.java)
    }

    @Test
    fun `certainty language is softened`() {
        val r = validator.validate(
            raw(interpretation = "Your cat is definitely saying she wants food."),
            0.6f, CatSoundType.MEOW, "en"
        )
        val v = (r as AiResponseValidator.Result.Valid).interpretation
        assertThat(v.interpretation).doesNotContain("definitely")
    }

    @Test
    fun `overly long and empty interpretations are rejected`() {
        assertThat(validator.validate(raw(interpretation = "x"), 0.6f, CatSoundType.MEOW, "en"))
            .isInstanceOf(AiResponseValidator.Result.Rejected::class.java)
        assertThat(validator.validate(raw(interpretation = "a".repeat(900)), 0.6f, CatSoundType.MEOW, "en"))
            .isInstanceOf(AiResponseValidator.Result.Rejected::class.java)
    }

    @Test
    fun `distress adds veterinary advice`() {
        val r = validator.validate(
            raw(mood = "possible_discomfort", sound = "distress"), 0.7f, CatSoundType.DISTRESS, "en"
        )
        val v = (r as AiResponseValidator.Result.Valid).interpretation
        assertThat(v.veterinaryAdvice).isNotNull()
        assertThat(v.isDistressFlagged).isTrue()
    }

    @Test
    fun `alternative -ing phrasing is canonicalised`() {
        assertThat(validator.canonicalSound("meowing")).isEqualTo(CatSoundType.MEOW)
        assertThat(validator.canonicalSound("purring")).isEqualTo(CatSoundType.PURR)
        assertThat(validator.canonicalMood("Attention-Seeking")).isEqualTo(CatMood.ATTENTION_SEEKING)
        assertThat(validator.canonicalMood("hunger")).isEqualTo(CatMood.HUNGRY)
    }
}
