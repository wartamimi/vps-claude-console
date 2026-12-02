package com.vpsclaude.console.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.Formatting
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.ConfirmDialog
import com.vpsclaude.console.core.ui.EmptyState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.VccCard
import com.vpsclaude.console.domain.model.KnownHost

@Composable
fun KnownHostsScreen(onBack: () -> Unit, viewModel: KnownHostsViewModel = hiltViewModel()) {
    val hosts by viewModel.hosts.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<KnownHost?>(null) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.known_hosts_title), onBack = onBack) }, containerColor = Vcc.colors.background) { padding ->
        val list = hosts
        when {
            list == null -> LoadingState(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(Icons.Outlined.VerifiedUser, stringResource(R.string.known_hosts_empty_title), stringResource(R.string.known_hosts_empty_body), Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(Spacing.screenGutter),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item { Text(stringResource(R.string.known_hosts_explainer), style = Vcc.type.metadata, color = Vcc.colors.textMuted) }
                items(list, key = { "${it.host}:${it.port}" }) { h ->
                    VccCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (h.port == 22) h.host else "${h.host}:${h.port}", style = Vcc.type.cardTitle)
                                Text(h.keyType, style = Vcc.type.metadata, color = Vcc.colors.textMuted)
                            }
                            IconButton(onClick = { removing = h }) {
                                Icon(Icons.Outlined.Delete, stringResource(R.string.action_remove_trust_for, h.host), tint = Vcc.colors.danger)
                            }
                        }
                        SelectionContainer { Text(h.fingerprint, style = Vcc.type.code, modifier = Modifier.padding(top = Spacing.xs)) }
                        Formatting.relativeTime(h.addedAt)?.let { Text(stringResource(R.string.trusted_since, it), style = Vcc.type.metadata, color = Vcc.colors.textMuted) }
                    }
                }
            }
        }
    }
    removing?.let { h ->
        ConfirmDialog(
            title = stringResource(R.string.remove_trust_title),
            message = stringResource(R.string.remove_trust_body, h.host),
            confirmLabel = stringResource(R.string.action_remove),
            onConfirm = { viewModel.remove(h) },
            onDismiss = { removing = null },
        )
    }
}
