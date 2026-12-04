package com.aicattalk.data.repository

import com.aicattalk.core.ai.cloud.CloudAiClient
import com.aicattalk.core.ai.consent.CloudConsentGuard
import com.aicattalk.core.datastore.SettingsDataStore
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.config.BuildTimeAiDefaults
import com.aicattalk.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val store: SettingsDataStore,
    private val cloudClient: CloudAiClient,
    private val consentGuard: CloudConsentGuard,
    private val defaults: BuildTimeAiDefaults
) : SettingsRepository {

    override val settings: Flow<UserSettings> = store.settings.onEach { syncAi(it) }

    override suspend fun current(): UserSettings = store.current().also { syncAi(it) }

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        store.update(transform)
        syncAi(store.current())
    }

    /** @throws SecureStorageUnavailable when the Keystore cannot be used. */
    override suspend fun setApiKey(key: String) {
        if (!store.setApiKey(key)) throw SecureStorageUnavailable()
        syncAi(store.current())
    }

    override suspend fun hasApiKey(): Boolean = store.hasApiKey()

    override suspend fun apiKey(): String? = store.apiKey()

    override suspend fun clearApiKey() {
        store.clearApiKey()
        syncAi(store.current())
    }

    /**
     * Pushes the current configuration into the AI layer. If the user has not set
     * a base URL in Settings, the build-time default (never a key) is used.
     */
    private suspend fun syncAi(settings: UserSettings) {
        consentGuard.update(settings.cloudConsentGranted, settings.cloudAiEnabled)
        val key = store.apiKey().orEmpty()
        val baseUrl = settings.aiBaseUrl.ifBlank { defaults.aiBaseUrl }
        val model = settings.aiModel.ifBlank { defaults.aiModel.ifBlank { FALLBACK_MODEL } }
        cloudClient.configure(baseUrl, model, key)
    }

    /** Raised instead of silently storing a credential in plaintext. */
    class SecureStorageUnavailable : IllegalStateException(
        "Secure credential storage is unavailable on this device"
    )

    companion object {
        const val FALLBACK_MODEL = "gpt-4o-mini"
    }
}
