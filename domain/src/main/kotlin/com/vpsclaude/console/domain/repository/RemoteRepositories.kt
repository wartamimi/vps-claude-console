package com.vpsclaude.console.domain.repository

import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.FilePreview
import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.domain.model.RemoteFile
import com.vpsclaude.console.domain.model.ServerCapabilities
import com.vpsclaude.console.domain.model.ServerStats
import com.vpsclaude.console.domain.model.TmuxSession
import kotlinx.coroutines.flow.Flow
import java.io.InputStream
import java.io.OutputStream

data class CommandOutput(val exitCode: Int?, val stdout: String, val stderr: String)

/** Connections to servers. Implementations keep one SSH connection per server. */
interface ConnectionRepository {
    fun states(): Flow<Map<Long, ConnectionState>>
    fun state(serverId: Long): Flow<ConnectionState>

    /** Connects (or reuses the connection). Failures are reflected in [state] and rethrown. */
    suspend fun connect(serverId: Long)
    fun disconnect(serverId: Long)

    /** One-off connection that is closed again; leaves any live connection untouched. */
    suspend fun testConnection(serverId: Long): ConnectionState

    /** Stores the presented key as trusted. Only called after the user accepted the fingerprint. */
    suspend fun trustHostKey(serverId: Long, challenge: HostKeyChallenge)
    suspend fun capabilities(serverId: Long, refresh: Boolean = false): ServerCapabilities
    suspend fun stats(serverId: Long): ServerStats?

    /** Runs a command the user typed, explicitly, through a login shell. */
    suspend fun runUserCommand(serverId: Long, command: String): CommandOutput
    suspend fun installTmux(serverId: Long): Boolean
}

interface SessionRepository {
    suspend fun list(serverId: Long): List<TmuxSession>
    suspend fun exists(serverId: Long, name: String): Boolean
    suspend fun kill(serverId: Long, name: String)
}

interface RemoteFileRepository {
    suspend fun home(serverId: Long): String
    suspend fun list(serverId: Long, path: String, showHidden: Boolean): List<RemoteFile>
    suspend fun preview(serverId: Long, path: String): FilePreview
    suspend fun upload(serverId: Long, input: InputStream, remotePath: String, onProgress: (Long) -> Unit)
    suspend fun download(serverId: Long, remotePath: String, output: OutputStream, onProgress: (Long, Long) -> Unit): Long
    suspend fun mkdir(serverId: Long, path: String)
    suspend fun rename(serverId: Long, from: String, to: String)
    suspend fun delete(serverId: Long, path: String, recursive: Boolean)
}

enum class TerminalKey { ENTER, ESCAPE, CTRL_C, CTRL_D, TAB, UP, DOWN, LEFT, RIGHT, BACKSPACE }

/** Raw terminal mode: the tmux pane where interactive `claude` (or a shell) runs. */
interface TerminalRepository {
    suspend fun capture(serverId: Long, session: String): String
    suspend fun sendText(serverId: Long, session: String, text: String)
    suspend fun sendKey(serverId: Long, session: String, key: TerminalKey)
    suspend fun resize(serverId: Long, session: String, columns: Int, rows: Int)
}

/** Structured Claude Code chat on top of tmux + stream-json. */
interface ClaudeChatRepository {
    /** Creates the tmux session and the local conversation for [projectPath]. */
    suspend fun startConversation(serverId: Long, projectPath: String): Conversation

    /** Binds an existing tmux session (e.g. one created on another phone) to a new local conversation. */
    suspend fun adoptSession(serverId: Long, session: TmuxSession): Conversation

    /** Sends a prompt as a new turn. Never retried automatically. */
    suspend fun send(conversationId: String, prompt: String)

    /** Re-attaches output monitoring for a turn that was running when the app lost track of it. */
    suspend fun resume(conversationId: String)
    suspend fun cancel(conversationId: String)

    /**
     * The user tapped Approve on a permission card: resume with exactly that tool allowed.
     * [forWholeChat] also keeps that exact rule allowed for later turns of this chat.
     */
    suspend fun approve(permissionMessageId: String, forWholeChat: Boolean = false)
    suspend fun reject(permissionMessageId: String)

    /**
     * Rebuilds chats from the turn files kept on the server (after a reinstall, for example).
     * Chats already on the phone are left alone. Returns how many chats were added.
     */
    suspend fun restoreFromServer(serverId: Long): Int

    /** Model and permission mode for the next turns of this chat. */
    suspend fun updateChatSettings(conversationId: String, model: String?, permissionMode: com.vpsclaude.console.domain.model.PermissionMode)

    /** Forgets the rules the user allowed for the whole chat. */
    suspend fun clearAllowedTools(conversationId: String)

    /** A fresh chat (new Claude session) in the same server and folder. */
    suspend fun newChatLike(conversationId: String): Conversation

    /** Branch and number of changed files, or null when the folder is not a git repository. */
    suspend fun gitInfo(conversationId: String): com.vpsclaude.console.domain.model.GitInfo?

    /** Conversation ids with a turn currently being followed. */
    fun activeTurns(): Flow<Set<String>>
}

/** Claude Code set-up on a server: provider, sign-in, install and update. Nothing here runs without a user tap. */
interface ClaudeSetupRepository {
    suspend fun providerConfig(serverId: Long): com.vpsclaude.console.domain.model.ClaudeProviderConfig

    /** [key] null keeps the key already on the server. */
    suspend fun saveProvider(serverId: Long, provider: com.vpsclaude.console.domain.model.ClaudeProvider, baseUrl: String?, model: String?, key: String?)

    /** Returns (success, last lines of output). */
    suspend fun install(serverId: Long): Pair<Boolean, String>
    suspend fun update(serverId: Long): Pair<Boolean, String>

    fun loginState(serverId: Long): kotlinx.coroutines.flow.StateFlow<com.vpsclaude.console.domain.model.ClaudeLoginState>
    suspend fun startLogin(serverId: Long)
    suspend fun submitLoginCode(serverId: Long, code: String)
    suspend fun cancelLogin(serverId: Long)
}
