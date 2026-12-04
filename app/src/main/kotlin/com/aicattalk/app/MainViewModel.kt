package com.aicattalk.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicattalk.domain.connectivity.ConnectivityMonitor
import com.aicattalk.core.model.ConnectionState
import com.aicattalk.core.model.UserSettings
import com.aicattalk.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AppUiState(
    val settings: UserSettings = UserSettings(),
    val connection: ConnectionState = ConnectionState.CHECKING,
    val ready: Boolean = false
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    connectivityMonitor: ConnectivityMonitor
) : ViewModel() {

    val state: StateFlow<AppUiState> =
        combine(settingsRepository.settings, connectivityMonitor.state) { settings, connection ->
            AppUiState(settings = settings, connection = connection, ready = true)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())

    /**
     * Settings are observed as a hot Flow, so screens that write them do not need
     * to notify anyone. Kept as an explicit no-op hook for screens that want to
     * acknowledge a change (e.g. to dismiss a dialog) without re-reading state.
     */
    fun onSettingsChanged() = Unit
}
