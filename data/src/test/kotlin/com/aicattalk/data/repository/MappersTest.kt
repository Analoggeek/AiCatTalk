package com.aicattalk.data.repository

import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.TurnDirection
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MappersTest {

    @Test
    fun `conversation turn survives a full round trip`() {
        val original = ConversationTurn(
            id = 7, conversationId = "abc", direction = TurnDirection.CAT_TO_HUMAN,
            createdAt = 123L, catProfileId = 2, soundType = CatSoundType.MEOW,
            soundConfidence = 0.81f, mood = CatMood.ATTENTION_SEEKING, moodConfidence = 0.66f,
            interpretation = "She may want company", source = InterpretationSource.RULE_BASED,
            isFavorite = true
        )
        val restored = original.toEntity().toDomain()
        assertThat(restored).isEqualTo(original)
    }

    @Test
    fun `human turn round trips intent and vocalisation`() {
        val original = ConversationTurn(
            conversationId = "x", direction = TurnDirection.HUMAN_TO_CAT,
            userText = "let's play", detectedIntent = HumanIntent.PLAY,
            vocalization = CatVocalization.EXCITED_CHIRP, userLanguage = "en"
        )
        assertThat(original.toEntity().toDomain()).isEqualTo(original)
    }

    @Test
    fun `search text is built from sentence and interpretation`() {
        val turn = ConversationTurn(
            conversationId = "c", direction = TurnDirection.CAT_TO_HUMAN,
            interpretation = "may be hungry"
        )
        assertThat(turn.toEntity().searchText).contains("may be hungry")
    }

    @Test
    fun `cat profile round trips including nulls`() {
        val profile = CatProfile(
            id = 3, name = "Mochi", ageMonths = null, breed = null,
            personality = CatProfile.Personality.CALM, knownBehavior = "chirps at birds",
            preferredSound = CatVocalization.TRILL, isActive = true
        )
        val restored = profile.toEntity().toDomain()
        assertThat(restored.name).isEqualTo("Mochi")
        assertThat(restored.breed).isNull()
        assertThat(restored.personality).isEqualTo(CatProfile.Personality.CALM)
        assertThat(restored.preferredSound).isEqualTo(CatVocalization.TRILL)
    }

    @Test
    fun `unknown enum strings degrade safely instead of crashing`() {
        val entity = ConversationTurn(
            conversationId = "z", direction = TurnDirection.HUMAN_TO_CAT
        ).toEntity().copy(soundType = "SOMETHING_NEW", mood = "CONFUSED")
        val restored = entity.toDomain()
        assertThat(restored.soundType).isNull()
        assertThat(restored.mood).isNull()
    }
}
