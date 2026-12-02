package com.vpsclaude.console.remote.terminal

/** A run of terminal text with SGR styling. Colours are xterm-256 indexes or packed 0xRRGGBB. */
data class AnsiSpan(
    val text: String,
    val fg: TermColor? = null,
    val bg: TermColor? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val inverse: Boolean = false,
    val dim: Boolean = false,
)

sealed interface TermColor {
    data class Indexed(val index: Int) : TermColor
    data class Rgb(val rgb: Int) : TermColor
}

/**
 * Parses the output of `tmux capture-pane -e` into styled lines. Only SGR (`ESC [ ... m`) is
 * interpreted; other escape sequences are dropped, since capture-pane already rendered the screen.
 */
object AnsiParser {
    fun parse(text: String): List<List<AnsiSpan>> {
        val lines = ArrayList<List<AnsiSpan>>()
        var style = AnsiSpan("")
        var current = ArrayList<AnsiSpan>()
        val sb = StringBuilder()

        fun flushText() {
            if (sb.isNotEmpty()) {
                current += style.copy(text = sb.toString())
                sb.clear()
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\u001b' && i + 1 < text.length && text[i + 1] == '[' -> {
                    var j = i + 2
                    while (j < text.length && text[j] !in '@'..'~') j++
                    if (j >= text.length) { i = text.length; continue }
                    if (text[j] == 'm') {
                        flushText()
                        style = applySgr(style, text.substring(i + 2, j))
                    }
                    i = j + 1
                }
                c == '\u001b' && i + 1 < text.length && text[i + 1] == ']' -> {
                    // OSC: skip to BEL or ST
                    var j = i + 2
                    while (j < text.length && text[j] != '\u0007' && !(text[j] == '\u001b' && j + 1 < text.length && text[j + 1] == '\\')) j++
                    i = if (j < text.length && text[j] == '\u0007') j + 1 else j + 2
                }
                c == '\u001b' -> i += 2
                c == '\n' -> {
                    flushText()
                    lines += current
                    current = ArrayList()
                    i++
                }
                c == '\r' -> i++
                c < ' ' && c != '\t' -> i++
                else -> { sb.append(c); i++ }
            }
        }
        flushText()
        if (current.isNotEmpty()) lines += current
        // capture-pane pads the screen with empty lines; trim the trailing ones.
        while (lines.isNotEmpty() && lines.last().all { it.text.isBlank() }) lines.removeAt(lines.lastIndex)
        return lines
    }

    fun stripAnsi(text: String): String = parse(text).joinToString("\n") { line -> line.joinToString("") { it.text } }

    internal fun applySgr(start: AnsiSpan, params: String): AnsiSpan {
        var s = start
        val codes = if (params.isEmpty()) listOf(0) else params.split(';', ':').map { it.toIntOrNull() ?: 0 }
        var k = 0
        while (k < codes.size) {
            when (val code = codes[k]) {
                0 -> s = AnsiSpan("")
                1 -> s = s.copy(bold = true)
                2 -> s = s.copy(dim = true)
                3 -> s = s.copy(italic = true)
                4 -> s = s.copy(underline = true)
                7 -> s = s.copy(inverse = true)
                22 -> s = s.copy(bold = false, dim = false)
                23 -> s = s.copy(italic = false)
                24 -> s = s.copy(underline = false)
                27 -> s = s.copy(inverse = false)
                in 30..37 -> s = s.copy(fg = TermColor.Indexed(code - 30))
                39 -> s = s.copy(fg = null)
                in 40..47 -> s = s.copy(bg = TermColor.Indexed(code - 40))
                49 -> s = s.copy(bg = null)
                in 90..97 -> s = s.copy(fg = TermColor.Indexed(code - 90 + 8))
                in 100..107 -> s = s.copy(bg = TermColor.Indexed(code - 100 + 8))
                38, 48 -> {
                    val color: TermColor? = when (codes.getOrNull(k + 1)) {
                        5 -> codes.getOrNull(k + 2)?.let { TermColor.Indexed(it.coerceIn(0, 255)) }.also { k += 2 }
                        2 -> {
                            val r = codes.getOrNull(k + 2) ?: 0
                            val g = codes.getOrNull(k + 3) ?: 0
                            val b = codes.getOrNull(k + 4) ?: 0
                            k += 4
                            TermColor.Rgb((r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255))
                        }
                        else -> null
                    }
                    s = if (code == 38) s.copy(fg = color) else s.copy(bg = color)
                }
            }
            k++
        }
        return s
    }
}
