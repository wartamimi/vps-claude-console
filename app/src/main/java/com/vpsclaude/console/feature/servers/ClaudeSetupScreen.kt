package com.vpsclaude.console.feature.servers

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.IconSize
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.ChoiceChips
import com.vpsclaude.console.core.ui.CodeBlock
import com.vpsclaude.console.core.ui.ConfirmDialog
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.PillStyle
import com.vpsclaude.console.core.ui.SectionTitle
import com.vpsclaude.console.core.ui.VccCard
import com.vpsclaude.console.core.ui.VccTextField
import com.vpsclaude.console.domain.model.ClaudeLoginState
import com.vpsclaude.console.domain.model.ClaudeProvider

/** Everything about Claude Code on one server, so the terminal is never needed for set-up. */
@Composable
fun ClaudeSetupScreen(onBack: () -> Unit, onOpenTerminal: (() -> Unit)? = null, viewModel: ClaudeSetupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val login by viewModel.login.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    var confirmInstall by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AppTopBar(stringResource(R.string.claude_setup_title), onBack = onBack, subtitle = stringResource(R.string.claude_setup_subtitle), actions = {
                IconButton(onClick = { viewModel.load() }, enabled = !state.loading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
                }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Vcc.colors.background,
    ) { padding ->
        when {
            state.loading && state.claude == null -> { LoadingState(Modifier.padding(padding)); return@Scaffold }
            state.loadError != null && state.claude == null -> {
                ErrorState(state.loadError!!.text(), Modifier.padding(padding), onRetry = { viewModel.load() }); return@Scaffold
            }
        }
        val claude = state.claude
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                // Status
                SectionTitle(stringResource(R.string.claude_setup_status))
                VccCard(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter)) {
                    val installed = claude?.installed == true
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (installed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
                            tint = if (installed) Vcc.colors.success else Vcc.colors.warning, modifier = Modifier.size(IconSize.lg))
                        Spacer(Modifier.size(Spacing.sm))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(if (installed) R.string.claude_installed else R.string.claude_not_installed), style = Vcc.type.bodyStrong, color = Vcc.colors.textPrimary)
                            claude?.version?.let { Text(it, style = Vcc.type.metadata, color = Vcc.colors.textMuted) }
                        }
                    }
                    Spacer(Modifier.size(Spacing.sm))
                    if (installed) {
                        PillButton(stringResource(R.string.action_update_claude), viewModel::update, style = PillStyle.Secondary, loading = state.busy)
                    } else {
                        PillButton(stringResource(R.string.action_install_claude), { confirmInstall = true }, loading = state.busy)
                    }
                    state.output?.let { CodeBlock(it, null, Modifier.padding(top = Spacing.sm), collapsedLines = 8) }
                }

                // Provider
                SectionTitle(stringResource(R.string.provider_title), Modifier.padding(top = Spacing.sm))
                VccCard(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter)) {
                    Text(stringResource(R.string.provider_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
                    Spacer(Modifier.size(Spacing.sm))
                    ChoiceChips(
                        listOf(
                            ClaudeProvider.CLAUDE_ACCOUNT to stringResource(R.string.provider_account),
                            ClaudeProvider.ANTHROPIC_API to stringResource(R.string.provider_anthropic),
                            ClaudeProvider.THIRD_PARTY to stringResource(R.string.provider_third_party),
                        ),
                        state.provider, viewModel::setProvider,
                    )
                    Spacer(Modifier.size(Spacing.sm))
                    when (state.provider) {
                        ClaudeProvider.CLAUDE_ACCOUNT -> {
                            Text(stringResource(R.string.provider_account_body), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                            Spacer(Modifier.size(Spacing.sm))
                            PillButton(stringResource(R.string.action_sign_in_claude), viewModel::startLogin, enabled = claude?.installed == true,
                                loading = login is ClaudeLoginState.Starting, style = PillStyle.Secondary)
                        }
                        ClaudeProvider.ANTHROPIC_API -> Text(stringResource(R.string.provider_anthropic_body), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                        ClaudeProvider.THIRD_PARTY -> {
                            Text(stringResource(R.string.provider_third_party_body), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                            Spacer(Modifier.size(Spacing.xs))
                            VccTextField(state.baseUrl, viewModel::setBaseUrl, stringResource(R.string.field_base_url),
                                placeholder = "https://api.example.com/anthropic", monospace = true,
                                isError = state.baseUrl.isNotEmpty() && !state.baseUrl.startsWith("https://"),
                                supporting = stringResource(R.string.field_base_url_hint))
                        }
                    }
                    if (state.provider != ClaudeProvider.CLAUDE_ACCOUNT) {
                        val hint = state.saved?.keyHint?.takeIf { state.saved?.provider == state.provider }
                        VccTextField(state.key, viewModel::setKey, stringResource(R.string.field_api_key), secret = true, monospace = true,
                            supporting = if (hint != null) stringResource(R.string.field_api_key_saved, hint) else stringResource(R.string.field_api_key_hint))
                    }
                    VccTextField(state.model, viewModel::setModel, stringResource(R.string.field_model), monospace = true,
                        placeholder = stringResource(R.string.field_model_placeholder), supporting = stringResource(R.string.field_model_hint))
                    Spacer(Modifier.size(Spacing.sm))
                    PillButton(stringResource(R.string.action_save), viewModel::save, Modifier.fillMaxWidth(), enabled = state.canSave, loading = state.saving)
                }

                if (onOpenTerminal != null) {
                    TextButton(onClick = onOpenTerminal, modifier = Modifier.padding(horizontal = Spacing.sm)) {
                        Text(stringResource(R.string.claude_setup_advanced), color = Vcc.colors.textSecondary)
                    }
                }
            }
        }
    }

    if (confirmInstall) {
        ConfirmDialog(
            title = stringResource(R.string.install_claude_title),
            message = stringResource(R.string.install_claude_body),
            confirmLabel = stringResource(R.string.action_install),
            onConfirm = viewModel::install,
            onDismiss = { confirmInstall = false },
            destructive = false,
        )
    }
    LoginDialog(login, onSubmit = viewModel::submitCode, onCancel = viewModel::cancelLogin, onRetry = viewModel::startLogin)
}

@Composable
private fun LoginDialog(state: ClaudeLoginState, onSubmit: (String) -> Unit, onCancel: () -> Unit, onRetry: () -> Unit) {
    if (state is ClaudeLoginState.Idle || state is ClaudeLoginState.Starting) return
    val context = LocalContext.current
    var code by remember(state) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.login_title), style = Vcc.type.sectionTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                when (state) {
                    is ClaudeLoginState.WaitingForCode -> {
                        Text(stringResource(R.string.login_step_open), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                        PillButton(stringResource(R.string.action_open_sign_in), {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.url))) }
                        }, Modifier.fillMaxWidth())
                        Text(stringResource(R.string.login_step_code), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                        VccTextField(code, { code = it }, stringResource(R.string.field_login_code), monospace = true)
                    }
                    ClaudeLoginState.Verifying -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(IconSize.md), strokeWidth = 2.dp, color = Vcc.colors.accent)
                        Spacer(Modifier.size(Spacing.sm))
                        Text(stringResource(R.string.login_verifying), style = Vcc.type.body)
                    }
                    ClaudeLoginState.Success -> Text(stringResource(R.string.login_success), style = Vcc.type.body, color = Vcc.colors.success)
                    is ClaudeLoginState.Failed -> {
                        Text(stringResource(R.string.login_failed), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                        if (state.screen.isNotBlank()) {
                            SelectionContainer {
                                Text(state.screen.takeLast(600), style = Vcc.type.codeSmall,
                                    color = Vcc.colors.textMuted, modifier = Modifier.fillMaxWidth().padding(top = Spacing.xxs))
                            }
                        }
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (state) {
                is ClaudeLoginState.WaitingForCode -> TextButton(onClick = { onSubmit(code) }, enabled = code.isNotBlank()) {
                    Text(stringResource(R.string.action_continue), color = Vcc.colors.accent, style = Vcc.type.bodyStrong)
                }
                is ClaudeLoginState.Failed -> TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry), color = Vcc.colors.accent) }
                ClaudeLoginState.Success -> TextButton(onClick = onCancel) { Text(stringResource(R.string.action_done), color = Vcc.colors.accent) }
                else -> Unit
            }
        },
        dismissButton = {
            if (state !is ClaudeLoginState.Success) TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel), color = Vcc.colors.textSecondary) }
        },
        containerColor = Vcc.colors.surfaceRaised,
        shape = Shapes.panel,
    )
}
