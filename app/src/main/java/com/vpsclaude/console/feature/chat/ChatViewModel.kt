package com.vpsclaude.console.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.ChatMode
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.ConversationRepository
import com.vpsclaude.console.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ChatUiState {
    data object Loading : ChatUiState
    data object NotFound : ChatUiState
    data class Ready(
        val conversation: Conversation,
        val messages: List<ChatMessage>,
        val connection: ConnectionState,
        val running: Boolean,
        val settings: AppSettings,
        val sending: Boolean,
    ) : ChatUiState {
        /** A permission card waiting for the user blocks new prompts so answers don't cross. */
        val pendingPermission: ChatMessage? get() = messages.lastOrNull { it.role == MessageRole.PERMISSION && it.status == com.vpsclaude.console.domain.model.MessageStatus.PENDING }
        val canSend: Boolean get() = connection.isConnected && !running && !sending && pendingPermission == null
    }
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val conversations: ConversationRepository,
    private val chat: ClaudeChatRepository,
    private val connections: ConnectionRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val conversationId: String = checkNotNull(savedStateHandle.get<String>("conversationId"))

    private val sending = MutableStateFlow(false)
    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val input = MutableStateFlow(savedStateHandle.get<String>("draft").orEmpty())

    private val conversation = conversations.observeConversation(conversationId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val loaded = MutableStateFlow(false)

    // Emits even before (or without) a conversation, so a missing one still reaches NotFound.
    private val connection = conversation.map { it?.serverId }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(ConnectionState.Disconnected) else connections.state(id) }

    val state: StateFlow<ChatUiState> = combine(
        conversation,
        conversations.observeMessages(conversationId),
        combine(connection, chat.activeTurns(), ::Pair),
        settings.settings,
        combine(sending, loaded, ::Pair),
    ) { conv, msgs, (conn, active), s, (isSending, isLoaded) ->
        when {
            conv == null && isLoaded -> ChatUiState.NotFound
            conv == null -> ChatUiState.Loading
            else -> ChatUiState.Ready(
                conversation = conv,
                messages = msgs,
                connection = conn,
                running = conv.activeTurnId != null || conversationId in active,
                settings = s,
                sending = isSending,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState.Loading)

    init {
        viewModelScope.launch {
            val conv = conversations.getConversation(conversationId)
            loaded.value = true
            if (conv == null) return@launch
            ensureConnected(conv.serverId)
        }
        // Re-attach to a turn that was running while the app was away, once connected.
        viewModelScope.launch {
            combine(conversation.filterNotNull(), connection, chat.activeTurns()) { c, conn, active ->
                conn.isConnected && c.activeTurnId != null && conversationId !in active
            }.distinctUntilChanged().collect { needsResume ->
                if (needsResume) runCatching { chat.resume(conversationId) }.onFailure { report(it) }
            }
        }
    }

    private suspend fun ensureConnected(serverId: Long) {
        val current = connections.state(serverId).first()
        if (current.isConnected || current.isBusy) return
        try { connections.connect(serverId) } catch (e: CancellationException) { throw e } catch (_: Throwable) { /* banner shows the state */ }
    }

    fun reconnect() {
        val conv = conversation.value ?: return
        viewModelScope.launch { ensureConnected(conv.serverId) }
    }

    fun setInput(text: String) = input.update { text }

    fun send() {
        val prompt = input.value.trim()
        val s = state.value as? ChatUiState.Ready ?: return
        if (prompt.isEmpty() || !s.canSend) return
        input.value = ""
        sending.value = true
        viewModelScope.launch {
            try {
                chat.send(conversationId, prompt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Keep what the user wrote so nothing is lost; never resend on our own.
                if (input.value.isEmpty()) input.value = prompt
                report(e)
            } finally {
                sending.value = false
            }
        }
    }

    /** Puts a failed prompt back in the input. The user decides whether to send it again. */
    fun retry(message: ChatMessage) {
        if (message.role == MessageRole.USER) input.value = message.content
    }

    fun cancel() = viewModelScope.launch { runCatching { chat.cancel(conversationId) }.onFailure { report(it) } }

    fun approve(message: ChatMessage) = viewModelScope.launch { runCatching { chat.approve(message.id) }.onFailure { report(it) } }

    fun reject(message: ChatMessage) = viewModelScope.launch { runCatching { chat.reject(message.id) }.onFailure { report(it) } }

    fun setMode(mode: ChatMode) = viewModelScope.launch {
        val conv = conversation.value ?: return@launch
        if (conv.mode != mode) conversations.upsertConversation(conv.copy(mode = mode))
    }

    fun rename(title: String) = viewModelScope.launch {
        val t = title.trim()
        if (t.isNotEmpty()) conversations.rename(conversationId, t.take(120))
    }

    private suspend fun report(e: Throwable) {
        if (e is CancellationException) throw e
        _messages.send(UiMessage.of(e))
    }

    companion object {
        /** Stored system markers -> localized text. Anything else is shown as-is (e.g. stderr). */
        fun systemText(content: String): Int? = when {
            content == "@session_restored" -> R.string.chat_session_restored
            content == "@follow_lost" -> R.string.chat_follow_lost
            content == "@cancelled" -> R.string.chat_cancelled
            content.startsWith("@exited") -> when (content.removePrefix("@exited").trim().toIntOrNull()) {
                98 -> R.string.chat_folder_missing
                126, 127 -> R.string.error_claude_missing
                else -> R.string.chat_exited
            }
            else -> null
        }
    }
}
