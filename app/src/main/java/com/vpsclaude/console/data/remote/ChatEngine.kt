package com.vpsclaude.console.data.remote

import com.vpsclaude.console.core.common.ApplicationScope
import com.vpsclaude.console.core.common.ClaudeNotInstalledException
import com.vpsclaude.console.data.repository.ConversationRepositoryImpl
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.GitInfo
import com.vpsclaude.console.domain.model.PermissionMode
import com.vpsclaude.console.remote.claude.ClaudePermissionMode
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import com.vpsclaude.console.domain.model.TmuxSession
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.RecentDirectoryRepository
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.remote.claude.ClaudeEvent
import com.vpsclaude.console.remote.claude.ClaudeRunner
import com.vpsclaude.console.remote.claude.SessionArchive
import com.vpsclaude.console.remote.claude.StreamJsonParser
import com.vpsclaude.console.remote.claude.TurnAssembler
import com.vpsclaude.console.remote.claude.TurnHandle
import com.vpsclaude.console.remote.claude.TurnRequest
import com.vpsclaude.console.remote.ssh.SshException
import com.vpsclaude.console.remote.tmux.TmuxException
import com.vpsclaude.console.remote.tmux.TmuxManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Structured Claude Code chat. Each prompt is one Claude turn running in tmux on the server; this
 * class starts turns, follows their stream-json output into the local history, and resumes
 * following after reconnects. Prompts are never re-sent automatically.
 */
