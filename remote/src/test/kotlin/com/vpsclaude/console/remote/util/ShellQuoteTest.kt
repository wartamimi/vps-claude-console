package com.vpsclaude.console.remote.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ShellQuoteTest {
    @Test fun `plain words stay readable`() {
        assertEquals("tmux", ShellQuote.quote("tmux"))
        assertEquals("/home/u/app-1.0", ShellQuote.quote("/home/u/app-1.0"))
    }

    @Test fun `metacharacters are neutralised`() {
        assertEquals("'a b'", ShellQuote.quote("a b"))
        assertEquals("'\$(rm -rf /)'", ShellQuote.quote("\$(rm -rf /)"))
        assertEquals("'a;b|c&d'", ShellQuote.quote("a;b|c&d"))
        assertEquals("''", ShellQuote.quote(""))
    }

    @Test fun `embedded single quotes are escaped`() {
        assertEquals("'it'\\''s'", ShellQuote.quote("it's"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `NUL bytes are rejected`() {
        ShellQuote.quote("a\u0000b")
    }

    @Test fun `tilde paths keep home expansion but quote the rest`() {
        assertEquals("\"\$HOME\"/'my project'", ShellQuote.quotePath("~/my project"))
        assertEquals("\"\$HOME\"", ShellQuote.quotePath("~"))
        assertEquals("'/srv/a b'", ShellQuote.quotePath("/srv/a b"))
    }

    @Test fun `quoted strings round-trip through a real shell`() {
        val nasty = listOf("simple", "with space", "it's", "\$HOME", "`id`", "a\"b", "new\nline", "*", "~")
        for (s in nasty) {
            val p = ProcessBuilder("/bin/sh", "-c", "printf %s ${ShellQuote.quote(s)}").start()
            val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
            p.waitFor()
            assertEquals(s, out)
        }
    }
}
