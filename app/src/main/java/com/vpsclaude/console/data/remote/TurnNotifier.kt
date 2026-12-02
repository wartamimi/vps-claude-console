package com.vpsclaude.console.data.remote

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.vpsclaude.console.MainActivity
import com.vpsclaude.console.R
import com.vpsclaude.console.domain.model.Conversation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Posts a notification when a Claude turn finishes while the app is in the background. */
@Singleton
class TurnNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    /**
     * [permission] is the first pending permission request; it gets Allow once / Reject buttons that act
     * only when tapped. [summary] is the start of Claude's last reply.
     */
    suspend fun turnFinished(
        conversation: Conversation,
        failed: Boolean,
        needsApproval: Boolean,
        summary: String? = null,
        permission: com.vpsclaude.console.domain.model.ChatMessage? = null,
    ) {
        val foreground = withContext(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        if (foreground) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel()
        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_CONVERSATION_ID, conversation.id)
        val pending = PendingIntent.getActivity(
            context, conversation.id.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = context.getString(
            when {
                needsApproval -> R.string.notification_turn_needs_approval
                failed -> R.string.notification_turn_failed
                else -> R.string.notification_turn_done
            },
        )
        val detail = when {
            permission != null -> listOfNotNull(text, com.vpsclaude.console.feature.chat.toolSummary(permission.toolName, permission.toolInput)
                .takeIf { it.isNotBlank() }?.let { "${permission.toolName}: ${it.take(300)}" }).joinToString("\n")
            !summary.isNullOrBlank() -> summary.take(400)
            else -> text
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(conversation.title)
            .setContentText(if (permission != null) text else summary?.take(120) ?: text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setAutoCancel(true)
            .setContentIntent(pending)
            // Commands and replies stay hidden on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(if (permission != null) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
        if (permission != null) {
            builder.addAction(0, context.getString(R.string.action_reject), PermissionActionReceiver.intent(context, permission.id, conversation.id, approve = false))
            builder.addAction(0, context.getString(R.string.action_approve_once), PermissionActionReceiver.intent(context, permission.id, conversation.id, approve = true))
        }
        val notification = builder.build()
        runCatching { NotificationManagerCompat.from(context).notify(conversation.id.hashCode(), notification) }
    }

    private fun ensureChannel() {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.notification_channel_turns), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "claude_turns"
    }
}
