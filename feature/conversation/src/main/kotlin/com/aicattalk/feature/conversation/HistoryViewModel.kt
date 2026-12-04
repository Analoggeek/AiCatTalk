package com.aicattalk.feature.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.core.common.formatFileSize
import com.aicattalk.core.common.toRelativeTime
import com.aicattalk.core.model.CatTalkError
import com.aicattalk.core.model.ConversationSummary
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.HistoryFilter
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.domain.storage.AudioStorageContract
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val summaries: List<ConversationSummary> = emptyList(),
    val results: List<ConversationTurn> = emptyList(),
    val query: String = "",
    val direction: TurnDirection? = null,
    val favoritesOnly: Boolean = false,
    val searchMode: Boolean = false,
    val selectedConversation: List<ConversationTurn> = emptyList(),
    val expandedConversationId: String? = null,
    val error: CatTalkError? = null,
    val audioUsage: String = "0 B",
    val exporting: Boolean = false,
    val exportedFile: String? = null
)

@OptIn(FlowPreview::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val repository: ConversationRepository,
    private val settingsRepository: SettingsRepository,
    private val audioStorage: AudioStorageContract
) : ViewModel() {

    private val _ui = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _ui.asStateFlow()

    private val queryFlow = MutableStateFlow("")

    val summaries: StateFlow<List<ConversationSummary>> = repository.observeSummaries(100)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            queryFlow.debounce(250).collect { q ->
                if (q.isBlank()) {
                    _ui.update { it.copy(results = emptyList(), searchMode = false) }
                } else {
                    runSearch()
                }
            }
        }
        refreshUsage()
    }

    fun onQueryChanged(query: String) {
        _ui.update { it.copy(query = query) }
        queryFlow.value = query
    }

    fun setDirection(direction: TurnDirection?) {
        _ui.update { it.copy(direction = direction) }
        viewModelScope.launch { runSearch() }
    }

    fun toggleFavorites() {
        _ui.update { it.copy(favoritesOnly = !it.favoritesOnly) }
        viewModelScope.launch { runSearch() }
    }

    private suspend fun runSearch() {
        val f = _ui.value
        val results = runCatching {
            repository.search(
                HistoryFilter(
                    query = f.query,
                    direction = f.direction,
                    favoritesOnly = f.favoritesOnly
                )
            )
        }.getOrElse {
            _ui.update { it.copy(error = CatTalkError.DatabaseError) }
            emptyList()
        }
        _ui.update { it.copy(results = results, searchMode = true) }
    }

    fun openConversation(conversationId: String) {
        viewModelScope.launch {
            repository.observeTurnsForConversation(conversationId).collect { turns ->
                _ui.update { it.copy(selectedConversation = turns, expandedConversationId = conversationId) }
            }
        }
    }

    fun closeConversation() {
        _ui.update { it.copy(expandedConversationId = null, selectedConversation = emptyList()) }
    }

    fun toggleFavorite(turn: ConversationTurn) {
        viewModelScope.launch {
            repository.toggleFavorite(turn.id, !turn.isFavorite)
            if (_ui.value.searchMode) runSearch()
        }
    }

    fun deleteTurn(turn: ConversationTurn) {
        viewModelScope.launch {
            runCatching { repository.deleteTurn(turn.id) }
                .onFailure { _ui.update { s -> s.copy(error = CatTalkError.DatabaseError) } }
            if (_ui.value.searchMode) runSearch()
            refreshUsage()
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            runCatching { repository.deleteConversation(conversationId) }
                .onFailure { _ui.update { s -> s.copy(error = CatTalkError.DatabaseError) } }
            closeConversation()
            refreshUsage()
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            runCatching { repository.clearAll() }
            audioStorage.clearAllRecordings()
            _ui.update { it.copy(results = emptyList(), selectedConversation = emptyList(), query = "") }
            refreshUsage()
        }
    }

    fun dismissError() = _ui.update { it.copy(error = null) }

    fun dismissExport() = _ui.update { it.copy(exportedFile = null) }

    /** Exports a human-readable summary the user can share or save themselves. */
    fun exportConversation(conversationId: String? = null) {
        viewModelScope.launch {
            _ui.update { it.copy(exporting = true) }
            val turns = if (conversationId != null) {
                repository.search(HistoryFilter()).filter { it.conversationId == conversationId }
            } else {
                repository.lastTurns(200).reversed()
            }
            val settings = settingsRepository.current()
            val builder = StringBuilder()
            builder.appendLine("CAT TALK AI — conversation summary")
            builder.appendLine("Exported: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}")
            builder.appendLine("Language: ${settings.appLanguage.displayName}")
            builder.appendLine()
            builder.appendLine("NOTE: Cat interpretations are possible readings from acoustic features,")
            builder.appendLine("not translations. This app cannot diagnose health problems.")
            builder.appendLine()
            turns.forEach { turn ->
                val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(turn.createdAt))
                when (turn.direction) {
                    TurnDirection.HUMAN_TO_CAT -> {
                        builder.appendLine("[$time] YOU: ${turn.userText.orEmpty()}")
                        builder.appendLine("        intent=${turn.detectedIntent?.displayName ?: "?"} → cat: ${turn.vocalization?.displayName ?: "?"}")
                    }
                    TurnDirection.CAT_TO_HUMAN -> {
                        builder.appendLine("[$time] CAT: ${turn.soundType?.displayName.orEmpty()} (${((turn.soundConfidence ?: 0f) * 100).toInt()}%)")
                        builder.appendLine("        possible: ${turn.mood?.displayName.orEmpty()} (${((turn.moodConfidence ?: 0f) * 100).toInt()}%)")
                        builder.appendLine("        ${turn.interpretation.orEmpty()}")
                    }
                }
            }
            val file = runCatching {
                audioStorage.exportSummary(
                    content = builder.toString(),
                    catName = summaries.value.firstOrNull()?.catName,
                    language = settings.appLanguage
                )
            }.getOrNull()
            _ui.update { it.copy(exporting = false, exportedFile = file?.absolutePath) }
        }
    }

    private fun refreshUsage() {
        viewModelScope.launch {
            val bytes = runCatching { audioStorage.totalBytes() }.getOrDefault(0)
            _ui.update { it.copy(audioUsage = bytes.formatFileSize()) }
        }
    }
}
