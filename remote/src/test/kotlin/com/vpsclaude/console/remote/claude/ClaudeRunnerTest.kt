package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.testing.TestSshServer
import com.vpsclaude.console.remote.tmux.TmuxManager
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/**
 * End-to-end turn lifecycle through real SSH and real tmux, with a fake `claude` executable that
 * replays recorded stream-json. This proves the plumbing (upload, tmux window, tail, resume, cancel);
 * it does not prove compatibility with a real Claude Code install, which needs a real VPS.
 */
class ClaudeRunnerTest {
    private lateinit var server: TestSshServer
    private lateinit var conn: SshConnection
    private lateinit var tmux: TmuxManager
    private lateinit var runner: ClaudeRunner
    private lateinit var project: Path
    private val socket = "vcc-claude-${System.nanoTime()}"
    private val session = "vcc-runner-test"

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

    @Test fun `a turn streams through tmux and assembles into chat messages`() = runBlocking {
        val handle = runner.startTurn(TurnRequest(session, project.toString(), "Say hi; it's \$(whoami) `id`"))
        val parser = StreamJsonParser()
        val assembler = TurnAssembler("c", handle.turnId)
        var lastOffset = 0L
        withTimeout(20_000) {
            runner.tail(handle).collect { chunk ->
                parser.feed(chunk.bytes).forEach { assembler.apply(it) }
                lastOffset = chunk.endOffset
            }
        }
        parser.finish().forEach { assembler.apply(it) }

        assertEquals("sess-fake-1", assembler.claudeSessionId)
        assertEquals("Hello from fake Claude", assembler.messages().first { it.role == MessageRole.ASSISTANT }.content)
        assertEquals(0, runner.status(handle).exitCode)
        assertEquals(Files.size(project.parent.resolve(".vps-claude-console/sessions/$session/${handle.turnId}.jsonl")), lastOffset)
        // The prompt reached Claude byte-for-byte via stdin, never through a shell string.
        assertEquals("Say hi; it's \$(whoami) `id`", Files.readString(project.resolve("last-prompt.txt")))
        assertEquals("-p --output-format stream-json --verbose --include-partial-messages", Files.readString(project.resolve("last-args.txt")).trim())
    }

    @Test fun `resume and approved tools are passed as separate arguments`() = runBlocking {
        val handle = runner.startTurn(TurnRequest(
            session, project.toString(), "go on", resumeSessionId = "sess-fake-1",
            allowedTools = listOf("Bash(rm -rf build)"), includePartialMessages = false,
            permissionMode = ClaudePermissionMode.PLAN, model = "glm-4.6; rm -rf ~",
        ))
        runner.tail(handle).toList()
        val args = Files.readAllLines(project.resolve("last-args-lines.txt"))
        assertEquals(listOf("-p", "--output-format", "stream-json", "--verbose", "--resume", "sess-fake-1", "--model", "glm-4.6; rm -rf ~",
            "--permission-mode", "plan", "--allowedTools", "Bash(rm -rf build)"), args)
    }

    @Test fun `tail resumes from an offset without duplicating output`() = runBlocking {
        val handle = runner.startTurn(TurnRequest(session, project.toString(), "hello"))
        val full = runner.tail(handle).toList().fold(ByteArray(0)) { acc, c -> acc + c.bytes }
        val half = full.size / 2L
        val rest = runner.tail(handle, fromOffset = half).toList().fold(ByteArray(0)) { acc, c -> acc + c.bytes }
        assertEquals(full.size - half.toInt(), rest.size)
        assertTrue(full.copyOfRange(half.toInt(), full.size).contentEquals(rest))
    }

    @Test fun `cancel stops a running turn`() = runBlocking {
        val handle = runner.startTurn(TurnRequest(session, project.toString(), "SLOW please"))
        val tailJob = async { runner.tail(handle).toList() }
        delay(1_000)
        assertTrue(runner.status(handle).isRunning)
        assertEquals(listOf(handle.turnId), runner.findUnfinishedTurns(session))
        runner.cancel(handle)
        withTimeout(15_000) { tailJob.await() }
        val status = runner.status(handle)
        assertTrue("exit was ${status.exitCode}", status.exitCode != null && status.exitCode != 0)
        assertTrue(runner.findUnfinishedTurns(session).isEmpty())
    }

    @Test fun `a relative project folder is resolved inside the home folder`() = runBlocking {
        // Regression: a folder saved as "proj" used to fail with exit 98 because the window was already inside it.
        val handle = runner.startTurn(TurnRequest(session, "proj", "hello"))
        withTimeout(20_000) { runner.tail(handle).collect { } }
        assertEquals(0, runner.status(handle).exitCode)
        assertEquals("hello", Files.readString(project.resolve("last-prompt.txt")))
    }

    @Test fun `a missing project folder is reported as such`() = runBlocking {
        try {
            runner.startTurn(TurnRequest(session, "/definitely/not/here", "hello"))
            org.junit.Assert.fail()
        } catch (e: com.vpsclaude.console.remote.tmux.TmuxException.DirectoryNotFound) { /* expected */ }
    }

    @Test fun `turn in a missing session is refused`() = runBlocking {
        try {
            runner.startTurn(TurnRequest("vcc-missing", project.toString(), "x"))
            org.junit.Assert.fail()
        } catch (e: com.vpsclaude.console.remote.tmux.TmuxException.NotFound) { /* expected */ }
    }

    companion object {
        private val FAKE_CLAUDE = """
            #!/bin/sh
            # Fake Claude Code for tests: records its input and replays a recorded stream.
            printf '%s ' "${'$'}@" > last-args.txt
            : > last-args-lines.txt; for a in "${'$'}@"; do printf '%s\n' "${'$'}a" >> last-args-lines.txt; done
            cat > last-prompt.txt
            echo '{"type":"system","subtype":"init","session_id":"sess-fake-1","cwd":"'"${'$'}PWD"'","tools":["Bash"]}'
            case "${'$'}(cat last-prompt.txt)" in *SLOW*) sleep 30;; esac
            sleep 0.3
            echo '{"type":"stream_event","event":{"type":"message_start","message":{"id":"m1"}}}'
            echo '{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hello "}}}'
            sleep 0.3
            echo '{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"from fake Claude"}}}'
            echo '{"type":"assistant","message":{"id":"m1","content":[{"type":"text","text":"Hello from fake Claude"}]}}'
            echo '{"type":"result","subtype":"success","is_error":false,"result":"Hello from fake Claude","session_id":"sess-fake-1"}'
        """.trimIndent() + "\n"
    }
}
