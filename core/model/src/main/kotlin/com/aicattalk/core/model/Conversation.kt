package com.aicattalk.core.model

import kotlinx.serialization.Serializable

/** Direction of a single conversation turn. */
enum class TurnDirection { HUMAN_TO_CAT, CAT_TO_HUMAN }

/** How the user spoke. */
enum class InputMode { SPEECH, TYPED, HANDS_FREE }

/**
 * One persisted turn. Audio paths are only ever non-null when the user
 * explicitly enabled recording retention in Settings.
 */
data class ConversationTurn(
    val id: Long = 0L,
    val conversationId: String,
    val direction: TurnDirection,
    val createdAt: Long = System.currentTimeMillis(),
    val catProfileId: Long? = null,
    // Human -> Cat
    val userText: String? = null,
    val detectedIntent: HumanIntent? = null,
    val userLanguage: String? = null,
    val vocalization: CatVocalization? = null,
    // Cat -> Human
    val soundType: CatSoundType? = null,
    val soundConfidence: Float? = null,
    val mood: CatMood? = null,
    val moodConfidence: Float? = null,
    val interpretation: String? = null,
    // Shared
    val source: InterpretationSource? = null,
    val audioPath: String? = null,
    val isFavorite: Boolean = false
)

/** Lightweight row for history lists. */
data class ConversationSummary(
    val conversationId: String,
    val lastMessage: String,
    val lastTimestamp: Long,
    val turnCount: Int,
    val catName: String? = null
)

/** Filters for the history screen. */
data class HistoryFilter(
    val query: String = "",
    val direction: TurnDirection? = null,
    val fromMillis: Long? = null,
    val toMillis: Long? = null,
    val favoritesOnly: Boolean = false
)
