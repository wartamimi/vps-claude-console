package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnAssemblerTest {
    private fun assemble(lines: String): TurnAssembler {
        val a = TurnAssembler("conv", "turn-1") { 1L }
        val p = StreamJsonParser()
        (p.feed(lines) + p.finish()).forEach { a.apply(it) }
        return a
    }

    private val streamed = """
        {"type":"system","subtype":"init","session_id":"sess-1","tools":[]}
        {"type":"stream_event","event":{"type":"message_start","message":{"id":"m1"}}}
        {"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Let me "}}}
        {"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"check."}}}
        {"type":"assistant","message":{"id":"m1","content":[{"type":"text","text":"Let me check."}]}}
        {"type":"assistant","message":{"id":"m1","content":[{"type":"tool_use","id":"t1","name":"Bash","input":{"command":"ls"}}]}}
        {"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"t1","content":"a.txt","is_error":false}]}}
        {"type":"stream_event","event":{"type":"message_start","message":{"id":"m2"}}}
        {"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Found a.txt"}}}
        {"type":"assistant","message":{"id":"m2","content":[{"type":"text","text":"Found a.txt"}]}}
        {"type":"result","subtype":"success","is_error":false,"result":"Found a.txt","session_id":"sess-1"}
    """.trimIndent() + "\n"

    @Test fun `an error that Claude also printed as its reply is shown once`() {
        val a = assemble("""
            {"type":"system","subtype":"init","session_id":"sess-1","tools":[]}
            {"type":"assistant","message":{"id":"m1","content":[{"type":"text","text":"Not logged in · Please run /login"}]}}
            {"type":"result","subtype":"success","is_error":true,"result":"Not logged in · Please run /login","session_id":"sess-1"}
        """.trimIndent() + "\n")
        val msgs = a.messages()
        assertEquals(1, msgs.size)
        assertEquals(MessageRole.ERROR, msgs[0].role)
        assertEquals("turn-1:text:m1", msgs[0].id)
    }

    @Test fun `cost, time and tokens are kept as a stats footer`() {
        val a = assemble("""
            {"type":"assistant","message":{"id":"m1","content":[{"type":"text","text":"ok"}]}}
            {"type":"result","subtype":"success","is_error":false,"result":"ok","duration_ms":4200,"total_cost_usd":0.0123,"num_turns":2,"usage":{"input_tokens":10,"cache_read_input_tokens":90,"output_tokens":42}}
        """.trimIndent() + "\n")
        val stats = a.messages().single { it.content.startsWith(TurnAssembler.STATS_PREFIX) }
        val m = TurnAssembler.parseStats(stats.content)
        assertEquals("4200", m["duration_ms"])
        assertEquals("0.0123", m["cost_usd"])
        assertEquals("100", m["input"])
        assertEquals("42", m["output"])
    }

    @Test fun `streamed deltas collapse into the authoritative text`() {
        val a = assemble(streamed)
        val msgs = a.messages()
        assertEquals(listOf(MessageRole.ASSISTANT, MessageRole.TOOL, MessageRole.ASSISTANT), msgs.map { it.role })
        assertEquals("Let me check.", msgs[0].content)
        assertEquals("Found a.txt", msgs[2].content)
        assertTrue(msgs.all { it.status == MessageStatus.COMPLETE })
        assertEquals("a.txt", msgs[1].toolResult)
        assertEquals("sess-1", a.claudeSessionId)
    }

    @Test fun `replaying the same stream gives identical ids`() {
        assertEquals(assemble(streamed).messages().map { it.id }, assemble(streamed).messages().map { it.id })
    }

    @Test fun `deltas show while streaming`() {
        val a = TurnAssembler("c", "t") { 0 }
        val p = StreamJsonParser()
        p.feed(streamed.lines().take(4).joinToString("\n") + "\n").forEach { a.apply(it) }
        val m = a.messages().single()
        assertEquals("Let me check.", m.content)
        assertEquals(MessageStatus.STREAMING, m.status)
    }

    @Test fun `permission denials become pending permission cards`() {
        val a = assemble(
            """
            {"type":"assistant","message":{"id":"m1","content":[{"type":"tool_use","id":"t9","name":"Bash","input":{"command":"rm -rf build"}}]}}
            {"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"t9","content":"Permission denied","is_error":true}]}}
            {"type":"result","subtype":"success","is_error":false,"result":"I need permission.","session_id":"s","permission_denials":[{"tool_name":"Bash","tool_use_id":"t9","tool_input":{"command":"rm -rf build"}}]}
            """.trimIndent() + "\n",
        )
        val perm = a.messages().single { it.role == MessageRole.PERMISSION }
        assertEquals(MessageStatus.PENDING, perm.status)
        assertEquals("Bash", perm.toolName)
        assertEquals("""{"command":"rm -rf build"}""", perm.toolInput)
        assertEquals(MessageStatus.CANCELLED, a.messages().single { it.role == MessageRole.TOOL }.status)
        // No assistant text was streamed, so the result text is shown.
        assertEquals("I need permission.", a.messages().single { it.role == MessageRole.ASSISTANT }.content)
    }

    @Test fun `error result becomes an error message`() {
        val a = assemble("""{"type":"result","subtype":"error_during_execution","is_error":true,"session_id":"s"}""" + "\n")
        val e = a.messages().single()
        assertEquals(MessageRole.ERROR, e.role)
        assertTrue(e.content.contains("error_during_execution"))
    }

    @Test fun `interrupted turn closes streaming items`() {
        val a = TurnAssembler("c", "t") { 0 }
        StreamJsonParser().feed(streamed.lines().take(3).joinToString("\n") + "\n").forEach { a.apply(it) }
        a.markInterrupted("Stopped", cancelled = true)
        assertEquals(MessageStatus.CANCELLED, a.messages().first().status)
        assertEquals(MessageRole.SYSTEM, a.messages().last().role)
        assertNull(a.result)
    }

    @Test fun `malformed lines are counted, not shown`() {
        val a = assemble("garbage\n" + streamed)
        assertEquals(1, a.malformedLines)
        assertEquals(3, a.messages().size)
    }
}
