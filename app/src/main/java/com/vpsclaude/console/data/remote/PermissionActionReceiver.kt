package com.vpsclaude.console.data.remote

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.vpsclaude.console.domain.repository.ClaudeChatRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Handles the Allow once / Reject buttons on a "Claude needs permission" notification. Each button
 * acts on exactly one permission request, and only when the user taps it. Not exported: only this
 * app's own PendingIntents reach it.
 */
@AndroidEntryPoint
class PermissionActionReceiver : BroadcastReceiver() {
    @Inject lateinit var chat: ClaudeChatRepository

    override fun onReceive(context: Context, intent: Intent) {
        val messageId = intent.getStringExtra(EXTRA_MESSAGE) ?: return
        val conversationId = intent.getStringExtra(EXTRA_CONVERSATION) ?: return
        val approve = intent.action == ACTION_APPROVE
        val pending = goAsync()
        scope.launch {
            try {
                if (approve) chat.approve(messageId) else chat.reject(messageId)
            } catch (_: Throwable) {
                // The chat shows the request again when opened; nothing is approved on failure.
            } finally {
                runCatching { NotificationManagerCompat.from(context).cancel(conversationId.hashCode()) }
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_APPROVE = "com.vpsclaude.console.action.APPROVE_PERMISSION"
        private const val ACTION_REJECT = "com.vpsclaude.console.action.REJECT_PERMISSION"
        private const val EXTRA_MESSAGE = "message_id"
        private const val EXTRA_CONVERSATION = "conversation_id"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun intent(context: Context, messageId: String, conversationId: String, approve: Boolean): PendingIntent {
            val i = Intent(context, PermissionActionReceiver::class.java)
                .setAction(if (approve) ACTION_APPROVE else ACTION_REJECT)
                .putExtra(EXTRA_MESSAGE, messageId)
                .putExtra(EXTRA_CONVERSATION, conversationId)
            return PendingIntent.getBroadcast(
                context, (messageId + approve).hashCode(), i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
