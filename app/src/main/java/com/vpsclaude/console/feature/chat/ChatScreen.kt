package com.vpsclaude.console.feature.chat

import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.text.style.TextOverflow
import com.vpsclaude.console.core.ui.ChoiceChips
import com.vpsclaude.console.core.ui.ListRow
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.PillStyle
import com.vpsclaude.console.domain.model.PermissionMode
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import com.vpsclaude.console.core.ui.rememberHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.UserMessages
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.ConnectionStatus
import com.vpsclaude.console.core.ui.EmptyState
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.VccTextField
import com.vpsclaude.console.domain.model.ChatMode
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.feature.terminal.TerminalPane
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onManageHostKeys: () -> Unit,
    onManageClaude: (Long) -> Unit = {},
    onOpenChat: (String) -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val input by viewModel.input.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    LaunchedEffect(Unit) { viewModel.openChat.collect { onOpenChat(it) } }
    val copied = stringResource(R.string.copied)
    val haptics = rememberHaptics()
    val readyState = state as? ChatUiState.Ready
    // Feel when Claude finishes or needs you, even with eyes elsewhere.
    var wasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(readyState?.running) {
        val running = readyState?.running ?: return@LaunchedEffect
        if (wasRunning && !running) haptics.confirm()
        wasRunning = running
    }
    val pendingId = readyState?.pendingPermission?.id
    LaunchedEffect(pendingId) { if (pendingId != null) haptics.attention() }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var sessionSheet by remember { mutableStateOf(false) }
    var filePicker by remember { mutableStateOf(false) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment ?: "file"
            viewModel.attach(name) { context.contentResolver.openInputStream(uri) }
        }
    }

    val ready = state as? ChatUiState.Ready
    Scaffold(
        topBar = {
            ChatTopBar(
                ready = ready,
                onBack = onBack,
                onOpenSettings = { sessionSheet = true },
                menuOpen = menu,
                onMenu = { menu = it },
                onRename = { renaming = true },
                onNewChat = viewModel::newChatHere,
                onToggleTerminal = {
                    ready?.let { viewModel.setMode(if (it.conversation.mode == ChatMode.TERMINAL) ChatMode.STRUCTURED else ChatMode.TERMINAL) }
                },
                onManageClaude = { ready?.let { onManageClaude(it.conversation.serverId) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Vcc.colors.background,
    ) { padding ->
        when (val s = state) {
            ChatUiState.Loading -> LoadingState(Modifier.padding(padding))
            ChatUiState.NotFound -> ErrorState(stringResource(R.string.error_conversation_not_found), Modifier.padding(padding))
            is ChatUiState.Ready -> Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
                ConnectionBanner(s.connection, onReconnect = viewModel::reconnect, onManageHostKeys = onManageHostKeys)
                ChatInfoBar(s, onClick = { sessionSheet = true })
                if (s.conversation.mode == ChatMode.TERMINAL) {
                    TerminalPane(
                        serverId = s.conversation.serverId,
                        session = s.conversation.tmuxSession,
                        enabled = s.connection.isConnected,
                        modifier = Modifier.weight(1f).navigationBarsPadding(),
                    )
                } else {
                    MessageList(
                        s, Modifier.weight(1f), viewModel,
                        onCopied = { haptics.attention(); scope.launch { snackbar.showSnackbar(copied) } },
                        onApprove = { m, forChat -> haptics.confirm(); viewModel.approve(m, forChat) },
                        onReject = { haptics.reject(); viewModel.reject(it) },
                        onSuggestion = { viewModel.setInput(it) },
                        onFixSignIn = { onManageClaude(s.conversation.serverId) },
                    )
                    val defaults = listOf(
                        stringResource(R.string.prompt_explain_project), stringResource(R.string.prompt_run_tests),
                        stringResource(R.string.prompt_fix_errors), stringResource(R.string.prompt_commit),
                    )
                    Composer(
                        text = input,
                        onText = viewModel::setInput,
                        canSend = s.canSend,
                        running = s.running,
                        uploading = s.uploading,
                        blockedByPermission = s.pendingPermission != null,
                        prompts = s.settings.savedPrompts ?: defaults,
                        onSend = { haptics.confirm(); viewModel.send() },
                        onStop = { haptics.reject(); viewModel.cancel() },
                        onAttachFromPhone = { pickFile.launch("*/*") },
                        onPickProjectFile = { filePicker = true },
                        onSessionSettings = { viewModel.setInput(""); sessionSheet = true },
                        onNewChat = { viewModel.setInput(""); viewModel.newChatHere() },
                        onTerminal = { viewModel.setInput(""); viewModel.setMode(ChatMode.TERMINAL) },
                        onManageClaude = { viewModel.setInput(""); onManageClaude(s.conversation.serverId) },
                    )
                }
            }
        }
    }

    if (renaming && ready != null) {
        var title by remember { mutableStateOf(ready.conversation.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.action_rename), style = Vcc.type.sectionTitle) },
            text = { VccTextField(title, { title = it }, stringResource(R.string.field_title)) },
            confirmButton = { TextButton(onClick = { viewModel.rename(title); renaming = false }, enabled = title.isNotBlank()) { Text(stringResource(R.string.action_save), color = Vcc.colors.accent) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.action_cancel), color = Vcc.colors.textSecondary) } },
            containerColor = Vcc.colors.surfaceRaised,
            shape = Shapes.panel,
        )
    }
    if (sessionSheet && ready != null) {
        SessionSettingsSheet(
            ready = ready,
            onDismiss = { sessionSheet = false },
            onSave = { model, mode -> viewModel.updateChatSettings(model, mode) },
            onClearAllowed = viewModel::clearAllowedTools,
            onNewChat = { sessionSheet = false; viewModel.newChatHere() },
            onRename = { sessionSheet = false; renaming = true },
        )
    }
    if (filePicker && ready != null) {
        ProjectFilePicker(viewModel, onPick = { viewModel.insertReference(it); filePicker = false }, onDismiss = { filePicker = false })
    }
}

