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
    version = 2,
    exportSchema = true,
)
/** v2: per-chat model, permission mode and tools allowed for the chat. */
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE conversations ADD COLUMN model TEXT")
        db.execSQL("ALTER TABLE conversations ADD COLUMN permissionMode TEXT NOT NULL DEFAULT 'DEFAULT'")
        db.execSQL("ALTER TABLE conversations ADD COLUMN allowedTools TEXT NOT NULL DEFAULT ''")
    }
}

abstract class VccDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun recentDirectoryDao(): RecentDirectoryDao
}
