package com.aicattalk.feature.soundlibrary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.model.FreeTierLimits
import com.aicattalk.core.model.SoundAsset
import com.aicattalk.core.model.SoundCategory
import com.aicattalk.core.model.SubscriptionTier
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.repository.SoundLibraryRepository
import com.aicattalk.domain.usecase.SpeakCatResponseUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SoundLibraryUiState(
    val query: String = "",
    val categoryId: String? = null,
    val playingAssetId: String? = null,
    val isPremium: Boolean = false,
    val playingMissing: String? = null
)

@HiltViewModel
class SoundLibraryViewModel @Inject constructor(
    private val repository: SoundLibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val speak: SpeakCatResponseUseCase
) : ViewModel() {

    private val _ui = MutableStateFlow(SoundLibraryUiState())
    val state: StateFlow<SoundLibraryUiState> = _ui.asStateFlow()

    private val query = MutableStateFlow("")
    private val category = MutableStateFlow<String?>(null)

    val results: StateFlow<List<SoundAsset>> = combine(
        repository.observeFavorites(), query, category
    ) { _, q, c ->
        repository.search(q, c)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repository.allAssets())

    val favorites: StateFlow<Set<String>> = repository.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val categories: List<SoundCategory> = SoundCategory.all

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { s ->
                _ui.update { it.copy(isPremium = s.subscriptionTier == SubscriptionTier.PREMIUM) }
            }
        }
    }

    fun onQueryChanged(value: String) {
        _ui.update { it.copy(query = value) }
        query.value = value
    }

    fun selectCategory(id: String?) {
        _ui.update { it.copy(categoryId = id) }
        category.value = id
    }

    fun isLocked(asset: SoundAsset): Boolean {
        if (_ui.value.isPremium) return false
        val index = categories.indexOfFirst { it.id == asset.category.id }
        return index >= FreeTierLimits.SOUND_LIBRARY_UNLOCKED_CATEGORIES
    }

    fun play(asset: SoundAsset) {
        if (isLocked(asset)) {
            _ui.update { it.copy(playingMissing = "premium") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(playingAssetId = asset.id) }
            val ok = speak.previewAsset(asset.assetPath, settingsRepository.current())
            _ui.update {
                it.copy(playingAssetId = null, playingMissing = if (ok) null else asset.id)
            }
        }
    }

    fun toggleFavorite(asset: SoundAsset) {
        viewModelScope.launch { repository.toggleFavorite(asset.id) }
    }

    fun dismissMissing() = _ui.update { it.copy(playingMissing = null) }

    fun stop() = speak.stop()
}
