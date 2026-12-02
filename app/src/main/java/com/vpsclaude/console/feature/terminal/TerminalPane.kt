package com.vpsclaude.console.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.TerminalOutput
import com.vpsclaude.console.domain.repository.TerminalKey

/** The quick keys asked for by the spec, in the order people reach for them. */
private val quickKeys: List<Pair<Int, (TerminalViewModel) -> Unit>> = listOf(
    R.string.key_enter to { vm -> vm.key(TerminalKey.ENTER) },
    R.string.key_esc to { vm -> vm.key(TerminalKey.ESCAPE) },
    R.string.key_ctrl_c to { vm -> vm.key(TerminalKey.CTRL_C) },
    R.string.key_y to { vm -> vm.type("y") },
    R.string.key_n to { vm -> vm.type("n") },
    R.string.key_ctrl_d to { vm -> vm.key(TerminalKey.CTRL_D) },
    R.string.key_tab to { vm -> vm.key(TerminalKey.TAB) },
    R.string.key_up to { vm -> vm.key(TerminalKey.UP) },
    R.string.key_down to { vm -> vm.key(TerminalKey.DOWN) },
)

@Composable
fun TerminalPane(
    serverId: Long,
    session: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    viewModel: TerminalViewModel = hiltViewModel(key = "terminal:$serverId:$session"),
) {
    viewModel.bind(serverId, session)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, enabled) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> if (enabled) viewModel.startPolling()
                Lifecycle.Event.ON_PAUSE -> viewModel.stopPolling()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) viewModel.startPolling()
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.stopPolling()
        }
    }

    Column(modifier) {
        TerminalOutput(
            state.screen,
            Modifier.weight(1f).fillMaxWidth().background(Vcc.colors.codeBackground).padding(horizontal = Spacing.xs),
        )
        state.error?.let {
            Text(it.text(), style = Vcc.type.metadata, color = Vcc.colors.danger, modifier = Modifier.padding(horizontal = Spacing.screenGutter, vertical = Spacing.xxs))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            quickKeys.forEach { (label, action) ->
                AssistChip(
                    onClick = { action(viewModel) },
                    enabled = enabled,
                    label = { Text(stringResource(label), style = Vcc.type.code) },
                    shape = Shapes.small,
                    colors = AssistChipDefaults.assistChipColors(containerColor = Vcc.colors.surfaceRaised),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.input,
                onValueChange = viewModel::setInput,
                modifier = Modifier.weight(1f),
                enabled = enabled,
                placeholder = { Text(stringResource(R.string.terminal_input_hint), color = Vcc.colors.textMuted) },
                textStyle = Vcc.type.code,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Send, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSend = { viewModel.submit() }),
                shape = Shapes.input,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Vcc.colors.accent, unfocusedBorderColor = Vcc.colors.border),
            )
            IconButton(onClick = viewModel::submit, enabled = enabled) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.action_send_to_terminal), tint = Vcc.colors.accent)
            }
        }
    }
}

