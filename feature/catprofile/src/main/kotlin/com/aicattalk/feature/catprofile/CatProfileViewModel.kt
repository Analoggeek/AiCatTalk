package com.aicattalk.feature.catprofile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.domain.repository.ProfileLimitReached
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.usecase.SpeakCatResponseUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileEditorState(
    val visible: Boolean = false,
    val editingId: Long = 0L,
    val name: String = "",
    val ageMonths: String = "",
    val breed: String = "",
    val gender: CatProfile.Gender = CatProfile.Gender.UNKNOWN,
    val favoriteFood: String = "",
    val personality: CatProfile.Personality = CatProfile.Personality.PLAYFUL,
    val knownBehavior: String = "",
    val imageUri: String? = null,
    val preferredSound: CatVocalization = CatVocalization.SHORT_MEOW,
    val extraContext: String = "",
    val error: String? = null
)

data class CatProfileUiState(
    val editor: ProfileEditorState = ProfileEditorState(),
    val error: CatTalkError? = null,
    val limitReached: Boolean = false,
    val profileLimit: Int = FreeTierLimits.MAX_CAT_PROFILES,
    val isPremium: Boolean = false
)

@HiltViewModel
class CatProfileViewModel @Inject constructor(
    private val repository: CatProfileRepository,
    private val settingsRepository: SettingsRepository,
    private val speak: SpeakCatResponseUseCase
) : ViewModel() {

    val profiles: StateFlow<List<CatProfile>> = repository.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow(CatProfileUiState())
    val state: StateFlow<CatProfileUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { s ->
                _state.update {
                    it.copy(
                        isPremium = s.subscriptionTier == SubscriptionTier.PREMIUM,
                        profileLimit = if (s.subscriptionTier == SubscriptionTier.PREMIUM) Int.MAX_VALUE
                        else FreeTierLimits.MAX_CAT_PROFILES
                    )
                }
            }
        }
    }

    fun startCreate() {
        val limit = _state.value.profileLimit
        if (profiles.value.size >= limit) {
            _state.update { it.copy(limitReached = true) }
            return
        }
        _state.update { it.copy(editor = ProfileEditorState(visible = true)) }
    }

    fun startEdit(profile: CatProfile) {
        _state.update {
            it.copy(
                editor = ProfileEditorState(
                    visible = true,
                    editingId = profile.id,
                    name = profile.name,
                    ageMonths = profile.ageMonths?.toString() ?: "",
                    breed = profile.breed.orEmpty(),
                    gender = profile.gender,
                    favoriteFood = profile.favoriteFood.orEmpty(),
                    personality = profile.personality,
                    knownBehavior = profile.knownBehavior,
                    imageUri = profile.imageUri,
                    preferredSound = profile.preferredSound,
                    extraContext = profile.extraContext
                )
            )
        }
    }

    fun closeEditor() = _state.update { it.copy(editor = ProfileEditorState()) }

    fun dismissLimit() = _state.update { it.copy(limitReached = false) }

    fun dismissError() = _state.update { it.copy(error = null) }

    fun updateEditor(transform: (ProfileEditorState) -> ProfileEditorState) =
        _state.update { it.copy(editor = transform(it.editor)) }

    fun onImagePicked(uri: String?) = updateEditor { it.copy(imageUri = uri) }

    fun save() {
        val editor = _state.value.editor
        val name = editor.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(editor = editor.copy(error = "Give your cat a name")) }
            return
        }
        val age = editor.ageMonths.trim().toIntOrNull()
        if (editor.ageMonths.isNotBlank() && (age == null || age < 0 || age > 400)) {
            _state.update { it.copy(editor = editor.copy(error = "Age must be between 0 and 400 months")) }
            return
        }
        viewModelScope.launch {
            val existing = profiles.value.firstOrNull { it.id == editor.editingId }
            val profile = CatProfile(
                id = editor.editingId,
                name = name.take(40),
                ageMonths = age,
                breed = editor.breed.trim().takeIf { it.isNotEmpty() },
                gender = editor.gender,
                favoriteFood = editor.favoriteFood.trim().takeIf { it.isNotEmpty() },
                personality = editor.personality,
                knownBehavior = editor.knownBehavior.trim(),
                imageUri = editor.imageUri,
                preferredSound = editor.preferredSound,
                extraContext = editor.extraContext.trim(),
                isActive = existing?.isActive ?: (profiles.value.isEmpty()),
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            runCatching { repository.upsert(profile) }
                .onSuccess {
                    if (profiles.value.isEmpty() || existing?.isActive == true) {
                        if (profile.id != 0L) repository.setActive(profile.id)
                    }
                    closeEditor()
                }
                .onFailure { error ->
                    if (error is ProfileLimitReached) {
                        closeEditor()
                        _state.update { it.copy(limitReached = true) }
                    } else {
                        _state.update { it.copy(error = CatTalkError.DatabaseError) }
                    }
                }
        }
    }

    fun delete(profile: CatProfile) {
        viewModelScope.launch { runCatching { repository.delete(profile.id) } }
    }

    fun setActive(profile: CatProfile) {
        viewModelScope.launch { runCatching { repository.setActive(profile.id) } }
    }

    fun previewSound(vocalization: CatVocalization) {
        viewModelScope.launch {
            speak.preview(vocalization, settingsRepository.current())
        }
    }
}
