package com.vpsclaude.console.data.repository

import com.vpsclaude.console.core.database.ConversationDao
import com.vpsclaude.console.core.database.KnownHostDao
import com.vpsclaude.console.core.database.MessageDao
import com.vpsclaude.console.core.database.RecentDirectoryDao
import com.vpsclaude.console.core.database.RecentDirectoryEntity
import com.vpsclaude.console.core.database.ServerDao
import com.vpsclaude.console.core.security.SecretVault
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.Conversation
import com.vpsclaude.console.domain.model.ConversationSummary
import com.vpsclaude.console.domain.model.KnownHost
import com.vpsclaude.console.domain.model.ServerCredentials
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.repository.ConversationRepository
import com.vpsclaude.console.domain.repository.KnownHostRepository
import com.vpsclaude.console.domain.repository.RecentDirectoryRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class StoredCredentials(val privateKey: String? = null, val passphrase: String? = null, val password: String? = null)

@Singleton
class ServerRepositoryImpl @Inject constructor(
    private val dao: ServerDao,
    private val vault: SecretVault,
) : ServerRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override fun observeServers(): Flow<List<ServerProfile>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getServer(id: Long): ServerProfile? = dao.get(id)?.toDomain()

    override suspend fun saveServer(profile: ServerProfile, credentials: ServerCredentials?): Long {
        val now = System.currentTimeMillis()
        val id = if (profile.id == 0L) {
            dao.insert(profile.copy(createdAt = now).toEntity())
        } else {
            dao.update(profile.toEntity())
            profile.id
        }
        if (credentials != null) {
            val stored = StoredCredentials(
                privateKey = credentials.privateKey?.takeIf { it.isNotBlank() },
                passphrase = credentials.passphrase?.takeIf { it.isNotEmpty() },
                password = credentials.password?.takeIf { it.isNotEmpty() },
            )
            vault.put(alias(id), json.encodeToString(StoredCredentials.serializer(), stored).toByteArray(Charsets.UTF_8))
        }
        return id
    }

    override suspend fun deleteServer(id: Long) {
        vault.delete(alias(id))
        dao.delete(id)
    }

    override suspend fun markConnected(id: Long, at: Long) = dao.markConnected(id, at)

    override suspend fun loadCredentials(id: Long): ServerCredentials? {
        val bytes = vault.get(alias(id)) ?: return null
        return try {
            val s = json.decodeFromString(StoredCredentials.serializer(), bytes.toString(Charsets.UTF_8))
            ServerCredentials(s.privateKey, s.passphrase, s.password)
        } finally {
            bytes.fill(0)
        }
    }

    override suspend fun hasCredentials(id: Long): Boolean = vault.contains(alias(id))

    override suspend fun clearAllCredentials() {
        vault.deleteAll()
    }

    private fun alias(id: Long) = "server-$id"
}

@Singleton
class KnownHostRepositoryImpl @Inject constructor(private val dao: KnownHostDao) : KnownHostRepository {
    override fun observeAll(): Flow<List<KnownHost>> = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun find(host: String, port: Int): KnownHost? = dao.find(host.lowercase(), port)?.toDomain()
    override suspend fun trust(host: KnownHost) = dao.upsert(host.copy(host = host.host.lowercase()).toEntity())
    override suspend fun remove(host: String, port: Int) = dao.delete(host.lowercase(), port)
}

@Singleton
class ConversationRepositoryImpl @Inject constructor(
    private val conversations: ConversationDao,
    private val messages: MessageDao,
) : ConversationRepository {
    override fun observeConversations(query: String): Flow<List<ConversationSummary>> =
        conversations.observeSummaries(query.trim()).map { rows -> rows.map { it.toSummary() } }

    override fun observeConversation(id: String): Flow<Conversation?> = conversations.observe(id).map { it?.toDomain() }
    override fun observeMessages(conversationId: String): Flow<List<ChatMessage>> =
        messages.observe(conversationId).map { l -> l.map { it.toDomain() } }

    override suspend fun getConversation(id: String): Conversation? = conversations.get(id)?.toDomain()
    override suspend fun findByTmuxSession(serverId: Long, tmuxSession: String): Conversation? =
        conversations.findBySession(serverId, tmuxSession)?.toDomain()

    override suspend fun upsertConversation(conversation: Conversation) = conversations.upsert(conversation.toEntity())
    override suspend fun rename(id: String, title: String) = conversations.rename(id, title.trim().take(120), System.currentTimeMillis())
    override suspend fun delete(id: String) = conversations.delete(id)
    override suspend fun upsertMessage(message: ChatMessage) = messages.upsert(message.toEntity())
    override suspend fun upsertMessages(messages: List<ChatMessage>) = this.messages.upsertAll(messages.map { it.toEntity() })
    override suspend fun deleteMessage(id: String) = messages.delete(id)
    override suspend fun clearAll() = conversations.deleteAll()

    suspend fun getMessage(id: String): ChatMessage? = messages.get(id)?.toDomain()
    suspend fun countForServer(serverId: Long): Int = conversations.countForServer(serverId)
    suspend fun conversationsWithActiveTurn(): List<Conversation> = conversations.withActiveTurn().map { it.toDomain() }
}

@Singleton
class RecentDirectoryRepositoryImpl @Inject constructor(private val dao: RecentDirectoryDao) : RecentDirectoryRepository {
    override fun observeRecent(serverId: Long): Flow<List<String>> = dao.observe(serverId)
    override suspend fun remember(serverId: Long, path: String) =
        dao.upsert(RecentDirectoryEntity(serverId, path, System.currentTimeMillis()))
}
