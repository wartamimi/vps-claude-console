package com.vpsclaude.console.feature.sessions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.ListRow
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.SectionTitle
import com.vpsclaude.console.core.ui.VccTextField

@Composable
fun NewSessionScreen(
    onBack: () -> Unit,
    onStarted: (String) -> Unit,
    viewModel: NewSessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recentDirectories.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    LaunchedEffect(Unit) { viewModel.started.collect(onStarted) }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.new_session_title), onBack = onBack, subtitle = stringResource(R.string.new_session_subtitle)) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Vcc.colors.background,
        bottomBar = {
            Column(Modifier.fillMaxWidth().imePadding().padding(Spacing.screenGutter), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                VccTextField(state.manualPath, viewModel::setManualPath, stringResource(R.string.field_project_dir), monospace = true)
                PillButton(
                    stringResource(R.string.action_start_claude_here), { viewModel.start(state.manualPath) },
                    Modifier.fillMaxWidth(), enabled = state.manualPath.isNotBlank(), loading = state.starting,
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Vcc.colors.accent)
            val err = state.error
            if (err != null && state.path == null) {
                ErrorState(err.text()); return@Column
            }
            LazyColumn(Modifier.weight(1f)) {
                if (recent.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.recent_directories), Modifier.padding(top = Spacing.xs)) }
                    items(recent, key = { "recent:$it" }) { dir ->
                        ListRow(dir, icon = Icons.Outlined.History, onClick = { viewModel.open(dir) }) {
                            IconButton(onClick = { viewModel.start(dir) }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = stringResource(R.string.action_start_in, dir), tint = Vcc.colors.accent)
                            }
                        }
                    }
                    item { HorizontalDivider(color = Vcc.colors.border, modifier = Modifier.padding(vertical = Spacing.xs)) }
                }
                item {
                    Row(Modifier.padding(start = Spacing.screenGutter, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.path.orEmpty(), style = Vcc.type.code, color = Vcc.colors.textSecondary, maxLines = 1,
                            overflow = TextOverflow.StartEllipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = viewModel::up, enabled = state.path != null && state.path != "/") {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = stringResource(R.string.action_parent_folder))
                        }
                    }
                }
                if (err != null) item { Text(err.text(), color = Vcc.colors.danger, style = Vcc.type.metadata, modifier = Modifier.padding(horizontal = Spacing.screenGutter)) }
                if (!state.loading && state.entries.isEmpty() && err == null) {
                    item { Text(stringResource(R.string.no_subfolders), style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(Spacing.screenGutter)) }
                }
                items(state.entries, key = { it.path }) { dir ->
                    ListRow(dir.name, icon = Icons.Outlined.Folder, onClick = { viewModel.open(dir.path) })
                }
            }
        }
    }
}
