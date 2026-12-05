package com.aicattalk.core.model

/**
 * Types of cat vocalisations recognised by the on-device classifier.
 *
 * These describe *acoustics*, not meaning. A meow can express many things; the
 * app never claims a one-to-one translation. See `docs/INTERPRETATION.md`.
 */
enum class CatSoundType(val displayName: String) {
    MEOW("Meow"),
    PURR("Purring"),
    HISS("Hissing"),
    GROWL("Growling"),
    CHIRP("Chirping"),
    TRILL("Trilling"),
    DISTRESS("Distress-like vocalisation"),
    UNKNOWN("Unknown / unclear sound");

    companion object {
        val classifierClasses: List<CatSoundType> =
            listOf(MEOW, PURR, HISS, GROWL, CHIRP, TRILL, DISTRESS, UNKNOWN)
    }
}

/** Playable, curated vocalisation categories used by the cat-sound engine and library. */
enum class CatVocalization(val displayName: String, val category: String) {
    SHORT_MEOW("Short meow", "cute_meows"),
    LONG_MEOW("Long meow", "cute_meows"),
    FRIENDLY_GREETING("Friendly greeting meow", "greetings"),
    KITTEN_MEOW("Kitten meow", "kitten"),
    SOFT_ATTENTION("Soft attention meow", "attention"),
    PLAYFUL_MEOW("Playful meow", "playful"),
    EXCITED_CHIRP("Excited chirp", "playful"),
    TRILL("Trill", "greetings"),
    SOFT_PURR("Soft purr", "purring"),
    HAPPY_PURR("Happy purr", "happy"),
    RELAX_SOUND("Relaxing purr loop", "relaxing"),
    DISTRESS_CALL("Distress call", "attention")
}

/** Possible emotional readings. Always presented as *possible*, never certain. */
enum class CatMood(val displayName: String) {
    RELAXED("Relaxed"),
    INTERESTED("Interested"),
    ATTENTION_SEEKING("Attention-seeking"),
    EXCITED("Excited"),
    HUNGRY("Possibly hungry"),
    PLAYFUL("Playful"),
    FEARFUL("Fearful"),
    IRRITATED("Irritated"),
    DEFENSIVE("Defensive"),
    POSSIBLE_DISCOMFORT("Possible discomfort"),
    UNKNOWN("Uncertain");

    val isNegativeArousal: Boolean
        get() = this in setOf(FEARFUL, IRRITATED, DEFENSIVE, POSSIBLE_DISCOMFORT)
}

/** Human intent recognised from the user's sentence. */
enum class HumanIntent(val displayName: String) {
    GREETING("Greeting"),
    AFFECTION("Affection"),
    FOOD("Food"),
    WATER("Water"),
    PLAY("Play"),
    ATTENTION("Attention"),
    COMFORT("Comfort"),
    SLEEPING("Sleeping"),
    COME_HERE("Come here"),
    STOP("Stop"),
    GOOD_MORNING("Good morning"),
    GOOD_NIGHT("Good night"),
    REASSURANCE("Reassurance"),
    CUSTOM("Custom sentence");

    companion object {
        fun fromNameOrNull(raw: String?): HumanIntent? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.displayName.equals(raw, true) }
    }
}

/** Languages offered for speech input / interpretation / TTS. */
enum class SupportedLanguage(
    val code: String,
    val displayName: String,
    val localeTag: String,
    val speechRecognizerLocale: String,
    val supportsTts: Boolean = true,
    val supportsCloud: Boolean = true
) {
    ENGLISH("en", "English", "en", "en-US"),
    HINDI("hi", "हिन्दी (Hindi)", "hi", "hi-IN"),
    HINGLISH("hi-Latn", "Hinglish", "hi-Latn", "en-IN"),
    SPANISH("es", "Español", "es", "es-ES"),
    FRENCH("fr", "Français", "fr", "fr-FR"),
    GERMAN("de", "Deutsch", "de", "de-DE"),
    JAPANESE("ja", "日本語", "ja", "ja-JP"),
    CHINESE("zh", "中文", "zh-Hans", "zh-CN"),
    ARABIC("ar", "العربية", "ar", "ar-SA");

    companion object {
        fun fromCode(code: String?): SupportedLanguage =
            entries.firstOrNull { it.code.equals(code, true) || it.localeTag.equals(code, true) }
                ?: ENGLISH
    }
}

/** Subscription entitlements. Pure enum so `domain` stays Android-free. */
enum class SubscriptionTier { FREE, PREMIUM }

/** Where an interpretation came from. Shown in UI so users always know. */
enum class InterpretationSource { CLOUD_MODEL, LOCAL_MODEL, ON_DEVICE_CLASSIFIER, RULE_BASED }
