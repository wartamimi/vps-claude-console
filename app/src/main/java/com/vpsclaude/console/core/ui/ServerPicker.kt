package com.vpsclaude.console.core.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.ServerProfile

/** Horizontal chips to choose which connected server a tab is showing. */
@Composable
fun ServerPicker(
    servers: List<Pair<ServerProfile, ConnectionState>>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (servers.size < 2) return
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.screenGutter),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        servers.forEach { (p, st) ->
            FilterChip(
                selected = p.id == selectedId,
                onClick = { onSelect(p.id) },
                label = { Text(p.name) },
                leadingIcon = { ConnectionStatus(st, compact = true) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Vcc.colors.accentGlow,
                    selectedLabelColor = Vcc.colors.textPrimary,
                ),
            )
        }
    }
}