@Composable
private fun ChatTopBar(
    ready: ChatUiState.Ready?,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    onRename: () -> Unit,
    onNewChat: () -> Unit,
    onToggleTerminal: () -> Unit,
    onManageClaude: () -> Unit,
) {
    val c = Vcc.colors
    Row(
        Modifier.fillMaxWidth().background(c.background).statusBarsPadding().heightIn(min = 64.dp).padding(end = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), tint = c.textPrimary) }
        Column(
            Modifier.weight(1f).clip(Shapes.small).clickable(enabled = ready != null, onClickLabel = stringResource(R.string.session_settings), onClick = onOpenSettings)
                .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
        ) {
            Text(ready?.conversation?.title.orEmpty(), style = Vcc.type.cardTitle, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (ready != null) Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectionStatus(ready.connection, compact = true)
                Spacer(Modifier.size(6.dp))
                Text(
                    listOf(ready.serverName, ready.conversation.projectPath).filter { it.isNotBlank() }.joinToString("  ·  "),
                    style = Vcc.type.metadata, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (ready != null) {
            val terminal = ready.conversation.mode == ChatMode.TERMINAL
            if (terminal) {
                IconButton(onClick = onToggleTerminal) { Icon(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.mode_switch_to_chat), tint = c.textSecondary) }
            }
            Box {
                IconButton(onClick = { onMenu(true) }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.action_more), tint = c.textSecondary) }
                DropdownMenu(menuOpen, { onMenu(false) }, containerColor = c.surfaceRaised, shape = Shapes.card) {
                    MenuRow(Icons.Outlined.Tune, R.string.session_settings) { onMenu(false); onOpenSettings() }
                    MenuRow(Icons.Outlined.AddComment, R.string.action_new_chat_here) { onMenu(false); onNewChat() }
                    MenuRow(Icons.Outlined.DriveFileRenameOutline, R.string.action_rename) { onMenu(false); onRename() }
                    MenuRow(Icons.Outlined.SettingsSuggest, R.string.action_manage_claude) { onMenu(false); onManageClaude() }
                    HorizontalDivider(color = c.border)
                    MenuRow(if (terminal) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Terminal,
                        if (terminal) R.string.mode_switch_to_chat else R.string.action_terminal_advanced) { onMenu(false); onToggleTerminal() }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label), style = Vcc.type.body, color = Vcc.colors.textPrimary) },
        leadingIcon = { Icon(icon, null, tint = Vcc.colors.textSecondary, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

/** Branch, model and mode at a glance; tapping opens the chat settings. */
@Composable
private fun ChatInfoBar(s: ChatUiState.Ready, onClick: () -> Unit) {
    val items = buildList {
        s.git?.let { add(Icons.Outlined.AccountTree to (it.branch + if (it.changedFiles > 0) "  ±${it.changedFiles}" else "")) }
        add(Icons.Outlined.Memory to (s.conversation.model ?: stringResource(R.string.model_default)))
        add(Icons.Outlined.Shield to stringResource(permissionModeLabel(s.conversation.permissionMode)))
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.screenGutter, vertical = Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        items.forEach { (icon, text) ->
            Row(
                Modifier.clip(Shapes.pill).border(1.dp, Vcc.colors.border, Shapes.pill).clickable(onClick = onClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(14.dp), tint = Vcc.colors.textMuted)
                Spacer(Modifier.size(5.dp))
                Text(text, style = Vcc.type.metadata, color = Vcc.colors.textSecondary, maxLines = 1)
            }
        }
    }
}

fun permissionModeLabel(mode: PermissionMode) = when (mode) {
    PermissionMode.DEFAULT -> R.string.permission_mode_default
    PermissionMode.PLAN -> R.string.permission_mode_plan
    PermissionMode.ACCEPT_EDITS -> R.string.permission_mode_accept_edits
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionSettingsSheet(
    ready: ChatUiState.Ready,
    onDismiss: () -> Unit,
    onSave: (String?, PermissionMode) -> Unit,
    onClearAllowed: () -> Unit,
    onNewChat: () -> Unit,
    onRename: () -> Unit,
) {
    val conv = ready.conversation
    var model by remember(conv.id) { mutableStateOf(conv.model.orEmpty()) }
    var mode by remember(conv.id) { mutableStateOf(conv.permissionMode) }
    ModalBottomSheet(onDismissRequest = { onSave(model, mode); onDismiss() }, containerColor = Vcc.colors.surfaceRaised, shape = Shapes.sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screenGutter).padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(stringResource(R.string.session_settings), style = Vcc.type.sectionTitle, color = Vcc.colors.textPrimary)
            ready.git?.let {
                Text(stringResource(R.string.git_status, it.branch, it.changedFiles), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }

            Text(stringResource(R.string.permission_mode_title), style = Vcc.type.label, color = Vcc.colors.textMuted)
            ChoiceChips(
                PermissionMode.entries.map { it to stringResource(permissionModeLabel(it)) },
                mode, { mode = it; onSave(model, it) },
            )
            Text(stringResource(when (mode) {
                PermissionMode.DEFAULT -> R.string.permission_mode_default_body
                PermissionMode.PLAN -> R.string.permission_mode_plan_body
                PermissionMode.ACCEPT_EDITS -> R.string.permission_mode_accept_edits_body
            }), style = Vcc.type.metadata, color = Vcc.colors.textSecondary)

            Text(stringResource(R.string.field_model), style = Vcc.type.label, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = Spacing.xs))
            VccTextField(model, { model = it }, stringResource(R.string.field_model), monospace = true,
                placeholder = stringResource(R.string.model_default), supporting = stringResource(R.string.model_hint))
            ChoiceChips(
                listOf("" to stringResource(R.string.model_default), "opus" to "Opus", "sonnet" to "Sonnet", "haiku" to "Haiku"),
                model.takeIf { it in listOf("", "opus", "sonnet", "haiku") } ?: "\u0000", { model = it; onSave(it, mode) },
            )

            if (conv.allowedTools.isNotEmpty()) {
                Text(stringResource(R.string.allowed_for_chat), style = Vcc.type.label, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = Spacing.xs))
                conv.allowedTools.forEach {
                    Text(it, style = Vcc.type.code.copy(fontSize = Vcc.type.metadata.fontSize), color = Vcc.colors.textSecondary,
                        modifier = Modifier.fillMaxWidth().clip(Shapes.small).background(Vcc.colors.codeBackground).padding(Spacing.xs))
                }
                PillButton(stringResource(R.string.action_clear_allowed), onClearAllowed, style = PillStyle.Secondary)
            }

            HorizontalDivider(color = Vcc.colors.border, modifier = Modifier.padding(vertical = Spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PillButton(stringResource(R.string.action_new_chat_here), onNewChat, Modifier.weight(1f), style = PillStyle.Secondary, icon = Icons.Outlined.AddComment)
                PillButton(stringResource(R.string.action_rename), onRename, style = PillStyle.Secondary)
            }
            PillButton(stringResource(R.string.action_done), { onSave(model, mode); onDismiss() }, Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectFilePicker(viewModel: ChatViewModel, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var root by remember { mutableStateOf<String?>(null) }
    var path by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<com.vpsclaude.console.domain.model.RemoteFile>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { root = viewModel.projectRoot(); path = root; if (root == null) failed = true }
    LaunchedEffect(path) {
        val p = path ?: return@LaunchedEffect
        entries = null
        entries = runCatching { viewModel.listFiles(p) }.onFailure { failed = true }.getOrNull()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Vcc.colors.surfaceRaised, shape = Shapes.sheet) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            Row(Modifier.padding(horizontal = Spacing.screenGutter), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.pick_project_file), style = Vcc.type.sectionTitle, color = Vcc.colors.textPrimary)
                    val r = root
                    val shown = if (r != null && path != null) path!!.removePrefix(r).ifEmpty { "/" } else ""
                    Text(shown, style = Vcc.type.code.copy(fontSize = Vcc.type.metadata.fontSize), color = Vcc.colors.textMuted, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
                if (path != null && path != root) {
                    TextButton(onClick = { path = path!!.substringBeforeLast('/').ifEmpty { "/" } }) { Text(stringResource(R.string.action_up), color = Vcc.colors.accent) }
                }
            }
            when {
                failed -> Text(stringResource(R.string.error_generic), style = Vcc.type.body, color = Vcc.colors.textMuted, modifier = Modifier.padding(Spacing.screenGutter))
                entries == null -> LoadingState(Modifier.heightIn(max = 160.dp))
                else -> LazyColumn(Modifier.fillMaxWidth()) {
                    items(entries!!, key = { it.path }) { f ->
                        ListRow(
                            f.name,
                            icon = if (f.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                            onClick = {
                                if (f.isDirectory) path = f.path
                                else root?.let { r -> onPick(f.path.removePrefix(r).trimStart('/')) }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.size(Spacing.lg))
        }
    }
}

@Composable
private fun MessageList(
    s: ChatUiState.Ready,
    modifier: Modifier,
    viewModel: ChatViewModel,
    onCopied: () -> Unit,
    onApprove: (com.vpsclaude.console.domain.model.ChatMessage, Boolean) -> Unit,
    onReject: (com.vpsclaude.console.domain.model.ChatMessage) -> Unit,
    onSuggestion: (String) -> Unit,
    onFixSignIn: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || last.index >= info.totalItemsCount - 2
        }
    }
    val lastContentLength = s.messages.lastOrNull()?.content?.length ?: 0
    // Follow new output only when the user is already at the bottom, so reading history isn't interrupted.
    LaunchedEffect(s.messages.size, lastContentLength, s.running) {
        if (s.settings.autoScroll && atBottom && s.messages.isNotEmpty()) listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
    }
    LaunchedEffect(Unit) { if (s.messages.isNotEmpty()) listState.scrollToItem(s.messages.size) }

    Box(modifier) {
        if (s.messages.isEmpty()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                EmptyState(Icons.Outlined.AutoAwesome, stringResource(R.string.chat_empty_title), stringResource(R.string.chat_empty_body, s.conversation.projectPath))
                listOf(R.string.suggest_explain, R.string.suggest_find_bugs, R.string.suggest_add_tests, R.string.suggest_readme).forEach { res ->
                    val text = stringResource(res)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter, vertical = Spacing.xxs).clip(Shapes.card)
                            .border(1.dp, Vcc.colors.border, Shapes.card).clickable { onSuggestion(text) }.padding(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text, style = Vcc.type.body, color = Vcc.colors.textPrimary, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.NorthWest, null, Modifier.size(16.dp), tint = Vcc.colors.textMuted)
                    }
                }
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(s.messages, key = { it.id }, contentType = { it.role }) { m ->
                Box(Modifier.animateItem(fadeInSpec = tween(220), placementSpec = spring(stiffness = Spring.StiffnessMediumLow), fadeOutSpec = tween(150))) {
                    ChatMessageItem(m, s.settings.showToolDetails, onApprove, onReject, viewModel::retry, onCopied, onFixSignIn)
                }
            }
            if (s.running && s.messages.lastOrNull()?.status != com.vpsclaude.console.domain.model.MessageStatus.STREAMING) {
                item(key = "working") { TypingIndicator(Modifier.animateItem().padding(horizontal = Spacing.screenGutter)) }
            }
        }
        if (!atBottom) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) } },
                modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.md),
                containerColor = Vcc.colors.surfaceRaised,
                contentColor = Vcc.colors.textPrimary,
            ) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.action_scroll_to_bottom)) }
        }
    }
}

