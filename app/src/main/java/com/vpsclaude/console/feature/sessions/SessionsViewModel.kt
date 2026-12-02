package com.vpsclaude.console.feature.sessions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.model.TmuxSession
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.ConversationRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.domain.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SessionItem(val session: TmuxSession, val conversation: Conversation?)

sealed interface SessionsListState {
    data object NoServer : SessionsListState
    data object NotConnected : SessionsListState
    data object Loading : SessionsListState
    data object Empty : SessionsListState
    data class Success(val items: List<SessionItem>) : SessionsListState
    data class Error(val message: UiMessage) : SessionsListState
}

data class SessionsUiState(
    val servers: List<Pair<ServerProfile, ConnectionState>> = emptyList(),
    val selectedServerId: Long? = null,
    val list: SessionsListState = SessionsListState.Loading,
    val refreshing: Boolean = false,
)

/** Picks the server to show: the requested one, else the first connected one. */
internal fun chooseServer(
    requested: Long?,
    servers: List<Pair<ServerProfile, ConnectionState>>,
): Long? = servers.firstOrNull { it.first.id == requested }?.first?.id
    ?: servers.firstOrNull { it.second.isConnected }?.first?.id
    ?: servers.firstOrNull()?.first?.id

@HiltViewModel
class SessionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    serverRepo: ServerRepository,
    private val connections: ConnectionRepository,
    private val sessions: SessionRepository,
    private val conversations: ConversationRepository,
    private val chat: ClaudeChatRepository,
) : ViewModel() {
    private val requested = MutableStateFlow(savedStateHandle.get<Long>("serverId")?.takeIf { it > 0 })
    private val list = MutableStateFlow<Map<Long, SessionsListState>>(emptyMap())
    private val refreshing = MutableStateFlow(false)

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private val _openConversation = Channel<String>(Channel.BUFFERED)
    val openConversation = _openConversation.receiveAsFlow()

    private var lastLoaded: Pair<Long, Boolean>? = null

    val state: StateFlow<SessionsUiState> = combine(
        serverRepo.observeServers(), connections.states(), requested, list, refreshing,
    ) { profiles, states, req, lists, refreshing ->
        val servers = profiles.map { it to (states[it.id] ?: ConnectionState.Disconnected) }
        val selected = chooseServer(req, servers)
        val connected = servers.firstOrNull { it.first.id == selected }?.second?.isConnected == true
        val listState = when {
            selected == null -> SessionsListState.NoServer
            !connected -> SessionsListState.NotConnected
            else -> lists[selected] ?: SessionsListState.Loading
        }
        if (selected != null && connected && lastLoaded != (selected to true)) {
            lastLoaded = selected to true
            viewModelScope.launch { load(selected) }
        } else if (!connected) {
            lastLoaded = null
        }
        SessionsUiState(servers, selected, listState, refreshing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionsUiState())

    fun select(serverId: Long) = requested.update { serverId }

    fun refresh() {
        val id = state.value.selectedServerId ?: return
        viewModelScope.launch {
            refreshing.value = true
            load(id)
            refreshing.value = false
        }
    }

    fun connect() {
        val id = state.value.selectedServerId ?: return
        viewModelScope.launch {
            try { connections.connect(id) } catch (e: CancellationException) { throw e } catch (e: Throwable) { _messages.send(UiMessage.of(e)) }
        }
    }

    private suspend fun load(serverId: Long) {
        if (list.value[serverId] !is SessionsListState.Success) list.update { it + (serverId to SessionsListState.Loading) }
        val result = try {
            val items = sessions.list(serverId)
                .sortedByDescending { it.lastActivityEpochSec ?: 0 }
                .map { SessionItem(it, conversations.findByTmuxSession(serverId, it.name)) }
            if (items.isEmpty()) SessionsListState.Empty else SessionsListState.Success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            SessionsListState.Error(UiMessage.of(e))
        }
        list.update { it + (serverId to result) }
    }

    /** Opens the linked conversation, or binds the tmux session to a new one. */
    fun open(item: SessionItem) = viewModelScope.launch {
        val serverId = state.value.selectedServerId ?: return@launch
        val conv = item.conversation ?: runCatching { chat.adoptSession(serverId, item.session) }
            .getOrElse { _messages.send(UiMessage.of(it)); return@launch }
        _openConversation.send(conv.id)
    }

    /** Only after the user confirmed. Kills the tmux session and any Claude process in it. */
    fun kill(item: SessionItem) = viewModelScope.launch {
        val serverId = state.value.selectedServerId ?: return@launch
        runCatching { sessions.kill(serverId, item.session.name) }
            .onSuccess { _messages.send(UiMessage(R.string.session_killed, listOf(item.session.name))) }
            .onFailure { _messages.send(UiMessage.of(it)) }
        load(serverId)
    }
}
