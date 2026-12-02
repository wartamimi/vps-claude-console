package com.vpsclaude.console.feature.servers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.ClaudeInfo
import com.vpsclaude.console.domain.model.ClaudeLoginState
import com.vpsclaude.console.domain.model.ClaudeProvider
import com.vpsclaude.console.domain.model.ClaudeProviderConfig
import com.vpsclaude.console.domain.repository.ClaudeSetupRepository
import com.vpsclaude.console.domain.repository.ConnectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ClaudeSetupUiState(
    val loading: Boolean = true,
    val loadError: UiMessage? = null,
    val claude: ClaudeInfo? = null,
    val saved: ClaudeProviderConfig? = null,
    val provider: ClaudeProvider = ClaudeProvider.CLAUDE_ACCOUNT,
    val baseUrl: String = "",
    val model: String = "",
    /** Typed by the user; empty means "keep the key already on the server". Never pre-filled. */
    val key: String = "",
    val saving: Boolean = false,
    val busy: Boolean = false,
    val output: String? = null,
) {
    val keyRequired: Boolean get() = provider != ClaudeProvider.CLAUDE_ACCOUNT && (saved?.provider != provider || saved.keyHint == null)
    val canSave: Boolean get() = !saving && (!keyRequired || key.isNotBlank()) &&
        (provider != ClaudeProvider.THIRD_PARTY || baseUrl.startsWith("https://"))
}

@HiltViewModel
class ClaudeSetupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val setup: ClaudeSetupRepository,
    private val connections: ConnectionRepository,
) : ViewModel() {
    val serverId: Long = checkNotNull(savedStateHandle.get<Long>("serverId"))
    private val _state = MutableStateFlow(ClaudeSetupUiState())
    val state: StateFlow<ClaudeSetupUiState> = _state.asStateFlow()
    val login: StateFlow<ClaudeLoginState> = setup.loginState(serverId)
    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.update { it.copy(loading = true, loadError = null) }
        try {
            val caps = connections.capabilities(serverId, refresh = true)
            val cfg = setup.providerConfig(serverId)
            _state.update {
                it.copy(loading = false, claude = caps.claude, saved = cfg, provider = cfg.provider,
                    baseUrl = cfg.baseUrl.orEmpty(), model = cfg.model.orEmpty(), key = "")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update { it.copy(loading = false, loadError = UiMessage.of(e)) }
        }
    }

    fun setProvider(p: ClaudeProvider) = _state.update { it.copy(provider = p) }
    fun setBaseUrl(v: String) = _state.update { it.copy(baseUrl = v.trim()) }
    fun setModel(v: String) = _state.update { it.copy(model = v) }
    fun setKey(v: String) = _state.update { it.copy(key = v) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                setup.saveProvider(serverId, s.provider, s.baseUrl.takeIf { s.provider == ClaudeProvider.THIRD_PARTY },
                    s.model.takeIf { it.isNotBlank() }, s.key.takeIf { it.isNotBlank() })
                val cfg = setup.providerConfig(serverId)
                _state.update { it.copy(saving = false, saved = cfg, key = "") }
                _messages.send(UiMessage(R.string.provider_saved))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(saving = false) }
                _messages.send(UiMessage.of(e))
            }
        }
    }

    fun install() = runLong { setup.install(serverId) }
    fun update() = runLong { setup.update(serverId) }

    private fun runLong(block: suspend () -> Pair<Boolean, String>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, output = null) }
        viewModelScope.launch {
            try {
                val (ok, out) = block()
                _state.update { it.copy(busy = false, output = out) }
                _messages.send(UiMessage(if (ok) R.string.claude_action_done else R.string.claude_action_failed))
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(busy = false) }
                _messages.send(UiMessage.of(e))
            }
        }
    }

    fun startLogin() = viewModelScope.launch { setup.startLogin(serverId) }
    fun submitCode(code: String) = viewModelScope.launch { setup.submitLoginCode(serverId, code) }
    fun cancelLogin() = viewModelScope.launch { setup.cancelLogin(serverId) }
}
