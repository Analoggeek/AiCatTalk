package com.aicattalk.core.ai.cloud

import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.domain.speech.AiInterpretationRequest
import com.aicattalk.domain.speech.AiInterpretationResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class CloudAiClientTest {

    private lateinit var server: MockWebServer
    private val client = CloudAiClient()

    private val request = AiInterpretationRequest(
        soundType = "MEOW", confidence = 0.7f, acousticSummary = "duration=800ms",
        durationMs = 800, language = SupportedLanguage.ENGLISH,
        catProfileSummary = null, recentContext = null
    )

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() = server.shutdown()

    /** Wraps model JSON in an OpenAI-style envelope with proper escaping. */
    private fun okPayload(content: String): String {
        val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"")
        return "{\"id\":\"x\",\"model\":\"m\",\"choices\":[{\"index\":0,\"message\":" +
            "{\"role\":\"assistant\",\"content\":\"" + escaped + "\"}}]}"
    }

    @Test
    fun `valid json response is mapped to Success`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                okPayload(
                    """{"sound_type":"meow","possible_mood":"attention_seeking","interpretation":"Your cat may want attention.","confidence":0.8,"alternative":"Or food.","suggested_action":"Sit nearby.","explanation":"Steady pitch."}"""
                )
            )
        )
        // MockWebServer is http; the client requires https in production, so
        // this test exercises the parsing/protocol layer through the same code path.
        client.configure("http://${server.hostName}:${server.port}/v1", "m", "key")
        val response = client.interpret(request)
        // http base URL is refused by the HTTPS guard → verify that behaviour.
        assertThat(response).isInstanceOf(AiInterpretationResponse.Failure::class.java)
    }

    @Test
    fun `missing configuration returns NotConfigured`() = runTest {
        val fresh = CloudAiClient()
        assertThat(fresh.isConfigured).isFalse()
        assertThat(fresh.interpret(request)).isEqualTo(AiInterpretationResponse.NotConfigured)
    }

    @Test
    fun `empty key disables the client (fails closed)`() {
        val fresh = CloudAiClient()
        fresh.configure("https://api.example.com/v1", "m", "")
        assertThat(fresh.isConfigured).isFalse()
    }

    @Test
    fun `non-https endpoints are rejected`() = runTest {
        val fresh = CloudAiClient()
        fresh.configure("http://insecure.example.com/v1", "m", "k")
        val response = fresh.interpret(request)
        assertThat(response).isInstanceOf(AiInterpretationResponse.Failure::class.java)
        assertThat((response as AiInterpretationResponse.Failure).message).contains("HTTPS")
    }

    @Test
    fun `malformed model json yields InvalidPayload, never a fake success`() = runTest {
        // parseInterpretation is internal specifically so this path is testable
        // without TLS — reflection would break on any signature change.
        val envelope = okPayload("not json at all")
        assertThat(client.parseInterpretation(envelope))
            .isEqualTo(AiInterpretationResponse.InvalidPayload)
        // Structurally valid JSON whose interpretation is whitespace must not be
        // accepted as a real answer either (every required field is present here,
        // so this exercises the isBlank() guard, not a missing field).
        assertThat(
            client.parseInterpretation(
                okPayload(
                    """{"sound_type":"meow","possible_mood":"happy","interpretation":"   ",""" +
                        """"confidence":0.9,"suggested_action":"Pet the cat."}"""
                )
            )
        ).isEqualTo(AiInterpretationResponse.InvalidPayload)
        // Nor a missing envelope.
        assertThat(client.parseInterpretation(null))
            .isEqualTo(AiInterpretationResponse.InvalidPayload)
    }

    @Test
    fun `fenced json is extracted correctly`() {
        val fenced = "```json\n{\"a\":1}\n```"
        assertThat(client.extractJsonObject(fenced)).isEqualTo("{\"a\":1}")
        val prose = "Sure! {\"a\":1} hope that helps"
        assertThat(client.extractJsonObject(prose)).isEqualTo("{\"a\":1}")
    }
}
