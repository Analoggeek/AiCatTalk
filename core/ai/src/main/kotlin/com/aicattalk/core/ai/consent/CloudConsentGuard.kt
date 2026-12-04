package com.aicattalk.core.ai.consent

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central gate for anything that leaves the device.
 *
 * The app may send *text context* (a sentence the user typed, an acoustic
 * feature summary) to a cloud model — never raw audio. Every call site must
 * pass through this guard, which enforces:
 *  1. explicit user consent recorded in Settings,
 *  2. no identifiers in the payload (see [sanitize]).
 */
@Singleton
class CloudConsentGuard @Inject constructor() {

    @Volatile private var consentGranted = false
    @Volatile private var enabled = true

    fun update(consent: Boolean, cloudEnabled: Boolean) {
        consentGranted = consent
        enabled = cloudEnabled
    }

    fun canUseCloud(): Boolean = enabled && consentGranted

    /**
     * Removes anything that could identify the user before a payload is sent.
     * The sentence itself is kept (the user chose to translate it), but emails,
     * phone numbers and URLs are stripped.
     */
    fun sanitize(text: String): String = text
        .replace(Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+"), "[email]")
        .replace(Regex("\\+?\\d[\\d\\s-]{7,}\\d"), "[number]")
        .replace(Regex("https?://\\S+"), "[link]")
        .take(500)
}
