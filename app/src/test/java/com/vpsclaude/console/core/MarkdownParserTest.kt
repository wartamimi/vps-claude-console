package com.vpsclaude.console.core

import com.vpsclaude.console.core.ui.InlineParser
import com.vpsclaude.console.core.ui.MarkdownParser
import com.vpsclaude.console.core.ui.MdBlock
import com.vpsclaude.console.core.ui.MdInline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test fun `headings, lists, code and paragraphs`() {
        val md = """
            # Title
            Some text
            continues here.

            - one
            - two
            1. first

            ```kotlin
            val x = 1
            ```
            > quoted
            ---
        """.trimIndent()
        val blocks = MarkdownParser.parse(md)
        assertEquals(MdBlock.Heading(1, "Title"), blocks[0])
        assertEquals(MdBlock.Paragraph("Some text\ncontinues here."), blocks[1])
        assertTrue(blocks[2] is MdBlock.ListItem && !(blocks[2] as MdBlock.ListItem).ordered)
        assertTrue((blocks[4] as MdBlock.ListItem).ordered)
        assertEquals(MdBlock.Code("kotlin", "val x = 1"), blocks[5])
        assertEquals(MdBlock.Quote("quoted"), blocks[6])
        assertEquals(MdBlock.Rule, blocks[7])
    }

    @Test fun `unclosed code fence keeps the rest as code while streaming`() {
        val blocks = MarkdownParser.parse("text\n```bash\nls -la")
        assertEquals(MdBlock.Code("bash", "ls -la"), blocks.last())
    }

    @Test fun `inline code, bold and links`() {
        val parts = InlineParser.parse("Run `ls` **now** see [docs](https://example.com)")
        assertTrue(parts.contains(MdInline.Code("ls")))
        assertTrue(parts.contains(MdInline.Bold("now")))
        assertTrue(parts.contains(MdInline.Link("docs", "https://example.com")))
    }
}
