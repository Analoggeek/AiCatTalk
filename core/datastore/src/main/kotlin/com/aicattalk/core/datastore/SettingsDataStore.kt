package com.aicattalk.core.datastore

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.ThemeMode
import com.aicattalk.core.model.UserSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "cattalk_settings")

/**
 * Preferences storage.
 *
 *  · Non-sensitive settings live in Jetpack DataStore (atomic, Flow-based).
 *  · The AI API key lives in [EncryptedSharedPreferences] backed by a hardware
 *    Keystore master key — it is never written to DataStore, never logged and
 *    never included in an export or backup.
 */
@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        val INTERPRET_LANGUAGE = stringPreferencesKey("interpret_language")
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val VOLUME = floatPreferencesKey("volume")
        val SPEED = floatPreferencesKey("playback_speed")
        val MAX_RECORD_SEC = intPreferencesKey("max_record_sec")
        val MIC_SENSITIVITY = floatPreferencesKey("mic_sensitivity")
        val AUTO_SILENCE = booleanPreferencesKey("auto_silence")
        val SILENCE_DB = floatPreferencesKey("silence_db")
        val SILENCE_TAIL = intPreferencesKey("silence_tail")
        val SAVE_RECORDINGS = booleanPreferencesKey("save_recordings")
        val CLOUD_ENABLED = booleanPreferencesKey("cloud_enabled")
        val CLOUD_CONSENT = booleanPreferencesKey("cloud_consent")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val TTS_VOICE = stringPreferencesKey("tts_voice")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val HAPTICS = booleanPreferencesKey("haptics")
        val ANALYTICS = booleanPreferencesKey("analytics")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val TIER = stringPreferencesKey("tier")
        val USAGE = intPreferencesKey("usage")
        val USAGE_PERIOD = longPreferencesKey("usage_period")
    }

    /** Null when the Keystore is unusable — we then refuse to store a key at all. */
    private val securePrefs: SharedPreferences? by lazy { createEncryptedPrefs() }

    private fun createEncryptedPrefs(): SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "cattalk_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        // Extremely rare (Keystore corruption on some devices). Fail closed: we do
        // not fall back to plaintext credential storage on disk.
        Log.e("SettingsDataStore", "Encrypted storage unavailable; credential storage disabled")
        null
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map { p ->
        UserSettings(
            appLanguage = SupportedLanguage.fromCode(p[Keys.APP_LANGUAGE]),
            speechInputLanguage = SupportedLanguage.fromCode(p[Keys.SPEECH_LANGUAGE]),
            interpretationLanguage = SupportedLanguage.fromCode(p[Keys.INTERPRET_LANGUAGE]),
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            soundVolume = p[Keys.VOLUME] ?: 0.85f,
            playbackSpeed = p[Keys.SPEED] ?: 1.0f,
            recordingMaxDurationSec = p[Keys.MAX_RECORD_SEC] ?: 15,
            microphoneSensitivity = p[Keys.MIC_SENSITIVITY] ?: 0.5f,
            autoSilenceDetection = p[Keys.AUTO_SILENCE] ?: true,
            silenceThresholdDb = p[Keys.SILENCE_DB] ?: -38f,
            silenceTailMs = p[Keys.SILENCE_TAIL] ?: 900,
            saveRecordings = p[Keys.SAVE_RECORDINGS] ?: false,
            cloudAiEnabled = p[Keys.CLOUD_ENABLED] ?: true,
            cloudConsentGranted = p[Keys.CLOUD_CONSENT] ?: false,
            aiBaseUrl = p[Keys.AI_BASE_URL] ?: "",
            aiModel = p[Keys.AI_MODEL] ?: "",
            ttsVoice = p[Keys.TTS_VOICE] ?: "",
            ttsSpeed = p[Keys.TTS_SPEED] ?: 1.0f,
            hapticsEnabled = p[Keys.HAPTICS] ?: true,
            analyticsOptIn = p[Keys.ANALYTICS] ?: false,
            hasSeenOnboarding = p[Keys.ONBOARDED] ?: false,
            subscriptionTier = runCatching { SubscriptionTier.valueOf(p[Keys.TIER] ?: "FREE") }
                .getOrDefault(SubscriptionTier.FREE),
            responsesUsedThisMonth = p[Keys.USAGE] ?: 0,
            usagePeriodStart = p[Keys.USAGE_PERIOD] ?: 0L
        )
    }

    suspend fun current(): UserSettings = settings.first()

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        val next = transform(current())
        context.settingsDataStore.edit { p ->
            p[Keys.APP_LANGUAGE] = next.appLanguage.code
            p[Keys.SPEECH_LANGUAGE] = next.speechInputLanguage.code
            p[Keys.INTERPRET_LANGUAGE] = next.interpretationLanguage.code
            p[Keys.THEME] = next.themeMode.name
            p[Keys.DYNAMIC_COLOR] = next.dynamicColor
            p[Keys.VOLUME] = next.soundVolume.coerceIn(0f, 1f)
            p[Keys.SPEED] = next.playbackSpeed.coerceIn(0.5f, 2f)
            p[Keys.MAX_RECORD_SEC] = next.recordingMaxDurationSec.coerceIn(3, 60)
            p[Keys.MIC_SENSITIVITY] = next.microphoneSensitivity.coerceIn(0f, 1f)
            p[Keys.AUTO_SILENCE] = next.autoSilenceDetection
            p[Keys.SILENCE_DB] = next.silenceThresholdDb.coerceIn(-70f, -10f)
            p[Keys.SILENCE_TAIL] = next.silenceTailMs.coerceIn(300, 3000)
            p[Keys.SAVE_RECORDINGS] = next.saveRecordings
            p[Keys.CLOUD_ENABLED] = next.cloudAiEnabled
            p[Keys.CLOUD_CONSENT] = next.cloudConsentGranted
            p[Keys.AI_BASE_URL] = next.aiBaseUrl.take(300)
            p[Keys.AI_MODEL] = next.aiModel.take(120)
            p[Keys.TTS_VOICE] = next.ttsVoice
            p[Keys.TTS_SPEED] = next.ttsSpeed.coerceIn(0.5f, 2f)
            p[Keys.HAPTICS] = next.hapticsEnabled
            p[Keys.ANALYTICS] = next.analyticsOptIn
            p[Keys.ONBOARDED] = next.hasSeenOnboarding
            p[Keys.TIER] = next.subscriptionTier.name
            p[Keys.USAGE] = next.responsesUsedThisMonth
            p[Keys.USAGE_PERIOD] = next.usagePeriodStart
        }
    }

    /** @return false when secure storage is unavailable (key intentionally not saved). */
    suspend fun setApiKey(key: String): Boolean {
        val prefs = securePrefs ?: return false
        if (key.isBlank()) prefs.edit().remove(KEY_AI_API).apply()
        else prefs.edit().putString(KEY_AI_API, key).apply()
        return true
    }

    suspend fun hasApiKey(): Boolean = !securePrefs?.getString(KEY_AI_API, null).isNullOrBlank()

    suspend fun apiKey(): String? =
        securePrefs?.getString(KEY_AI_API, null)?.takeIf { it.isNotBlank() }

    suspend fun clearApiKey() {
        securePrefs?.edit()?.remove(KEY_AI_API)?.apply()
    }

    /** Wipes every preference. Used by "Delete all data". */
    suspend fun clearAll() {
        context.settingsDataStore.edit { it.clear() }
        securePrefs?.edit()?.clear()?.apply()
    }

    private companion object {
        const val KEY_AI_API = "ai_api_key"
    }
}
