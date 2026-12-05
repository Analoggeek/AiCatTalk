package com.aicattalk.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.common.formatFileSize
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.ThemeMode
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.storage.AudioStorageContract
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val apiKeyPresent: Boolean = false,
    val showApiKeyDialog: Boolean = false,
    val cacheSize: String = "0 B",
    val recordingSize: String = "0 B",
    val savedTurnCount: Int = 0,
    val message: String? = null,
    val testingConnection: Boolean = false
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val conversationRepository: ConversationRepository,
    private val audioStorage: AudioStorageContract
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _ui = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    apiKeyPresent = settingsRepository.hasApiKey(),
                    cacheSize = audioStorage.cacheSizeBytes().formatFileSize(),
                    recordingSize = audioStorage.totalBytes().formatFileSize(),
                    savedTurnCount = runCatching { conversationRepository.countTurns() }.getOrDefault(0)
                )
            }
        }
    }

    fun setAppLanguage(language: SupportedLanguage) = update { it.copy(appLanguage = language) }
    fun setSpeechLanguage(language: SupportedLanguage) = update { it.copy(speechInputLanguage = language) }
    fun setInterpretLanguage(language: SupportedLanguage) = update { it.copy(interpretationLanguage = language) }
    fun setTheme(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setVolume(v: Float) = update { it.copy(soundVolume = v) }
    fun setPlaybackSpeed(v: Float) = update { it.copy(playbackSpeed = v) }
    fun setMaxRecording(sec: Int) = update { it.copy(recordingMaxDurationSec = sec) }
    fun setSensitivity(v: Float) = update { it.copy(microphoneSensitivity = v) }
    fun setAutoSilence(enabled: Boolean) = update { it.copy(autoSilenceDetection = enabled) }
    fun setSilenceTail(ms: Int) = update { it.copy(silenceTailMs = ms) }
    fun setSaveRecordings(enabled: Boolean) = update { it.copy(saveRecordings = enabled) }
    fun setCloudEnabled(enabled: Boolean) = update {
        // Turning cloud on always re-confirms consent in the UI before it is used.
        it.copy(cloudAiEnabled = enabled, cloudConsentGranted = if (!enabled) false else it.cloudConsentGranted)
    }
    fun setCloudConsent(granted: Boolean) = update { it.copy(cloudConsentGranted = granted) }
    fun setAiBaseUrl(url: String) = update { it.copy(aiBaseUrl = url.trim()) }
    fun setAiModel(model: String) = update { it.copy(aiModel = model.trim()) }
    fun setTtsSpeed(v: Float) = update { it.copy(ttsSpeed = v) }
    fun setDynamicColor(enabled: Boolean) = update { it.copy(dynamicColor = enabled) }
    fun setHaptics(enabled: Boolean) = update { it.copy(hapticsEnabled = enabled) }
    fun setAnalytics(optIn: Boolean) = update { it.copy(analyticsOptIn = optIn) }

    private fun update(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun showApiKeyDialog(show: Boolean) = _ui.update { it.copy(showApiKeyDialog = show) }

    fun saveApiKey(key: String) {
        viewModelScope.launch {
            val saved = runCatching { settingsRepository.setApiKey(key) }.isSuccess
            _ui.update {
                it.copy(
                    apiKeyPresent = settingsRepository.hasApiKey(),
                    showApiKeyDialog = false,
                    message = when {
                        key.isBlank() -> "API key removed"
                        saved -> "API key saved securely"
                        else -> "Secure storage is unavailable on this device, so the key was not saved."
                    }
                )
            }
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            settingsRepository.clearApiKey()
            _ui.update { it.copy(apiKeyPresent = false, message = "API key removed") }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            audioStorage.clearCache()
            refresh()
            _ui.update { it.copy(message = "Cache cleared") }
        }
    }

    fun deleteAllHistory() {
        viewModelScope.launch {
            runCatching { conversationRepository.clearAll() }
            audioStorage.clearAllRecordings()
            refresh()
            _ui.update { it.copy(message = "All conversations and recordings deleted") }
        }
    }

    fun dismissMessage() = _ui.update { it.copy(message = null) }
}
