package com.vpsclaude.console.feature.chat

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
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.vpsclaude.console.core.ui.AppTopBar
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
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val input by viewModel.input.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    val copied = stringResource(R.string.copied)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    val ready = state as? ChatUiState.Ready
    Scaffold(
        topBar = {
            AppTopBar(
                title = ready?.conversation?.title.orEmpty(),
                subtitle = ready?.conversation?.projectPath,
                onBack = onBack,
                actions = {
                    if (ready != null) {
                        val terminal = ready.conversation.mode == ChatMode.TERMINAL
                        IconButton(onClick = { viewModel.setMode(if (terminal) ChatMode.STRUCTURED else ChatMode.TERMINAL) }) {
                            Icon(
                                if (terminal) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Terminal,
                                contentDescription = stringResource(if (terminal) R.string.mode_switch_to_chat else R.string.mode_switch_to_terminal),
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.action_more)) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; renaming = true })
                            }
                        }
                    }
                },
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
                        onCopied = { scope.launch { snackbar.showSnackbar(copied) } },
                    )
                    Composer(
                        text = input,
                        onText = viewModel::setInput,
                        canSend = s.canSend,
                        running = s.running,
                        blockedByPermission = s.pendingPermission != null,
                        onSend = viewModel::send,
                        onStop = viewModel::cancel,
                    )
                }
            }
        }
    }

    if (renaming && ready != null) {
        var title by remember { mutableStateOf(ready.conversation.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { VccTextField(title, { title = it }, stringResource(R.string.field_title)) },
            confirmButton = { TextButton(onClick = { viewModel.rename(title); renaming = false }, enabled = title.isNotBlank()) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.action_cancel)) } },
            containerColor = Vcc.colors.surfaceRaised,
        )
    }
}

@Composable
private fun MessageList(s: ChatUiState.Ready, modifier: Modifier, viewModel: ChatViewModel, onCopied: () -> Unit) {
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
            EmptyState(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.chat_empty_title), stringResource(R.string.chat_empty_body, s.conversation.projectPath))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(s.messages, key = { it.id }, contentType = { it.role }) { m ->
                ChatMessageItem(m, s.settings.showToolDetails, viewModel::approve, viewModel::reject, viewModel::retry, onCopied)
            }
            if (s.running && s.messages.lastOrNull()?.status != com.vpsclaude.console.domain.model.MessageStatus.STREAMING) {
                item(key = "working") { TypingIndicator(Modifier.padding(horizontal = Spacing.screenGutter)) }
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
    blockedByPermission: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Vcc.colors.background).navigationBarsPadding().padding(Spacing.xs)) {
        if (blockedByPermission) {
            Text(stringResource(R.string.chat_answer_permission_first), style = Vcc.type.metadata, color = Vcc.colors.warning,
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                value = text,
                onValueChange = onText,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp, max = 200.dp),
                placeholder = { Text(stringResource(R.string.chat_input_hint), color = Vcc.colors.textMuted) },
                textStyle = Vcc.type.body,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = Shapes.input,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Vcc.colors.accent, unfocusedBorderColor = Vcc.colors.border,
                    focusedContainerColor = Vcc.colors.surface, unfocusedContainerColor = Vcc.colors.surface,
                ),
            )
            Spacer(Modifier.size(Spacing.xs))
            if (running) {
                FilledIconButton(
                    onClick = onStop, modifier = Modifier.size(52.dp), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Vcc.colors.danger, contentColor = Vcc.colors.background),
                ) { Icon(Icons.Filled.Stop, stringResource(R.string.action_stop)) }
            } else {
                FilledIconButton(
                    onClick = onSend, enabled = canSend && text.isNotBlank(), modifier = Modifier.size(52.dp), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Vcc.colors.buttonPrimary, contentColor = Vcc.colors.buttonText),
                ) { Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.action_send)) }
            }
        }
    }
}
