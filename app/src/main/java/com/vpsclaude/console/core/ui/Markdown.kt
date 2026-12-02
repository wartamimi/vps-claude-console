package com.vpsclaude.console.core.ui

/** Block structure of the Markdown subset Claude typically writes. Pure Kotlin, unit-tested. */
sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Code(val language: String?, val code: String) : MdBlock
    data class ListItem(val ordered: Boolean, val marker: String, val text: String, val indent: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock
}

object MarkdownParser {
    private val heading = Regex("^(#{1,6})\\s+(.*)$")
    private val bullet = Regex("^(\\s*)([-*+])\\s+(.*)$")
    private val ordered = Regex("^(\\s*)(\\d+[.)])\\s+(.*)$")
    private val fence = Regex("^\\s*(```|~~~)\\s*([\\w+#.-]*)\\s*$")

    fun parse(markdown: String): List<MdBlock> {
        val blocks = ArrayList<MdBlock>()
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val paragraph = StringBuilder()
        fun flushParagraph() {
            if (paragraph.isNotBlank()) blocks += MdBlock.Paragraph(paragraph.toString().trim())
            paragraph.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val f = fence.matchEntire(line)
            if (f != null) {
                flushParagraph()
                val marker = f.groupValues[1]
                val lang = f.groupValues[2].ifBlank { null }
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith(marker)) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                blocks += MdBlock.Code(lang, code.toString())
                i++ // closing fence (or end of text while still streaming)
                continue
            }
            val h = heading.matchEntire(line)
            val b = bullet.matchEntire(line)
            val o = ordered.matchEntire(line)
            when {
                line.isBlank() -> flushParagraph()
                h != null -> { flushParagraph(); blocks += MdBlock.Heading(h.groupValues[1].length, h.groupValues[2].trim()) }
                line.trim().matches(Regex("^(-{3,}|\\*{3,}|_{3,})$")) -> { flushParagraph(); blocks += MdBlock.Rule }
                b != null -> { flushParagraph(); blocks += MdBlock.ListItem(false, "•", b.groupValues[3], b.groupValues[1].length / 2) }
                o != null -> { flushParagraph(); blocks += MdBlock.ListItem(true, o.groupValues[2], o.groupValues[3], o.groupValues[1].length / 2) }
                line.startsWith(">") -> { flushParagraph(); blocks += MdBlock.Quote(line.removePrefix(">").trim()) }
                else -> { if (paragraph.isNotEmpty()) paragraph.append('\n'); paragraph.append(line) }
            }
            i++
        }
        flushParagraph()
        return blocks
    }
}

/** Inline spans: `code`, **bold**, *italic* / _italic_, [text](url). */
sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Code(val text: String) : MdInline
    data class Bold(val text: String) : MdInline
    data class Italic(val text: String) : MdInline
    data class Link(val text: String, val url: String) : MdInline
}

object InlineParser {
    private val pattern = Regex("`([^`]+)`|\\*\\*(.+?)\\*\\*|__(.+?)__|(?<![\\w*])\\*(?!\\s)(.+?)(?<!\\s)\\*(?![\\w*])|\\[([^\\]]+)]\\(([^)\\s]+)\\)")

    fun parse(text: String): List<MdInline> {
        val out = ArrayList<MdInline>()
        var last = 0
        for (m in pattern.findAll(text)) {
            if (m.range.first > last) out += MdInline.Text(text.substring(last, m.range.first))
            val g = m.groupValues
            out += when {
                g[1].isNotEmpty() -> MdInline.Code(g[1])
                g[2].isNotEmpty() -> MdInline.Bold(g[2])
                g[3].isNotEmpty() -> MdInline.Bold(g[3])
                g[4].isNotEmpty() -> MdInline.Italic(g[4])
                else -> MdInline.Link(g[5], g[6])
            }
            last = m.range.last + 1
        }
        if (last < text.length) out += MdInline.Text(text.substring(last))
        return out
    }
}

/** Token kinds for lightweight, language-agnostic syntax highlighting. */
enum class TokenKind { Plain, Keyword, String, Comment, Number, Type }

data class CodeToken(val text: String, val kind: TokenKind)

object SyntaxHighlighter {
    private val keywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "if", "else", "when", "for", "while", "do", "return", "import", "package",
        "private", "public", "protected", "internal", "override", "suspend", "data", "sealed", "enum", "null", "true", "false",
        "def", "lambda", "from", "as", "with", "try", "except", "finally", "raise", "pass", "None", "True", "False", "and", "or", "not", "in", "is",
        "function", "const", "let", "async", "await", "export", "default", "new", "this", "typeof", "extends", "implements",
        "static", "void", "int", "long", "boolean", "string", "throw", "throws", "catch", "switch", "case", "break", "continue",
        "then", "fi", "esac", "done", "echo", "local", "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "CREATE", "TABLE",
        "select", "from", "where", "insert", "update", "delete", "create", "table", "join", "on", "group", "by", "order",
    )
    private val token = Regex(
        "(//[^\\n]*|#(?![!{])[^\\n]*|/\\*[\\s\\S]*?\\*/|--[^\\n]*)" + // comments
            "|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`)" + // strings
            "|(\\b\\d[\\d_.xXa-fA-F]*\\b)" + // numbers
            "|([A-Za-z_][A-Za-z0-9_]*)", // words
    )

    fun tokenize(code: String, language: String? = null): List<CodeToken> {
        val hashComments = language?.lowercase() in setOf(null, "", "sh", "bash", "shell", "zsh", "py", "python", "yaml", "yml", "toml", "rb", "ruby", "properties", "conf")
        val out = ArrayList<CodeToken>()
        var last = 0
        for (m in token.findAll(code)) {
            val g = m.groupValues
            val kind = when {
                g[1].isNotEmpty() -> if (g[1].startsWith("#") && !hashComments) null else TokenKind.Comment
                g[2].isNotEmpty() -> TokenKind.String
                g[3].isNotEmpty() -> TokenKind.Number
                g[4] in keywords -> TokenKind.Keyword
                g[4].first().isUpperCase() -> TokenKind.Type
                else -> null
            } ?: continue
            if (m.range.first > last) out += CodeToken(code.substring(last, m.range.first), TokenKind.Plain)
            out += CodeToken(m.value, kind)
            last = m.range.last + 1
        }
        if (last < code.length) out += CodeToken(code.substring(last), TokenKind.Plain)
        return out
    }
}
