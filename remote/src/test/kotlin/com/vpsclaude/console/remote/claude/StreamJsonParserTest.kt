package com.vpsclaude.console.remote.claude

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamJsonParserTest {
    private val init = """{"type":"system","subtype":"init","session_id":"abc-123","model":"claude-x","cwd":"/srv/app","tools":["Bash","Read"],"permissionMode":"default"}"""
    private val text = """{"type":"assistant","message":{"id":"msg_1","role":"assistant","content":[{"type":"text","text":"Hello there"}]},"session_id":"abc-123"}"""
    private val toolUse = """{"type":"assistant","message":{"id":"msg_2","content":[{"type":"tool_use","id":"toolu_1","name":"Bash","input":{"command":"ls -la"}}]}}"""
    private val toolResult = """{"type":"user","message":{"role":"user","content":[{"type":"tool_result","tool_use_id":"toolu_1","content":[{"type":"text","text":"total 0"}],"is_error":false}]}}"""
    private val result = """{"type":"result","subtype":"success","is_error":false,"duration_ms":1234,"num_turns":2,"result":"Done","session_id":"abc-123","total_cost_usd":0.0123,"permission_denials":[{"tool_name":"Bash","tool_use_id":"toolu_9","tool_input":{"command":"rm -rf build"}}]}"""

    @Test fun `valid text event`() {
        val events = StreamJsonParser().feed("$text\n")
        val msg = events.single() as ClaudeEvent.AssistantMessage
        assertEquals("msg_1", msg.messageId)
        assertEquals(listOf(ContentBlock.Text("Hello there")), msg.blocks)
    }

    @Test fun `system init carries the session id`() {
        val e = StreamJsonParser().feed("$init\n").single() as ClaudeEvent.SystemInit
        assertEquals("abc-123", e.sessionId)
        assertEquals(listOf("Bash", "Read"), e.tools)
        assertEquals("/srv/app", e.cwd)
    }

    @Test fun `multiple events in one chunk`() {
        val events = StreamJsonParser().feed("$init\n$text\n$result\n")
        assertEquals(3, events.size)
        assertTrue(events[0] is ClaudeEvent.SystemInit)
        assertTrue(events[1] is ClaudeEvent.AssistantMessage)
        assertTrue(events[2] is ClaudeEvent.Result)
    }

    @Test fun `partial event is held until its newline arrives`() {
        val p = StreamJsonParser()
        assertTrue(p.feed(text.substring(0, 20)).isEmpty())
        assertTrue(p.feed(text.substring(20, 60)).isEmpty())
        val events = p.feed(text.substring(60) + "\n")
        assertTrue(events.single() is ClaudeEvent.AssistantMessage)
    }

    @Test fun `byte-by-byte feeding keeps multibyte UTF-8 intact`() {
        val line = """{"type":"assistant","message":{"id":"m","content":[{"type":"text","text":"Halo dunia 👋 café — ✓"}]}}""" + "\n"
        val bytes = line.toByteArray(Charsets.UTF_8)
        val p = StreamJsonParser()
        val events = ArrayList<ClaudeEvent>()
        for (b in bytes) events += p.feed(byteArrayOf(b))
        val msg = events.single() as ClaudeEvent.AssistantMessage
        assertEquals(ContentBlock.Text("Halo dunia 👋 café — ✓"), msg.blocks.single())
    }

    @Test fun `malformed JSON does not crash and does not stop later events`() {
        val events = StreamJsonParser().feed("{not json\n[1,2]\n$text\n")
        assertTrue(events[0] is ClaudeEvent.Malformed)
        assertTrue(events[1] is ClaudeEvent.Malformed)
        assertTrue(events[2] is ClaudeEvent.AssistantMessage)
    }

    @Test fun `unknown event type is kept as Unknown`() {
        val e = StreamJsonParser().feed("""{"type":"telemetry_v9","foo":1}""" + "\n").single()
        assertTrue(e is ClaudeEvent.Unknown)
        assertEquals("telemetry_v9", (e as ClaudeEvent.Unknown).type)
    }

    @Test fun `tool use event`() {
        val msg = StreamJsonParser().feed("$toolUse\n").single() as ClaudeEvent.AssistantMessage
        val block = msg.blocks.single() as ContentBlock.ToolUse
        assertEquals("toolu_1", block.id)
        assertEquals("Bash", block.name)
        assertEquals("""{"command":"ls -la"}""", block.inputJson)
    }

    @Test fun `tool result event flattens text content`() {
        val e = StreamJsonParser().feed("$toolResult\n").single() as ClaudeEvent.ToolResults
        assertEquals(ToolResult("toolu_1", "total 0", false), e.results.single())
    }

    @Test fun `result event with permission denials`() {
        val r = StreamJsonParser().feed("$result\n").single() as ClaudeEvent.Result
        assertEquals("success", r.subtype)
        assertEquals(false, r.isError)
        assertEquals("Done", r.resultText)
        assertEquals(1234L, r.durationMs)
        assertEquals(0.0123, r.totalCostUsd!!, 1e-9)
        val d = r.permissionDenials.single()
        assertEquals("Bash", d.toolName)
        assertEquals("""{"command":"rm -rf build"}""", d.inputJson)
    }

    @Test fun `error result and error events`() {
        val events = StreamJsonParser().feed(
            """{"type":"result","subtype":"error_max_turns","is_error":true,"session_id":"s"}""" + "\n" +
                """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""" + "\n",
        )
        assertTrue((events[0] as ClaudeEvent.Result).isError)
        assertEquals("Overloaded", (events[1] as ClaudeEvent.Error).message)
    }

    @Test fun `end of stream flushes a final line without newline`() {
        val p = StreamJsonParser()
        assertTrue(p.feed(text).isEmpty())
        val events = p.finish()
        assertTrue(events[0] is ClaudeEvent.AssistantMessage)
        assertEquals(ClaudeEvent.EndOfStream, events.last())
    }

    @Test fun `partial-message stream events become deltas`() {
        val events = StreamJsonParser().feed(
            """{"type":"stream_event","event":{"type":"message_start","message":{"id":"msg_7"}}}""" + "\n" +
                """{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hel"}}}""" + "\n" +
                """{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{"}}}""" + "\n",
        )
        assertEquals(ClaudeEvent.MessageStart("msg_7"), events[0])
        assertEquals(ClaudeEvent.TextDelta("Hel", 0), events[1])
        assertTrue(events[2] is ClaudeEvent.Unknown)
    }

    @Test fun `blank lines and CRLF are tolerated`() {
        val events = StreamJsonParser().feed("\n\r\n$text\r\n")
        assertTrue(events.single() is ClaudeEvent.AssistantMessage)
    }

    @Test fun `oversized line is skipped without losing the next`() {
        val p = StreamJsonParser(maxLineBytes = 200)
        val events = p.feed("{\"type\":\"x\",\"pad\":\"" + "a".repeat(500) + "\"}\n$text\n".replace("Hello there", "Hi"))
        assertTrue(events.first() is ClaudeEvent.Malformed)
        assertTrue(events.last() is ClaudeEvent.AssistantMessage)
    }
}
