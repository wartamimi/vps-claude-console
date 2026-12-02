package com.vpsclaude.console.domain.model

/** One chat with Claude Code, bound to a server, a project folder and a tmux session. */
data class Conversation(
    val id: String,
    val serverId: Long,
    val title: String,
    val projectPath: String,
    val tmuxSession: String,
    /** Claude Code's own session id, used with `--resume`. Null until the first turn reports it. */
    val claudeSessionId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** Turn currently running on the server, if any (survives app restarts). */
    val activeTurnId: String? = null,
    val activeTurnOffset: Long = 0,
    val mode: ChatMode = ChatMode.STRUCTURED,
    /** Model for this chat; null uses the server's default. */
    val model: String? = null,
    val permissionMode: PermissionMode = PermissionMode.DEFAULT,
    /** Tool rules the user allowed for the rest of this chat ("Allow for this chat"). */
    val allowedTools: List<String> = emptyList(),
)

/** Claude Code permission modes the user can pick. Skipping permissions entirely is deliberately not offered. */
enum class PermissionMode { DEFAULT, PLAN, ACCEPT_EDITS }

/** Git state of a chat's project folder, shown in the chat header. */
data class GitInfo(val branch: String, val changedFiles: Int)

enum class ChatMode { STRUCTURED, TERMINAL }

enum class MessageRole { USER, ASSISTANT, TOOL, PERMISSION, SYSTEM, ERROR }

enum class MessageStatus { PENDING, STREAMING, COMPLETE, ERROR, CANCELLED }

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val timestamp: Long,
    val status: MessageStatus = MessageStatus.COMPLETE,
    val turnId: String? = null,
    val toolName: String? = null,
    val toolUseId: String? = null,
    /** JSON text of the tool input. */
    val toolInput: String? = null,
    val toolResult: String? = null,
    val isError: Boolean = false,
)

data class ConversationSummary(
    val conversation: Conversation,
    val serverName: String,
    val lastMessagePreview: String?,
    val messageCount: Int,
)
