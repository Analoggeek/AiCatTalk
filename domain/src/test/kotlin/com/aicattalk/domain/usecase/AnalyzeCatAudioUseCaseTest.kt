package com.aicattalk.domain.usecase

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.WeightedSound
import com.aicattalk.domain.audio.CatSoundClassifier
import com.aicattalk.domain.audio.FeatureExtractor
import com.aicattalk.domain.interpretation.AiResponseValidator
import com.aicattalk.domain.interpretation.RuleBasedInterpreter
import com.aicattalk.domain.speech.AiInterpretationClient
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import com.aicattalk.domain.speech.AiIntentResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val FEATURES = AcousticFeatures(
    durationMs = 800, sampleRate = 44100, rmsEnergy = 0.25f, peakAmplitude = 0.8f,
    fundamentalHz = 620f, pitchVariation = 0.12f, spectralCentroidHz = 1400f,
    spectralBandwidthHz = 900f, zeroCrossingRate = 0.09f, mfcc = List(13) { 0f },
    voicedRatio = 0.9f, burstCount = 1, energyVariation = 0.1f
)

private class StubExtractor : FeatureExtractor {
    override fun extract(samples: ShortArray, sampleRate: Int) = FEATURES
}

private class StubClassifier(private val result: SoundClassification) : CatSoundClassifier {
    override val modelVersion = "stub"
    override val isTrainedModelAvailable = false
    override suspend fun classify(features: AcousticFeatures, samples: ShortArray, sampleRate: Int) = result
    override fun release() = Unit
}

private class StubAi(
    private val response: AiInterpretationResponse,
    override val isConfigured: Boolean = true
) : AiInterpretationClient {
    var calls = 0
    override suspend fun interpret(request: AiInterpretationRequest): AiInterpretationResponse {
        calls++; return response
    }
    override suspend fun classifyHumanIntent(text: String, language: SupportedLanguage): AiIntentResult? = null
}

class AnalyzeCatAudioUseCaseTest {

    private val meow = SoundClassification(
        CatSoundType.MEOW, 0.8f, listOf(WeightedSound(CatSoundType.PURR, 0.1f)), FEATURES, "stub"
    )

    private fun useCase(ai: AiInterpretationClient) = AnalyzeCatAudioUseCase(
        StubExtractor(), StubClassifier(meow), RuleBasedInterpreter(), AiResponseValidator(), ai
    )

    @Test
    fun `without consent the cloud is never called`() = runTest {
        val ai = StubAi(AiInterpretationResponse.NotConfigured)
        val result = useCase(ai)(ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(),
            cloudConsent = false, preferCloud = true)
        assertThat(ai.calls).isEqualTo(0)
        assertThat(result.interpretation.source).isEqualTo(InterpretationSource.RULE_BASED)
    }

    @Test
    fun `cloud failure falls back to rule-based and reports the error`() = runTest {
        val ai = StubAi(AiInterpretationResponse.Failure(500, "boom"))
        val result = useCase(ai)(ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(),
            cloudConsent = true, preferCloud = true)
        assertThat(ai.calls).isEqualTo(1)
        assertThat(result.cloudError).isEqualTo("boom")
        assertThat(result.interpretation.source).isEqualTo(InterpretationSource.RULE_BASED)
        assertThat(result.interpretation.interpretation).isNotNull()
    }

    @Test
    fun `valid cloud response is used but keeps local alternatives`() = runTest {
        val ai = StubAi(
            AiInterpretationResponse.Success(
                soundType = "meow", possibleMood = "attention_seeking",
                interpretation = "Your cat may want company.",
                confidence = 0.86f, alternative = "Or food.",
                suggestedAction = "Sit with your cat for a minute.",
                explanation = "Mid-range steady fundamental."
            )
        )
        val result = useCase(ai)(ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(),
            cloudConsent = true, preferCloud = true)
        assertThat(result.interpretation.source).isEqualTo(InterpretationSource.CLOUD_MODEL)
        assertThat(result.interpretation.alternatives).isNotEmpty()
        assertThat(result.interpretation.confidence).isAtMost(0.95f)
    }

    @Test
    fun `rejected cloud payload degrades to local result`() = runTest {
        val ai = StubAi(
            AiInterpretationResponse.Success(
                soundType = "meow", possibleMood = "hungry",
                interpretation = "Your cat definitely has a disease.",
                confidence = 0.9f, alternative = null, suggestedAction = "Give medicine.",
                explanation = null
            )
        )
        val result = useCase(ai)(ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(),
            cloudConsent = true, preferCloud = true)
        assertThat(result.interpretation.source).isEqualTo(InterpretationSource.RULE_BASED)
        assertThat(result.cloudError).contains("validator")
    }

    @Test
    fun `low-confidence classification never reaches the cloud`() = runTest {
        val unsure = SoundClassification(CatSoundType.MEOW, 0.18f, emptyList(), FEATURES, "stub")
        val ai = StubAi(AiInterpretationResponse.NotConfigured)
        val uc = AnalyzeCatAudioUseCase(
            StubExtractor(), StubClassifier(unsure), RuleBasedInterpreter(), AiResponseValidator(), ai
        )
        val result = uc(ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(), true, true)
        assertThat(ai.calls).isEqualTo(0)
        assertThat(result.interpretation.interpretation).isNull()
    }

    @Test
    fun `the free cloud cap is enforced before any request is made`() = runTest {
        val ai = StubAi(AiInterpretationResponse.Success(
            soundType = "MEOW", possibleMood = "ATTENTION_SEEKING",
            interpretation = "Your cat wants attention.",
            confidence = 0.7f, alternative = null,
            suggestedAction = "Spend a minute with your cat.", explanation = "Measured acoustics."
        ))
        val result = useCase(ai)(
            ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(),
            cloudConsent = true, preferCloud = true,
            isPremium = false,
            cloudUsageUsed = FreeTierLimits.CLOUD_RESPONSES_PER_MONTH
        )
        assertThat(ai.calls).isEqualTo(0)
        assertThat(result.cloudAttempted).isFalse()
        assertThat(result.cloudError).isEqualTo("quota_exhausted")
        assertThat(result.cloudUsageCharged).isFalse()
        assertThat(result.interpretation.source).isEqualTo(InterpretationSource.RULE_BASED)
    }

    @Test
    fun `premium is never capped`() = runTest {
        val ai = StubAi(AiInterpretationResponse.Failure(500, "boom"))
        val result = useCase(ai)(
            ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(),
            cloudConsent = true, preferCloud = true,
            isPremium = true,
            cloudUsageUsed = FreeTierLimits.CLOUD_RESPONSES_PER_MONTH * 3
        )
        // Identical usage as the free-tier test above, but the call goes out.
        assertThat(ai.calls).isEqualTo(1)
        assertThat(result.cloudAttempted).isTrue()
        assertThat(result.cloudError).isNotEqualTo("quota_exhausted")
    }

    @Test
    fun `only a real network attempt is charged`() = runTest {
        // Not configured: nothing left the device, so nothing is counted.
        val offline = useCase(StubAi(AiInterpretationResponse.NotConfigured))(
            ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(), true, true
        )
        assertThat(offline.cloudAttempted).isFalse()
        assertThat(offline.cloudUsageCharged).isFalse()

        // A failure is still a request the server sees, so it is charged.
        val failing = useCase(StubAi(AiInterpretationResponse.Failure(500, "boom")))(
            ShortArray(100), 44100, SupportedLanguage.ENGLISH, null, emptyList(), true, true
        )
        assertThat(failing.cloudAttempted).isTrue()
        assertThat(failing.cloudUsageCharged).isTrue()
    }
}
