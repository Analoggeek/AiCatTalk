package com.aicattalk.domain.connectivity

import com.aicattalk.core.model.ConnectionState
import kotlinx.coroutines.flow.Flow

/**
 * Reports whether the device currently has a *validated* network connection.
 * The UI shows this state and the cloud client refuses to call out when offline,
 * so a failure is never presented as a success.
 */
interface ConnectivityMonitor {
    val state: Flow<ConnectionState>
    fun isOnlineNow(): Boolean
}
