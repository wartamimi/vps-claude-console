package com.vpsclaude.console.data.repository

import com.vpsclaude.console.core.database.ConversationEntity
import com.vpsclaude.console.core.database.ConversationRow
import com.vpsclaude.console.core.database.KnownHostEntity
import com.vpsclaude.console.core.database.MessageEntity
import com.vpsclaude.console.core.database.ServerEntity
import com.vpsclaude.console.domain.model.AuthMethod
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.ChatMode
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.ConversationSummary
import com.vpsclaude.console.domain.model.KnownHost
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import com.vpsclaude.console.domain.model.PermissionMode
import com.vpsclaude.console.domain.model.ServerProfile

fun ServerEntity.toDomain() = ServerProfile(
    id = id, name = name, host = host, port = port, username = username,
    authMethod = runCatching { AuthMethod.valueOf(authMethod) }.getOrDefault(AuthMethod.PRIVATE_KEY),
    defaultDirectory = defaultDirectory, claudePath = claudePath, createdAt = createdAt, lastConnectedAt = lastConnectedAt,
)

fun ServerProfile.toEntity() = ServerEntity(
    id = id, name = name.trim(), host = host.trim(), port = port, username = username.trim(), authMethod = authMethod.name,
    defaultDirectory = defaultDirectory?.trim()?.takeIf { it.isNotEmpty() },
    claudePath = claudePath?.trim()?.takeIf { it.isNotEmpty() },
    createdAt = createdAt, lastConnectedAt = lastConnectedAt,
)

fun KnownHostEntity.toDomain() = KnownHost(host, port, keyType, fingerprint, publicKeyBase64, addedAt)
fun KnownHost.toEntity() = KnownHostEntity(host, port, keyType, fingerprint, publicKeyBase64, addedAt)

fun ConversationEntity.toDomain() = Conversation(
    id = id, serverId = serverId, title = title, projectPath = projectPath, tmuxSession = tmuxSession,
    claudeSessionId = claudeSessionId, createdAt = createdAt, updatedAt = updatedAt,
    activeTurnId = activeTurnId, activeTurnOffset = activeTurnOffset,
    mode = runCatching { ChatMode.valueOf(mode) }.getOrDefault(ChatMode.STRUCTURED),
    model = model, permissionMode = permissionModeOf(permissionMode), allowedTools = toolsOf(allowedTools),
)

private fun permissionModeOf(s: String) = runCatching { PermissionMode.valueOf(s) }.getOrDefault(PermissionMode.DEFAULT)
private fun toolsOf(s: String) = s.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

fun Conversation.toEntity() = ConversationEntity(
    id = id, serverId = serverId, title = title, projectPath = projectPath, tmuxSession = tmuxSession,
    claudeSessionId = claudeSessionId, createdAt = createdAt, updatedAt = updatedAt,
    activeTurnId = activeTurnId, activeTurnOffset = activeTurnOffset, mode = mode.name,
    model = model, permissionMode = permissionMode.name, allowedTools = allowedTools.joinToString("\n"),
)

fun ConversationRow.toSummary() = ConversationSummary(
    conversation = Conversation(
        id = id, serverId = serverId, title = title, projectPath = projectPath, tmuxSession = tmuxSession,
        claudeSessionId = claudeSessionId, createdAt = createdAt, updatedAt = updatedAt,
        activeTurnId = activeTurnId, activeTurnOffset = activeTurnOffset,
        mode = runCatching { ChatMode.valueOf(mode) }.getOrDefault(ChatMode.STRUCTURED),
        model = model, permissionMode = permissionModeOf(permissionMode), allowedTools = toolsOf(allowedTools),
    ),
    serverName = serverName,
    lastMessagePreview = lastMessage?.take(160),
    messageCount = messageCount,
)

fun MessageEntity.toDomain() = ChatMessage(
    id = id, conversationId = conversationId,
    role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.SYSTEM),
    content = content, timestamp = timestamp,
    status = runCatching { MessageStatus.valueOf(status) }.getOrDefault(MessageStatus.COMPLETE),
    turnId = turnId, toolName = toolName, toolUseId = toolUseId, toolInput = toolInput, toolResult = toolResult, isError = isError,
)

fun ChatMessage.toEntity() = MessageEntity(
    id = id, conversationId = conversationId, role = role.name, content = content, timestamp = timestamp,
    status = status.name, turnId = turnId, toolName = toolName, toolUseId = toolUseId, toolInput = toolInput,
    toolResult = toolResult, isError = isError,
)
