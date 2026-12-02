package com.vpsclaude.console.feature.servers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Shapes
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.domain.model.HostKeyChallenge

/** First connection: show the fingerprint and let the user decide. Nothing is trusted by default. */
@Composable
fun TrustHostKeyDialog(challenge: HostKeyChallenge, onTrust: () -> Unit, onReject: () -> Unit) {
    AlertDialog(
        onDismissRequest = onReject,
        icon = { Icon(Icons.Outlined.GppMaybe, contentDescription = null, tint = Vcc.colors.warning) },
        title = { Text(stringResource(R.string.host_key_new_title), style = Vcc.type.sectionTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(R.string.host_key_new_body, "${challenge.host}:${challenge.port}"), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                FingerprintBox(stringResource(R.string.host_key_presented), challenge.keyType, challenge.fingerprint)
                Text(stringResource(R.string.host_key_verify_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }
        },
        confirmButton = { TextButton(onClick = onTrust) { Text(stringResource(R.string.host_key_trust), color = Vcc.colors.accent) } },
        dismissButton = { TextButton(onClick = onReject) { Text(stringResource(R.string.host_key_reject), color = Vcc.colors.textSecondary) } },
        containerColor = Vcc.colors.surfaceRaised,
        shape = Shapes.panel,
    )
}

/** The presented key differs from the trusted one. There is deliberately no "accept" button here. */
@Composable
fun HostKeyChangedDialog(challenge: HostKeyChallenge, expectedFingerprint: String, onClose: () -> Unit, onManage: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(Icons.Outlined.Warning, contentDescription = null, tint = Vcc.colors.danger, modifier = Modifier.size(32.dp)) },
        title = { Text(stringResource(R.string.host_key_changed_title), style = Vcc.type.sectionTitle, color = Vcc.colors.danger) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(R.string.host_key_changed_body, "${challenge.host}:${challenge.port}"), style = Vcc.type.body, color = Vcc.colors.textSecondary)
                FingerprintBox(stringResource(R.string.host_key_expected), null, expectedFingerprint)
                FingerprintBox(stringResource(R.string.host_key_presented), challenge.keyType, challenge.fingerprint)
                Text(stringResource(R.string.host_key_changed_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close), color = Vcc.colors.textPrimary) } },
        dismissButton = { TextButton(onClick = onManage) { Text(stringResource(R.string.host_key_manage), color = Vcc.colors.textSecondary) } },
        containerColor = Vcc.colors.surfaceRaised,
        shape = Shapes.panel,
    )
}

@Composable
private fun FingerprintBox(label: String, keyType: String?, fingerprint: String) {
    Column(
        Modifier.fillMaxWidth().clip(Shapes.small).background(Vcc.colors.codeBackground).padding(Spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            if (keyType != null) {
                Spacer(Modifier.width(Spacing.xs))
                Text(keyType, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
            }
        }
        SelectionContainer { Text(fingerprint, style = Vcc.type.code, color = Vcc.colors.textPrimary) }
    }
}
