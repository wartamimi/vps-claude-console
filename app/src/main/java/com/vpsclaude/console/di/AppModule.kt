package com.vpsclaude.console.di

import android.content.Context
import androidx.room.Room
import com.vpsclaude.console.core.common.ApplicationScope
import com.vpsclaude.console.core.database.ConversationDao
import com.vpsclaude.console.core.database.KnownHostDao
import com.vpsclaude.console.core.database.MessageDao
import com.vpsclaude.console.core.database.RecentDirectoryDao
import com.vpsclaude.console.core.database.ServerDao
import com.vpsclaude.console.core.database.VccDatabase
import com.vpsclaude.console.data.local.SettingsRepositoryImpl
import com.vpsclaude.console.data.remote.ChatEngine
import com.vpsclaude.console.data.remote.ConnectionManager
import com.vpsclaude.console.data.repository.ConversationRepositoryImpl
import com.vpsclaude.console.data.repository.KnownHostRepositoryImpl
import com.vpsclaude.console.data.repository.RecentDirectoryRepositoryImpl
import com.vpsclaude.console.data.repository.ServerRepositoryImpl
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.ConversationRepository
import com.vpsclaude.console.domain.repository.KnownHostRepository
import com.vpsclaude.console.domain.repository.RecentDirectoryRepository
import com.vpsclaude.console.domain.repository.RemoteFileRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.domain.repository.SessionRepository
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.domain.repository.TerminalRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): VccDatabase =
        Room.databaseBuilder(context, VccDatabase::class.java, "vcc.db")
            .addMigrations(com.vpsclaude.console.core.database.MIGRATION_1_2)
            .build()

    @Provides fun serverDao(db: VccDatabase): ServerDao = db.serverDao()
    @Provides fun knownHostDao(db: VccDatabase): KnownHostDao = db.knownHostDao()
    @Provides fun conversationDao(db: VccDatabase): ConversationDao = db.conversationDao()
    @Provides fun messageDao(db: VccDatabase): MessageDao = db.messageDao()
    @Provides fun recentDirectoryDao(db: VccDatabase): RecentDirectoryDao = db.recentDirectoryDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun serverRepository(impl: ServerRepositoryImpl): ServerRepository
    @Binds abstract fun knownHostRepository(impl: KnownHostRepositoryImpl): KnownHostRepository
    @Binds abstract fun conversationRepository(impl: ConversationRepositoryImpl): ConversationRepository
    @Binds abstract fun recentDirectoryRepository(impl: RecentDirectoryRepositoryImpl): RecentDirectoryRepository
    @Binds abstract fun settingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
    @Binds abstract fun connectionRepository(impl: ConnectionManager): ConnectionRepository
    @Binds abstract fun sessionRepository(impl: ConnectionManager): SessionRepository
    @Binds abstract fun remoteFileRepository(impl: ConnectionManager): RemoteFileRepository
    @Binds abstract fun terminalRepository(impl: ConnectionManager): TerminalRepository
    @Binds abstract fun claudeChatRepository(impl: ChatEngine): ClaudeChatRepository
    @Binds abstract fun claudeSetupRepository(impl: com.vpsclaude.console.data.remote.ClaudeSetupService): com.vpsclaude.console.domain.repository.ClaudeSetupRepository
}
