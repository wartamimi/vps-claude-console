package com.vpsclaude.console.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class DiffKind { SAME, ADDED, REMOVED }
data class DiffLine(val kind: DiffKind, val text: String)
data class TodoItem(val text: String, val status: String)

private val json = Json { ignoreUnknownKeys = true }

private fun obj(input: String?): JsonObject? = input?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

/**
 * Line diff (longest common subsequence). Inputs above [maxLines] fall back to "all removed, all added",
 * which is still correct, just less compact.
 */
fun lineDiff(old: String, new: String, maxLines: Int = 400): List<DiffLine> {
    val a = if (old.isEmpty()) emptyList() else old.split('\n')
    val b = if (new.isEmpty()) emptyList() else new.split('\n')
    if (a.size > maxLines || b.size > maxLines) return a.map { DiffLine(DiffKind.REMOVED, it) } + b.map { DiffLine(DiffKind.ADDED, it) }
    val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
        lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
    }
    val out = ArrayList<DiffLine>()
    var i = 0
    var j = 0
    while (i < a.size && j < b.size) {
        when {
            a[i] == b[j] -> { out += DiffLine(DiffKind.SAME, a[i]); i++; j++ }
            lcs[i + 1][j] >= lcs[i][j + 1] -> { out += DiffLine(DiffKind.REMOVED, a[i]); i++ }
            else -> { out += DiffLine(DiffKind.ADDED, b[j]); j++ }
        }
    }
    while (i < a.size) out += DiffLine(DiffKind.REMOVED, a[i++])
    while (j < b.size) out += DiffLine(DiffKind.ADDED, b[j++])
    return out
}

/** The diff a file tool would make, or null when the tool is not a file edit. */
fun fileDiff(tool: String?, input: String?): List<DiffLine>? {
    val o = obj(input) ?: return null
    return when (tool) {
        "Edit" -> lineDiff(o.s("old_string").orEmpty(), o.s("new_string").orEmpty())
        "MultiEdit" -> (o["edits"] as? JsonArray)?.flatMapIndexed { idx, e ->
            val eo = e as? JsonObject ?: return@flatMapIndexed emptyList()
            (if (idx > 0) listOf(DiffLine(DiffKind.SAME, "⋯")) else emptyList()) +
                lineDiff(eo.s("old_string").orEmpty(), eo.s("new_string").orEmpty())
        }
        "Write" -> o.s("content")?.let { c -> c.split('\n').map { DiffLine(DiffKind.ADDED, it) } }
        else -> null
    }
}

fun todos(tool: String?, input: String?): List<TodoItem>? {
    if (tool != "TodoWrite") return null
    val arr = obj(input)?.get("todos") as? JsonArray ?: return null
    return arr.mapNotNull { e -> (e as? JsonObject)?.let { TodoItem(it.s("content") ?: it.s("activeForm").orEmpty(), it.s("status") ?: "pending") } }
}

/** Unchanged lines far from any change are folded so a one-line edit in a big file stays short. */
fun foldContext(lines: List<DiffLine>, context: Int = 3): List<DiffLine?> {
    if (lines.none { it.kind != DiffKind.SAME }) return lines
    val keep = BooleanArray(lines.size)
    lines.forEachIndexed { i, l -> if (l.kind != DiffKind.SAME) for (k in (i - context).coerceAtLeast(0)..(i + context).coerceAtMost(lines.lastIndex)) keep[k] = true }
    val out = ArrayList<DiffLine?>()
    var folded = false
    lines.forEachIndexed { i, l ->
        if (keep[i]) { out += l; folded = false } else if (!folded) { out += null; folded = true }
    }
    return out
}

