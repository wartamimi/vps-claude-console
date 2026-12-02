package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.ClaudeProvider
import com.vpsclaude.console.remote.testing.TestSshServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class ClaudeSetupTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    @Test fun `third party settings are written next to the user's own settings`() {
        val current = obj("""{"theme":"dark","env":{"FOO":"1","ANTHROPIC_API_KEY":"old"}}""")
        val out = ClaudeSetup.merge(current, ClaudeProvider.THIRD_PARTY, "https://api.example.com/anthropic/", "glm-4.6", "sk-new-1234")
        assertEquals("dark", (out["theme"] as JsonPrimitive).content)
        val env = out["env"]!!.jsonObject
        assertEquals("1", (env["FOO"] as JsonPrimitive).content)
        assertEquals("https://api.example.com/anthropic", (env["ANTHROPIC_BASE_URL"] as JsonPrimitive).content)
        assertEquals("sk-new-1234", (env["ANTHROPIC_AUTH_TOKEN"] as JsonPrimitive).content)
        assertEquals("glm-4.6", (env["ANTHROPIC_MODEL"] as JsonPrimitive).content)
        assertNull(env["ANTHROPIC_API_KEY"])
        val parsed = ClaudeSetup.parse(out)
        assertEquals(ClaudeProvider.THIRD_PARTY, parsed.provider)
        assertEquals("…1234", parsed.keyHint)
    }

    @Test fun `a key is kept when not re-entered for the same provider`() {
        val current = obj("""{"env":{"ANTHROPIC_BASE_URL":"https://a.example","ANTHROPIC_AUTH_TOKEN":"keep-me"}}""")
        val out = ClaudeSetup.merge(current, ClaudeProvider.THIRD_PARTY, "https://a.example", "other-model", null)
        assertEquals("keep-me", (out["env"]!!.jsonObject["ANTHROPIC_AUTH_TOKEN"] as JsonPrimitive).content)
    }

    @Test fun `a third party key is never reused for Anthropic`() {
        val current = obj("""{"env":{"ANTHROPIC_BASE_URL":"https://a.example","ANTHROPIC_AUTH_TOKEN":"third-party"}}""")
        try {
            ClaudeSetup.merge(current, ClaudeProvider.ANTHROPIC_API, null, null, null)
            fail()
        } catch (e: ClaudeSetupException) { /* expected */ }
    }

    @Test fun `switching to a Claude account removes provider keys`() {
        val current = obj("""{"env":{"ANTHROPIC_BASE_URL":"https://a.example","ANTHROPIC_AUTH_TOKEN":"x"}}""")
        val out = ClaudeSetup.merge(current, ClaudeProvider.CLAUDE_ACCOUNT, null, null, null)
        assertFalse(out.containsKey("env"))
        assertEquals(ClaudeProvider.CLAUDE_ACCOUNT, ClaudeSetup.parse(out).provider)
    }

    @Test fun `plain http is refused`() {
        for (u in listOf("http://api.example.com", "https://", "ftp://x", "https://a b")) {
            try { ClaudeSetup.validateBaseUrl(u); fail(u) } catch (e: ClaudeSetupException) { /* expected */ }
        }
    }

    @Test fun `settings file is written privately and the key never touches a command line`() = runBlocking {
        TestSshServer().use { server ->
            server.connect().use { conn ->
                val dir = Files.createDirectories(server.home.resolve(".claude"))
                Files.writeString(dir.resolve("settings.json"), """{"permissions":{"allow":["Bash(ls)"]}}""")
                val setup = ClaudeSetup(conn, server.home.toString())
                setup.write(ClaudeProvider.THIRD_PARTY, "https://api.example.com", "m1", "sk-'; rm -rf ~ #")
                val file = dir.resolve("settings.json")
                assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(file))
                val written = obj(Files.readString(file))
                assertTrue(written.containsKey("permissions"))
                assertEquals("sk-'; rm -rf ~ #", (written["env"]!!.jsonObject["ANTHROPIC_AUTH_TOKEN"] as JsonPrimitive).content)
                val read = setup.read()
                assertEquals("https://api.example.com", read.baseUrl)
                assertEquals("m1", read.model)
                assertFalse(server.executedCommands().any { "sk-" in it })
            }
        }
    }

    @Test fun `an unreadable settings file is not overwritten`() = runBlocking {
        TestSshServer().use { server ->
            server.connect().use { conn ->
                val dir = Files.createDirectories(server.home.resolve(".claude"))
                Files.writeString(dir.resolve("settings.json"), "{ not json")
                try {
                    ClaudeSetup(conn, server.home.toString()).write(ClaudeProvider.CLAUDE_ACCOUNT, null, null, null)
                    fail()
                } catch (e: ClaudeSetupException) { /* expected */ }
                assertEquals("{ not json", Files.readString(dir.resolve("settings.json")))
            }
        }
    }

    @Test fun `the sign-in link is found on Claude's login screen`() {
        val screen = "Browser didn't open? Use the url below to sign in:\n\nhttps://claude.ai/oauth/authorize?code=true&client_id=abc&state=xyz\n\nPaste code here if prompted >"
        assertEquals("https://claude.ai/oauth/authorize?code=true&client_id=abc&state=xyz", ClaudeLogin.findUrl(screen))
        assertNull(ClaudeLogin.findUrl("Welcome to Claude Code"))
    }
}
