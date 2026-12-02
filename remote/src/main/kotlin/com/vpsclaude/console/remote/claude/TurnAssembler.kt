package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus

/**
 * Folds the events of one Claude turn into chat messages.
 *
 * Message ids are derived from the turn id and Claude's own ids, so replaying the same stream
 * (for example after a reconnect re-reads the log) produces the same messages instead of duplicates.
 * Streaming text deltas are shown as they arrive and then replaced by the authoritative text of the
 * complete assistant message.
 */
class TurnAssembler(
    private val conversationId: String,
    val turnId: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val messages = LinkedHashMap<String, ChatMessage>()
    private val authoritativeText = HashMap<String, MutableList<String>>()
    private var currentStreamKey: String? = null
    private var anonymousCounter = 0

    var claudeSessionId: String? = null
        private set
    var result: ClaudeEvent.Result? = null
        private set
    var malformedLines: Int = 0
        private set
    var ended: Boolean = false
        private set

    val permissionDenials: List<PermissionDenial> get() = result?.permissionDenials ?: emptyList()

    fun messages(): List<ChatMessage> = messages.values.toList()

    /** Applies one event. Returns the messages that changed (empty if none). */
    fun apply(event: ClaudeEvent): List<ChatMessage> {
        val changed = ArrayList<ChatMessage>()
        fun put(key: String, msg: ChatMessage) {
            messages[key] = msg
            changed += msg
        }
        when (event) {
            is ClaudeEvent.SystemInit -> claudeSessionId = event.sessionId ?: claudeSessionId

            is ClaudeEvent.MessageStart -> {
                currentStreamKey = "text:" + (event.messageId ?: "anon-${anonymousCounter++}")
            }

            is ClaudeEvent.TextDelta -> {
                val key = currentStreamKey ?: ("text:anon-${anonymousCounter++}").also { currentStreamKey = it }
                if (authoritativeText.containsKey(key)) return changed // full text already known
                val existing = messages[key]
                put(key, (existing ?: newMessage(key, MessageRole.ASSISTANT, "", MessageStatus.STREAMING))
                    .copy(content = (existing?.content ?: "") + event.text, status = MessageStatus.STREAMING))
            }

            is ClaudeEvent.AssistantMessage -> {
                val textKey = "text:" + (event.messageId ?: currentStreamKey?.removePrefix("text:") ?: "anon-${anonymousCounter++}")
                for (block in event.blocks) when (block) {
                    is ContentBlock.Text -> {
                        if (block.text.isBlank()) continue
                        val parts = authoritativeText.getOrPut(textKey) { mutableListOf() }
                        parts += block.text
                        val base = messages[textKey] ?: newMessage(textKey, MessageRole.ASSISTANT, "", MessageStatus.COMPLETE)
                        put(textKey, base.copy(content = parts.joinToString("\n\n"), status = MessageStatus.COMPLETE))
                    }
                    is ContentBlock.ToolUse -> {
                        val key = "tool:${block.id}"
                        val existing = messages[key]
                        put(key, (existing ?: newMessage(key, MessageRole.TOOL, block.name, MessageStatus.STREAMING)).copy(
                            toolName = block.name,
                            toolUseId = block.id,
                            toolInput = block.inputJson,
                        ))
                    }
                    is ContentBlock.Thinking, is ContentBlock.Other -> Unit
                }
                // A streamed bubble that ended without any text block (tool-only message) is dropped.
                val streamed = messages[textKey]
                if (streamed != null && streamed.status == MessageStatus.STREAMING && !authoritativeText.containsKey(textKey) &&
                    event.blocks.none { it is ContentBlock.Text } && streamed.content.isBlank()
                ) messages.remove(textKey)
                if (currentStreamKey == textKey) currentStreamKey = null
            }

            is ClaudeEvent.ToolResults -> for (r in event.results) {
                val key = "tool:${r.toolUseId}"
                val base = messages[key] ?: newMessage(key, MessageRole.TOOL, "tool", MessageStatus.COMPLETE).copy(toolUseId = r.toolUseId)
                put(key, base.copy(
                    toolResult = r.content.take(MAX_TOOL_RESULT_CHARS),
                    isError = r.isError,
                    status = if (r.isError) MessageStatus.ERROR else MessageStatus.COMPLETE,
                ))
            }

            is ClaudeEvent.Result -> {
                result = event
                claudeSessionId = event.sessionId ?: claudeSessionId
                finalizeStreaming(changed)
                for ((i, d) in event.permissionDenials.withIndex()) {
                    val key = "perm:${d.toolUseId ?: i}"
                    if (messages.containsKey(key)) continue
                    put(key, newMessage(key, MessageRole.PERMISSION, describeDenial(d), MessageStatus.PENDING).copy(
                        toolName = d.toolName,
                        toolUseId = d.toolUseId,
                        toolInput = d.inputJson,
                    ))
                    // The denied tool call itself is shown as rejected, not as still running.
                    d.toolUseId?.let { id ->
                        messages["tool:$id"]?.let { put("tool:$id", it.copy(status = MessageStatus.CANCELLED)) }
                    }
                }
                // Small footer with what the turn cost; the chat shows it as text, not as a bubble.
                if (event.durationMs != null || event.totalCostUsd != null || event.outputTokens != null) {
                    put("stats", newMessage("stats", MessageRole.SYSTEM, statsMarker(event), MessageStatus.COMPLETE))
                }
                val hasAssistantText = messages.values.any { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
                val errorText = event.resultText?.trim().orEmpty()
                val sameAsReply = if (event.isError && errorText.isNotEmpty()) {
                    messages.entries.lastOrNull { it.value.role == MessageRole.ASSISTANT && it.value.content.trim() == errorText }
                } else null
                if (sameAsReply != null) {
                    // Claude printed the error as its reply too (e.g. "Not logged in"); show it once, as an error.
                    put(sameAsReply.key, sameAsReply.value.copy(role = MessageRole.ERROR, status = MessageStatus.ERROR))
                } else if (event.isError) {
                    put("result-error", newMessage("result-error", MessageRole.ERROR,
                        event.resultText?.takeIf { it.isNotBlank() } ?: "Claude Code stopped: ${event.subtype ?: "error"}",
                        MessageStatus.ERROR))
                } else if (!hasAssistantText && !event.resultText.isNullOrBlank()) {
                    put("result-text", newMessage("result-text", MessageRole.ASSISTANT, event.resultText, MessageStatus.COMPLETE))
                }
            }

            is ClaudeEvent.Error -> {
                val key = "error:${messages.size}"
                put(key, newMessage(key, MessageRole.ERROR, event.message, MessageStatus.ERROR))
            }

            is ClaudeEvent.Malformed -> malformedLines++
            is ClaudeEvent.SystemNotice, is ClaudeEvent.Unknown -> Unit
            ClaudeEvent.EndOfStream -> {
                ended = true
                finalizeStreaming(changed)
            }
        }
        return changed
    }

    /** Marks the turn as interrupted (cancelled, crashed or killed) and closes open items. */
    fun markInterrupted(reason: String, cancelled: Boolean): List<ChatMessage> {
        val changed = ArrayList<ChatMessage>()
        for ((k, m) in messages.entries.toList()) {
            if (m.status == MessageStatus.STREAMING || m.status == MessageStatus.PENDING && m.role != MessageRole.PERMISSION) {
                val updated = m.copy(status = MessageStatus.CANCELLED)
                messages[k] = updated
                changed += updated
            }
        }
        val key = "interrupted"
        val msg = newMessage(key, if (cancelled) MessageRole.SYSTEM else MessageRole.ERROR, reason,
            if (cancelled) MessageStatus.CANCELLED else MessageStatus.ERROR)
        messages[key] = msg
        changed += msg
        return changed
    }

    private fun finalizeStreaming(changed: MutableList<ChatMessage>) {
        for ((k, m) in messages.entries.toList()) {
            if (m.status == MessageStatus.STREAMING) {
                val updated = m.copy(status = MessageStatus.COMPLETE)
                messages[k] = updated
                changed += updated
            }
        }
    }

    private fun newMessage(key: String, role: MessageRole, content: String, status: MessageStatus) = ChatMessage(
        id = "$turnId:$key",
        conversationId = conversationId,
        role = role,
        content = content,
        timestamp = clock(),
        status = status,
        turnId = turnId,
    )

    companion object {
        const val MAX_TOOL_RESULT_CHARS = 64_000

        const val STATS_PREFIX = "@stats "

        /** `@stats duration_ms=1200 cost_usd=0.0123 turns=3 input=100 output=50`; missing values are left out. */
        fun statsMarker(r: ClaudeEvent.Result): String = STATS_PREFIX + listOfNotNull(
            r.durationMs?.let { "duration_ms=$it" },
            r.totalCostUsd?.let { "cost_usd=$it" },
            r.numTurns?.let { "turns=$it" },
            r.inputTokens?.let { "input=$it" },
            r.outputTokens?.let { "output=$it" },
        ).joinToString(" ")

        fun parseStats(text: String): Map<String, String> =
            text.removePrefix(STATS_PREFIX).split(' ').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()

        fun describeDenial(d: PermissionDenial): String = "Claude wants to use ${d.toolName}"
    }
}
