package com.vpsclaude.console.testing

import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.ConversationSummary
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.domain.model.ServerCapabilities
import com.vpsclaude.console.domain.model.ServerCredentials
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.model.ServerStats
import com.vpsclaude.console.domain.model.TmuxSession
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.CommandOutput
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.ConversationRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.domain.repository.SessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeServerRepository(initial: List<ServerProfile> = emptyList()) : ServerRepository {
    val servers = MutableStateFlow(initial)
    val credentials = mutableMapOf<Long, ServerCredentials>()
    var failObserve: Throwable? = null

    override fun observeServers(): Flow<List<ServerProfile>> = failObserve?.let { e -> kotlinx.coroutines.flow.flow { throw e } } ?: servers
    override suspend fun getServer(id: Long) = servers.value.firstOrNull { it.id == id }
    override suspend fun saveServer(profile: ServerProfile, credentials: ServerCredentials?): Long {
        val id = if (profile.id == 0L) (servers.value.maxOfOrNull { it.id } ?: 0) + 1 else profile.id
        servers.update { list -> list.filterNot { it.id == id } + profile.copy(id = id) }
        if (credentials != null) this.credentials[id] = credentials
        return id
    }
    override suspend fun deleteServer(id: Long) { servers.update { l -> l.filterNot { it.id == id } }; credentials.remove(id) }
    override suspend fun markConnected(id: Long, at: Long) = Unit
    override suspend fun loadCredentials(id: Long) = credentials[id]
    override suspend fun hasCredentials(id: Long) = id in credentials
    override suspend fun clearAllCredentials() = credentials.clear()
}

class FakeConnectionRepository : ConnectionRepository {
    val stateMap = MutableStateFlow<Map<Long, ConnectionState>>(emptyMap())
    val connectCalls = mutableListOf<Long>()
    val trusted = mutableListOf<HostKeyChallenge>()
    var testResult: ConnectionState = ConnectionState.Connected(0)

    override fun states() = stateMap
    override fun state(serverId: Long) = stateMap.map { it[serverId] ?: ConnectionState.Disconnected }
    override suspend fun connect(serverId: Long) { connectCalls += serverId; stateMap.update { it + (serverId to ConnectionState.Connected(0)) } }
    override fun disconnect(serverId: Long) = stateMap.update { it + (serverId to ConnectionState.Disconnected) }
    override suspend fun testConnection(serverId: Long) = testResult
    override suspend fun trustHostKey(serverId: Long, challenge: HostKeyChallenge) { trusted += challenge }
    var caps: ServerCapabilities? = null
    override suspend fun capabilities(serverId: Long, refresh: Boolean): ServerCapabilities = caps ?: error("not used")
    override suspend fun stats(serverId: Long): ServerStats? = null
    override suspend fun runUserCommand(serverId: Long, command: String) = CommandOutput(0, "", "")
    override suspend fun installTmux(serverId: Long) = false
}

class FakeSessionRepository : SessionRepository {
    var sessions = mutableListOf<TmuxSession>()
    var failure: Throwable? = null
    val killed = mutableListOf<String>()
    override suspend fun list(serverId: Long): List<TmuxSession> { failure?.let { throw it }; return sessions.toList() }
    override suspend fun exists(serverId: Long, name: String) = sessions.any { it.name == name }
    override suspend fun kill(serverId: Long, name: String) { killed += name; sessions.removeAll { it.name == name } }
}

class FakeConversationRepository : ConversationRepository {
    val conversations = MutableStateFlow<Map<String, Conversation>>(emptyMap())
    val messages = MutableStateFlow<Map<String, ChatMessage>>(emptyMap())
    var serverName = "VPS"

    override fun observeConversations(query: String) = conversations.map { all ->
        all.values.filter { query.isBlank() || it.title.contains(query, true) || it.projectPath.contains(query, true) }
            .sortedByDescending { it.updatedAt }
            .map { c -> ConversationSummary(c, serverName, messages.value.values.lastOrNull { it.conversationId == c.id }?.content, messages.value.values.count { it.conversationId == c.id }) }
    }
    override fun observeConversation(id: String) = conversations.map { it[id] }
    override fun observeMessages(conversationId: String) = messages.map { m -> m.values.filter { it.conversationId == conversationId }.sortedBy { it.timestamp } }
    override suspend fun getConversation(id: String) = conversations.value[id]
    override suspend fun findByTmuxSession(serverId: Long, tmuxSession: String) =
        conversations.value.values.firstOrNull { it.serverId == serverId && it.tmuxSession == tmuxSession }
    override suspend fun upsertConversation(conversation: Conversation) = conversations.update { it + (conversation.id to conversation) }
    override suspend fun rename(id: String, title: String) = conversations.update { m -> m[id]?.let { m + (id to it.copy(title = title)) } ?: m }
    override suspend fun delete(id: String) = conversations.update { it - id }
    override suspend fun upsertMessage(message: ChatMessage) = messages.update { it + (message.id to message) }
    override suspend fun upsertMessages(messages: List<ChatMessage>) = messages.forEach { upsertMessage(it) }
    override suspend fun deleteMessage(id: String) = messages.update { it - id }
    override suspend fun clearAll() { conversations.value = emptyMap(); messages.value = emptyMap() }
}

