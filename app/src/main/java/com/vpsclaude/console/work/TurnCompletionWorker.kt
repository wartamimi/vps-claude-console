package com.vpsclaude.console.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vpsclaude.console.data.remote.ChatEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Checks, while the app is in the background, whether Claude turns that were running have finished;
 * if so it records their output and posts a notification. It does not stream: Android does not
 * guarantee background execution, so the live view only resumes when the app is opened again.
 */
@HiltWorker
class TurnCompletionWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val chatEngine: ChatEngine,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val stillRunning = runCatching { chatEngine.settleFinishedTurns() }.getOrElse { return Result.retry() }
        val round = inputData.getInt(KEY_ROUND, 0)
        if (stillRunning.isNotEmpty() && round < MAX_ROUNDS) schedule(applicationContext, round + 1)
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "turn-completion"
        private const val KEY_ROUND = "round"
        private const val MAX_ROUNDS = 24 // about two hours at 5-minute spacing

        fun schedule(context: Context, round: Int = 0) {
            val request = OneTimeWorkRequestBuilder<TurnCompletionWorker>()
                .setInitialDelay(if (round == 0) 1L else 5L, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(androidx.work.workDataOf(KEY_ROUND to round))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(UNIQUE)
    }
}
