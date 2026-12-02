package com.vpsclaude.console.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.remote.terminal.AnsiParser
import com.vpsclaude.console.remote.terminal.AnsiSpan
import com.vpsclaude.console.remote.terminal.TermColor

/**
 * Shows a tmux pane snapshot with its ANSI colours. The screen is rendered by tmux on the server;
 * this view only paints it, so full-screen programs like `claude` display correctly.
 */
@Composable
fun TerminalOutput(screen: String, modifier: Modifier = Modifier, followBottom: Boolean = true) {
    val lines = remember(screen) { AnsiParser.parse(screen) }
    val dark = Vcc.colors.isDark
    val fg = Vcc.colors.textPrimary
    val state = rememberLazyListState()
    LaunchedEffect(lines.size, followBottom) {
        if (followBottom && lines.isNotEmpty()) state.scrollToItem(lines.lastIndex)
    }
    Box(modifier.background(Vcc.colors.codeBackground)) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(Spacing.sm),
        ) {
            itemsIndexed(lines) { _, spans ->
                Text(remember(spans, dark) { render(spans, fg, dark) }, style = Vcc.type.code, softWrap = false)
            }
        }
    }
}

private fun render(spans: List<AnsiSpan>, defaultFg: Color, dark: Boolean): AnnotatedString = buildAnnotatedString {
    if (spans.isEmpty()) append(" ")
    for (s in spans) {
        var fg = s.fg?.let { toColor(it, dark) } ?: defaultFg
        var bg = s.bg?.let { toColor(it, dark) } ?: Color.Unspecified
        if (s.inverse) { val t = fg; fg = if (bg == Color.Unspecified) Color.Black else bg; bg = t }
        withStyle(
            SpanStyle(
                color = if (s.dim) fg.copy(alpha = 0.6f) else fg,
                background = bg,
                fontWeight = if (s.bold) FontWeight.SemiBold else null,
                fontStyle = if (s.italic) FontStyle.Italic else null,
                textDecoration = if (s.underline) TextDecoration.Underline else null,
            ),
        ) { append(s.text) }
    }
}

private val ansi16Dark = longArrayOf(
    0xFF1B1E2E, 0xFFFF7B7B, 0xFF7EE2A8, 0xFFF5C97A, 0xFF7FB8FF, 0xFFD7A8FF, 0xFF7FE3E8, 0xFFE5E5E4,
    0xFF5C6070, 0xFFFF9C9C, 0xFFA2F0C2, 0xFFFFDDA0, 0xFFA5D8FF, 0xFFE6C4FF, 0xFFA8F1F4, 0xFFFAF9FA,
)
private val ansi16Light = longArrayOf(
    0xFF1B1E2E, 0xFFC62E2E, 0xFF1E8E4E, 0xFF9A6400, 0xFF1F6FB2, 0xFF8A3FC2, 0xFF13808A, 0xFF5C6070,
    0xFF3C3F4E, 0xFFE04848, 0xFF2BA862, 0xFFB57A00, 0xFF2A82CC, 0xFFA052DD, 0xFF199AA6, 0xFF0B0D1A,
)

private fun toColor(c: TermColor, dark: Boolean): Color = when (c) {
    is TermColor.Rgb -> Color(0xFF000000 or c.rgb.toLong())
    is TermColor.Indexed -> when {
        c.index < 16 -> Color((if (dark) ansi16Dark else ansi16Light)[c.index])
        c.index < 232 -> {
            val i = c.index - 16
            val steps = intArrayOf(0, 95, 135, 175, 215, 255)
            Color(steps[i / 36], steps[(i / 6) % 6], steps[i % 6])
        }
        else -> { val v = 8 + (c.index - 232) * 10; Color(v, v, v) }
    }
}
