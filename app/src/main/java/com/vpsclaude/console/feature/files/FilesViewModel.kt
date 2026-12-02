package com.vpsclaude.console.feature.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.RemoteFile
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.RemoteFileRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.feature.sessions.chooseServer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class Transfer(val name: String, val upload: Boolean, val done: Long, val total: Long)

data class Browser(
    val path: String? = null,
    val entries: List<RemoteFile> = emptyList(),
    val loading: Boolean = false,
    val error: UiMessage? = null,
)

data class FilesUiState(
    val servers: List<Pair<ServerProfile, ConnectionState>> = emptyList(),
    val selectedServerId: Long? = null,
    val connected: Boolean = false,
    val browser: Browser = Browser(),
    val showHidden: Boolean = false,
    val query: String = "",
    val transfer: Transfer? = null,
) {
    val visibleEntries: List<RemoteFile>
        get() = if (query.isBlank()) browser.entries else browser.entries.filter { it.name.contains(query.trim(), ignoreCase = true) }
}

@HiltViewModel
class FilesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    serverRepo: ServerRepository,
    private val connections: ConnectionRepository,
    private val files: RemoteFileRepository,
) : ViewModel() {
    private val requested = MutableStateFlow(savedStateHandle.get<Long>("serverId")?.takeIf { it > 0 })
    private val browsers = MutableStateFlow<Map<Long, Browser>>(emptyMap())
    private val showHidden = MutableStateFlow(false)
    private val query = MutableStateFlow("")
    private val transfer = MutableStateFlow<Transfer?>(null)
    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private val loadedFor = mutableSetOf<Long>()

    val state: StateFlow<FilesUiState> = combine(
        combine(serverRepo.observeServers(), connections.states(), requested, ::Triple),
        browsers, showHidden, query, transfer,
    ) { (profiles, states, req), browsers, hidden, q, t ->
        val servers = profiles.map { it to (states[it.id] ?: ConnectionState.Disconnected) }
        val selected = chooseServer(req, servers)
        val connected = servers.firstOrNull { it.first.id == selected }?.second?.isConnected == true
        if (selected != null && connected && loadedFor.add(selected)) viewModelScope.launch { openHome(selected) }
        if (selected != null && !connected) loadedFor.remove(selected)
        FilesUiState(servers, selected, connected, selected?.let { browsers[it] } ?: Browser(), hidden, q, t)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FilesUiState())

    private val serverId get() = state.value.selectedServerId

    fun select(id: Long) { requested.value = id; query.value = "" }
    fun setQuery(q: String) { query.value = q }

    fun toggleHidden() {
        showHidden.update { !it }
        refresh()
    }

    fun connect() {
        val id = serverId ?: return
        viewModelScope.launch { try { connections.connect(id) } catch (e: CancellationException) { throw e } catch (e: Throwable) { _messages.send(UiMessage.of(e)) } }
    }

    private suspend fun openHome(id: Long) {
        val home = runCatching { files.home(id) }.getOrElse { e -> setBrowser(id) { it.copy(error = UiMessage.of(e)) }; return }
        load(id, browsers.value[id]?.path ?: home)
    }

    fun open(path: String) { serverId?.let { id -> viewModelScope.launch { load(id, path) } } }
    fun up() { state.value.browser.path?.let { open(parentOf(it)) } }
    fun refresh() { serverId?.let { id -> state.value.browser.path?.let { p -> viewModelScope.launch { load(id, p) } } } }

    private suspend fun load(id: Long, path: String) {
        setBrowser(id) { it.copy(loading = true, error = null) }
        try {
            val entries = files.list(id, path, showHidden.value)
            setBrowser(id) { Browser(path = path, entries = entries) }
            query.value = ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            setBrowser(id) { it.copy(loading = false, error = UiMessage.of(e)) }
        }
    }

    private fun setBrowser(id: Long, f: (Browser) -> Browser) = browsers.update { it + (id to f(it[id] ?: Browser())) }

    fun mkdir(name: String) = mutate(R.string.folder_created) { id, dir -> files.mkdir(id, join(dir, validName(name))) }
    fun rename(file: RemoteFile, newName: String) = mutate(R.string.file_renamed) { id, dir -> files.rename(id, file.path, join(dir, validName(newName))) }

    /** Only after the confirmation dialog. Folders are deleted with their contents only when [recursive]. */
    fun delete(file: RemoteFile) = mutate(R.string.file_deleted) { id, _ -> files.delete(id, file.path, recursive = file.isDirectory) }

    private fun mutate(success: Int, block: suspend (Long, String) -> Unit) {
        val id = serverId ?: return
        val dir = state.value.browser.path ?: return
        viewModelScope.launch {
            try {
                block(id, dir)
                _messages.send(UiMessage(success))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _messages.send(UiMessage(R.string.validation_file_name))
            } catch (e: Throwable) {
                _messages.send(UiMessage.of(e))
            }
            load(id, dir)
        }
    }

    fun upload(uri: Uri) {
        val id = serverId ?: return
        val dir = state.value.browser.path ?: return
        if (transfer.value != null) return
        viewModelScope.launch {
            val (name, size) = withContext(Dispatchers.IO) { displayNameAndSize(uri) }
            val safeName = runCatching { validName(name) }.getOrElse { "upload-${System.currentTimeMillis()}" }
            transfer.value = Transfer(safeName, true, 0, size)
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        files.upload(id, input, join(dir, safeName)) { done -> transfer.value = Transfer(safeName, true, done, size) }
                    } ?: throw java.io.FileNotFoundException()
                }
                _messages.send(UiMessage(R.string.upload_done, listOf(safeName)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _messages.send(UiMessage.of(e))
            } finally {
                transfer.value = null
            }
            load(id, dir)
        }
    }

    fun download(file: RemoteFile, target: Uri) {
        val id = serverId ?: return
        if (transfer.value != null) return
        viewModelScope.launch {
            transfer.value = Transfer(file.name, false, 0, file.size)
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(target, "wt")?.use { out ->
                        files.download(id, file.path, out) { done, total -> transfer.value = Transfer(file.name, false, done, total) }
                    } ?: throw java.io.FileNotFoundException()
                }
                _messages.send(UiMessage(R.string.download_done, listOf(file.name)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _messages.send(UiMessage.of(e))
            } finally {
                transfer.value = null
            }
        }
    }

    private fun displayNameAndSize(uri: Uri): Pair<String, Long> {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val name = c.getString(0) ?: "upload"
                val size = if (c.isNull(1)) -1L else c.getLong(1)
                return name to size
            }
        }
        return (uri.lastPathSegment ?: "upload") to -1L
    }

    companion object {
        fun parentOf(path: String): String {
            val t = path.trimEnd('/')
            val i = t.lastIndexOf('/')
            return if (i <= 0) "/" else t.substring(0, i)
        }

        fun join(dir: String, name: String) = if (dir.endsWith("/")) dir + name else "$dir/$name"

        /** A single path component: no slashes, not "." or "..", no control characters. */
        fun validName(name: String): String {
            val n = name.trim()
            require(n.isNotEmpty() && n != "." && n != ".." && '/' !in n && n.none { it.code < 0x20 || it.code == 0x7f } && n.length <= 255)
            return n
        }
    }
}
