package com.vpsclaude.console.feature.servers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.domain.model.ServerCapabilities
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.model.ServerStats
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.CommandOutput
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ServerDetailUiState(
    val profile: ServerProfile? = null,
    val notFound: Boolean = false,
    val connection: ConnectionState = ConnectionState.Disconnected,
    val capabilities: ServerCapabilities? = null,
    val capabilitiesError: UiMessage? = null,
    val probing: Boolean = false,
    val stats: ServerStats? = null,
    val command: String = "",
    val running: Boolean = false,
    val lastOutput: CommandOutput? = null,
    val installingTmux: Boolean = false,
    val restoring: Boolean = false,
)

@HiltViewModel
class ServerDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val servers: ServerRepository,
    private val connections: ConnectionRepository,
    private val chat: ClaudeChatRepository,
) : ViewModel() {
    val serverId: Long = checkNotNull(savedStateHandle.get<Long>("serverId"))

    private val _state = MutableStateFlow(ServerDetailUiState())
    val state: StateFlow<ServerDetailUiState> = _state.asStateFlow()
    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private var statsJob: Job? = null

    init {
        viewModelScope.launch {
            val p = servers.getServer(serverId)
            _state.update { it.copy(profile = p, notFound = p == null) }
        }
        viewModelScope.launch {
            connections.state(serverId).collect { st -> _state.update { it.copy(connection = st) } }
        }
        viewModelScope.launch {
            connections.state(serverId).map { it.isConnected }.distinctUntilChanged().collect { connected ->
                statsJob?.cancel()
                if (connected) {
                    probe(refresh = false)
                    statsJob = launch { pollStats() }
                } else {
                    _state.update { it.copy(stats = null) }
                }
            }
        }
    }

    private suspend fun pollStats() {
        while (true) { // delay() is cancellable, so this stops with statsJob
            // Real numbers from /proc and df on the server; nothing is shown if they cannot be read.
            val s = runCatching { connections.stats(serverId) }.getOrNull()
            _state.update { it.copy(stats = s) }
            delay(STATS_INTERVAL_MS)
        }
    }

    fun connect() = viewModelScope.launch {
        try { connections.connect(serverId) } catch (e: CancellationException) { throw e } catch (_: Throwable) { /* state shows it */ }
    }

    fun disconnect() = connections.disconnect(serverId)

    fun trustAndConnect(challenge: HostKeyChallenge) = viewModelScope.launch {
        connections.trustHostKey(serverId, challenge)
        connect()
    }

    fun probe(refresh: Boolean = true) = viewModelScope.launch {
        _state.update { it.copy(probing = true, capabilitiesError = null) }
        runCatching { connections.capabilities(serverId, refresh) }
            .onSuccess { c -> _state.update { it.copy(capabilities = c, probing = false) } }
            .onFailure { e ->
                if (e is CancellationException) throw e
                _state.update { it.copy(probing = false, capabilitiesError = UiMessage.of(e)) }
            }
    }

    /** Brings back chats whose files are still on the server (after reinstalling the app). */
    fun restoreChats() {
        if (_state.value.restoring) return
        _state.update { it.copy(restoring = true) }
        viewModelScope.launch {
            try {
                val n = chat.restoreFromServer(serverId)
                _messages.send(if (n == 0) UiMessage(R.string.restore_none) else UiMessage(R.string.restore_done, listOf(n)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _messages.send(UiMessage.of(e))
            } finally {
                _state.update { it.copy(restoring = false) }
            }
        }
    }

    fun setCommand(text: String) = _state.update { it.copy(command = text) }

    /** Runs exactly what the user typed, once, after they pressed Run. */
    fun runCommand() {
        val cmd = _state.value.command.trim()
        if (cmd.isEmpty() || _state.value.running) return
        _state.update { it.copy(running = true) }
        viewModelScope.launch {
            runCatching { connections.runUserCommand(serverId, cmd) }
                .onSuccess { out -> _state.update { it.copy(running = false, lastOutput = out) } }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    _state.update { it.copy(running = false) }
                    _messages.send(UiMessage.of(e))
                }
        }
    }

    /** Only called after the confirmation dialog. Needs passwordless sudo; never asks for a password. */
    fun installTmux() = viewModelScope.launch {
        _state.update { it.copy(installingTmux = true) }
        val ok = runCatching { connections.installTmux(serverId) }.getOrDefault(false)
        _state.update { it.copy(installingTmux = false) }
        _messages.send(UiMessage(if (ok) R.string.tmux_installed else R.string.tmux_install_failed))
        if (ok) probe(refresh = true)
    }

    companion object {
        const val STATS_INTERVAL_MS = 5_000L
    }
}
