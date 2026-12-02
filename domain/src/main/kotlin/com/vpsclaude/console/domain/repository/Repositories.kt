package com.vpsclaude.console.domain.repository

import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.ConversationSummary
import com.vpsclaude.console.domain.model.KnownHost
import com.vpsclaude.console.domain.model.ServerCredentials
import com.vpsclaude.console.domain.model.ServerProfile
import kotlinx.coroutines.flow.Flow

interface ServerRepository {
    fun observeServers(): Flow<List<ServerProfile>>
    suspend fun getServer(id: Long): ServerProfile?

    /** Saves the profile. When [credentials] is null the stored secret is left unchanged. */
    suspend fun saveServer(profile: ServerProfile, credentials: ServerCredentials?): Long
    suspend fun deleteServer(id: Long)
    suspend fun markConnected(id: Long, at: Long)
    suspend fun loadCredentials(id: Long): ServerCredentials?
    suspend fun hasCredentials(id: Long): Boolean
    suspend fun clearAllCredentials()
}

/** Trusted SSH host keys. Not secret, but integrity-relevant. */
interface KnownHostRepository {
    fun observeAll(): Flow<List<KnownHost>>
    suspend fun find(host: String, port: Int): KnownHost?
    suspend fun trust(host: KnownHost)
    suspend fun remove(host: String, port: Int)
}

interface ConversationRepository {
    fun observeConversations(query: String = ""): Flow<List<ConversationSummary>>
    fun observeConversation(id: String): Flow<Conversation?>
    fun observeMessages(conversationId: String): Flow<List<ChatMessage>>
    suspend fun getConversation(id: String): Conversation?
    suspend fun findByTmuxSession(serverId: Long, tmuxSession: String): Conversation?
    suspend fun upsertConversation(conversation: Conversation)
    suspend fun rename(id: String, title: String)
    suspend fun delete(id: String)
    suspend fun upsertMessage(message: ChatMessage)
    suspend fun upsertMessages(messages: List<ChatMessage>)
    suspend fun deleteMessage(id: String)
    suspend fun clearAll()
}

interface RecentDirectoryRepository {
    fun observeRecent(serverId: Long): Flow<List<String>>
    suspend fun remember(serverId: Long, path: String)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}
