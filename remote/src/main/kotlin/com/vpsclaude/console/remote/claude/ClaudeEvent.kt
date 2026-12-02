package com.vpsclaude.console.remote.claude

/** Typed events decoded from Claude Code's `--output-format stream-json` output. */
sealed interface ClaudeEvent {
    /** `{"type":"system","subtype":"init",...}`: first event of a run; carries Claude's session id. */
    data class SystemInit(
        val sessionId: String?,
        val model: String?,
        val cwd: String?,
        val tools: List<String>,
        val permissionMode: String?,
    ) : ClaudeEvent

    /** Other `system` events (hooks, compaction notices, ...). */
    data class SystemNotice(val subtype: String?, val raw: String) : ClaudeEvent

    /** Start of one assistant API message (partial-message streaming only). */
    data class MessageStart(val messageId: String?) : ClaudeEvent

    /** A text token chunk (partial-message streaming only). */
    data class TextDelta(val text: String, val index: Int) : ClaudeEvent

    /** A complete assistant message (or one block of it). Authoritative over earlier deltas. */
    data class AssistantMessage(val messageId: String?, val blocks: List<ContentBlock>) : ClaudeEvent

    /** Results of tool calls, sent back to Claude as a `user` message. */
    data class ToolResults(val results: List<ToolResult>) : ClaudeEvent

    /** Final event of a run. */
    data class Result(
        val subtype: String?,
        val isError: Boolean,
        val resultText: String?,
        val sessionId: String?,
        val durationMs: Long?,
        val totalCostUsd: Double?,
        val numTurns: Int?,
        val permissionDenials: List<PermissionDenial>,
        val inputTokens: Long? = null,
        val outputTokens: Long? = null,
    ) : ClaudeEvent

    /** An explicit error object in the stream. */
    data class Error(val message: String, val raw: String) : ClaudeEvent

    /** Valid JSON with a type this parser does not know. Kept, never fatal. */
    data class Unknown(val type: String?, val raw: String) : ClaudeEvent

    /** A line that is not valid JSON. Kept for the raw view, never fatal. */
    data class Malformed(val line: String, val reason: String) : ClaudeEvent

    /** The stream ended (process exited or the file is complete). */
    data object EndOfStream : ClaudeEvent
}

sealed interface ContentBlock {
    data class Text(val text: String) : ContentBlock
    data class Thinking(val text: String) : ContentBlock
    data class ToolUse(val id: String, val name: String, val inputJson: String) : ContentBlock
    data class Other(val type: String?) : ContentBlock
}

data class ToolResult(val toolUseId: String, val content: String, val isError: Boolean)

data class PermissionDenial(val toolName: String, val toolUseId: String?, val inputJson: String)
