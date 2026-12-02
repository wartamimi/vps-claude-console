package com.vpsclaude.console.remote.claude

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayOutputStream

/**
 * Incremental parser for newline-delimited stream-json.
 *
 * Feed it raw bytes in any chunking: lines are split on `\n` at the byte level before UTF-8
 * decoding, so multi-byte characters split across chunks stay intact. A trailing partial line is
 * held until more bytes arrive or [finish] is called. Nothing here throws on bad input: malformed
 * lines become [ClaudeEvent.Malformed] and unknown types become [ClaudeEvent.Unknown].
 */
class StreamJsonParser(private val maxLineBytes: Int = 16 * 1024 * 1024) {
    private val pending = ByteArrayOutputStream()
    private var discardingOversizedLine = false

    fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): List<ClaudeEvent> {
        val events = ArrayList<ClaudeEvent>()
        var start = offset
        val end = offset + length
        for (i in offset until end) {
            if (bytes[i] == '\n'.code.toByte()) {
                appendPending(bytes, start, i - start, events)
                flushLine(events)
                start = i + 1
            }
        }
        if (start < end) appendPending(bytes, start, end - start, events)
        return events
    }

    fun feed(text: String): List<ClaudeEvent> = feed(text.toByteArray(Charsets.UTF_8))

    /** Flushes any final line without a newline and appends [ClaudeEvent.EndOfStream]. */
    fun finish(): List<ClaudeEvent> {
        val events = ArrayList<ClaudeEvent>()
        flushLine(events)
        discardingOversizedLine = false
        events += ClaudeEvent.EndOfStream
        return events
    }

    private fun appendPending(bytes: ByteArray, off: Int, len: Int, events: MutableList<ClaudeEvent>) {
        if (discardingOversizedLine || len == 0) return
        if (pending.size() + len > maxLineBytes) {
            events += ClaudeEvent.Malformed(line = "", reason = "Line longer than $maxLineBytes bytes was skipped")
            pending.reset()
            discardingOversizedLine = true
            return
        }
        pending.write(bytes, off, len)
    }

    private fun flushLine(events: MutableList<ClaudeEvent>) {
        if (discardingOversizedLine) {
            discardingOversizedLine = false
            pending.reset()
            return
        }
        if (pending.size() == 0) return
        val line = pending.toString(Charsets.UTF_8).trimEnd('\r')
        pending.reset()
        if (line.isBlank()) return
        events += parseLine(line)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = false }

        /** Parses one complete line. Never throws. */
        fun parseLine(line: String): ClaudeEvent {
            val element = try {
                json.parseToJsonElement(line)
            } catch (e: Exception) {
                return ClaudeEvent.Malformed(line.take(2_000), e.message?.take(200) ?: "Invalid JSON")
            }
            val obj = element as? JsonObject
                ?: return ClaudeEvent.Malformed(line.take(2_000), "Expected a JSON object")
            return try {
                decode(obj, line)
            } catch (e: Exception) {
                ClaudeEvent.Malformed(line.take(2_000), "Unexpected shape: ${e.message?.take(200)}")
            }
        }

        private fun decode(obj: JsonObject, raw: String): ClaudeEvent = when (val type = obj.str("type")) {
            "system" -> if (obj.str("subtype") == "init") {
                ClaudeEvent.SystemInit(
                    sessionId = obj.str("session_id"),
                    model = obj.str("model"),
                    cwd = obj.str("cwd"),
                    tools = (obj["tools"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() } ?: emptyList(),
                    permissionMode = obj.str("permissionMode") ?: obj.str("permission_mode"),
                )
            } else {
                ClaudeEvent.SystemNotice(obj.str("subtype"), raw)
            }

            "assistant" -> {
                val message = obj.obj("message")
                ClaudeEvent.AssistantMessage(
                    messageId = message?.str("id"),
                    blocks = (message?.get("content") as? JsonArray)?.map(::decodeBlock) ?: emptyList(),
                )
            }

            "user" -> {
                val content = obj.obj("message")?.get("content")
                val results = (content as? JsonArray)?.mapNotNull { el ->
                    val block = el as? JsonObject ?: return@mapNotNull null
                    if (block.str("type") != "tool_result") return@mapNotNull null
                    ToolResult(
                        toolUseId = block.str("tool_use_id") ?: "",
                        content = flattenToolContent(block["content"]),
                        isError = block.bool("is_error") ?: false,
                    )
                } ?: emptyList()
                if (results.isEmpty()) ClaudeEvent.Unknown("user", raw) else ClaudeEvent.ToolResults(results)
            }

            "stream_event" -> decodeStreamEvent(obj.obj("event"), raw)

            "result" -> ClaudeEvent.Result(
                subtype = obj.str("subtype"),
                isError = obj.bool("is_error") ?: (obj.str("subtype")?.startsWith("error") == true),
                resultText = obj.str("result"),
                sessionId = obj.str("session_id"),
                durationMs = (obj["duration_ms"] as? JsonPrimitive)?.longOrNull,
                totalCostUsd = ((obj["total_cost_usd"] ?: obj["cost_usd"]) as? JsonPrimitive)?.doubleOrNull,
                numTurns = (obj["num_turns"] as? JsonPrimitive)?.intOrNull,
                permissionDenials = (obj["permission_denials"] as? JsonArray)?.mapNotNull { el ->
                    val d = el as? JsonObject ?: return@mapNotNull null
                    PermissionDenial(
                        toolName = d.str("tool_name") ?: "unknown",
                        toolUseId = d.str("tool_use_id"),
                        inputJson = d["tool_input"]?.toString() ?: "{}",
                    )
                } ?: emptyList(),
                inputTokens = obj.obj("usage")?.let { u ->
                    listOf("input_tokens", "cache_read_input_tokens", "cache_creation_input_tokens")
                        .mapNotNull { (u[it] as? JsonPrimitive)?.longOrNull }.takeIf { it.isNotEmpty() }?.sum()
                },
                outputTokens = (obj.obj("usage")?.get("output_tokens") as? JsonPrimitive)?.longOrNull,
            )

            "error" -> ClaudeEvent.Error(
                message = obj.obj("error")?.str("message") ?: obj.str("message") ?: obj.str("error") ?: "Unknown error",
                raw = raw,
            )

            else -> ClaudeEvent.Unknown(type, raw)
        }

        private fun decodeStreamEvent(event: JsonObject?, raw: String): ClaudeEvent {
            if (event == null) return ClaudeEvent.Unknown("stream_event", raw)
            return when (event.str("type")) {
                "message_start" -> ClaudeEvent.MessageStart(event.obj("message")?.str("id"))
                "content_block_delta" -> {
                    val delta = event.obj("delta")
                    if (delta?.str("type") == "text_delta") {
                        ClaudeEvent.TextDelta(delta.str("text") ?: "", (event["index"] as? JsonPrimitive)?.intOrNull ?: 0)
                    } else {
                        ClaudeEvent.Unknown("stream_event:${delta?.str("type")}", raw)
                    }
                }
                "error" -> ClaudeEvent.Error(event.obj("error")?.str("message") ?: "Stream error", raw)
                else -> ClaudeEvent.Unknown("stream_event:${event.str("type")}", raw)
            }
        }

        private fun decodeBlock(el: JsonElement): ContentBlock {
            val b = el as? JsonObject ?: return ContentBlock.Other(null)
            return when (b.str("type")) {
                "text" -> ContentBlock.Text(b.str("text") ?: "")
                "thinking" -> ContentBlock.Thinking(b.str("thinking") ?: "")
                "tool_use" -> ContentBlock.ToolUse(
                    id = b.str("id") ?: "",
                    name = b.str("name") ?: "tool",
                    inputJson = b["input"]?.toString() ?: "{}",
                )
                else -> ContentBlock.Other(b.str("type"))
            }
        }

        private fun flattenToolContent(el: JsonElement?): String = when (el) {
            null, JsonNull -> ""
            is JsonPrimitive -> el.contentOrNullSafe() ?: ""
            is JsonArray -> el.joinToString("\n") { item ->
                val o = item as? JsonObject
                when {
                    o == null -> flattenToolContent(item)
                    o.str("type") == "text" -> o.str("text") ?: ""
                    o.str("type") == "image" -> "[image]"
                    else -> o.toString()
                }
            }
            is JsonObject -> el.str("text") ?: el.toString()
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNullSafe()
        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
        private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
        private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is JsonNull) null else content
    }
}
