package com.vpsclaude.console.feature.servers

import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.PillButton
import com.vpsclaude.console.core.ui.PillStyle
import com.vpsclaude.console.core.ui.SectionTitle
import com.vpsclaude.console.core.ui.VccCard
import com.vpsclaude.console.core.ui.VccTextField
import com.vpsclaude.console.domain.model.AuthMethod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_KEY_FILE_BYTES = 64 * 1024

@Composable
fun ServerEditScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: ServerEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(context.getString(it.resId, *it.args.toTypedArray())) } }
    // A freshly generated key must be shown before leaving, so the user can copy the public half.
    LaunchedEffect(state.savedId) { state.savedId?.let { if (state.generatedPublicKey == null) onSaved(it) } }

    val pickKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = readAtMost(input, MAX_KEY_FILE_BYTES + 1)
                        if (bytes.size > MAX_KEY_FILE_BYTES) null else bytes.decodeToString()
                    }
                }.getOrNull()
            }
            if (text != null) viewModel.importPrivateKey(text) else viewModel.importPrivateKey("")
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = stringResource(if (state.isNew) R.string.server_add_title else R.string.server_edit_title),
                onBack = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Vcc.colors.background,
    ) { padding ->
        if (state.loading) {
            LoadingState(Modifier.padding(padding)); return@Scaffold
        }
        val f = state.form
        val e = state.errors
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
                    .padding(horizontal = Spacing.screenGutter, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                VccTextField(f.name, { v -> viewModel.edit { it.copy(name = v) } }, stringResource(R.string.field_name),
                    placeholder = stringResource(R.string.field_name_hint), isError = e.name != null, supporting = e.name?.let { stringResource(it) })
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    VccTextField(f.host, { v -> viewModel.edit { it.copy(host = v) } }, stringResource(R.string.field_host),
                        modifier = Modifier.weight(1f), placeholder = "203.0.113.10", monospace = true, keyboardType = KeyboardType.Uri,
                        isError = e.host != null, supporting = e.host?.let { stringResource(it) })
                    VccTextField(f.port, { v -> viewModel.edit { it.copy(port = v.filter(Char::isDigit).take(5)) } }, stringResource(R.string.field_port),
                        modifier = Modifier.widthIn(max = 110.dp), monospace = true, keyboardType = KeyboardType.Number,
                        isError = e.port != null, supporting = e.port?.let { stringResource(it) })
                }
                VccTextField(f.username, { v -> viewModel.edit { it.copy(username = v) } }, stringResource(R.string.field_username),
                    placeholder = "ubuntu", monospace = true, isError = e.username != null, supporting = e.username?.let { stringResource(it) })

                SectionTitle(stringResource(R.string.section_authentication), Modifier.padding(top = Spacing.sm))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    AuthMethod.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = f.authMethod == m,
                            onClick = { viewModel.edit { it.copy(authMethod = m) } },
                            shape = SegmentedButtonDefaults.itemShape(i, AuthMethod.entries.size),
                        ) { Text(stringResource(if (m == AuthMethod.PRIVATE_KEY) R.string.auth_private_key else R.string.auth_password)) }
                    }
                }
                val keepHint = if (state.hasStoredSecret) stringResource(R.string.secret_keep_hint) else null
                when (f.authMethod) {
                    AuthMethod.PRIVATE_KEY -> {
                        VccTextField(
                            f.privateKey, { v -> viewModel.edit { it.copy(privateKey = v) } }, stringResource(R.string.field_private_key),
                            placeholder = "-----BEGIN OPENSSH PRIVATE KEY-----", singleLine = false, minLines = 3, monospace = true,
                            isError = e.secret != null, supporting = e.secret?.let { stringResource(it) } ?: keepHint,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            PillButton(stringResource(R.string.action_import_key), { pickKey.launch(arrayOf("*/*")) }, Modifier.weight(1f),
                                style = PillStyle.Secondary, icon = Icons.Outlined.FileOpen)
                            PillButton(stringResource(R.string.action_generate_key), { viewModel.generateKey() }, Modifier.weight(1f),
                                style = PillStyle.Secondary, icon = Icons.Outlined.Key)
                        }
                        SecretField(f.passphrase, { v -> viewModel.edit { it.copy(passphrase = v) } }, stringResource(R.string.field_passphrase),
                            stringResource(R.string.field_passphrase_hint))
                    }
                    AuthMethod.PASSWORD -> SecretField(
                        f.password, { v -> viewModel.edit { it.copy(password = v) } }, stringResource(R.string.field_password),
                        e.secret?.let { stringResource(it) } ?: keepHint, isError = e.secret != null,
                    )
                }

                state.generatedPublicKey?.let { pub -> GeneratedKeyCard(pub, state.generatedFingerprint.orEmpty()) }

                SectionTitle(stringResource(R.string.section_claude), Modifier.padding(top = Spacing.sm))
                VccTextField(f.defaultDirectory, { v -> viewModel.edit { it.copy(defaultDirectory = v) } }, stringResource(R.string.field_default_dir),
                    placeholder = "~/projects", monospace = true)
                VccTextField(f.claudePath, { v -> viewModel.edit { it.copy(claudePath = v) } }, stringResource(R.string.field_claude_path),
                    placeholder = stringResource(R.string.field_claude_path_hint), monospace = true)

                if (state.savedId != null && state.generatedPublicKey != null) {
                    PillButton(stringResource(R.string.action_done), { onSaved(state.savedId!!) }, Modifier.fillMaxWidth().padding(vertical = Spacing.md))
                } else {
                    PillButton(stringResource(R.string.action_save), viewModel::save, Modifier.fillMaxWidth().padding(vertical = Spacing.md), loading = state.saving)
                }
            }
        }
    }
}

@Composable
private fun SecretField(value: String, onChange: (String) -> Unit, label: String, supporting: String?, isError: Boolean = false) {
    var visible by rememberSaveable { mutableStateOf(false) }
    VccTextField(
        value, onChange, label, supporting = supporting, isError = isError, secret = !visible,
        trailing = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(if (visible) R.string.action_hide else R.string.action_show))
            }
        },
    )
}

@Composable
private fun GeneratedKeyCard(publicKey: String, fingerprint: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    VccCard(Modifier.fillMaxWidth(), highlighted = true) {
        Text(stringResource(R.string.generated_key_title), style = Vcc.type.cardTitle)
        Text(stringResource(R.string.generated_key_body), style = Vcc.type.metadata, color = Vcc.colors.textSecondary, modifier = Modifier.padding(vertical = Spacing.xs))
        SelectionContainer {
            Text(publicKey, style = Vcc.type.code, modifier = Modifier.fillMaxWidth().clip(Shapes.small).background(Vcc.colors.codeBackground).padding(Spacing.sm))
        }
        Text(fingerprint, style = Vcc.type.metadata, color = Vcc.colors.textMuted, modifier = Modifier.padding(top = Spacing.xs))
        PillButton(
            stringResource(R.string.action_copy_public_key),
            { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("public key", publicKey))) } },
            Modifier.padding(top = Spacing.sm), style = PillStyle.Secondary, icon = Icons.Outlined.ContentCopy,
        )
    }
}

/** InputStream.readNBytes needs API 33; this works on API 26. */
internal fun readAtMost(input: java.io.InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < limit) {
        val n = input.read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
