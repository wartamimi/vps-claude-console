package com.vpsclaude.console.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.core.ui.rememberHaptics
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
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
    R.string.key_start_claude to { vm -> vm.run("claude") },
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
    val haptics = rememberHaptics()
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

    // Fit the tmux window to the phone so lines wrap on the server instead of running off the screen.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val codeStyle = Vcc.type.code
    val charSize = remember(codeStyle) { measurer.measure("M".repeat(10), codeStyle).size }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val inset = with(density) { (Spacing.xs * 2 + Spacing.sm * 2).roundToPx() }
    var fitted by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    Column(modifier) {
        TerminalOutput(
            state.screen,
            Modifier.weight(1f).fillMaxWidth().background(Vcc.colors.codeBackground).padding(horizontal = Spacing.xs)
                .onSizeChanged { size ->
                    val cw = charSize.width / 10f
                    val ch = charSize.height.toFloat()
                    if (cw <= 0f || ch <= 0f) return@onSizeChanged
                    val cols = ((size.width - inset) / cw).toInt().coerceIn(20, 500)
                    val rows = ((size.height - inset) / ch).toInt().coerceIn(5, 300)
                    if (fitted != cols to rows && enabled) { fitted = cols to rows; viewModel.resize(cols, rows) }
                },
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
                    onClick = { haptics.tick(); action(viewModel) },
                    enabled = enabled,
                    label = { Text(stringResource(label), style = Vcc.type.code) },
                    shape = Shapes.small,
                    colors = AssistChipDefaults.assistChipColors(containerColor = Vcc.colors.surfaceRaised),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.sm, vertical = Spacing.xs).clip(Shapes.input)
                .background(Vcc.colors.surfaceRaised).border(1.dp, Vcc.colors.border, Shapes.input)
                .padding(start = Spacing.md, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).padding(vertical = Spacing.xs), contentAlignment = Alignment.CenterStart) {
                if (state.input.isEmpty()) Text(stringResource(R.string.terminal_input_hint), style = Vcc.type.code, color = Vcc.colors.textMuted)
                BasicTextField(
                    value = state.input,
                    onValueChange = viewModel::setInput,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = Vcc.type.code.copy(color = Vcc.colors.textPrimary),
                    cursorBrush = SolidColor(Vcc.colors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Send, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onSend = { haptics.tick(); viewModel.submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            FilledIconButton(
                onClick = { haptics.confirm(); viewModel.submit() }, enabled = enabled, modifier = Modifier.size(40.dp), shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Vcc.colors.accent, contentColor = Vcc.colors.background),
            ) { Icon(Icons.AutoMirrored.Outlined.KeyboardReturn, stringResource(R.string.action_send_to_terminal)) }
        }
    }
}

