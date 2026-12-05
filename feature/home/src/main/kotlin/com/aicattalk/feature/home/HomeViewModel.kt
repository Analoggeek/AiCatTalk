package com.aicattalk.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.domain.connectivity.ConnectivityMonitor
import com.aicattalk.core.common.toRelativeTime
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.ConnectionState
import com.aicattalk.core.model.ConversationTurn
import com.aicattalk.core.model.TurnDirection
import com.aicattalk.domain.repository.CatProfileRepository
import com.aicattalk.domain.repository.ConversationRepository
import com.aicattalk.domain.repository.SettingsRepository
import com.aicattalk.domain.usecase.SpeakCatResponseUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecentTurnUi(
    val id: Long,
    val title: String,
    val subtitle: String,
    val timeAgo: String,
    val direction: TurnDirection,
    val confidence: Float?
)

data class HomeUiState(
    val cat: CatProfile? = null,
    val recent: List<RecentTurnUi> = emptyList(),
    val moodHeadline: String = "No reading yet",
    val moodDetail: String = "Record your cat to build a mood picture.",
    val mood: CatMood = CatMood.UNKNOWN,
    val connection: ConnectionState = ConnectionState.CHECKING,
    val isLoading: Boolean = true,
    val isPremium: Boolean = false,
    val turnsToday: Int = 0
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    profileRepository: CatProfileRepository,
    conversationRepository: ConversationRepository,
    settingsRepository: SettingsRepository,
    connectivityMonitor: ConnectivityMonitor,
    private val speakCatResponse: SpeakCatResponseUseCase
) : ViewModel() {

    private val previewing = MutableStateFlow(false)
    private val settingsSnapshot = MutableStateFlow(com.aicattalk.core.model.UserSettings())

    val state: StateFlow<HomeUiState> = combine(
        profileRepository.observeActiveProfile(),
        conversationRepository.observeRecentTurns(20),
        settingsRepository.settings,
        connectivityMonitor.state
    ) { profile, turns, settings, connection ->
        val catTurns = turns.filter { it.direction == TurnDirection.CAT_TO_HUMAN && it.mood != null }
        val latestMood = catTurns.firstOrNull()?.mood ?: CatMood.UNKNOWN
        // The filter above proves mood != null, but that is a runtime fact the
        // compiler cannot carry into `confident.mood`, so narrow it here.
        val confident = catTurns.firstOrNull { (it.moodConfidence ?: 0f) >= 0.45f }
            ?.let { turn -> turn.mood?.let { mood -> turn to mood } }
        val dayStart = System.currentTimeMillis() - 86_400_000L
        HomeUiState(
            cat = profile,
            recent = turns.take(4).map { it.toRecentUi() },
            moodHeadline = when {
                catTurns.isEmpty() -> "No reading yet"
                confident != null -> "Looks ${confident.second.displayName.lowercase()}"
                else -> "Unclear signals"
            },
            moodDetail = when {
                catTurns.isEmpty() -> "Record your cat to build a mood picture."
                confident != null -> "From ${catTurns.indexOf(confident.first) + 1} recent recording(s) — treat it as a guess, not a diagnosis."
                else -> "Recent recordings were ambiguous. Try a quiet room and a single clear sound."
            },
            mood = latestMood,
            connection = connection,
            isLoading = false,
            isPremium = settings.subscriptionTier.name == "PREMIUM",
            turnsToday = turns.count { it.createdAt >= dayStart }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settingsSnapshot.value = it }
        }
    }

    fun playPreview() {
        viewModelScope.launch {
            previewing.value = true
            speakCatResponse.preview(
                com.aicattalk.core.model.CatVocalization.SHORT_MEOW,
                settingsSnapshot.value
            )
            previewing.value = false
        }
    }

    private fun ConversationTurn.toRecentUi(): RecentTurnUi {
        val title = when (direction) {
            TurnDirection.HUMAN_TO_CAT -> userText ?: "You spoke"
            TurnDirection.CAT_TO_HUMAN -> soundType?.displayName ?: "Cat sound"
        }
        val subtitle = when (direction) {
            TurnDirection.HUMAN_TO_CAT -> vocalization?.displayName ?: detectedIntent?.displayName ?: "Cat response"
            TurnDirection.CAT_TO_HUMAN -> interpretation ?: "Not interpreted"
        }
        return RecentTurnUi(
            id = id,
            title = title,
            subtitle = subtitle,
            timeAgo = createdAt.toRelativeTime(),
            direction = direction,
            confidence = if (direction == TurnDirection.CAT_TO_HUMAN) moodConfidence else null
        )
    }
}
