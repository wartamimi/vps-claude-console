package com.vpsclaude.console.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.vpsclaude.console.BuildConfig
import com.vpsclaude.console.R
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.CodeBlock
import com.vpsclaude.console.core.ui.ListRow
import com.vpsclaude.console.core.ui.SectionTitle

/** Open-source notices. Bundled font licences are shown verbatim from assets. */
private val libraries = listOf(
    "SSHJ" to "Apache License 2.0",
    "Bouncy Castle" to "MIT-style Bouncy Castle Licence",
    "AndroidX, Jetpack Compose, Room, WorkManager, DataStore" to "Apache License 2.0",
    "Dagger Hilt" to "Apache License 2.0",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization" to "Apache License 2.0",
    "Host Grotesk" to "SIL Open Font License 1.1",
    "JetBrains Mono" to "SIL Open Font License 1.1",
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<String?>(null) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.about_title), onBack = onBack) }, containerColor = Vcc.colors.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.about_body), style = Vcc.type.body, color = Vcc.colors.textSecondary, modifier = Modifier.padding(Spacing.screenGutter))
            Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = Vcc.type.metadata, color = Vcc.colors.textMuted,
                modifier = Modifier.padding(horizontal = Spacing.screenGutter))
            var crash by remember { mutableStateOf(com.vpsclaude.console.core.common.CrashLog.read(context)) }
            crash?.let { text ->
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                SectionTitle(stringResource(R.string.about_last_crash), Modifier.padding(top = Spacing.md))
                Text(stringResource(R.string.about_last_crash_hint), style = Vcc.type.metadata, color = Vcc.colors.textMuted,
                    modifier = Modifier.padding(horizontal = Spacing.screenGutter))
                CodeBlock(text, null, Modifier.padding(horizontal = Spacing.screenGutter, vertical = Spacing.xs), collapsedLines = 12)
                androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = Spacing.screenGutter),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.xs)) {
                    com.vpsclaude.console.core.ui.PillButton(stringResource(R.string.action_copy), {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                    })
                    com.vpsclaude.console.core.ui.PillButton(stringResource(R.string.action_delete), {
                        com.vpsclaude.console.core.common.CrashLog.clear(context); crash = null
                    }, style = com.vpsclaude.console.core.ui.PillStyle.Secondary)
                }
            }
            SectionTitle(stringResource(R.string.open_source_licenses), Modifier.padding(top = Spacing.md))
            libraries.forEach { (name, licence) -> ListRow(name, subtitle = licence) }
            val files = remember { context.assets.list("licenses")?.sorted().orEmpty() }
            files.forEach { f ->
                ListRow(f.removeSuffix(".txt"), onClick = { shown = if (shown == f) null else f })
                if (shown == f) {
                    val text = remember(f) { runCatching { context.assets.open("licenses/$f").bufferedReader().use { it.readText() } }.getOrDefault("") }
                    CodeBlock(text, null, Modifier.padding(horizontal = Spacing.screenGutter), collapsedLines = Int.MAX_VALUE)
                }
            }
        }
    }
}