@Composable
private fun ConnectionBanner(state: ConnectionState, onReconnect: () -> Unit, onManageHostKeys: () -> Unit) {
    if (state.isConnected) return
    Row(
        Modifier.fillMaxWidth().background(Vcc.colors.surfaceRaised).padding(horizontal = Spacing.screenGutter, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConnectionStatus(state, Modifier.weight(1f))
        when (state) {
            is ConnectionState.HostKeyChanged, is ConnectionState.HostKeyUnknown ->
                TextButton(onClick = onManageHostKeys) { Text(stringResource(R.string.host_key_manage)) }
            ConnectionState.Connecting, is ConnectionState.Reconnecting -> Unit
            else -> TextButton(onClick = onReconnect) { Text(stringResource(R.string.action_reconnect)) }
        }
    }
    if (state is ConnectionState.Error) {
        Text(stringResource(UserMessages.forKind(state.kind)), style = Vcc.type.metadata, color = Vcc.colors.textMuted,
            modifier = Modifier.fillMaxWidth().background(Vcc.colors.surfaceRaised).padding(horizontal = Spacing.screenGutter, vertical = 2.dp))
    }
}

@Composable
private fun Composer(
    text: String,
    onText: (String) -> Unit,
    canSend: Boolean,
    running: Boolean,
    uploading: Boolean,
    blockedByPermission: Boolean,
    prompts: List<String>,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachFromPhone: () -> Unit,
    onPickProjectFile: () -> Unit,
    onSessionSettings: () -> Unit,
    onNewChat: () -> Unit,
    onTerminal: () -> Unit,
    onManageClaude: () -> Unit,
) {
    val c = Vcc.colors
    var attachMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(c.background).navigationBarsPadding().padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
        AnimatedVisibility(blockedByPermission) {
            Text(stringResource(R.string.chat_answer_permission_first), style = Vcc.type.metadata, color = c.warning,
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 4.dp))
        }
        // Typing "/" offers the app's own actions; Claude's slash commands do not work in this mode.
        AnimatedVisibility(text == "/") {
            Column(Modifier.fillMaxWidth().padding(bottom = Spacing.xs).clip(Shapes.card).background(c.surfaceRaised).border(1.dp, c.border, Shapes.card)) {
                SlashRow(Icons.Outlined.Tune, R.string.session_settings, onSessionSettings)
                SlashRow(Icons.Outlined.AddComment, R.string.action_new_chat_here, onNewChat)
                SlashRow(Icons.Outlined.AttachFile, R.string.action_attach_from_phone) { onText(""); onAttachFromPhone() }
                SlashRow(Icons.Outlined.AlternateEmail, R.string.pick_project_file) { onText(""); onPickProjectFile() }
                SlashRow(Icons.Outlined.SettingsSuggest, R.string.action_manage_claude, onManageClaude)
                SlashRow(Icons.Outlined.Terminal, R.string.action_terminal_advanced, onTerminal)
            }
        }
        AnimatedVisibility(text.isEmpty() && canSend && prompts.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                prompts.forEach { p ->
                    Text(p, style = Vcc.type.metadata, color = c.textSecondary, maxLines = 1,
                        modifier = Modifier.clip(Shapes.pill).border(1.dp, c.border, Shapes.pill).clickable { onText(p) }
                            .padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(Shapes.input).background(c.surfaceRaised).border(1.dp, c.border, Shapes.input)
                .padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box {
                IconButton(onClick = { attachMenu = true }, enabled = !uploading, modifier = Modifier.size(44.dp)) {
                    if (uploading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.accent)
                    else Icon(Icons.Outlined.Add, stringResource(R.string.action_attach), tint = c.textSecondary)
                }
                DropdownMenu(attachMenu, { attachMenu = false }, containerColor = c.surfaceRaised, shape = Shapes.card) {
                    MenuRow(Icons.Outlined.AttachFile, R.string.action_attach_from_phone) { attachMenu = false; onAttachFromPhone() }
                    MenuRow(Icons.Outlined.AlternateEmail, R.string.pick_project_file) { attachMenu = false; onPickProjectFile() }
                }
            }
            Box(Modifier.weight(1f).heightIn(min = 44.dp).padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(stringResource(R.string.chat_input_hint), style = Vcc.type.body, color = c.textMuted)
                BasicTextField(
                    value = text,
                    onValueChange = onText,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                    textStyle = Vcc.type.body.copy(color = c.textPrimary),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
            Spacer(Modifier.size(Spacing.xs))
            AnimatedContent(
                targetState = running,
                transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
                label = "sendStop",
            ) { isRunning ->
                if (isRunning) {
                    FilledIconButton(
                        onClick = onStop, modifier = Modifier.size(44.dp), shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.danger, contentColor = c.background),
                    ) { Icon(Icons.Filled.Stop, stringResource(R.string.action_stop)) }
                } else {
                    val enabled = canSend && text.isNotBlank() && text != "/"
                    FilledIconButton(
                        onClick = onSend, enabled = enabled, modifier = Modifier.size(44.dp), shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = c.accent, contentColor = c.background,
                            disabledContainerColor = c.border, disabledContentColor = c.textMuted,
                        ),
                    ) { Icon(Icons.Filled.ArrowUpward, stringResource(R.string.action_send)) }
                }
            }
        }
    }
}

@Composable
private fun SlashRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = Vcc.colors.textSecondary)
        Spacer(Modifier.size(Spacing.sm))
        Text(stringResource(label), style = Vcc.type.body, color = Vcc.colors.textPrimary)
    }
}
