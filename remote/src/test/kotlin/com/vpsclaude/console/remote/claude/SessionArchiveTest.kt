package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.testing.TestSshServer
import com.vpsclaude.console.remote.tmux.TmuxManager
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** History restore after reinstall: real turns are run, then read back from the server files only. */
class SessionArchiveTest {
    private lateinit var server: TestSshServer
    private lateinit var conn: SshConnection
    private lateinit var tmux: TmuxManager
    private lateinit var runner: ClaudeRunner
    private lateinit var project: Path
    private val socket = "vcc-archive-${System.nanoTime()}"
    private val session = "vcc-archive-test"

    @Before fun setUp() = runBlocking {
        assumeTrue(ProcessBuilder("sh", "-c", "command -v tmux").start().waitFor() == 0)
        server = TestSshServer()
        conn = server.connect()
        tmux = TmuxManager(conn, "tmux", socket)
        project = Files.createDirectories(server.home.resolve("proj"))
        val fake = server.home.resolve("bin/claude")
        Files.createDirectories(fake.parent)
        Files.writeString(fake, FAKE_CLAUDE)
        Files.setPosixFilePermissions(fake, PosixFilePermissions.fromString("rwx------"))
        runner = ClaudeRunner(conn, tmux, fake.toString(), server.home.toString(), "tmux", socket)
        tmux.create(session, project.toString())
        Unit
    }

    @After fun tearDown() {
        if (!::conn.isInitialized) return
        runBlocking { conn.exec("tmux -L $socket kill-server 2>/dev/null; true") }
        conn.close(); server.close()
    }

    @Test fun `finished turns are rebuilt from the server files in order`() = runBlocking {
        val first = runner.startTurn(TurnRequest(session, "proj", "first question"))
        runner.tail(first).toList()
        Thread.sleep(5)
        val second = runner.startTurn(TurnRequest(session, project.toString(), "second \$(id) question"))
        runner.tail(second).toList()

        val archive = SessionArchive(conn, runner, server.home.toString())
        val sessions = archive.list()
        assertEquals(1, sessions.size)
        assertEquals(session, sessions[0].session)
        assertEquals(project.toRealPath().toString(), sessions[0].projectDir)
        assertEquals(listOf(first.turnId, second.turnId), sessions[0].turnIds)

        val turn = archive.read(session, second.turnId)
        assertEquals(0, turn.exitCode)
        val replayed = SessionArchive.replay("c1", turn) { null }
        assertEquals("sess-fake-1", replayed.claudeSessionId)
        assertEquals(project.toRealPath().toString(), replayed.cwd)
        val user = replayed.messages.first()
        assertEquals(MessageRole.USER, user.role)
        assertEquals("second \$(id) question", user.content)
        assertEquals("${second.turnId}:user", user.id)
        val reply = replayed.messages.first { it.role == MessageRole.ASSISTANT }
        assertEquals("Hello from fake Claude", reply.content)
        assertTrue(reply.timestamp > user.timestamp)
    }

    @Test fun `a turn without a result gets the interruption text`() {
        val turn = ArchivedTurn("turn-1700000000000-abcd", "hi", ByteArray(0), 130)
        val r = SessionArchive.replay("c", turn) { code -> "@cancelled" to (code == 130) }
        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM), r.messages.map { it.role })
        assertEquals(1700000000000L, r.startedAt)
        assertNull(r.claudeSessionId)
    }

    @Test fun `listing ignores unsafe names and empty sessions`() {
        val text = "S\tvcc-a\t/home/u/p\nT\tturn-2-aa\nT\tturn-1-bb\nT\tbad;name\nS\tbad name\t\nT\tturn-3-cc\nS\tvcc-empty\t\n"
        val list = SessionArchive.parseListing(text)
        assertEquals(1, list.size)
        assertEquals(listOf("turn-1-bb", "turn-2-aa"), list[0].turnIds)
        assertEquals("/home/u/p", list[0].projectDir)
    }

    @Test fun `no archive folder means nothing to restore`() = runBlocking {
        assertTrue(SessionArchive(conn, runner, server.home.resolve("nobody").toString()).list().isEmpty())
    }

    companion object {
        private val FAKE_CLAUDE = """
            #!/bin/sh
            cat > /dev/null
            echo '{"type":"system","subtype":"init","session_id":"sess-fake-1","cwd":"'"${'$'}PWD"'","tools":["Bash"]}'
            echo '{"type":"assistant","message":{"id":"m1","content":[{"type":"text","text":"Hello from fake Claude"}]}}'
            echo '{"type":"result","subtype":"success","is_error":false,"result":"Hello from fake Claude","session_id":"sess-fake-1"}'
        """.trimIndent() + "\n"
    }
}
