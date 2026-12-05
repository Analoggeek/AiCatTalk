package com.aicattalk.core.model

/**
 * The result of understanding a human sentence and choosing how the cat
 * companion should respond. [vocalizations] is an ordered playback sequence
 * (e.g. short meow → soft purr) so responses never repeat a single asset.
 */
data class CatIntentPlan(
    val intent: HumanIntent,
    val confidence: Float,
    val vocalizations: List<CatVocalization>,
    /** Bounded pitch multiplier, 0.85..1.12 — anything else sounds synthetic. */
    val pitchFactor: Float = 1.0f,
    val gainDb: Float = 0f,
    val reason: String,
    /** What the cat "says back" displayed next to the original sentence. */
    val displayText: String,
    val userText: String,
    val language: SupportedLanguage
)

/** Network / AI status surfaced in the UI chrome. */
enum class ConnectionState { ONLINE, OFFLINE, CHECKING }

/** All recoverable errors surfaced by the app, each with a user-facing message. */
sealed class CatTalkError(val userMessage: String, val recoveryHint: String) {
    data object MicPermissionDenied : CatTalkError(
        "Cat Talk AI needs the microphone to listen to your cat.",
        "Tap Allow, or open Settings → Permissions → Microphone."
    )
    data object NoMicrophone : CatTalkError(
        "No microphone was detected on this device.",
        "Connect a headset with a microphone and try again."
    )
    data object RecordingInterrupted : CatTalkError(
        "The recording was interrupted.",
        "Another app may be using the microphone. Try again."
    )
    data object EmptyAudio : CatTalkError(
        "We couldn't hear anything in that recording.",
        "Move a little closer to your cat and record again."
    )
    data object TooNoisy : CatTalkError(
        "The background noise was too high to analyse that sound.",
        "Find a quieter spot or hold the phone closer."
    )
    data object SpeechNotRecognized : CatTalkError(
        "We couldn't turn your speech into text.",
        "Speak a little more slowly, or type your sentence instead."
    )
    data class UnsupportedLanguage(val language: SupportedLanguage) : CatTalkError(
        "Speech recognition isn't installed for ${language.displayName}.",
        "Install the language pack in Google app settings, or pick English."
    )
    data object Offline : CatTalkError(
        "You're offline and cloud AI is unavailable.",
        "Offline mode still gives a basic interpretation from the on-device model."
    )
    data class ApiError(val status: Int?, val detail: String) : CatTalkError(
        "The AI service could not be reached${if (status != null) " (HTTP $status)" else ""}.",
        "Check your API key in Settings → AI, then try again."
    )
    data object RateLimited : CatTalkError(
        "You've reached the cloud AI limit for this period.",
        "Upgrade to Premium or use on-device interpretation."
    )
    data object InvalidApiResponse : CatTalkError(
        "The AI returned a response we couldn't verify.",
        "We discarded it for safety. Try again or use on-device mode."
    )
    data object ModelUnavailable : CatTalkError(
        "The on-device sound model isn't installed.",
        "Signals-based analysis is used instead. See the README to bundle the model."
    )
    data object LowConfidence : CatTalkError(
        "We're not confident about that sound.",
        "Record 2–5 seconds of a single clear vocalisation and try again."
    )
    data object PlaybackFailure : CatTalkError(
        "Audio playback failed.",
        "Check your media volume and try again."
    )
    data object DatabaseError : CatTalkError(
        "Saving failed.",
        "Free up storage space and try again."
    )
    data object TtsUnavailable : CatTalkError(
        "Text-to-speech isn't available in this language.",
        "Install a voice in Settings → Languages → Text-to-speech output."
    )
    data object BillingUnavailable : CatTalkError(
        "Google Play Billing isn't available on this device.",
        "Premium features need the Play Store app."
    )
}
