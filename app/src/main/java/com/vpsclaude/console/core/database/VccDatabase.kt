package com.vpsclaude.console.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ServerEntity::class,
        KnownHostEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        RecentDirectoryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class VccDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun recentDirectoryDao(): RecentDirectoryDao
}
