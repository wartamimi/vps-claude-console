package com.vpsclaude.console.feature.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.draw.clip
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.ui.rememberHaptics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyOff
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.BuildConfig
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.ConfirmDialog
import com.vpsclaude.console.core.ui.ListRow
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.ScreenHeader
import com.vpsclaude.console.core.ui.SectionTitle
import com.vpsclaude.console.domain.model.AppLanguage
import com.vpsclaude.console.domain.model.ChatMode
import com.vpsclaude.console.domain.model.ThemeMode
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    onKnownHosts: () -> Unit,
    onAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.update { it.copy(notifyWhenTurnFinishes = granted) }
    }

    val s = settings ?: return LoadingState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 128.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                ScreenHeader(stringResource(R.string.tab_settings))

                SettingsGroup(stringResource(R.string.settings_appearance)) {
                    ChoiceRow(stringResource(R.string.setting_theme), ThemeMode.entries, s.themeMode, { themeLabel(it) }) { m -> viewModel.update { it.copy(themeMode = m) } }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SwitchRow(stringResource(R.string.setting_dynamic_color), stringResource(R.string.setting_dynamic_color_hint), s.dynamicColor) { v -> viewModel.update { it.copy(dynamicColor = v) } }
                    }
                    ChoiceRow(stringResource(R.string.setting_language), AppLanguage.entries, s.language, { languageLabel(it) }) { l -> viewModel.update { it.copy(language = l) } }
                    SliderRow(stringResource(R.string.setting_code_font), s.codeFontSizeSp, 10..20, "sp") { v -> viewModel.update { it.copy(codeFontSizeSp = v) } }
                }
                SettingsGroup(stringResource(R.string.settings_connection)) {
                    SliderRow(stringResource(R.string.setting_connect_timeout), s.connectTimeoutSeconds, 5..60, "s") { v -> viewModel.update { it.copy(connectTimeoutSeconds = v) } }
                    SliderRow(stringResource(R.string.setting_keepalive), s.keepAliveSeconds, 5..120, "s") { v -> viewModel.update { it.copy(keepAliveSeconds = v) } }
                    SwitchRow(stringResource(R.string.setting_auto_reconnect), stringResource(R.string.setting_auto_reconnect_hint), s.autoReconnect) { v -> viewModel.update { it.copy(autoReconnect = v) } }
                    if (s.autoReconnect) SliderRow(stringResource(R.string.setting_max_attempts), s.maxReconnectAttempts, 1..20, "") { v -> viewModel.update { it.copy(maxReconnectAttempts = v) } }
                }
                SettingsGroup(stringResource(R.string.settings_chat)) {
                    ChoiceRow(stringResource(R.string.setting_default_mode), ChatMode.entries, s.defaultChatMode, {
                        stringResource(if (it == ChatMode.STRUCTURED) R.string.mode_structured else R.string.mode_terminal)
                    }) { m -> viewModel.update { it.copy(defaultChatMode = m) } }
                    SwitchRow(stringResource(R.string.setting_auto_scroll), null, s.autoScroll) { v -> viewModel.update { it.copy(autoScroll = v) } }
                    SwitchRow(stringResource(R.string.setting_stream_partial), stringResource(R.string.setting_stream_partial_hint), s.streamPartialText) { v -> viewModel.update { it.copy(streamPartialText = v) } }
                    SwitchRow(stringResource(R.string.setting_tool_details), stringResource(R.string.setting_tool_details_hint), s.showToolDetails) { v -> viewModel.update { it.copy(showToolDetails = v) } }
                    SwitchRow(stringResource(R.string.setting_notify), stringResource(R.string.setting_notify_hint), s.notifyWhenTurnFinishes) { v ->
                        if (v && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else viewModel.update { it.copy(notifyWhenTurnFinishes = v) }
                    }
                }
                SettingsGroup(stringResource(R.string.settings_quick_prompts)) {
                    val defaults = listOf(
                        stringResource(R.string.prompt_explain_project), stringResource(R.string.prompt_run_tests),
                        stringResource(R.string.prompt_fix_errors), stringResource(R.string.prompt_commit),
                    )
                    QuickPromptsEditor(s.savedPrompts ?: defaults, isDefault = s.savedPrompts == null,
                        onChange = { list -> viewModel.update { it.copy(savedPrompts = list) } },
                        onReset = { viewModel.update { it.copy(savedPrompts = null) } })
                }
                SettingsGroup(stringResource(R.string.settings_security)) {
                    ListRow(stringResource(R.string.known_hosts_title), subtitle = stringResource(R.string.known_hosts_hint), icon = Icons.Outlined.VerifiedUser, onClick = onKnownHosts)
                    ListRow(stringResource(R.string.setting_remove_credentials), subtitle = stringResource(R.string.setting_remove_credentials_hint), icon = Icons.Outlined.KeyOff, onClick = { confirmWipe = true })
                    ListRow(stringResource(R.string.setting_clear_history), subtitle = stringResource(R.string.setting_clear_history_hint), icon = Icons.Outlined.DeleteSweep, onClick = { confirmClear = true })
                }
                SettingsGroup(stringResource(R.string.settings_about)) {
                    ListRow(stringResource(R.string.about_title), subtitle = stringResource(R.string.about_version, BuildConfig.VERSION_NAME), icon = Icons.Outlined.Info, onClick = onAbout)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(start = Spacing.md, end = Spacing.md, bottom = 104.dp))
    }

    if (confirmClear) ConfirmDialog(
        stringResource(R.string.setting_clear_history), stringResource(R.string.clear_history_body),
        stringResource(R.string.action_clear), viewModel::clearHistory, { confirmClear = false },
    )
    if (confirmWipe) ConfirmDialog(
        stringResource(R.string.setting_remove_credentials), stringResource(R.string.remove_credentials_body),
        stringResource(R.string.action_remove), viewModel::removeAllCredentials, { confirmWipe = false },
    )
}

