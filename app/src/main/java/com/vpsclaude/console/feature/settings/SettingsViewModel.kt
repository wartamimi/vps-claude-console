package com.vpsclaude.console.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.KnownHost
import com.vpsclaude.console.domain.repository.ConversationRepository
import com.vpsclaude.console.domain.repository.KnownHostRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.data.remote.ConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val conversations: ConversationRepository,
    private val servers: ServerRepository,
    private val connections: ConnectionManager,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { settingsRepo.update { sanitize(transform(it)) } }

    /** Only after confirmation. Removes local chat history; nothing on the servers is touched. */
    fun clearHistory() = viewModelScope.launch {
        conversations.clearAll()
        _messages.send(UiMessage(R.string.history_cleared))
    }

    /** Only after confirmation. Disconnects everything and wipes every stored key and password. */
    fun removeAllCredentials() = viewModelScope.launch {
        connections.disconnectAll()
        servers.clearAllCredentials()
        _messages.send(UiMessage(R.string.credentials_removed))
    }

    companion object {
        /** Keeps values in ranges the SSH layer accepts, whatever the UI sends. */
        fun sanitize(s: AppSettings) = s.copy(
            connectTimeoutSeconds = s.connectTimeoutSeconds.coerceIn(5, 120),
            keepAliveSeconds = s.keepAliveSeconds.coerceIn(5, 300),
            maxReconnectAttempts = s.maxReconnectAttempts.coerceIn(1, 50),
            codeFontSizeSp = s.codeFontSizeSp.coerceIn(10, 22),
        )
    }
}

@HiltViewModel
class KnownHostsViewModel @Inject constructor(
    private val knownHosts: KnownHostRepository,
    private val connections: ConnectionManager,
    private val servers: ServerRepository,
) : ViewModel() {
    val hosts: StateFlow<List<KnownHost>?> = knownHosts.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Only after confirmation. The next connection to this host shows the "new host" fingerprint prompt again,
     * which is how a legitimately changed key (server reinstall) is re-trusted. Nothing is accepted silently.
     */
    fun remove(host: KnownHost) = viewModelScope.launch {
        knownHosts.remove(host.host, host.port)
        // Drop any live connection to that endpoint so the stale trust cannot linger.
        servers.observeServers().first().filter { it.host.equals(host.host, ignoreCase = true) && it.port == host.port }
            .forEach { connections.disconnect(it.id) }
    }
}
