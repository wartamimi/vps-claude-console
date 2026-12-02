package com.vpsclaude.console.feature.sessions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.RemoteFile
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.RecentDirectoryRepository
import com.vpsclaude.console.domain.repository.RemoteFileRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DirectoryPickerState(
    val path: String? = null,
    val entries: List<RemoteFile> = emptyList(),
    val loading: Boolean = true,
    val error: UiMessage? = null,
    val manualPath: String = "",
    val starting: Boolean = false,
)

@HiltViewModel
class NewSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val files: RemoteFileRepository,
    private val servers: ServerRepository,
    private val chat: ClaudeChatRepository,
    recent: RecentDirectoryRepository,
) : ViewModel() {
    val serverId: Long = checkNotNull(savedStateHandle.get<Long>("serverId"))

    private val _state = MutableStateFlow(DirectoryPickerState())
    val state: StateFlow<DirectoryPickerState> = _state.asStateFlow()
    val recentDirectories = recent.observeRecent(serverId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private val _started = Channel<String>(Channel.BUFFERED)
    val started = _started.receiveAsFlow()

    init {
        viewModelScope.launch {
            val start = runCatching {
                val home = files.home(serverId)
                val def = servers.getServer(serverId)?.defaultDirectory
                when {
                    def.isNullOrBlank() -> home
                    def == "~" -> home
                    def.startsWith("~/") -> home.trimEnd('/') + "/" + def.removePrefix("~/")
                    else -> def
                }
            }.getOrElse { e ->
                _state.update { it.copy(loading = false, error = UiMessage.of(e)) }
                return@launch
            }
            open(start)
        }
    }

    fun open(path: String) = viewModelScope.launch {
        _state.update { it.copy(loading = true, error = null) }
        try {
            val entries = files.list(serverId, path, showHidden = false).filter { it.isDirectory }
            _state.update { it.copy(path = path, entries = entries, loading = false, manualPath = path) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update { it.copy(loading = false, error = UiMessage.of(e)) }
        }
    }

    fun up() {
        val p = _state.value.path ?: return
        open(parentOf(p))
    }

    fun setManualPath(text: String) = _state.update { it.copy(manualPath = text) }

    fun start(path: String) {
        if (_state.value.starting || path.isBlank()) return
        _state.update { it.copy(starting = true) }
        viewModelScope.launch {
            try {
                val conv = chat.startConversation(serverId, path.trim())
                _started.send(conv.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _messages.send(UiMessage.of(e))
            } finally {
                _state.update { it.copy(starting = false) }
            }
        }
    }

    companion object {
        fun parentOf(path: String): String {
            val trimmed = path.trimEnd('/')
            if (trimmed.isEmpty()) return "/"
            val idx = trimmed.lastIndexOf('/')
            return if (idx <= 0) "/" else trimmed.substring(0, idx)
        }
    }
}