@Composable
private fun themeLabel(m: ThemeMode) = stringResource(
    when (m) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.DARK -> R.string.theme_dark; ThemeMode.LIGHT -> R.string.theme_light },
)

@Composable
private fun languageLabel(l: AppLanguage) = stringResource(
    when (l) { AppLanguage.SYSTEM -> R.string.language_system; AppLanguage.ENGLISH -> R.string.language_english; AppLanguage.INDONESIAN -> R.string.language_indonesian },
)

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    ListRow(title, subtitle = subtitle, onClick = { haptics.tick(); onChange(!checked) }) {
        Switch(
            checked = checked, onCheckedChange = { haptics.tick(); onChange(it) },
            colors = SwitchDefaults.colors(
                checkedTrackColor = Vcc.colors.accent, checkedThumbColor = Vcc.colors.background, checkedBorderColor = Vcc.colors.accent,
                uncheckedTrackColor = Vcc.colors.background, uncheckedThumbColor = Vcc.colors.textMuted, uncheckedBorderColor = Vcc.colors.textMuted,
            ),
        )
    }
}

@Composable
private fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListRow(title, subtitle = label(selected), onClick = { open = true }) {
        Box {
            DropdownMenu(open, { open = false }) {
                options.forEach { o -> DropdownMenuItem(text = { Text(label(o)) }, onClick = { open = false; onSelect(o) }) }
            }
        }
    }
}

@Composable
private fun SliderRow(title: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    var local by remember(value) { mutableStateOf(value.toFloat()) }
    val haptics = rememberHaptics()
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter, vertical = Spacing.xxs)) {
        Row {
            Text(title, style = Vcc.type.body, modifier = Modifier.weight(1f))
            Text("${local.roundToInt()}$unit", style = Vcc.type.code, color = Vcc.colors.textSecondary)
        }
        Slider(
            value = local, onValueChange = { if (it.roundToInt() != local.roundToInt()) haptics.tick(); local = it.roundToInt().toFloat() }, onValueChangeFinished = { onChange(local.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Vcc.colors.accent, activeTrackColor = Vcc.colors.accent, inactiveTrackColor = Vcc.colors.border,
            ),
        )
    }
}


/** A titled card holding related settings rows. */
@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    SectionTitle(title, Modifier.padding(top = Spacing.sm))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter).clip(Shapes.card)
            .background(Vcc.colors.surfaceRaised).border(1.dp, Vcc.colors.border, Shapes.card)
            .padding(vertical = Spacing.xxs),
    ) { content() }
}

@Composable
private fun QuickPromptsEditor(prompts: List<String>, isDefault: Boolean, onChange: (List<String>) -> Unit, onReset: () -> Unit) {
    var draft by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.xs)) {
        Text(stringResource(R.string.settings_quick_prompts_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
        prompts.forEachIndexed { i, p ->
            Row(Modifier.fillMaxWidth().padding(top = Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                Text(p, style = Vcc.type.body, color = Vcc.colors.textPrimary, modifier = Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = { onChange(prompts.filterIndexed { j, _ -> j != i }) }) {
                    androidx.compose.material3.Icon(Icons.Outlined.Close, stringResource(R.string.action_delete), tint = Vcc.colors.textMuted)
                }
            }
        }
        com.vpsclaude.console.core.ui.VccTextField(draft, { draft = it }, stringResource(R.string.field_new_prompt),
            trailing = {
                androidx.compose.material3.IconButton(onClick = { onChange(prompts + draft.trim()); draft = "" }, enabled = draft.isNotBlank() && prompts.size < 20) {
                    androidx.compose.material3.Icon(Icons.Outlined.Add, stringResource(R.string.action_add), tint = Vcc.colors.accent)
                }
            })
        if (!isDefault) {
            androidx.compose.material3.TextButton(onClick = onReset) { Text(stringResource(R.string.action_reset_defaults), color = Vcc.colors.textSecondary) }
        }
    }
}
