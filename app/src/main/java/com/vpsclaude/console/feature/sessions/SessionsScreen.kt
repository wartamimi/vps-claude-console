package com.vpsclaude.console.feature.sessions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.vpsclaude.console.core.ui.ServerPicker
import com.vpsclaude.console.core.ui.StatusDot
import com.vpsclaude.console.core.ui.Tag
import com.vpsclaude.console.core.ui.VccCard

@Composable
fun SessionsScreen(
    onNewSession: (Long) -> Unit,
    onOpenConversation: (String) -> Unit,
    onAddServer: () -> Unit,
    viewModel: SessionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    LaunchedEffect(Unit) { viewModel.openConversation.collect(onOpenConversation) }
    var pendingKill by remember { mutableStateOf<SessionItem?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(stringResource(R.string.tab_sessions), stringResource(R.string.sessions_subtitle)) {
                IconButton(onClick = viewModel::refresh, enabled = state.list !is SessionsListState.NoServer) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh), tint = Vcc.colors.textSecondary)
                }
                val sid = state.selectedServerId
                FilledTonalIconButton(
                    onClick = { sid?.let(onNewSession) },
                    enabled = sid != null && state.list !is SessionsListState.NotConnected,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Vcc.colors.buttonPrimary, contentColor = Vcc.colors.buttonText),
                    modifier = Modifier.size(48.dp),
                ) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_new_claude_session)) }
            }
            ServerPicker(state.servers, state.selectedServerId, viewModel::select, Modifier.padding(bottom = Spacing.xs))
            PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.weight(1f)) {
                when (val l = state.list) {
                    SessionsListState.NoServer -> EmptyState(Icons.Outlined.Layers, stringResource(R.string.no_servers_title),
                        stringResource(R.string.no_servers_body), actionLabel = stringResource(R.string.action_add_server), onAction = onAddServer)
                    SessionsListState.NotConnected -> EmptyState(Icons.Outlined.LinkOff, stringResource(R.string.not_connected_title),
                        stringResource(R.string.not_connected_body), actionLabel = stringResource(R.string.action_connect), onAction = viewModel::connect)
                    SessionsListState.Loading -> LoadingState()
                    SessionsListState.Empty -> EmptyState(Icons.Outlined.Layers, stringResource(R.string.sessions_empty_title),
                        stringResource(R.string.sessions_empty_body), actionLabel = stringResource(R.string.action_new_claude_session),
                        onAction = { state.selectedServerId?.let(onNewSession) })
                    is SessionsListState.Error -> ErrorState(l.message.text(), onRetry = viewModel::refresh)
                    is SessionsListState.Success -> LazyColumn(
                        contentPadding = PaddingValues(start = Spacing.screenGutter, end = Spacing.screenGutter, bottom = 128.dp),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        items(l.items, key = { it.session.name }) { item ->
                            Box(Modifier.animateItem()) { SessionCard(item, onOpen = { viewModel.open(item) }, onKill = { pendingKill = item }) }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(start = Spacing.md, end = Spacing.md, bottom = 104.dp))
    }

    pendingKill?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.session_kill_title),
            message = stringResource(R.string.session_kill_body, item.session.name),
            confirmLabel = stringResource(R.string.action_kill_session),
            onConfirm = { viewModel.kill(item) },
            onDismiss = { pendingKill = null },
        )
    }
}

@Composable
private fun SessionCard(item: SessionItem, onOpen: () -> Unit, onKill: () -> Unit) {
    val s = item.session
    VccCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(if (s.attachedClients > 0) Vcc.colors.success else Vcc.colors.accent)
            Spacer(Modifier.size(Spacing.xs))
            Column(Modifier.weight(1f)) {
                Text(item.conversation?.title ?: s.name, style = Vcc.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.name, style = Vcc.type.code.copy(fontSize = Vcc.type.metadata.fontSize), color = Vcc.colors.textMuted, maxLines = 1)
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.action_more_for, s.name), tint = Vcc.colors.textMuted)
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_open_chat)) }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_kill_session), color = Vcc.colors.danger) }, onClick = { menu = false; onKill() })
                }
            }
        }
        s.currentPath?.let {
            Text(it, style = Vcc.type.code.copy(fontSize = Vcc.type.metadata.fontSize), color = Vcc.colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = Spacing.xs))
        }
        Row(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            if (!s.isManagedByApp) Tag(stringResource(R.string.tag_external))
            if (s.attachedClients > 0) Tag(stringResource(R.string.tag_attached, s.attachedClients), color = Vcc.colors.success)
            Tag(stringResource(R.string.tag_windows, s.windows))
            Spacer(Modifier.weight(1f))
            Formatting.relativeTime(s.lastActivityEpochSec?.times(1000))?.let {
                Text(it, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }
        }
    }
}
