package com.vpsclaude.console.feature.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.core.common.UserMessages
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ServerItem(val profile: ServerProfile, val state: ConnectionState)

sealed interface ServersUiState {
    data object Loading : ServersUiState
    data object Empty : ServersUiState
    data class Success(val servers: List<ServerItem>, val connectedCount: Int) : ServersUiState
    data class Error(val message: UiMessage) : ServersUiState
}

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val servers: ServerRepository,
    private val connections: ConnectionRepository,
) : ViewModel() {

    val uiState: StateFlow<ServersUiState> = combine(servers.observeServers(), connections.states()) { list, states ->
        if (list.isEmpty()) ServersUiState.Empty
        else {
            val items = list.map { ServerItem(it, states[it.id] ?: ConnectionState.Disconnected) }
            ServersUiState.Success(items, items.count { it.state.isConnected })
        }
    }
        .catch { emit(ServersUiState.Error(UiMessage(R.string.error_load_servers))) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServersUiState.Loading)

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun connect(id: Long) = viewModelScope.launch {
        try {
            connections.connect(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // State is already on the card (auth failed, host key...). Only explain unexpected errors.
            if (e !is com.vpsclaude.console.remote.ssh.SshException) _messages.send(UiMessage.of(e))
        }
    }

    fun disconnect(id: Long) = connections.disconnect(id)

    fun test(id: Long) = viewModelScope.launch {
        val result = runCatching { connections.testConnection(id) }.getOrElse { _messages.send(UiMessage.of(it)); return@launch }
        _messages.send(testResultMessage(result))
    }

    fun delete(id: Long) = viewModelScope.launch {
        connections.disconnect(id)
        servers.deleteServer(id)
        _messages.send(UiMessage(R.string.server_deleted))
    }

    /** Called only after the user compared and accepted the fingerprint. */
    fun trustAndConnect(id: Long, challenge: HostKeyChallenge) = viewModelScope.launch {
        connections.trustHostKey(id, challenge)
        connect(id)
    }

    companion object {
        fun testResultMessage(result: ConnectionState): UiMessage = when (result) {
            is ConnectionState.Connected -> UiMessage(R.string.test_connection_ok)
            ConnectionState.AuthenticationFailed -> UiMessage(R.string.error_auth_failed)
            is ConnectionState.HostKeyUnknown -> UiMessage(R.string.error_host_key_unknown)
            is ConnectionState.HostKeyChanged -> UiMessage(R.string.error_host_key_changed)
            is ConnectionState.Error -> UiMessage(UserMessages.forKind(result.kind))
            else -> UiMessage(R.string.error_generic)
        }
    }
}