@Singleton
class ChatEngine @Inject constructor(
    private val connections: ConnectionManager,
    private val conversations: ConversationRepositoryImpl,
    private val recentDirectories: RecentDirectoryRepository,
    private val notifier: TurnNotifier,
    settingsRepository: SettingsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) : ClaudeChatRepository {

    private val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    private val followers = ConcurrentHashMap<String, Job>()
    private val _active = MutableStateFlow<Set<String>>(emptySet())
    private val startLock = Mutex()

    override fun activeTurns(): Flow<Set<String>> = _active.asStateFlow()

    private val restoreLock = Mutex()
    private val autoRestoreTried = ConcurrentHashMap.newKeySet<Long>()

    init {
        // After a reinstall the phone has no chats; bring them back from the server the first time it connects.
        scope.launch {
            connections.states().collect { states ->
                for ((id, st) in states) {
                    if (st !is ConnectionState.Connected || !autoRestoreTried.add(id)) continue
                    launch {
                        runCatching { if (conversations.countForServer(id) == 0) restoreFromServer(id) }
                    }
                }
            }
        }
    }

    override suspend fun restoreFromServer(serverId: Long): Int = restoreLock.withLock {
        val archive = connections.sessionArchive(serverId)
        val home = connections.capabilities(serverId).homeDirectory
        var added = 0
        for (archived in archive.list()) {
            if (conversations.findByTmuxSession(serverId, archived.session) != null) continue
            val conversationId = UUID.randomUUID().toString()
            val messages = ArrayList<ChatMessage>()
            var claudeSessionId: String? = null
            var cwd: String? = null
            var activeTurn: String? = null
            for ((index, turnId) in archived.turnIds.withIndex()) {
                val turn = archive.read(archived.session, turnId)
                val isLast = index == archived.turnIds.lastIndex
                if (turn.exitCode == null && isLast) {
                    // Possibly still running: show the prompt and let the normal follower pick it up.
                    activeTurn = turnId
                    messages += ChatMessage(
                        id = "$turnId:user", conversationId = conversationId, role = MessageRole.USER,
                        content = turn.prompt.trim(), timestamp = SessionArchive.turnStartedAt(turnId) ?: 0L,
                        status = MessageStatus.COMPLETE, turnId = turnId,
                    )
                    continue
                }
                val replayed = SessionArchive.replay(conversationId, turn) { code ->
                    if (code == 130 || code == 137) SYSTEM_CANCELLED to true else "$SYSTEM_EXITED ${code ?: "?"}" to false
                }
                messages += replayed.messages
                claudeSessionId = replayed.claudeSessionId ?: claudeSessionId
                cwd = cwd ?: replayed.cwd
            }
            if (messages.isEmpty()) continue
            val project = archived.projectDir ?: cwd ?: home
            val first = SessionArchive.turnStartedAt(archived.turnIds.first()) ?: System.currentTimeMillis()
            val last = SessionArchive.turnStartedAt(archived.turnIds.last()) ?: first
            conversations.upsertConversation(
                Conversation(
                    id = conversationId, serverId = serverId,
                    title = project.trimEnd('/').substringAfterLast('/').ifBlank { project },
                    projectPath = project, tmuxSession = archived.session, claudeSessionId = claudeSessionId,
                    createdAt = first, updatedAt = last, activeTurnId = activeTurn,
                    mode = settings.value.defaultChatMode,
                ),
            )
            conversations.upsertMessages(messages)
            if (activeTurn != null) runCatching { resume(conversationId) }
            added++
        }
        added
    }

    override suspend fun startConversation(serverId: Long, projectPath: String): Conversation {
        val caps = connections.capabilities(serverId)
        if (!caps.tmux.installed) throw TmuxException.NotInstalled()
        if (!caps.claude.installed) throw ClaudeNotInstalledException()
        val name = TmuxManager.newSessionName(projectPath)
        connections.tmux(serverId).create(name, projectPath)
        val now = System.currentTimeMillis()
        val conversation = Conversation(
            id = UUID.randomUUID().toString(),
            serverId = serverId,
            title = projectPath.trimEnd('/').substringAfterLast('/').ifBlank { projectPath },
            projectPath = projectPath,
            tmuxSession = name,
            createdAt = now,
            updatedAt = now,
            mode = settings.value.defaultChatMode,
        )
        conversations.upsertConversation(conversation)
        recentDirectories.remember(serverId, projectPath)
        return conversation
    }

    override suspend fun adoptSession(serverId: Long, session: TmuxSession): Conversation {
        conversations.findByTmuxSession(serverId, session.name)?.let { return it }
        val now = System.currentTimeMillis()
        val path = session.currentPath ?: connections.capabilities(serverId).homeDirectory
        val conversation = Conversation(
            id = UUID.randomUUID().toString(), serverId = serverId,
            title = session.name, projectPath = path, tmuxSession = session.name,
            createdAt = (session.createdAtEpochSec ?: (now / 1000)) * 1000, updatedAt = now,
            mode = settings.value.defaultChatMode,
        )
        conversations.upsertConversation(conversation)
        return conversation
    }

    override suspend fun send(conversationId: String, prompt: String) = sendInternal(conversationId, prompt, emptyList())

    private suspend fun sendInternal(conversationId: String, prompt: String, allowedTools: List<String>) {
        val text = prompt.trim()
        require(text.isNotEmpty())
        startLock.withLock {
            val conv = conversations.getConversation(conversationId) ?: return
            check(conv.activeTurnId == null || followers[conversationId]?.isActive != true) { "A turn is already running" }
            val turnId = ClaudeRunner.newTurnId()
            val userMessage = ChatMessage(
                id = "$turnId:user", conversationId = conversationId, role = MessageRole.USER, content = text,
                timestamp = System.currentTimeMillis(), status = MessageStatus.PENDING, turnId = turnId,
            )
            conversations.upsertMessage(userMessage)
            try {
                val runner = connections.claudeRunner(conv.serverId)
                val tmux = connections.tmux(conv.serverId)
                if (!tmux.exists(conv.tmuxSession)) {
                    // The tmux session ended (reboot, manual kill). Recreate it; Claude's own
                    // conversation continues through --resume because it is stored by Claude.
                    tmux.create(conv.tmuxSession, conv.projectPath)
                    conversations.upsertMessage(systemMessage(conv.id, turnId, "session-restored", SYSTEM_SESSION_RESTORED))
                }
                val caps = connections.capabilities(conv.serverId)
                val handle = runner.startTurn(
                    TurnRequest(
                        session = conv.tmuxSession,
                        projectDir = conv.projectPath,
                        prompt = text,
                        resumeSessionId = conv.claudeSessionId,
                        allowedTools = (conv.allowedTools + allowedTools).distinct(),
                        includePartialMessages = caps.claude.supportsPartialMessages && settings.value.streamPartialText,
                        model = conv.model,
                        permissionMode = when (conv.permissionMode) {
                            PermissionMode.DEFAULT -> ClaudePermissionMode.DEFAULT
                            PermissionMode.PLAN -> ClaudePermissionMode.PLAN
                            PermissionMode.ACCEPT_EDITS -> ClaudePermissionMode.ACCEPT_EDITS
                        },
                    ),
                    turnId = turnId,
                )
                conversations.upsertMessage(userMessage.copy(status = MessageStatus.COMPLETE))
                conversations.upsertConversation(
                    conv.copy(activeTurnId = handle.turnId, activeTurnOffset = 0, updatedAt = System.currentTimeMillis()),
                )
                follow(conv.id, conv.serverId, handle)
            } catch (e: Throwable) {
                conversations.upsertMessage(userMessage.copy(status = MessageStatus.ERROR))
                throw e
            }
        }
    }

    override suspend fun resume(conversationId: String) {
        val conv = conversations.getConversation(conversationId) ?: return
        val turnId = conv.activeTurnId ?: return
        if (followers[conversationId]?.isActive == true) return
        val runner = connections.claudeRunner(conv.serverId)
        follow(conv.id, conv.serverId, runner.handle(conv.tmuxSession, turnId))
    }

    override suspend fun cancel(conversationId: String) {
        val conv = conversations.getConversation(conversationId) ?: return
        val turnId = conv.activeTurnId ?: return
        val runner = connections.claudeRunner(conv.serverId)
        runner.cancel(runner.handle(conv.tmuxSession, turnId))
        // The follower sees the exit marker and records the cancellation.
    }

    override suspend fun approve(permissionMessageId: String, forWholeChat: Boolean) {
        val msg = conversations.getMessage(permissionMessageId) ?: return
        if (msg.role != MessageRole.PERMISSION || msg.status != MessageStatus.PENDING) return
        val tool = msg.toolName ?: return
        val rule = permissionRule(tool, msg.toolInput)
        if (forWholeChat) {
            // Only the exact rule the user saw is remembered, and only for this chat.
            conversations.getConversation(msg.conversationId)?.let { c ->
                if (rule !in c.allowedTools) conversations.upsertConversation(c.copy(allowedTools = c.allowedTools + rule))
            }
        }
        conversations.upsertMessage(msg.copy(status = MessageStatus.COMPLETE, content = "$tool approved"))
        sendInternal(msg.conversationId, continuationPrompt(tool, msg.toolInput), listOf(rule))
    }

    override suspend fun updateChatSettings(conversationId: String, model: String?, permissionMode: PermissionMode) {
        val c = conversations.getConversation(conversationId) ?: return
        conversations.upsertConversation(c.copy(model = model?.trim()?.takeIf { it.isNotEmpty() }, permissionMode = permissionMode))
    }

    override suspend fun clearAllowedTools(conversationId: String) {
        val c = conversations.getConversation(conversationId) ?: return
        conversations.upsertConversation(c.copy(allowedTools = emptyList()))
    }

    override suspend fun newChatLike(conversationId: String): Conversation {
        val c = conversations.getConversation(conversationId) ?: error("Chat not found")
        val fresh = startConversation(c.serverId, c.projectPath)
        val settled = fresh.copy(model = c.model, permissionMode = c.permissionMode)
        conversations.upsertConversation(settled)
        return settled
    }

    override suspend fun gitInfo(conversationId: String): GitInfo? {
        val c = conversations.getConversation(conversationId) ?: return null
        val dir = com.vpsclaude.console.remote.util.ShellQuote.quotePath(c.projectPath)
        val r = connections.connection(c.serverId).exec(
            "cd \"\$HOME\" && cd $dir 2>/dev/null && git rev-parse --abbrev-ref HEAD 2>/dev/null && git status --porcelain 2>/dev/null | wc -l",
        )
        if (r.exitCode != 0) return null
        val lines = r.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val branch = lines.getOrNull(0) ?: return null
        return GitInfo(branch, lines.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    override suspend fun reject(permissionMessageId: String) {
        val msg = conversations.getMessage(permissionMessageId) ?: return
        if (msg.role != MessageRole.PERMISSION || msg.status != MessageStatus.PENDING) return
        conversations.upsertMessage(msg.copy(status = MessageStatus.CANCELLED, content = "${msg.toolName ?: "Tool"} rejected"))
    }

    /** Follows one turn until it finishes, surviving reconnects. Idempotent per conversation. */
    private fun follow(conversationId: String, serverId: Long, handle: TurnHandle) {
        followers[conversationId]?.cancel()
        _active.update { it + conversationId }
        val job = scope.launch {
            var attempts = 0
            try {
                while (true) {
                    try {
                        followOnce(conversationId, serverId, handle)
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        attempts++
                        val retryable = e is SshException && (e.isRetryable || e is SshException.CommandTimeout) ||
                            e is java.io.IOException
                        if (!retryable || attempts > MAX_FOLLOW_RETRIES) {
                            conversations.upsertMessage(systemMessage(conversationId, handle.turnId, "follow-lost", SYSTEM_FOLLOW_LOST, error = true))
                            break
                        }
                        // Reading output is read-only, so it is safe to retry once reconnected.
                        delay(1_000L * attempts)
                        if (!connections.awaitConnected(serverId)) {
                            runCatching { connections.connect(serverId) }
                        }
                    }
                }
            } finally {
                _active.update { it - conversationId }
                followers.remove(conversationId)
            }
        }
        followers[conversationId] = job
    }

    private suspend fun followOnce(conversationId: String, serverId: Long, handle: TurnHandle) {
        val runner = connections.claudeRunner(serverId)
        val parser = StreamJsonParser()
        val assembler = TurnAssembler(conversationId, handle.turnId)
        var savedSessionId: String? = null
        var lastOffset = 0L
        val pending = LinkedHashMap<String, ChatMessage>()
        var lastFlush = 0L

        suspend fun flush(force: Boolean) {
            val now = System.currentTimeMillis()
            if (pending.isEmpty() || (!force && now - lastFlush < FLUSH_INTERVAL_MS)) return
            conversations.upsertMessages(pending.values.toList())
            pending.clear()
            lastFlush = now
        }

        suspend fun handleEvents(events: List<ClaudeEvent>) {
            for (event in events) {
                assembler.apply(event).forEach { pending[it.id] = it }
                val sid = assembler.claudeSessionId
                if (sid != null && sid != savedSessionId) {
                    savedSessionId = sid
                    conversations.getConversation(conversationId)?.let {
                        conversations.upsertConversation(it.copy(claudeSessionId = sid))
                    }
                }
            }
        }

        // Always replay from the start: message ids are deterministic, so this is idempotent.
        runner.tail(handle, fromOffset = 0).collect { chunk ->
            handleEvents(parser.feed(chunk.bytes))
            lastOffset = chunk.endOffset
            flush(force = false)
        }
        handleEvents(parser.finish())

        val status = runner.status(handle)
        if (assembler.result == null) {
            val cancelled = status.exitCode == 130 || status.exitCode == 137
            val reason = when {
                cancelled -> SYSTEM_CANCELLED
                else -> runner.errorOutput(handle).takeLast(1_500).ifBlank { "$SYSTEM_EXITED ${status.exitCode ?: "?"}" }
            }
            assembler.markInterrupted(reason, cancelled).forEach { pending[it.id] = it }
        }
        flush(force = true)

        conversations.getConversation(conversationId)?.let { conv ->
            conversations.upsertConversation(
                conv.copy(
                    activeTurnId = null,
                    activeTurnOffset = lastOffset,
                    claudeSessionId = assembler.claudeSessionId ?: conv.claudeSessionId,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            if (settings.value.notifyWhenTurnFinishes) {
                val all = assembler.messages()
                notifier.turnFinished(
                    conv,
                    failed = assembler.result?.isError == true || assembler.result == null,
                    needsApproval = assembler.permissionDenials.isNotEmpty(),
                    summary = all.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }?.content?.trim(),
                    permission = all.firstOrNull { it.role == MessageRole.PERMISSION && it.status == MessageStatus.PENDING },
                )
            }
        }
    }

    /**
     * Used by the background worker: settles turns that finished while nobody was following them.
     * Returns the ids of conversations whose turn is still running.
     */
    suspend fun settleFinishedTurns(): List<String> {
        val stillRunning = mutableListOf<String>()
        for (conv in conversations.conversationsWithActiveTurn()) {
            if (followers[conv.id]?.isActive == true) { stillRunning += conv.id; continue }
            val turnId = conv.activeTurnId ?: continue
            try {
                val runner = connections.claudeRunner(conv.serverId)
                val handle = runner.handle(conv.tmuxSession, turnId)
                if (runner.status(handle).isRunning) { stillRunning += conv.id; continue }
                followOnce(conv.id, conv.serverId, handle)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                stillRunning += conv.id
            }
        }
        return stillRunning
    }

    private fun systemMessage(conversationId: String, turnId: String, key: String, text: String, error: Boolean = false) = ChatMessage(
        id = "$turnId:$key", conversationId = conversationId,
        role = if (error) MessageRole.ERROR else MessageRole.SYSTEM, content = text,
        timestamp = System.currentTimeMillis(), status = if (error) MessageStatus.ERROR else MessageStatus.COMPLETE, turnId = turnId,
    )

    companion object {
        private const val MAX_FOLLOW_RETRIES = 6
        private const val FLUSH_INTERVAL_MS = 120L

        // Stable markers stored in history; the chat UI shows them as localized text.
        const val SYSTEM_SESSION_RESTORED = "@session_restored"
        const val SYSTEM_FOLLOW_LOST = "@follow_lost"
        const val SYSTEM_CANCELLED = "@cancelled"
        const val SYSTEM_EXITED = "@exited"

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * The narrowest Claude Code permission rule for what was approved: an exact Bash command,
         * or the tool name for file tools. It applies only to the resumed turn.
         */
        fun permissionRule(tool: String, inputJson: String?): String {
            val input = inputJson?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            if (tool == "Bash") {
                val cmd = (input?.get("command") as? JsonPrimitive)?.content?.trim()
                if (!cmd.isNullOrEmpty()) return "Bash($cmd)"
            }
            return tool
        }

        fun continuationPrompt(tool: String, inputJson: String?): String {
            val input = inputJson?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            val detail = (input?.get("command") ?: input?.get("file_path") ?: input?.get("path") as? JsonPrimitive)
                ?.let { (it as? JsonPrimitive)?.content }
            return buildString {
                append("I approve the ").append(tool).append(" call you requested")
                if (!detail.isNullOrBlank()) append(" (").append(detail.take(300)).append(")")
                append(". Please run it now and continue the task.")
            }
        }
    }
}
