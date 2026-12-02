package com.vpsclaude.console

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.vpsclaude.console.data.repository.ConversationRepositoryImpl
import com.vpsclaude.console.remote.ssh.CryptoProviders
import com.vpsclaude.console.work.TurnCompletionWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class VccApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var conversations: ConversationRepositoryImpl

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        com.vpsclaude.console.core.common.CrashLog.install(this)
        // Replace Android's trimmed "BC" provider with full BouncyCastle before any SSH work.
        appScope.launch { CryptoProviders.ensureInstalled() }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                // Going to the background with Claude still working: check back later for completion.
                appScope.launch {
                    if (conversations.conversationsWithActiveTurn().isNotEmpty()) {
                        TurnCompletionWorker.schedule(this@VccApplication)
                    }
                }
            }

            override fun onStart(owner: LifecycleOwner) {
                TurnCompletionWorker.cancel(this@VccApplication)
            }
        })
    }
}