class FakeChatRepository(private val conversations: FakeConversationRepository) : ClaudeChatRepository {
    val sent = mutableListOf<Pair<String, String>>()
    val approved = mutableListOf<String>()
    val rejected = mutableListOf<String>()
    var cancelled = 0
    var sendFailure: Throwable? = null
    val active = MutableStateFlow<Set<String>>(emptySet())

    override suspend fun startConversation(serverId: Long, projectPath: String): Conversation = error("not used")
    override suspend fun adoptSession(serverId: Long, session: TmuxSession): Conversation {
        val c = conversation("adopted-${session.name}", serverId, tmux = session.name)
        conversations.upsertConversation(c)
        return c
    }
    override suspend fun send(conversationId: String, prompt: String) { sendFailure?.let { throw it }; sent += conversationId to prompt }
    override suspend fun resume(conversationId: String) = Unit
    override suspend fun cancel(conversationId: String) { cancelled++ }
    val approvedForChat = mutableListOf<String>()
    override suspend fun approve(permissionMessageId: String, forWholeChat: Boolean) {
        approved += permissionMessageId
        if (forWholeChat) approvedForChat += permissionMessageId
    }
    override suspend fun updateChatSettings(conversationId: String, model: String?, permissionMode: com.vpsclaude.console.domain.model.PermissionMode) {
        conversations.getConversation(conversationId)?.let { conversations.upsertConversation(it.copy(model = model, permissionMode = permissionMode)) }
    }
    override suspend fun clearAllowedTools(conversationId: String) {
        conversations.getConversation(conversationId)?.let { conversations.upsertConversation(it.copy(allowedTools = emptyList())) }
    }
    var newChatCount = 0
    override suspend fun newChatLike(conversationId: String): Conversation {
        val c = conversation("new-${++newChatCount}")
        conversations.upsertConversation(c)
        return c
    }
    var git: com.vpsclaude.console.domain.model.GitInfo? = null
    override suspend fun gitInfo(conversationId: String) = git
    override suspend fun reject(permissionMessageId: String) { rejected += permissionMessageId }
    var restoreResult = 0
    val restored = mutableListOf<Long>()
    override suspend fun restoreFromServer(serverId: Long): Int { restored += serverId; return restoreResult }
    override fun activeTurns() = active
}

fun server(id: Long, name: String = "srv$id") = ServerProfile(
    id = id, name = name, host = "203.0.113.$id", username = "ubuntu",
    authMethod = com.vpsclaude.console.domain.model.AuthMethod.PRIVATE_KEY,
)

fun conversation(id: String, serverId: Long = 1, title: String = "Chat $id", tmux: String = "vcc-$id", updatedAt: Long = 1) = Conversation(
    id = id, serverId = serverId, title = title, projectPath = "/home/ubuntu/app", tmuxSession = tmux, createdAt = 1, updatedAt = updatedAt,
)

class FakeRemoteFileRepository : com.vpsclaude.console.domain.repository.RemoteFileRepository {
    val uploaded = mutableListOf<String>()
    override suspend fun home(serverId: Long) = "/home/ubuntu"
    override suspend fun list(serverId: Long, path: String, showHidden: Boolean) = emptyList<com.vpsclaude.console.domain.model.RemoteFile>()
    override suspend fun preview(serverId: Long, path: String): com.vpsclaude.console.domain.model.FilePreview = error("not used")
    override suspend fun upload(serverId: Long, input: java.io.InputStream, remotePath: String, onProgress: (Long) -> Unit) { uploaded += remotePath }
    override suspend fun download(serverId: Long, remotePath: String, output: java.io.OutputStream, onProgress: (Long, Long) -> Unit): Long = 0
    override suspend fun mkdir(serverId: Long, path: String) = Unit
    override suspend fun rename(serverId: Long, from: String, to: String) = Unit
    override suspend fun delete(serverId: Long, path: String, recursive: Boolean) = Unit
}
