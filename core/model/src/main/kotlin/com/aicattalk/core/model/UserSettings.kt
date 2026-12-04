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

    /** Length of one usage window. A "month" is 30 days; no calendar arithmetic. */
    const val USAGE_PERIOD_MS = 30L * 24 * 60 * 60 * 1000
}

/**
 * Cloud-usage bookkeeping. Pure so the window rollover can be tested without a
 * clock, a database or Play Billing.
 *
 * A window starts at `usagePeriodStart`. Once 30 days have passed, the window is
 * considered finished and the next cloud call both resets the counter and starts a
 * new window — there is no scheduled job that has to run for this to be correct.
 */
object CloudUsage {

    /** True when the stored window has expired as of [now]. */
    fun isWindowExpired(settings: UserSettings, now: Long): Boolean =
        now - settings.usagePeriodStart > FreeTierLimits.USAGE_PERIOD_MS

    /** Usage that applies right now, after rolling an expired window over to zero. */
    fun usedInCurrentWindow(settings: UserSettings, now: Long): Int =
        if (isWindowExpired(settings, now)) 0 else settings.responsesUsedThisMonth

    fun isExhausted(settings: UserSettings, isPremium: Boolean, now: Long): Boolean =
        !isPremium &&
            usedInCurrentWindow(settings, now) >= FreeTierLimits.CLOUD_RESPONSES_PER_MONTH

    /** Settings after recording one cloud call. */
    fun recordUsage(settings: UserSettings, now: Long): UserSettings =
        if (isWindowExpired(settings, now)) {
            settings.copy(usagePeriodStart = now, responsesUsedThisMonth = 1)
        } else {
            settings.copy(
                usagePeriodStart = if (settings.usagePeriodStart == 0L) now
                else settings.usagePeriodStart,
                responsesUsedThisMonth = settings.responsesUsedThisMonth + 1
            )
        }
}
