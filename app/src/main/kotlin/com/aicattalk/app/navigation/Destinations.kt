package com.aicattalk.app.navigation

/** Central route table. Typed builders keep call sites free of string mistakes. */
object Destinations {
    const val HOME = "home"
    const val TRANSLATOR = "translator"
    const val CAT_TO_HUMAN = "cat_to_human"
    const val CONVERSATION = "conversation"
    const val HISTORY = "history"
    const val CAT_PROFILE = "cat_profile"
    const val SOUND_LIBRARY = "sound_library"
    const val SETTINGS = "settings"
    const val SUBSCRIPTION = "subscription"
    const val ABOUT = "about"
    const val PRIVACY = "privacy"
    const val TERMS = "terms"

    const val CONVERSATION_MODE = "$CONVERSATION?conversationId={conversationId}"

    fun conversation(conversationId: String? = null): String =
        if (conversationId.isNullOrBlank()) CONVERSATION else "$CONVERSATION?conversationId=$conversationId"

    val bottomBarRoutes = setOf(HOME, TRANSLATOR, HISTORY, CAT_PROFILE, SETTINGS)
}
