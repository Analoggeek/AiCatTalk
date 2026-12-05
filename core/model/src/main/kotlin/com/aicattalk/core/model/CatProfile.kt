package com.aicattalk.core.model

import kotlinx.serialization.Serializable

@Serializable
data class CatProfile(
    val id: Long = 0L,
    val name: String,
    val ageMonths: Int? = null,
    val breed: String? = null,
    val gender: Gender = Gender.UNKNOWN,
    val favoriteFood: String? = null,
    val personality: Personality = Personality.PLAYFUL,
    val knownBehavior: String = "",
    val imageUri: String? = null,
    val preferredSound: CatVocalization = CatVocalization.SHORT_MEOW,
    /** Optional free-form context the user consents to share with cloud AI. */
    val extraContext: String = "",
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    enum class Gender(val label: String) { MALE("Male"), FEMALE("Female"), UNKNOWN("Unknown") }
    enum class Personality(val label: String) {
        PLAYFUL("Playful"), CALM("Calm"), SHY("Shy"), CURIOUS("Curious"), BOSSY("Bossy"), AFFECTIONATE("Affectionate")
    }
}
