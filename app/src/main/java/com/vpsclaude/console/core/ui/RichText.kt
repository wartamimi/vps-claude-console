package com.vpsclaude.console.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.JetBrainsMono
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.designsystem.VccColors

/** Renders Claude's Markdown: paragraphs, headings, lists, quotes and highlighted code blocks. */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier, color: Color = Vcc.colors.textPrimary) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val colors = Vcc.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        for (block in blocks) when (block) {
            is MdBlock.Paragraph -> SelectionContainer {
                Text(remember(block.text, colors) { inline(block.text, colors) }, style = Vcc.type.body, color = color)
            }
            is MdBlock.Heading -> Text(
                remember(block.text, colors) { inline(block.text, colors) },
                style = if (block.level <= 2) Vcc.type.sectionTitle else Vcc.type.bodyStrong,
                color = color,
                modifier = Modifier.padding(top = Spacing.xxs),
            )
            is MdBlock.ListItem -> Row(Modifier.padding(start = (block.indent * 16).dp)) {
                Text(block.marker, style = Vcc.type.body, color = Vcc.colors.textMuted, modifier = Modifier.width(22.dp))
                SelectionContainer {
                    Text(remember(block.text, colors) { inline(block.text, colors) }, style = Vcc.type.body, color = color)
                }
            }
            is MdBlock.Quote -> Row {
                Box(Modifier.width(3.dp).size(width = 3.dp, height = 20.dp).background(Vcc.colors.border))
                Spacer(Modifier.width(Spacing.xs))
                Text(remember(block.text, colors) { inline(block.text, colors) }, style = Vcc.type.body, color = Vcc.colors.textSecondary)
            }
            is MdBlock.Code -> CodeBlock(block.code, block.language)
            MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = Spacing.xs).size(height = 1.dp, width = 0.dp).background(Vcc.colors.border))
        }
    }
}

private fun inline(text: String, c: VccColors): AnnotatedString = buildAnnotatedString {
    for (span in InlineParser.parse(text)) when (span) {
        is MdInline.Text -> append(span.text)
        is MdInline.Code -> withStyle(SpanStyle(fontFamily = JetBrainsMono, background = c.codeBackground, color = c.accent)) { append(" ${span.text} ") }
        is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(span.text) }
        is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(span.text) }
        is MdInline.Link -> withStyle(SpanStyle(color = c.accent, textDecoration = TextDecoration.Underline)) { append(span.text) }
    }
}

/**
 * Highlighted, horizontally scrollable code with a copy action. Very long blocks show the first
 * [collapsedLines] lines until expanded, so huge outputs never stall the chat list.
 */
@Composable
fun CodeBlock(code: String, language: String?, modifier: Modifier = Modifier, collapsedLines: Int = 60) {
    val clipboard = LocalClipboardManager.current
    val colors = Vcc.colors
    val lineCount = remember(code) { code.count { it == '\n' } + 1 }
    var expanded by rememberSaveable(code.length) { mutableStateOf(false) }
    val shown = if (expanded || lineCount <= collapsedLines) code else code.lineSequence().take(collapsedLines).joinToString("\n")
    val highlighted = remember(shown, language, colors) { highlight(shown, language, colors) }

    Column(
        modifier
            .fillMaxWidth()
            .clip(Shapes.small)
            .background(colors.codeBackground)
            .border(1.dp, colors.border, Shapes.small),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(language ?: stringResource(R.string.code_label), style = Vcc.type.metadata, color = colors.textMuted, modifier = Modifier.weight(1f))
            IconButton(onClick = { clipboard.setText(AnnotatedString(code)) }) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.action_copy_code), tint = colors.textMuted, modifier = Modifier.size(IconSize.md))
            }
        }
        SelectionContainer {
            Text(
                highlighted,
                style = Vcc.type.code,
                color = colors.textPrimary,
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = Spacing.sm, end = Spacing.sm, bottom = Spacing.sm),
            )
        }
        if (lineCount > collapsedLines) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(start = Spacing.xxs)) {
                Text(
                    if (expanded) stringResource(R.string.action_show_less) else stringResource(R.string.action_show_all_lines, lineCount),
                    style = Vcc.type.metadata, color = colors.accent,
                )
            }
        }
    }
}

private fun highlight(code: String, language: String?, c: VccColors): AnnotatedString = buildAnnotatedString {
    for (t in SyntaxHighlighter.tokenize(code, language)) {
        val style = when (t.kind) {
            TokenKind.Plain -> null
            TokenKind.Keyword -> SpanStyle(color = c.accent, fontWeight = FontWeight.Medium)
            TokenKind.String -> SpanStyle(color = c.success)
            TokenKind.Comment -> SpanStyle(color = c.textMuted, fontStyle = FontStyle.Italic)
            TokenKind.Number -> SpanStyle(color = c.warning)
            TokenKind.Type -> SpanStyle(color = c.textSecondary, fontWeight = FontWeight.Medium)
        }
        if (style == null) append(t.text) else withStyle(style) { append(t.text) }
    }
}
