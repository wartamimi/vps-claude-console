package com.vpsclaude.console.remote.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class AnsiParserTest {
    @Test fun `plain text lines`() {
        val lines = AnsiParser.parse("one\ntwo\n\n\n")
        assertEquals(listOf("one", "two"), lines.map { l -> l.joinToString("") { it.text } })
    }

    @Test fun `sgr colours and reset`() {
        val spans = AnsiParser.parse("\u001b[1;31mred\u001b[0m plain\u001b[38;5;208m orange\u001b[38;2;1;2;3m rgb").single()
        assertEquals(TermColor.Indexed(1), spans[0].fg)
        assertEquals(true, spans[0].bold)
        assertEquals(null, spans[1].fg)
        assertEquals(TermColor.Indexed(208), spans[2].fg)
        assertEquals(TermColor.Rgb(0x010203), spans[3].fg)
    }

    @Test fun `other escape sequences are dropped`() {
        assertEquals("ab", AnsiParser.stripAnsi("a\u001b[2Kb\u001b]0;title\u0007"))
    }
}
