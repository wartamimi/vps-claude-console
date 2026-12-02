package com.vpsclaude.console.feature.chat

import androidx.compose.animation.AnimatedContent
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
                        onCopied = { haptics.attention(); scope.launch { snackbar.showSnackbar(copied) } },
                        onApprove = { haptics.confirm(); viewModel.approve(it) },
                        onReject = { haptics.reject(); viewModel.reject(it) },
                    )
                    Composer(
                        text = input,
                        onText = viewModel::setInput,
                        canSend = s.canSend,
                        running = s.running,
                        blockedByPermission = s.pendingPermission != null,
                        onSend = { haptics.confirm(); viewModel.send() },
                        onStop = { haptics.reject(); viewModel.cancel() },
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
private fun MessageList(
    s: ChatUiState.Ready,
    modifier: Modifier,
    viewModel: ChatViewModel,
    onCopied: () -> Unit,
    onApprove: (com.vpsclaude.console.domain.model.ChatMessage) -> Unit,
    onReject: (com.vpsclaude.console.domain.model.ChatMessage) -> Unit,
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
            EmptyState(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.chat_empty_title), stringResource(R.string.chat_empty_body, s.conversation.projectPath))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(s.messages, key = { it.id }, contentType = { it.role }) { m ->
                Box(Modifier.animateItem(fadeInSpec = tween(220), placementSpec = spring(stiffness = Spring.StiffnessMediumLow), fadeOutSpec = tween(150))) {
                    ChatMessageItem(m, s.settings.showToolDetails, onApprove, onReject, viewModel::retry, onCopied)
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
    blockedByPermission: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val c = Vcc.colors
    Column(Modifier.fillMaxWidth().background(c.background).navigationBarsPadding().padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
        AnimatedVisibility(blockedByPermission) {
            Text(stringResource(R.string.chat_answer_permission_first), style = Vcc.type.metadata, color = c.warning,
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 4.dp))
        }
        Row(
            Modifier.fillMaxWidth().clip(Shapes.input).background(c.surfaceRaised).border(1.dp, c.border, Shapes.input)
                .padding(start = Spacing.md, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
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
                    val enabled = canSend && text.isNotBlank()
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