@Composable
fun DiffView(lines: List<DiffLine>, modifier: Modifier = Modifier, maxLines: Int = 40) {
    var all by remember(lines) { mutableStateOf(false) }
    val folded = remember(lines) { foldContext(lines) }
    val shown = if (all) folded else folded.take(maxLines)
    val added = Vcc.colors.success
    val removed = Vcc.colors.danger
    Column(modifier.fillMaxWidth().clip(Shapes.small).background(Vcc.colors.codeBackground)) {
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = Spacing.xxs)) {
            shown.forEach { l ->
                if (l == null) {
                    Text("  ⋯", style = Vcc.type.code, color = Vcc.colors.textMuted, modifier = Modifier.padding(horizontal = Spacing.xs))
                } else {
                    val (sign, fg, bg) = when (l.kind) {
                        DiffKind.ADDED -> Triple("+", added, added.copy(alpha = 0.12f))
                        DiffKind.REMOVED -> Triple("−", removed, removed.copy(alpha = 0.12f))
                        DiffKind.SAME -> Triple(" ", Vcc.colors.textMuted, androidx.compose.ui.graphics.Color.Transparent)
                    }
                    Row(Modifier.background(bg).padding(horizontal = Spacing.xs)) {
                        Text(sign, style = Vcc.type.code, color = fg)
                        Spacer(Modifier.width(Spacing.xs))
                        Text(l.text, style = Vcc.type.code, color = if (l.kind == DiffKind.SAME) Vcc.colors.textSecondary else Vcc.colors.textPrimary, softWrap = false)
                    }
                }
            }
        }
        if (folded.size > maxLines) {
            TextButton(onClick = { all = !all }) {
                Text(stringResource(if (all) R.string.action_show_less else R.string.action_show_all_lines, folded.size), color = Vcc.colors.accent)
            }
        }
    }
}

@Composable
fun TodoView(items: List<TodoItem>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        items.forEach { t ->
            Row(Modifier.padding(vertical = Spacing.xxs), verticalAlignment = Alignment.Top) {
                val (icon, tint) = when (t.status) {
                    "completed" -> Icons.Outlined.CheckCircle to Vcc.colors.success
                    "in_progress" -> Icons.Outlined.Sync to Vcc.colors.accent
                    else -> Icons.Outlined.RadioButtonUnchecked to Vcc.colors.textMuted
                }
                Icon(icon, null, Modifier.size(IconSize.md).padding(top = 1.dp), tint = tint)
                Spacer(Modifier.width(Spacing.xs))
                Text(
                    t.text, style = Vcc.type.body,
                    color = if (t.status == "completed") Vcc.colors.textMuted else Vcc.colors.textPrimary,
                    textDecoration = if (t.status == "completed") TextDecoration.LineThrough else null,
                )
            }
        }
    }
}

/** "4.2 s · 1.2k tokens · $0.012" under a finished reply. */
@Composable
fun StatsFooter(stats: Map<String, String>, modifier: Modifier = Modifier) {
    val parts = buildList {
        stats["duration_ms"]?.toLongOrNull()?.let { add(formatDuration(it)) }
        val tokens = (stats["input"]?.toLongOrNull() ?: 0) + (stats["output"]?.toLongOrNull() ?: 0)
        if (tokens > 0) add(stringResource(R.string.chat_stats_tokens, compactNumber(tokens)))
        stats["cost_usd"]?.toDoubleOrNull()?.takeIf { it > 0 }?.let { add("$" + "%.4f".format(java.util.Locale.US, it).trimEnd('0').trimEnd('.')) }
        stats["turns"]?.toIntOrNull()?.takeIf { it > 1 }?.let { add(stringResource(R.string.chat_stats_steps, it)) }
    }
    if (parts.isEmpty()) return
    Text(parts.joinToString("  ·  "), style = Vcc.type.metadata, color = Vcc.colors.textMuted,
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter))
}

fun formatDuration(ms: Long): String = when {
    ms < 1_000 -> "${ms} ms"
    ms < 60_000 -> "%.1f s".format(java.util.Locale.US, ms / 1000.0)
    else -> "${ms / 60_000} min ${(ms / 1000) % 60} s"
}

fun compactNumber(n: Long): String = when {
    n < 1_000 -> n.toString()
    n < 1_000_000 -> "%.1fk".format(java.util.Locale.US, n / 1000.0).replace(".0k", "k")
    else -> "%.1fM".format(java.util.Locale.US, n / 1_000_000.0).replace(".0M", "M")
}
