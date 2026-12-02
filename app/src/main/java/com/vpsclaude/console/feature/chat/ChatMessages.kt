package com.vpsclaude.console.feature.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.CodeBlock
import com.vpsclaude.console.core.ui.MarkdownText
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.PillStyle
import com.vpsclaude.console.core.ui.TypingDots
import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
fun ChatMessageItem(
    message: ChatMessage,
    showToolDetails: Boolean,
    onApprove: (ChatMessage) -> Unit,
    onReject: (ChatMessage) -> Unit,
    onRetry: (ChatMessage) -> Unit,
    onCopied: () -> Unit,
) {
    when (message.role) {
        MessageRole.USER -> UserBubble(message, onRetry, onCopied)
        MessageRole.ASSISTANT -> AssistantMessage(message, onCopied)
        MessageRole.TOOL -> ToolCard(message, showToolDetails)
        MessageRole.PERMISSION -> PermissionCard(message, onApprove, onReject)
        MessageRole.SYSTEM -> SystemNote(message)
        MessageRole.ERROR -> ErrorNote(message)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun copyOnLongPress(text: String, onCopied: () -> Unit): Modifier {
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    return Modifier.combinedClickable(
        onClick = {},
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            clipboard.setText(AnnotatedString(text))
            onCopied()
        },
        onLongClickLabel = stringResource(R.string.action_copy_message),
    )
}

@Composable
private fun UserBubble(message: ChatMessage, onRetry: (ChatMessage) -> Unit, onCopied: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter), horizontalAlignment = Alignment.End) {
        Box(
            Modifier.widthIn(max = 560.dp).clip(Shapes.bubble).background(Vcc.colors.inverseBackground)
                .then(copyOnLongPress(message.content, onCopied)).padding(horizontal = 14.dp, vertical = 10.dp),
        ) { Text(message.content, style = Vcc.type.body, color = Vcc.colors.inverseText) }
        when (message.status) {
            MessageStatus.PENDING -> Text(stringResource(R.string.chat_sending), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = 2.dp))
            MessageStatus.ERROR -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.chat_not_sent), style = Vcc.type.metadata, color = Vcc.colors.danger)
                TextButton(onClick = { onRetry(message) }) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_edit_and_retry))
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun AssistantMessage(message: ChatMessage, onCopied: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter).then(copyOnLongPress(message.content, onCopied))) {
        if (message.content.isNotEmpty()) MarkdownText(message.content)
        if (message.status == MessageStatus.STREAMING) TypingIndicator(Modifier.padding(top = Spacing.xxs))
        if (message.status == MessageStatus.CANCELLED) {
            Text(stringResource(R.string.chat_partial), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
fun TypingIndicator(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TypingDots()
        Spacer(Modifier.size(Spacing.xs))
        Text(stringResource(R.string.chat_claude_working), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
    }
}

@Composable
private fun ToolCard(message: ChatMessage, showDetailsByDefault: Boolean) {
    var expanded by rememberSaveable(message.id) { mutableStateOf(showDetailsByDefault) }
    val summary = remember(message.toolInput) { toolSummary(message.toolName, message.toolInput) }
    val running = message.status == MessageStatus.STREAMING || message.status == MessageStatus.PENDING
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter).clip(Shapes.small)
            .border(1.dp, if (message.isError) Vcc.colors.danger.copy(alpha = 0.5f) else Vcc.colors.border, Shapes.small)
            .background(Vcc.colors.surface)
            .clickable(role = Role.Button, onClickLabel = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand)) { expanded = !expanded }
            .animateContentSize()
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Build, null, Modifier.size(16.dp), tint = if (message.isError) Vcc.colors.danger else Vcc.colors.accent)
            Spacer(Modifier.size(Spacing.xs))
            Text(message.toolName ?: stringResource(R.string.chat_tool), style = Vcc.type.label, color = Vcc.colors.textPrimary)
            Spacer(Modifier.size(Spacing.xs))
            Text(summary, style = Vcc.type.code.copy(fontSize = Vcc.type.metadata.fontSize), color = Vcc.colors.textMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (running) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Vcc.colors.accent)
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = Vcc.colors.textMuted)
        }
        if (expanded) {
            message.toolInput?.let { CodeBlock(prettyJson(it), "json", Modifier.padding(top = Spacing.xs), collapsedLines = 30) }
            message.toolResult?.let {
                Text(stringResource(R.string.chat_tool_result), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = Spacing.xs))
                CodeBlock(it, null, Modifier.padding(top = 2.dp), collapsedLines = 30)
            }
        }
    }
}

