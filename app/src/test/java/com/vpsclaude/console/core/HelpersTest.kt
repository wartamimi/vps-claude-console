package com.vpsclaude.console.core

import com.vpsclaude.console.data.remote.ChatEngine
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.feature.chat.toolSummary
import com.vpsclaude.console.feature.files.FilesViewModel
import com.vpsclaude.console.feature.sessions.NewSessionViewModel
import com.vpsclaude.console.feature.settings.SettingsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpersTest {
    @Test fun `approval rules are as narrow as possible`() {
        assertEquals("Bash(npm test)", ChatEngine.permissionRule("Bash", """{"command":"  npm test "}"""))
        assertEquals("Edit", ChatEngine.permissionRule("Edit", """{"file_path":"/a"}"""))
        assertEquals("Bash", ChatEngine.permissionRule("Bash", "not json"))
    }

    @Test fun `tool summaries show the command or file`() {
        assertEquals("ls -la", toolSummary("Bash", """{"command":"ls -la"}"""))
        assertEquals("/src/App.kt", toolSummary("Edit", """{"file_path":"/src/App.kt","old_string":"a"}"""))
        assertEquals("", toolSummary("Bash", null))
    }

    @Test fun `file names cannot escape the folder`() {
        assertEquals("notes.md", FilesViewModel.validName(" notes.md "))
        listOf("", ".", "..", "a/b", "../x", "bad\u0000name").forEach { n ->
            assertFalse(n, runCatching { FilesViewModel.validName(n) }.isSuccess)
        }
        assertEquals("/home/u/a", FilesViewModel.join("/home/u", "a"))
        assertEquals("/a", FilesViewModel.join("/", "a"))
    }

    @Test fun `parent folders`() {
        assertEquals("/home", FilesViewModel.parentOf("/home/u"))
        assertEquals("/", FilesViewModel.parentOf("/home"))
        assertEquals("/", NewSessionViewModel.parentOf("/"))
        assertEquals("/srv", NewSessionViewModel.parentOf("/srv/app/"))
    }

    @Test fun `settings are clamped to safe ranges`() {
        val s = SettingsViewModel.sanitize(AppSettings(connectTimeoutSeconds = 0, keepAliveSeconds = 9999, maxReconnectAttempts = -1, codeFontSizeSp = 99))
        assertEquals(5, s.connectTimeoutSeconds)
        assertEquals(300, s.keepAliveSeconds)
        assertEquals(1, s.maxReconnectAttempts)
        assertEquals(22, s.codeFontSizeSp)
        assertTrue(SettingsViewModel.sanitize(AppSettings()) == AppSettings())
    }
}
