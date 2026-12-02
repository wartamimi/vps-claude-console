package com.vpsclaude.console.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY CASE WHEN lastConnectedAt IS NULL THEN 1 ELSE 0 END, lastConnectedAt DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun get(id: Long): ServerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(server: ServerEntity): Long

    @androidx.room.Update
    suspend fun update(server: ServerEntity)

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE servers SET lastConnectedAt = :at WHERE id = :id")
    suspend fun markConnected(id: Long, at: Long)

    @Query("SELECT id FROM servers")
    suspend fun allIds(): List<Long>
}

@Dao
interface KnownHostDao {
    @Query("SELECT * FROM known_hosts ORDER BY host, port")
    fun observeAll(): Flow<List<KnownHostEntity>>

    @Query("SELECT * FROM known_hosts WHERE host = :host AND port = :port")
    suspend fun find(host: String, port: Int): KnownHostEntity?

    @Upsert
    suspend fun upsert(entity: KnownHostEntity)

    @Query("DELETE FROM known_hosts WHERE host = :host AND port = :port")
    suspend fun delete(host: String, port: Int)
}

data class ConversationRow(
    val id: String,
    val serverId: Long,
    val title: String,
    val projectPath: String,
    val tmuxSession: String,
    val claudeSessionId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val activeTurnId: String?,
    val activeTurnOffset: Long,
    val mode: String,
    val model: String?,
    val permissionMode: String,
    val allowedTools: String,
    val serverName: String,
    val lastMessage: String?,
    val messageCount: Int,
)

@Dao
interface ConversationDao {
    @Query(
        """
        SELECT c.*, s.name AS serverName,
          (SELECT m.content FROM messages m WHERE m.conversationId = c.id AND m.role IN ('USER','ASSISTANT') ORDER BY m.timestamp DESC LIMIT 1) AS lastMessage,
          (SELECT COUNT(*) FROM messages m2 WHERE m2.conversationId = c.id) AS messageCount
        FROM conversations c JOIN servers s ON s.id = c.serverId
        WHERE (:query = '' OR c.title LIKE '%' || :query || '%' OR c.projectPath LIKE '%' || :query || '%'
               OR EXISTS (SELECT 1 FROM messages m3 WHERE m3.conversationId = c.id AND m3.content LIKE '%' || :query || '%'))
        ORDER BY c.updatedAt DESC
        """,
    )
    fun observeSummaries(query: String): Flow<List<ConversationRow>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observe(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE serverId = :serverId AND tmuxSession = :session ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findBySession(serverId: Long, session: String): ConversationEntity?

    @Query("SELECT COUNT(*) FROM conversations WHERE serverId = :serverId")
    suspend fun countForServer(serverId: Long): Int

    @Query("SELECT * FROM conversations WHERE activeTurnId IS NOT NULL")
    suspend fun withActiveTurn(): List<ConversationEntity>

    @Upsert
    suspend fun upsert(entity: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, rowid ASC")
    fun observe(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: String): MessageEntity?

    @Upsert
    suspend fun upsert(entity: MessageEntity)

    @Upsert
    suspend fun upsertAll(entities: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface RecentDirectoryDao {
    @Query("SELECT path FROM recent_directories WHERE serverId = :serverId ORDER BY usedAt DESC LIMIT 8")
    fun observe(serverId: Long): Flow<List<String>>

    @Upsert
    suspend fun upsert(entity: RecentDirectoryEntity)
}
