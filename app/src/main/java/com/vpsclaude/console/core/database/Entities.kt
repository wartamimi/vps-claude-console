package com.vpsclaude.console.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Server profile. Holds no secrets; those are in the SecretVault under `server-<id>`. */
@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val authMethod: String,
    val defaultDirectory: String?,
    val claudePath: String?,
    val createdAt: Long,
    val lastConnectedAt: Long?,
)

@Entity(tableName = "known_hosts", primaryKeys = ["host", "port"])
data class KnownHostEntity(
    val host: String,
    val port: Int,
    val keyType: String,
    val fingerprint: String,
    val publicKeyBase64: String,
    val addedAt: Long,
)

@Entity(
    tableName = "conversations",
    foreignKeys = [ForeignKey(entity = ServerEntity::class, parentColumns = ["id"], childColumns = ["serverId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("serverId"), Index(value = ["serverId", "tmuxSession"])],
)
data class ConversationEntity(
    @PrimaryKey val id: String,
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
    val model: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "DEFAULT") val permissionMode: String = "DEFAULT",
    /** Newline-separated tool rules. */
    @androidx.room.ColumnInfo(defaultValue = "") val allowedTools: String = "",
)

@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(entity = ConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("conversationId"), Index("timestamp")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val timestamp: Long,
    val status: String,
    val turnId: String?,
    val toolName: String?,
    val toolUseId: String?,
    val toolInput: String?,
    val toolResult: String?,
    val isError: Boolean,
)

@Entity(tableName = "recent_directories", primaryKeys = ["serverId", "path"])
data class RecentDirectoryEntity(
    val serverId: Long,
    val path: String,
    val usedAt: Long,
)
