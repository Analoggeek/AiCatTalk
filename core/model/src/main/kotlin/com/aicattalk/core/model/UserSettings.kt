package com.aicattalk.core.model

/**
 * App-wide user preferences. Immutable value object persisted via DataStore.
 * Separates the *app* language from the *speech input* language by design.
 */
data class UserSettings(
    val appLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val speechInputLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val interpretationLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val soundVolume: Float = 0.85f,
    val playbackSpeed: Float = 1.0f,
    val recordingMaxDurationSec: Int = 15,
    val microphoneSensitivity: Float = 0.5f,
    val autoSilenceDetection: Boolean = true,
    val silenceThresholdDb: Float = -38f,
    val silenceTailMs: Int = 900,
    val saveRecordings: Boolean = false,
    val cloudAiEnabled: Boolean = true,
    val cloudConsentGranted: Boolean = false,
    // Cloud credentials — stored encrypted, never logged.
    val aiBaseUrl: String = "",
    val aiModel: String = "",
    val ttsVoice: String = "",
    val ttsSpeed: Float = 1.0f,
    val hapticsEnabled: Boolean = true,
    val analyticsOptIn: Boolean = false,
    val hasSeenOnboarding: Boolean = false,
    val subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    val responsesUsedThisMonth: Int = 0,
    val usagePeriodStart: Long = 0L
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Free-tier limits. Kept in the model so both UI and domain agree. */
object FreeTierLimits {
    const val MAX_CAT_PROFILES = 1
    const val CLOUD_RESPONSES_PER_MONTH = 25
    const val MAX_SAVED_HISTORY_TURNS = 200
    const val SOUND_LIBRARY_UNLOCKED_CATEGORIES = 3
}
