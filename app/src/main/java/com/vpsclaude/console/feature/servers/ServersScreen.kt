package com.vpsclaude.console.feature.servers

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.Formatting
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.ConfirmDialog
import com.vpsclaude.console.core.ui.ConnectionStatus
import com.vpsclaude.console.core.ui.EmptyState
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.PillStyle
import com.vpsclaude.console.core.ui.ScreenHeader
import com.vpsclaude.console.core.ui.VccCard
import com.vpsclaude.console.domain.model.ConnectionState
import java.util.Calendar

@Composable
fun ServersScreen(
    onAddServer: () -> Unit,
    onEditServer: (Long) -> Unit,
    onOpenServer: (Long) -> Unit,
    onStartSession: (Long) -> Unit,
    onManageHostKeys: () -> Unit,
    viewModel: ServersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.messages.collect { m -> snackbar.showSnackbar(context.getString(m.resId, *m.args.toTypedArray())) }
    }
    var pendingDelete by remember { mutableStateOf<ServerItem?>(null) }
    var hostKeyFor by remember { mutableStateOf<ServerItem?>(null) }

    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            ServersUiState.Loading -> LoadingState()
            is ServersUiState.Error -> ErrorState(s.message.text())
            ServersUiState.Empty -> Column {
                Header(null, onAddServer)
                EmptyState(
                    icon = Icons.Outlined.Dns,
                    title = stringResource(R.string.servers_empty_title),
                    message = stringResource(R.string.servers_empty_body),
                    actionLabel = stringResource(R.string.servers_add_first),
                    onAction = onAddServer,
                    modifier = Modifier.padding(top = 48.dp),
                )
            }
            is ServersUiState.Success -> LazyColumn(
                contentPadding = PaddingValues(bottom = 128.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item { Header(s, onAddServer) }
                items(s.servers, key = { it.profile.id }) { item ->
                    ServerCard(
                        item = item,
                        modifier = Modifier.animateItem().padding(horizontal = Spacing.screenGutter),
                        onOpen = { onOpenServer(item.profile.id) },
                        onConnect = {
                            when (item.state) {
                                is ConnectionState.HostKeyUnknown, is ConnectionState.HostKeyChanged -> hostKeyFor = item
                                else -> viewModel.connect(item.profile.id)
                            }
                        },
                        onDisconnect = { viewModel.disconnect(item.profile.id) },
                        onStartSession = { onStartSession(item.profile.id) },
                        onTest = { viewModel.test(item.profile.id) },
                        onEdit = { onEditServer(item.profile.id) },
                        onDelete = { pendingDelete = item },
                    )
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(start = Spacing.md, end = Spacing.md, bottom = 104.dp))
    }

    pendingDelete?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.server_delete_title),
            message = stringResource(R.string.server_delete_body, item.profile.name),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { viewModel.delete(item.profile.id) },
            onDismiss = { pendingDelete = null },
        )
    }

    hostKeyFor?.let { item ->
        when (val st = item.state) {
            is ConnectionState.HostKeyUnknown -> TrustHostKeyDialog(
                challenge = st.challenge,
                onTrust = { viewModel.trustAndConnect(item.profile.id, st.challenge); hostKeyFor = null },
                onReject = { hostKeyFor = null },
            )
            is ConnectionState.HostKeyChanged -> HostKeyChangedDialog(
                challenge = st.challenge,
                expectedFingerprint = st.expectedFingerprint,
                onClose = { hostKeyFor = null },
                onManage = { hostKeyFor = null; onManageHostKeys() },
            )
            else -> hostKeyFor = null
        }
    }
}

@Composable
private fun Header(state: ServersUiState.Success?, onAdd: () -> Unit) {
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> R.string.greeting_morning
        in 12..17 -> R.string.greeting_afternoon
        else -> R.string.greeting_evening
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(start = Spacing.screenGutter, end = Spacing.screenGutter, top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Vcc.colors.accentGlow),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Terminal, contentDescription = null, tint = Vcc.colors.accent, modifier = Modifier.size(IconSize.md)) }
            Spacer(Modifier.width(Spacing.xs))
            Text(stringResource(R.string.app_name), style = Vcc.type.label, color = Vcc.colors.textSecondary)
        }
        ScreenHeader(
            title = stringResource(greeting),
            subtitle = state?.let { stringResource(R.string.servers_summary, it.connectedCount, it.servers.size) },
        ) {
            FilledTonalIconButton(
                onClick = onAdd,
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Vcc.colors.buttonPrimary, contentColor = Vcc.colors.buttonText),
                modifier = Modifier.size(48.dp),
            ) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.action_add_server)) }
        }
    }
}

@Composable
private fun ServerCard(
    item: ServerItem,
    modifier: Modifier,
    onOpen: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onStartSession: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = item.profile
    val connected = item.state.isConnected
    var menu by remember { mutableStateOf(false) }
    VccCard(modifier = modifier.fillMaxWidth(), onClick = onOpen, highlighted = connected) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = Vcc.type.cardTitle, color = Vcc.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.endpointLabel, style = Vcc.type.codeSmall, color = Vcc.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.action_more_for, p.name), tint = Vcc.colors.textMuted)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_test_connection)) }, onClick = { menu = false; onTest() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_details)) }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_edit)) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete), color = Vcc.colors.danger) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        Spacer(Modifier.size(Spacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConnectionStatus(item.state)
            Spacer(Modifier.weight(1f))
            Formatting.relativeTime(p.lastConnectedAt)?.let {
                Text(stringResource(R.string.last_connected, it), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }
        }
        Spacer(Modifier.size(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            when {
                connected -> {
                    PillButton(stringResource(R.string.action_new_claude_session), onStartSession, Modifier.weight(1f))
                    PillButton(stringResource(R.string.action_disconnect), onDisconnect, style = PillStyle.Secondary)
                }
                item.state is ConnectionState.HostKeyUnknown ->
                    PillButton(stringResource(R.string.action_verify_host_key), onConnect, Modifier.weight(1f))
                item.state is ConnectionState.HostKeyChanged ->
                    PillButton(stringResource(R.string.action_view_warning), onConnect, Modifier.weight(1f), style = PillStyle.Danger)
                else -> PillButton(
                    stringResource(if (item.state is ConnectionState.Disconnected) R.string.action_connect else R.string.action_retry),
                    onConnect, Modifier.weight(1f), loading = item.state.isBusy,
                )
            }
        }
    }
}
