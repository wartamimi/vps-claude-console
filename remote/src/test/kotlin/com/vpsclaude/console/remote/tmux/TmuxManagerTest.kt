package com.vpsclaude.console.remote.tmux

import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.testing.TestSshServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

/** Drives a real tmux through the embedded SSH server, on a private tmux socket. */
class TmuxManagerTest {
    private lateinit var server: TestSshServer
    private lateinit var conn: SshConnection
    private lateinit var tmux: TmuxManager
    private val socket = "vcc-test-${System.nanoTime()}"

    @Before fun setUp() = runBlocking {
        assumeTrue("tmux must be installed to run tmux tests", ProcessBuilder("sh", "-c", "command -v tmux").start().waitFor() == 0)
        server = TestSshServer()
        conn = server.connect()
        tmux = TmuxManager(conn, System.getProperty("vcc.tmux") ?: "tmux", socket)
    }

    @After fun tearDown() {
        if (!::conn.isInitialized) return
        runBlocking { conn.exec("tmux -L $socket kill-server 2>/dev/null; true") }
        conn.close()
        server.close()
    }

    @Test fun `detects tmux`() = runBlocking {
        val info = tmux.info()
        assertTrue(info.installed)
        assertTrue(info.version!!.isNotBlank())
    }

    @Test fun `missing tmux binary is reported as not installed`() = runBlocking {
        assertFalse(TmuxManager(conn, "/nonexistent/tmux", socket).info().installed)
        try {
            TmuxManager(conn, "/nonexistent/tmux", socket).list()
            org.junit.Assert.fail()
        } catch (e: TmuxException.NotInstalled) { /* expected */ }
    }

    @Test fun `lists nothing when no server runs`() = runBlocking {
        assertEquals(emptyList<Any>(), tmux.list())
    }

    @Test fun `creates, lists, attaches input, and kills a session`() = runBlocking {
        val project = Files.createDirectories(server.home.resolve("my project"))
        val name = TmuxManager.newSessionName(project.toString())
        assertTrue(name.startsWith("vcc-my-project-"))

        val created = tmux.create(name, project.toString())
        assertEquals(name, created.name)
        assertTrue(created.isManagedByApp)
        assertTrue(tmux.exists(name))
        assertEquals(project.toString(), tmux.list().single().currentPath)

        // Attach-style interaction: type into the pane and read the rendered screen back.
        tmux.sendText(TmuxManager.sessionTarget(name), "echo marker-\$((6*7))")
        tmux.sendKey(TmuxManager.sessionTarget(name), TmuxKey.ENTER)
        var screen = ""
        repeat(30) {
            screen = tmux.capture(TmuxManager.sessionTarget(name))
            if ("marker-42" in screen) return@repeat
            delay(100)
        }
        assertTrue("screen was: $screen", "marker-42" in screen)

        tmux.kill(name)
        assertFalse(tmux.exists(name))
        assertTrue(tmux.list().isEmpty())
    }

    @Test fun `refuses duplicate sessions`() = runBlocking {
        tmux.create("vcc-dup", server.home.toString())
        try {
            tmux.create("vcc-dup", server.home.toString())
            org.junit.Assert.fail()
        } catch (e: TmuxException.AlreadyExists) { /* expected */ }
        assertEquals(1, tmux.list().size)
    }

    @Test fun `prefix does not match another session`() = runBlocking {
        tmux.create("vcc-abc", server.home.toString())
        assertFalse(tmux.exists("vcc-ab"))
    }

    @Test fun `missing directory is reported`() = runBlocking {
        try {
            tmux.create("vcc-x", server.home.resolve("nope").toString())
            org.junit.Assert.fail()
        } catch (e: TmuxException.DirectoryNotFound) { /* expected */ }
    }

    @Test fun `unsafe names are rejected before reaching the server`() = runBlocking {
        for (bad in listOf("a b", "a;rm", "x:y", "a.b", "")) {
            try {
                tmux.create(bad, "/tmp")
                org.junit.Assert.fail(bad)
            } catch (e: TmuxException.InvalidName) { /* expected */ }
        }
    }

    @Test fun `killed session is detected as terminated`() = runBlocking {
        tmux.create("vcc-gone", server.home.toString())
        conn.exec("tmux -L $socket kill-session -t =vcc-gone")
        assertFalse(tmux.exists("vcc-gone"))
        try {
            tmux.capture(TmuxManager.sessionTarget("vcc-gone"))
            org.junit.Assert.fail()
        } catch (e: TmuxException.NotFound) { /* expected */ }
    }
}
