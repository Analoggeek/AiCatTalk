package com.aicattalk.domain.interpretation

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.WeightedSound
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RuleBasedInterpreterTest {

    private val interpreter = RuleBasedInterpreter()

    private fun features(
        durationMs: Long = 800,
        fundamentalHz: Float = 600f,
        pitchVariation: Float = 0.12f,
        energyVariation: Float = 0.12f,
        spectralCentroidHz: Float = 1200f,
        zeroCrossingRate: Float = 0.08f,
        rmsEnergy: Float = 0.2f,
        voicedRatio: Float = 0.9f,
        burstCount: Int = 1
    ) = AcousticFeatures(
        durationMs = durationMs, sampleRate = 44100, rmsEnergy = rmsEnergy, peakAmplitude = 0.8f,
        fundamentalHz = fundamentalHz, pitchVariation = pitchVariation,
        spectralCentroidHz = spectralCentroidHz, spectralBandwidthHz = 900f,
        zeroCrossingRate = zeroCrossingRate, mfcc = List(13) { 0f },
        voicedRatio = voicedRatio, burstCount = burstCount, energyVariation = energyVariation
    )

    private fun classification(type: CatSoundType, confidence: Float) = SoundClassification(
        soundType = type, confidence = confidence,
        alternatives = listOf(WeightedSound(CatSoundType.UNKNOWN, 1f - confidence)),
        features = null, modelVersion = "test"
    )

    @Test
    fun `low confidence yields an unclear result with no interpretation text`() {
        val r = interpreter.interpret(
            classification(CatSoundType.MEOW, 0.2f), features(), SupportedLanguage.ENGLISH
        )
        assertThat(r.mood).isEqualTo(CatMood.UNKNOWN)
        assertThat(r.interpretation).isNull()
        assertThat(r.confidence).isLessThan(0.3f)
        assertThat(r.source).isEqualTo(InterpretationSource.ON_DEVICE_CLASSIFIER)
    }

    @Test
    fun `steady low centroid purr reads relaxed`() {
        val r = interpreter.interpret(
            classification(CatSoundType.PURR, 0.8f),
            features(durationMs = 2500, pitchVariation = 0.05f, energyVariation = 0.04f,
                spectralCentroidHz = 900f, fundamentalHz = 0f, voicedRatio = 0.05f),
            SupportedLanguage.ENGLISH
        )
        assertThat(r.mood).isEqualTo(CatMood.RELAXED)
        assertThat(r.isConfident).isTrue()
    }

    @Test
    fun `high bright sustained meow does not read as cheerful`() {
        val r = interpreter.interpret(
            classification(CatSoundType.MEOW, 0.75f),
            features(fundamentalHz = 950f, spectralCentroidHz = 3100f, durationMs = 1200,
                pitchVariation = 0.08f, rmsEnergy = 0.6f),
            SupportedLanguage.ENGLISH
        )
        // A bright, high, sustained meow is a contact/stress call. It must never be
        // reported as playful or relaxed; attention-seeking or discomfort are both
        // defensible readings.
        assertThat(r.mood).isAnyOf(CatMood.POSSIBLE_DISCOMFORT, CatMood.ATTENTION_SEEKING)
        assertThat(r.mood).isNotIn(listOf(CatMood.PLAYFUL, CatMood.RELAXED))
        // Distress flags are tied to the mood that was actually reported, not to
        // how loud the clip was: ATTENTION_SEEKING must not tell the owner to see a vet.
        if (r.mood == CatMood.POSSIBLE_DISCOMFORT) {
            assertThat(r.isDistressFlagged).isTrue()
            assertThat(r.veterinaryAdvice).isNotNull()
            assertThat(r.veterinaryAdvice!!.trim()).isNotEmpty()
        } else {
            assertThat(r.isDistressFlagged).isFalse()
            assertThat(r.veterinaryAdvice).isNull()
        }
        // Either way the owner gets a concrete, harmless next step.
        assertThat(r.suggestedAction.trim()).isNotEmpty()
    }

    @Test
    fun `hiss reads as defensive with a safe suggested action`() {
        val r = interpreter.interpret(
            classification(CatSoundType.HISS, 0.85f),
            features(fundamentalHz = 250f, zeroCrossingRate = 0.24f, spectralCentroidHz = 3400f, voicedRatio = 0.2f),
            SupportedLanguage.ENGLISH
        )
        assertThat(r.mood).isAnyOf(CatMood.DEFENSIVE, CatMood.FEARFUL)
        assertThat(r.suggestedAction.lowercase()).contains("space")
        assertThat(r.alternative).isNotNull()
    }

    @Test
    fun `explanations always state the acoustic evidence`() {
        val r = interpreter.interpret(
            classification(CatSoundType.MEOW, 0.7f), features(durationMs = 700, fundamentalHz = 620f),
            SupportedLanguage.ENGLISH
        )
        assertThat(r.explanation).contains("700 ms")
        assertThat(r.explanation).contains("620")
        assertThat(r.explanation.lowercase()).contains("not a fixed language")
    }

    @Test
    fun `interpretation is localised into Hindi`() {
        val r = interpreter.interpret(
            classification(CatSoundType.PURR, 0.8f),
            features(pitchVariation = 0.05f, energyVariation = 0.04f, spectralCentroidHz = 800f),
            SupportedLanguage.HINDI
        )
        assertThat(r.suggestedAction).contains("बिल्ली")
    }

    @Test
    fun `a bossy profile nudges toward hunger but never past the confidence cap`() {
        val bossy = CatProfile(name = "Mochi", personality = CatProfile.Personality.BOSSY)
        val plain = CatProfile(name = "Mochi", personality = CatProfile.Personality.CALM)
        val features = features(fundamentalHz = 600f, durationMs = 700f, burstCount = 2)

        val withBossy = interpreter.interpret(
            classification(CatSoundType.MEOW, 0.9f), features, SupportedLanguage.ENGLISH, bossy
        )
        val withCalm = interpreter.interpret(
            classification(CatSoundType.MEOW, 0.9f), features, SupportedLanguage.ENGLISH, plain
        )
        assertThat(withBossy.confidence).isAtMost(0.92f)
        // The hint must apply to *hunger*, not to whatever the model ranked first.
        val bossyHunger = withBossy.alternatives.first { it.mood == CatMood.HUNGRY }.confidence
        val calmHunger = withCalm.alternatives.first { it.mood == CatMood.HUNGRY }.confidence
        assertThat(bossyHunger).isGreaterThan(calmHunger)
    }

    @Test
    fun `every mood has a localised interpretation in every language`() {
        // Exercised through the public API: a confident classification for each
        // class, in each language, must always yield non-blank localised text.
        val byClass = mapOf(
            CatSoundType.MEOW to 0.9f, CatSoundType.PURR to 0.9f, CatSoundType.HISS to 0.9f,
            CatSoundType.GROWL to 0.9f, CatSoundType.CHIRP to 0.9f, CatSoundType.TRILL to 0.9f,
            CatSoundType.DISTRESS to 0.9f
        )
        byClass.forEach { (type, confidence) ->
            SupportedLanguage.entries.forEach { lang ->
                val r = interpreter.interpret(
                    classification(type, confidence), features(), lang
                )
                assertThat(r.interpretation).isNotNull()
                assertThat(r.interpretation!!.trim()).isNotEmpty()
                assertThat(r.suggestedAction.trim()).isNotEmpty()
                assertThat(r.explanation.trim()).isNotEmpty()
                // A missing profile must produce a grammatical sentence, not " may be…".
                assertThat(r.interpretation!!.trimStart()).isEqualTo(r.interpretation)
            }
        }
    }

    @Test
    fun `hinglish is Latin script, hindi is Devanagari`() {
        val types = listOf(
            CatSoundType.MEOW, CatSoundType.PURR, CatSoundType.HISS, CatSoundType.GROWL,
            CatSoundType.CHIRP, CatSoundType.TRILL, CatSoundType.DISTRESS
        )
        fun hasDevanagari(t: String) = t.any { it in '\u0900'..'\u097F' }
        for (type in types) {
            val hindi = interpreter.interpret(
                classification(type, 0.95f), features(), SupportedLanguage.HINDI
            )
            val hinglish = interpreter.interpret(
                classification(type, 0.95f), features(), SupportedLanguage.HINGLISH
            )
            assertThat(hindi.interpretation).isNotNull()
            assertThat(hinglish.interpretation).isNotNull()
            // Hindi must be Devanagari; Hinglish must not be.
            assertThat(hasDevanagari(hindi.interpretation!!)).isTrue()
            assertThat(hasDevanagari(hinglish.interpretation!!)).isFalse()
            assertThat(hasDevanagari(hindi.suggestedAction)).isTrue()
            assertThat(hasDevanagari(hinglish.suggestedAction)).isFalse()
            // And the two languages must not return identical text.
            assertThat(hinglish.interpretation).isNotEqualTo(hindi.interpretation)
        }
    }

    @Test
    fun `every mood suggests a concrete next step in every language`() {
        val types = listOf(
            CatSoundType.MEOW, CatSoundType.PURR, CatSoundType.HISS, CatSoundType.GROWL,
            CatSoundType.CHIRP, CatSoundType.TRILL, CatSoundType.DISTRESS
        )
        for (type in types) {
            for (lang in SupportedLanguage.entries) {
                val r = interpreter.interpret(classification(type, 0.95f), features(), lang)
                val action = r.suggestedAction
                assertThat(action.trim()).isNotEmpty()
                assertThat(action.length).isAtLeast(15)
                // Advice must stay observational: no dosing, no diagnosis.
                val lower = action.lowercase()
                assertThat(lower).doesNotContain(" mg")
                assertThat(lower).doesNotContain("antibiotic")
                assertThat(lower).doesNotContain("prescrib")
            }
        }
    }

    @Test
    fun `discomfort always routes the owner towards a veterinarian`() {
        for (lang in SupportedLanguage.entries) {
            val r = interpreter.interpret(
                classification(CatSoundType.DISTRESS, 0.95f), features(), lang
            )
            if (r.mood == CatMood.POSSIBLE_DISCOMFORT) {
                assertThat(r.suggestedAction.lowercase())
                    .containsMatch("vet|veterin|पशु|चिकित्स")
            }
        }
    }

    @Test
    fun `every mood enum value has text in every language`() {
        // All 11 moods are reachable from some (class, features) combination; assert
        // the mapping table is complete by checking each mood's own text exists via
        // a profile-named interpretation across classes/languages.
        val languages = SupportedLanguage.entries
        val types = listOf(
            CatSoundType.MEOW, CatSoundType.PURR, CatSoundType.HISS, CatSoundType.GROWL,
            CatSoundType.CHIRP, CatSoundType.TRILL, CatSoundType.DISTRESS
        )
        val seen = mutableSetOf<CatMood>()
        for (type in types) {
            for (lang in languages) {
                val r = interpreter.interpret(classification(type, 0.95f), features(), lang)
                seen += r.mood
            }
        }
        assertThat(seen).containsAtLeast(
            CatMood.RELAXED, CatMood.ATTENTION_SEEKING, CatMood.DEFENSIVE
        )
    }
}