@Composable
private fun PermissionCard(message: ChatMessage, onApprove: (ChatMessage) -> Unit, onReject: (ChatMessage) -> Unit) {
    val pending = message.status == MessageStatus.PENDING
    val tool = message.toolName ?: stringResource(R.string.chat_tool)
    val detail = remember(message.toolInput) { toolSummary(message.toolName, message.toolInput) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter).clip(Shapes.card)
            .border(1.dp, if (pending) Vcc.colors.warning else Vcc.colors.border, Shapes.card)
            .background(Vcc.colors.surfaceRaised).padding(Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Shield, null, Modifier.size(20.dp), tint = if (pending) Vcc.colors.warning else Vcc.colors.textMuted)
            Spacer(Modifier.size(Spacing.xs))
            Text(stringResource(R.string.permission_title, tool), style = Vcc.type.cardTitle)
        }
        if (detail.isNotEmpty()) {
            CodeBlock(detail, if (message.toolName == "Bash") "bash" else null, Modifier.padding(top = Spacing.xs), collapsedLines = 20)
        }
        when (message.status) {
            MessageStatus.PENDING -> {
                Text(stringResource(R.string.permission_body), style = Vcc.type.metadata, color = Vcc.colors.textSecondary, modifier = Modifier.padding(top = Spacing.xs))
                Row(Modifier.padding(top = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    PillButton(stringResource(R.string.action_reject), { onReject(message) }, Modifier.weight(1f), style = PillStyle.Secondary)
                    PillButton(stringResource(R.string.action_approve), { onApprove(message) }, Modifier.weight(1f))
                }
            }
            MessageStatus.COMPLETE -> Text(stringResource(R.string.permission_approved), style = Vcc.type.metadata, color = Vcc.colors.success, modifier = Modifier.padding(top = Spacing.xs))
            else -> Text(stringResource(R.string.permission_rejected), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = Spacing.xs))
        }
    }
}

@Composable
private fun SystemNote(message: ChatMessage) {
    val res = ChatViewModel.systemText(message.content)
    Text(
        if (res != null) stringResource(res) else message.content,
        style = Vcc.type.metadata, color = Vcc.colors.textMuted, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
    )
}

@Composable
private fun ErrorNote(message: ChatMessage) {
    val res = ChatViewModel.systemText(message.content)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter).clip(Shapes.small)
            .background(Vcc.colors.danger.copy(alpha = 0.10f)).padding(Spacing.sm),
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = Vcc.colors.danger)
        Spacer(Modifier.size(Spacing.xs))
        Column {
            Text(if (res != null) stringResource(res) else message.content, style = Vcc.type.code.copy(fontSize = Vcc.type.metadata.fontSize),
                color = Vcc.colors.textPrimary, maxLines = 12, overflow = TextOverflow.Ellipsis)
            if (needsLogin(message.content)) {
                Spacer(Modifier.size(Spacing.xxs))
                Text(stringResource(R.string.chat_login_hint), style = Vcc.type.metadata, color = Vcc.colors.textSecondary)
            }
        }
    }
}

/** Claude Code reports a missing sign-in this way; slash commands like /login do not work in -p mode. */
internal fun needsLogin(text: String): Boolean =
    text.contains("Not logged in", ignoreCase = true) || text.contains("/login") || text.contains("Invalid API key", ignoreCase = true)

private val lenient = Json { ignoreUnknownKeys = true; prettyPrint = true }

/** A one-line summary of what a tool call does, e.g. the Bash command or the file path. */
fun toolSummary(tool: String?, inputJson: String?): String {
    val obj = inputJson?.let { runCatching { lenient.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return ""
    fun str(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull
    return when (tool) {
        "Bash" -> str("command")
        "Read", "Write", "Edit", "MultiEdit", "NotebookEdit" -> str("file_path") ?: str("notebook_path")
        "Glob", "Grep" -> str("pattern")
        "WebFetch" -> str("url")
        "WebSearch" -> str("query")
        "Task", "Agent" -> str("description")
        else -> null
    } ?: obj.entries.firstOrNull { it.value is JsonPrimitive }?.let { (it.value as JsonPrimitive).contentOrNull } ?: ""
}

private fun prettyJson(raw: String): String =
    runCatching { lenient.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), lenient.parseToJsonElement(raw)) }.getOrDefault(raw)
