package com.vpsclaude.console.feature.servers

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.Formatting
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.ConfirmDialog
import com.vpsclaude.console.core.ui.ConnectionStatus
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.PillStyle
import com.vpsclaude.console.core.ui.SectionTitle
import com.vpsclaude.console.core.ui.VccCard
import com.vpsclaude.console.core.ui.VccTextField
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.ServerStats

@Composable
fun ServerDetailScreen(
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onStartSession: (Long) -> Unit,
    onOpenSessions: (Long) -> Unit,
    onOpenFiles: (Long) -> Unit,
    onManageHostKeys: () -> Unit,
    onManageClaude: (Long) -> Unit = {},
    viewModel: ServerDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    var confirmInstall by remember { mutableStateOf(false) }
    var showHostKey by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AppTopBar(
                title = state.profile?.name.orEmpty(),
                subtitle = state.profile?.endpointLabel,
                onBack = onBack,
                actions = {
                    IconButton(onClick = { onEdit(viewModel.serverId) }) {
                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.action_edit))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Vcc.colors.background,
    ) { padding ->
        when {
            state.notFound -> { ErrorState(stringResource(R.string.error_server_not_found), Modifier.padding(padding)); return@Scaffold }
            state.profile == null -> { LoadingState(Modifier.padding(padding)); return@Scaffold }
        }
        val conn = state.connection
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                VccCard(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter), highlighted = conn.isConnected) {
                    ConnectionStatus(conn)
                    Spacer(Modifier.size(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        when (conn) {
                            is ConnectionState.Connected -> {
                                PillButton(stringResource(R.string.action_new_claude_session), { onStartSession(viewModel.serverId) }, Modifier.weight(1f))
                                PillButton(stringResource(R.string.action_disconnect), viewModel::disconnect, style = PillStyle.Secondary)
                            }
                            is ConnectionState.HostKeyUnknown -> PillButton(stringResource(R.string.action_verify_host_key), { showHostKey = true }, Modifier.weight(1f))
                            is ConnectionState.HostKeyChanged -> PillButton(stringResource(R.string.action_view_warning), { showHostKey = true }, Modifier.weight(1f), style = PillStyle.Danger)
                            else -> PillButton(stringResource(R.string.action_connect), { viewModel.connect() }, Modifier.weight(1f), loading = conn.isBusy)
                        }
                    }
                    if (conn.isConnected) {
                        Row(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            PillButton(stringResource(R.string.tab_sessions), { onOpenSessions(viewModel.serverId) }, Modifier.weight(1f), style = PillStyle.Secondary)
                            PillButton(stringResource(R.string.tab_files), { onOpenFiles(viewModel.serverId) }, Modifier.weight(1f), style = PillStyle.Secondary)
                        }
                        PillButton(
                            stringResource(R.string.action_restore_chats), viewModel::restoreChats,
                            Modifier.fillMaxWidth().padding(top = Spacing.xs), style = PillStyle.Secondary, loading = state.restoring,
                        )
                        Text(stringResource(R.string.restore_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = Spacing.xxs))
                    }
                }

                if (conn.isConnected) {
                    SectionTitle(stringResource(R.string.section_health))
                    StatsCard(state.stats)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(stringResource(R.string.section_requirements), Modifier.weight(1f))
                        IconButton(onClick = { viewModel.probe(true) }, enabled = !state.probing) {
                            Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh), tint = Vcc.colors.textMuted)
                        }
                    }
                    VccCard(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter)) {
                        val caps = state.capabilities
                        when {
                            state.probing && caps == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = Vcc.colors.accent)
                            state.capabilitiesError != null -> Text(state.capabilitiesError!!.text(), color = Vcc.colors.danger, style = Vcc.type.body)
                            caps != null -> {
                                Requirement(
                                    ok = caps.tmux.installed, title = "tmux",
                                    detail = caps.tmux.version ?: stringResource(R.string.requirement_missing),
                                )
                                if (!caps.tmux.installed) {
                                    Text(
                                        stringResource(if (caps.canSudoWithoutPassword) R.string.tmux_install_hint else R.string.tmux_install_manual),
                                        style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(start = Spacing.xl, bottom = Spacing.xs),
                                    )
                                    if (caps.canSudoWithoutPassword) {
                                        PillButton(stringResource(R.string.action_install_tmux), { confirmInstall = true }, Modifier.padding(start = Spacing.xl, bottom = Spacing.sm),
                                            style = PillStyle.Secondary, loading = state.installingTmux)
                                    } else {
                                        CodeLine("sudo apt update && sudo apt install -y tmux")
                                    }
                                }
                                Requirement(
                                    ok = caps.claude.installed, title = "Claude Code",
                                    detail = caps.claude.version ?: stringResource(R.string.requirement_missing),
                                )
                                PillButton(stringResource(R.string.action_manage_claude), { onManageClaude(viewModel.serverId) },
                                    Modifier.padding(start = Spacing.xl, top = Spacing.xxs, bottom = Spacing.xs),
                                    style = if (caps.claude.installed) PillStyle.Secondary else PillStyle.Primary)
                                if (!caps.claude.installed) {
                                    Text(stringResource(R.string.claude_install_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(start = Spacing.xl))
                                } else if (!caps.claude.supportsStreamJson) {
                                    Text(stringResource(R.string.claude_outdated_hint), style = Vcc.type.metadata, color = Vcc.colors.warning, modifier = Modifier.padding(start = Spacing.xl))
                                }
                                caps.claude.path?.let { Text(it, style = Vcc.type.code, color = Vcc.colors.textMuted, modifier = Modifier.padding(start = Spacing.xl)) }
                                Spacer(Modifier.size(Spacing.xs))
                                Text(stringResource(R.string.home_directory, caps.homeDirectory), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
                            }
                        }
                    }

                    SectionTitle(stringResource(R.string.section_run_command))
                    Column(Modifier.padding(horizontal = Spacing.screenGutter), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        VccTextField(state.command, viewModel::setCommand, stringResource(R.string.field_command), placeholder = "uname -a", monospace = true)
                        Text(stringResource(R.string.run_command_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
                        PillButton(stringResource(R.string.action_run), viewModel::runCommand, enabled = state.command.isNotBlank(), loading = state.running)
                        state.lastOutput?.let { out ->
                            Text(stringResource(R.string.exit_code, out.exitCode?.toString() ?: "?"), style = Vcc.type.metadata,
                                color = if (out.exitCode == 0) Vcc.colors.success else Vcc.colors.danger)
                            SelectionContainer {
                                Text(
                                    (out.stdout + if (out.stderr.isNotEmpty()) "\n" + out.stderr else "").ifEmpty { stringResource(R.string.no_output) },
                                    style = Vcc.type.code,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(Shapes.small).background(Vcc.colors.codeBackground)
                                        .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(Spacing.sm),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmInstall) {
        ConfirmDialog(
            title = stringResource(R.string.install_tmux_title),
            message = stringResource(R.string.install_tmux_body),
            confirmLabel = stringResource(R.string.action_install),
            onConfirm = viewModel::installTmux,
            onDismiss = { confirmInstall = false },
            destructive = false,
        )
    }
    if (showHostKey) {
        when (val st = state.connection) {
            is ConnectionState.HostKeyUnknown -> TrustHostKeyDialog(st.challenge, { viewModel.trustAndConnect(st.challenge); showHostKey = false }, { showHostKey = false })
            is ConnectionState.HostKeyChanged -> HostKeyChangedDialog(st.challenge, st.expectedFingerprint, { showHostKey = false }, { showHostKey = false; onManageHostKeys() })
            else -> showHostKey = false
        }
    }
}

@Composable
private fun Requirement(ok: Boolean, title: String, detail: String) {
    Row(Modifier.padding(vertical = Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, contentDescription = null,
            tint = if (ok) Vcc.colors.success else Vcc.colors.warning, modifier = Modifier.size(IconSize.md),
        )
        Spacer(Modifier.size(Spacing.sm))
        Text(title, style = Vcc.type.bodyStrong, modifier = Modifier.weight(1f))
        Text(detail, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
    }
}

@Composable
private fun CodeLine(text: String) {
    SelectionContainer {
        Text(text, style = Vcc.type.code, modifier = Modifier.fillMaxWidth().padding(start = Spacing.xl, bottom = Spacing.sm)
            .clip(Shapes.small).background(Vcc.colors.codeBackground).padding(Spacing.xs))
    }
}

@Composable
private fun StatsCard(stats: ServerStats?) {
    VccCard(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter)) {
        if (stats == null) {
            Text(stringResource(R.string.stats_unavailable), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            return@VccCard
        }
        val memUsed = stats.memTotalBytes - stats.memAvailableBytes
        val diskUsed = stats.diskTotalBytes - stats.diskAvailableBytes
        Meter(stringResource(R.string.stat_memory), memUsed, stats.memTotalBytes)
        Meter(stringResource(R.string.stat_disk), diskUsed, stats.diskTotalBytes)
        Row(Modifier.padding(top = Spacing.xs)) {
            Text(stringResource(R.string.stat_load, "%.2f  %.2f  %.2f".format(stats.load1, stats.load5, stats.load15)), style = Vcc.type.metadata,
                color = Vcc.colors.textSecondary, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.stat_uptime, Formatting.uptime(stats.uptimeSeconds)), style = Vcc.type.metadata, color = Vcc.colors.textSecondary)
        }
    }
}

@Composable
private fun Meter(label: String, used: Long, total: Long) {
    val fraction = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(Modifier.padding(vertical = Spacing.xxs)) {
        Row {
            Text(label, style = Vcc.type.label, color = Vcc.colors.textSecondary, modifier = Modifier.weight(1f))
            Text("${Formatting.bytes(used)} / ${Formatting.bytes(total)}", style = Vcc.type.metadata, color = Vcc.colors.textMuted)
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(Shapes.pill),
            color = if (fraction > 0.9f) Vcc.colors.danger else Vcc.colors.accent,
            trackColor = Vcc.colors.border,
        )
    }
}
