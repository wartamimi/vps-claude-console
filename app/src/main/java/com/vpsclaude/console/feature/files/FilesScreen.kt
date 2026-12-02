package com.vpsclaude.console.feature.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.vpsclaude.console.core.ui.ListRow
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.ScreenHeader
import com.vpsclaude.console.core.ui.ServerPicker
import com.vpsclaude.console.core.ui.VccTextField
import com.vpsclaude.console.domain.model.RemoteFile

@Composable
fun FilesScreen(
    onPreview: (serverId: Long, path: String) -> Unit,
    onAddServer: () -> Unit,
    viewModel: FilesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }

    var newFolder by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<RemoteFile?>(null) }
    var deleting by remember { mutableStateOf<RemoteFile?>(null) }
    var downloading by remember { mutableStateOf<RemoteFile?>(null) }

    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::upload) }
    val downloadTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val f = downloading
        downloading = null
        if (uri != null && f != null) viewModel.download(f, uri)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(stringResource(R.string.tab_files), state.browser.path) {
                if (state.connected) {
                    IconButton(onClick = viewModel::toggleHidden) {
                        Icon(if (state.showHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            stringResource(if (state.showHidden) R.string.action_hide_hidden else R.string.action_show_hidden), tint = Vcc.colors.textSecondary)
                    }
                    IconButton(onClick = { newFolder = true }, enabled = state.browser.path != null) {
                        Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.action_new_folder), tint = Vcc.colors.textSecondary)
                    }
                    IconButton(onClick = { uploadPicker.launch(arrayOf("*/*")) }, enabled = state.browser.path != null && state.transfer == null) {
                        Icon(Icons.Outlined.UploadFile, stringResource(R.string.action_upload), tint = Vcc.colors.textSecondary)
                    }
                }
            }
            ServerPicker(state.servers, state.selectedServerId, viewModel::select, Modifier.padding(bottom = Spacing.xs))
            state.transfer?.let { t ->
                Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter, vertical = Spacing.xxs)) {
                    Text(stringResource(if (t.upload) R.string.uploading else R.string.downloading, t.name), style = Vcc.type.metadata, color = Vcc.colors.textSecondary)
                    if (t.total > 0) LinearProgressIndicator(progress = { (t.done.toFloat() / t.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = Vcc.colors.accent)
                    else LinearProgressIndicator(Modifier.fillMaxWidth(), color = Vcc.colors.accent)
                }
            }
            when {
                state.selectedServerId == null -> EmptyState(Icons.Outlined.FolderOff, stringResource(R.string.no_servers_title),
                    stringResource(R.string.no_servers_body), actionLabel = stringResource(R.string.action_add_server), onAction = onAddServer)
                !state.connected -> EmptyState(Icons.Outlined.LinkOff, stringResource(R.string.not_connected_title),
                    stringResource(R.string.not_connected_body), actionLabel = stringResource(R.string.action_connect), onAction = viewModel::connect)
                state.browser.path == null && state.browser.error != null -> ErrorState(state.browser.error!!.text(), onRetry = viewModel::refresh)
                state.browser.path == null -> LoadingState()
                else -> {
                    VccTextField(state.query, viewModel::setQuery, stringResource(R.string.field_search_folder),
                        Modifier.padding(horizontal = Spacing.screenGutter), trailing = { Icon(Icons.Outlined.Search, null) })
                    if (state.browser.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = Spacing.xxs), color = Vcc.colors.accent)
                    state.browser.error?.let { Text(it.text(), color = Vcc.colors.danger, style = Vcc.type.metadata, modifier = Modifier.padding(horizontal = Spacing.screenGutter)) }
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 128.dp)) {
                        if (state.browser.path != "/") item(key = "..") {
                            ListRow("..", icon = Icons.Outlined.ArrowUpward, onClick = viewModel::up, subtitle = stringResource(R.string.action_parent_folder))
                        }
                        if (state.visibleEntries.isEmpty() && !state.browser.loading) item(key = "empty") {
                            Text(stringResource(if (state.query.isBlank()) R.string.folder_empty else R.string.no_matches),
                                style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(Spacing.screenGutter))
                        }
                        items(state.visibleEntries, key = { it.path }) { f ->
                            FileRow(
                                f,
                                onClick = { if (f.isDirectory) viewModel.open(f.path) else state.selectedServerId?.let { onPreview(it, f.path) } },
                                onDownload = { downloading = f; downloadTarget.launch(f.name) },
                                onRename = { renaming = f },
                                onDelete = { deleting = f },
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(start = Spacing.md, end = Spacing.md, bottom = 104.dp))
    }

    if (newFolder) NameDialog(stringResource(R.string.action_new_folder), "", { viewModel.mkdir(it) }, { newFolder = false })
    renaming?.let { f -> NameDialog(stringResource(R.string.action_rename), f.name, { viewModel.rename(f, it) }, { renaming = null }) }
    deleting?.let { f ->
        ConfirmDialog(
            title = stringResource(if (f.isDirectory) R.string.delete_folder_title else R.string.delete_file_title),
            message = stringResource(if (f.isDirectory) R.string.delete_folder_body else R.string.delete_file_body, f.path),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { viewModel.delete(f) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun FileRow(f: RemoteFile, onClick: () -> Unit, onDownload: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val meta = buildString {
        if (!f.isDirectory) append(Formatting.bytes(f.size)).append("  ·  ")
        f.permissions?.let { append(it).append("  ·  ") }
        append(Formatting.relativeTime(f.modifiedEpochSec?.times(1000)).orEmpty())
    }
    ListRow(
        title = f.name + if (f.isSymlink) " →" else "",
        subtitle = meta,
        icon = if (f.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
        onClick = onClick,
    ) {
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.action_more_for, f.name), tint = Vcc.colors.textMuted) }
            DropdownMenu(menu, { menu = false }) {
                if (!f.isDirectory) DropdownMenuItem(text = { Text(stringResource(R.string.action_download)) }, onClick = { menu = false; onDownload() })
                DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text(stringResource(R.string.action_delete), color = Vcc.colors.danger) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val valid = runCatching { FilesViewModel.validName(name) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            VccTextField(name, { name = it }, stringResource(R.string.field_name), monospace = true,
                isError = name.isNotEmpty() && !valid, supporting = if (name.isNotEmpty() && !valid) stringResource(R.string.validation_file_name) else null)
        },
        confirmButton = { TextButton(onClick = { onConfirm(name); onDismiss() }, enabled = valid) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        containerColor = Vcc.colors.surfaceRaised,
    )
}
