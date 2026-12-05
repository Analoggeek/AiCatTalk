package com.aicattalk.domain.intent

import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SupportedLanguage
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IntentClassifierTest {

    private val classifier = IntentClassifier()

    @Test
    fun `english greetings are detected`() {
        for (phrase in listOf("hello kitty", "hi there", "hey baby")) {
            assertThat(classifier.classify(phrase).intent).isEqualTo(HumanIntent.GREETING)
        }
    }

    @Test
    fun `hindi and hinglish phrases are understood`() {
        val cases = mapOf(
            "kya tumhe khana chahiye?" to HumanIntent.FOOD,
            "paani piyo" to HumanIntent.WATER,
            "chalo khelte hain" to HumanIntent.PLAY,
            "idhar aao" to HumanIntent.COME_HERE,
            "अच्छा बच्चा, प्यार है" to HumanIntent.AFFECTION,
            "सो जाओ अब" to HumanIntent.SLEEPING
        )
        cases.forEach { (phrase, expected) ->
            assertThat(classifier.classify(phrase, SupportedLanguage.HINGLISH).intent)
                .isEqualTo(expected)
        }
    }

    @Test
    fun `multi-word hints aren't shadowed by short ones - good night`() {
        assertThat(
            classifier.classify("good night, sleep well").intent
        ).isEqualTo(HumanIntent.GOOD_NIGHT)
    }

    @Test
    fun `unknown text falls back to custom with moderate confidence`() {
        val result = classifier.classify("quantum chromodynamics")
        assertThat(result.intent).isEqualTo(HumanIntent.CUSTOM)
        assertThat(result.confidence).isLessThan(0.5f)
    }

    @Test
    fun `empty input yields custom with zero confidence`() {
        assertThat(classifier.classify("").intent).isEqualTo(HumanIntent.CUSTOM)
        assertThat(classifier.classify("   ").confidence).isEqualTo(0f)
    }

    @Test
    fun `confidence saturates but never reaches 1`() {
        val r = classifier.classify("good morning good morning morning subah suprabhat")
        assertThat(r.intent).isEqualTo(HumanIntent.GOOD_MORNING)
        assertThat(r.confidence).isAtMost(0.97f)
    }

    @Test
    fun `stop commands are recognised across languages`() {
        assertThat(classifier.classify("stop it now").intent).isEqualTo(HumanIntent.STOP)
        assertThat(classifier.classify("chhodo ab").intent).isEqualTo(HumanIntent.STOP)
        assertThat(classifier.classify("arrête").intent).isEqualTo(HumanIntent.STOP)
    }

    @Test
    fun `stop stays ahead of affection when both appear`() {
        val r = classifier.classify("stop doing that my sweet cat")
        assertThat(r.intent).isEqualTo(HumanIntent.STOP)
    }
}
