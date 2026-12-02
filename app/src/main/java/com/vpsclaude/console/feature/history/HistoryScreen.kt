package com.vpsclaude.console.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.Formatting
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.ConfirmDialog
import com.vpsclaude.console.core.ui.EmptyState
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.ScreenHeader
import com.vpsclaude.console.core.ui.Tag
import com.vpsclaude.console.core.ui.VccCard
import com.vpsclaude.console.core.ui.VccTextField
import com.vpsclaude.console.domain.model.ChatMode
import com.vpsclaude.console.domain.model.ConversationSummary

@Composable
fun HistoryScreen(onOpen: (String) -> Unit, viewModel: HistoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<ConversationSummary?>(null) }
    var deleting by remember { mutableStateOf<ConversationSummary?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.tab_history), stringResource(R.string.history_subtitle))
        VccTextField(query, viewModel::setQuery, stringResource(R.string.field_search_history), Modifier.padding(horizontal = Spacing.screenGutter),
            trailing = { Icon(Icons.Outlined.Search, null) })
        Box(Modifier.weight(1f)) {
            when (val s = state) {
                HistoryUiState.Loading -> LoadingState()
                is HistoryUiState.Error -> ErrorState(s.message.text())
                is HistoryUiState.Empty -> if (s.searching) EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.no_matches), stringResource(R.string.history_no_matches_body))
                else EmptyState(Icons.Outlined.History, stringResource(R.string.history_empty_title), stringResource(R.string.history_empty_body))
                is HistoryUiState.Success -> LazyColumn(
                    contentPadding = PaddingValues(Spacing.screenGutter, Spacing.sm, Spacing.screenGutter, 128.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(s.items, key = { it.conversation.id }) { item ->
                        Box(Modifier.animateItem()) { HistoryCard(item, { onOpen(item.conversation.id) }, { renaming = item }, { deleting = item }) }
                    }
                }
            }
        }
    }

    renaming?.let { item ->
        var title by remember(item) { mutableStateOf(item.conversation.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { VccTextField(title, { title = it }, stringResource(R.string.field_title)) },
            confirmButton = { TextButton(onClick = { viewModel.rename(item.conversation.id, title); renaming = null }, enabled = title.isNotBlank()) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.action_cancel)) } },
            containerColor = Vcc.colors.surfaceRaised,
        )
    }
    deleting?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.history_delete_title),
            message = stringResource(R.string.history_delete_body, item.conversation.title),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { viewModel.delete(item.conversation.id) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun HistoryCard(item: ConversationSummary, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val c = item.conversation
    var menu by remember { mutableStateOf(false) }
    VccCard(Modifier.fillMaxWidth(), onClick = onOpen, highlighted = c.activeTurnId != null) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(c.title, style = Vcc.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${item.serverName} · ${c.projectPath}", style = Vcc.type.metadata, color = Vcc.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.action_more_for, c.title), tint = Vcc.colors.textMuted) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete), color = Vcc.colors.danger) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        Text(
            item.lastMessagePreview ?: stringResource(R.string.history_no_messages_yet),
            style = Vcc.type.body,
            color = if (item.lastMessagePreview != null) Vcc.colors.textSecondary else Vcc.colors.textMuted,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = Spacing.xs),
        )
        Row(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            if (c.activeTurnId != null) Tag(stringResource(R.string.tag_running), color = Vcc.colors.accent)
            if (c.mode == ChatMode.TERMINAL) Tag(stringResource(R.string.tag_terminal))
            if (item.messageCount > 0) Tag(stringResource(R.string.tag_messages, item.messageCount))
            Box(Modifier.weight(1f))
            Formatting.relativeTime(c.updatedAt)?.let { Text(it, style = Vcc.type.metadata, color = Vcc.colors.textMuted) }
        }
    }
}
