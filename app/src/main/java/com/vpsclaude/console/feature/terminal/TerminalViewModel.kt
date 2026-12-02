package com.vpsclaude.console.feature.terminal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.repository.TerminalKey
import com.vpsclaude.console.domain.repository.TerminalRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class TerminalUiState(
    val screen: String = "",
    val error: UiMessage? = null,
    val input: String = "",
    val live: Boolean = false,
)

/**
 * Terminal fallback: mirrors the real tmux pane by polling `capture-pane` and sends keystrokes with
 * `send-keys`. It is the same pane an `tmux attach` on the server would show.
 */
@HiltViewModel
class TerminalViewModel @Inject constructor(
    private val terminal: TerminalRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TerminalUiState())
    val state: StateFlow<TerminalUiState> = _state.asStateFlow()

    private var serverId: Long = 0
    private var session: String = ""
    private var poller: Job? = null
    private val sendLock = Mutex()

    fun bind(serverId: Long, session: String) {
        if (this.serverId == serverId && this.session == session) return
        this.serverId = serverId
        this.session = session
        _state.value = TerminalUiState()
    }

    /** Called while the terminal is on screen; stops when it leaves so it costs nothing in the background. */
    fun startPolling() {
        if (poller?.isActive == true || session.isEmpty()) return
        poller = viewModelScope.launch {
            var failures = 0
            while (true) {
                try {
                    val text = terminal.capture(serverId, session)
                    failures = 0
                    _state.update { it.copy(screen = text, error = null, live = true) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    failures++
                    _state.update { it.copy(error = UiMessage.of(e), live = false) }
                }
                delay(if (failures == 0) POLL_MS else (POLL_MS * (1 shl failures.coerceAtMost(4))))
            }
        }
    }

    fun stopPolling() {
        poller?.cancel()
        poller = null
    }

    fun setInput(text: String) = _state.update { it.copy(input = text) }

    /** Sends the typed text literally, then Enter. */
    fun submit() {
        val text = _state.value.input
        _state.update { it.copy(input = "") }
        viewModelScope.launch {
            send {
                if (text.isNotEmpty()) terminal.sendText(serverId, session, text)
                terminal.sendKey(serverId, session, TerminalKey.ENTER)
            }
        }
    }

    /** Types [text] and presses Enter, e.g. to start interactive `claude` in the pane. */
    fun run(text: String) = viewModelScope.launch {
        send {
            terminal.sendText(serverId, session, text)
            terminal.sendKey(serverId, session, TerminalKey.ENTER)
        }
    }

    fun key(key: TerminalKey) = viewModelScope.launch { send { terminal.sendKey(serverId, session, key) } }

    /** Single characters such as "y" or "n" for prompts. */
    fun type(text: String) = viewModelScope.launch { send { terminal.sendText(serverId, session, text) } }

    fun resize(columns: Int, rows: Int) = viewModelScope.launch {
        if (columns in 20..500 && rows in 5..300) runCatching { terminal.resize(serverId, session, columns, rows) }
    }

    private suspend fun send(block: suspend () -> Unit) {
        sendLock.withLock {
            try {
                block()
                delay(60)
                _state.update { it.copy(screen = terminal.capture(serverId, session), error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(error = UiMessage.of(e)) }
            }
        }
    }

    override fun onCleared() = stopPolling()

    companion object {
        const val POLL_MS = 300L
    }
}
