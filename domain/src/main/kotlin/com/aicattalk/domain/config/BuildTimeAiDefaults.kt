package com.aicattalk.domain.config

/**
 * Non-secret AI endpoint defaults supplied by the app module at build time.
 *
 * A *key* is never provided here — only the endpoint and model name, and only
 * when the build explicitly sets them. Users can override both in Settings.
 */
interface BuildTimeAiDefaults {
    val aiBaseUrl: String
    val aiModel: String
}
