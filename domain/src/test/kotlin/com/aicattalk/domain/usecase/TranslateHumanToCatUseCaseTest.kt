package com.aicattalk.domain.usecase

import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.intent.CatResponsePlanner
import com.aicattalk.domain.intent.IntentClassifier
import com.aicattalk.domain.speech.AiInterpretationClient
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import com.aicattalk.domain.speech.AiIntentResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class FakeAiClient(
    private val configured: Boolean = true,
    private val intent: AiIntentResult? = null
) : AiInterpretationClient {
    var interpretCalls = 0
    override val isConfigured: Boolean get() = configured
    override suspend fun interpret(request: AiInterpretationRequest): AiInterpretationResponse {
        interpretCalls++
        return AiInterpretationResponse.NotConfigured
    }
    override suspend fun classifyHumanIntent(text: String, language: SupportedLanguage) = intent
}

class TranslateHumanToCatUseCaseTest {

    private fun useCase(client: AiInterpretationClient = FakeAiClient(configured = false)) =
        TranslateHumanToCatUseCase(IntentClassifier(), CatResponsePlanner(), client)

    @Test
    fun `offline path never contacts the cloud`() = runTest {
        val client = FakeAiClient(configured = true, intent = AiIntentResult("play", 0.99f, "en"))
        val outcome = useCase(client)("hello cat", SupportedLanguage.ENGLISH, cloudConsent = false, preferCloud = true)
        assertThat(outcome.aiRefined).isFalse()
        assertThat(client.interpretCalls).isEqualTo(0)
    }

    @Test
    fun `cloud can only upgrade confidence, not downgrade a solid local match`() = runTest {
        val vague = FakeAiClient(intent = AiIntentResult("custom", 0.2f, "en"))
        val outcome = useCase(vague)("let's play with the ball", SupportedLanguage.ENGLISH, true, true)
        assertThat(outcome.plan.intent).isEqualTo(HumanIntent.PLAY)
        assertThat(outcome.aiRefined).isFalse()
    }

    @Test
    fun `cloud refinement is accepted when more confident`() = runTest {
        val confident = FakeAiClient(intent = AiIntentResult("food", 0.95f, "en"))
        val outcome = useCase(confident)("something ambiguous", SupportedLanguage.ENGLISH, true, true)
        assertThat(outcome.plan.intent).isEqualTo(HumanIntent.FOOD)
        assertThat(outcome.aiRefined).isTrue()
    }

    @Test
    fun `cloud exception degrades gracefully to local plan`() = runTest {
        val throwing = object : AiInterpretationClient {
            override val isConfigured = true
            override suspend fun interpret(request: AiInterpretationRequest) = AiInterpretationResponse.Offline
            override suspend fun classifyHumanIntent(text: String, language: SupportedLanguage): AiIntentResult =
                throw IllegalStateException("network down")
        }
        val outcome = useCase(throwing)("good morning", SupportedLanguage.ENGLISH, true, true)
        assertThat(outcome.plan.intent).isEqualTo(HumanIntent.GOOD_MORNING)
        assertThat(outcome.plan.displayText).isNotEmpty()
    }
}
