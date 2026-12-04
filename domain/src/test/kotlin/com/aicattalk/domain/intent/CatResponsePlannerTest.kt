package com.aicattalk.domain.intent

import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SupportedLanguage
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CatResponsePlannerTest {

    private val planner = CatResponsePlanner()

    @Test
    fun `every intent produces a non-empty plan within the natural pitch window`() {
        HumanIntent.entries.forEach { intent ->
            val plan = planner.plan("test", intent, 0.8f, SupportedLanguage.ENGLISH)
            assertThat(plan.vocalizations).isNotEmpty()
            assertThat(plan.pitchFactor).isIn(RANGE)
            assertThat(plan.displayText).isNotEmpty()
        }
    }

    @Test
    fun `play uses an excited chirp first`() {
        val plan = planner.plan("let's play", HumanIntent.PLAY, 0.9f, SupportedLanguage.ENGLISH)
        assertThat(plan.vocalizations.first()).isEqualTo(CatVocalization.EXCITED_CHIRP)
    }

    @Test
    fun `sleeping responses never include a meow`() {
        val plan = planner.plan("sleep now", HumanIntent.SLEEPING, 0.9f, SupportedLanguage.ENGLISH)
        assertThat(plan.vocalizations).containsNoneOf(
            CatVocalization.SHORT_MEOW, CatVocalization.LONG_MEOW, CatVocalization.PLAYFUL_MEOW
        )
    }

    @Test
    fun `response text is localised`() {
        val hi = planner.plan("नमस्ते", HumanIntent.GREETING, 0.9f, SupportedLanguage.HINDI)
        val en = planner.plan("hello", HumanIntent.GREETING, 0.9f, SupportedLanguage.ENGLISH)
        assertThat(hi.displayText).isNotEqualTo(en.displayText)
        assertThat(hi.displayText).contains("नमस्ते")
    }

    @Test
    fun `stop responses de-escalate to a single soft sound`() {
        val plan = planner.plan("stop", HumanIntent.STOP, 0.9f, SupportedLanguage.ENGLISH)
        assertThat(plan.vocalizations).hasSize(1)
        assertThat(plan.vocalizations.first()).isEqualTo(CatVocalization.SOFT_ATTENTION)
    }

    @Test
    fun `hunger uses an attention call, not a purr`() {
        val plan = planner.plan("are you hungry?", HumanIntent.FOOD, 0.9f, SupportedLanguage.ENGLISH)
        assertThat(plan.vocalizations.first()).isEqualTo(CatVocalization.SOFT_ATTENTION)
    }

    companion object {
        private val RANGE = 0.85f..1.12f
    }
}
