package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.tmux.TmuxException
import com.vpsclaude.console.remote.tmux.TmuxKey
import com.vpsclaude.console.remote.tmux.TmuxManager
import com.vpsclaude.console.remote.util.ShellQuote
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.Base64

/** Claude Code's permission modes the app may pass. `bypassPermissions` is deliberately absent. */
enum class ClaudePermissionMode(val cli: String) { DEFAULT("default"), ACCEPT_EDITS("acceptEdits"), PLAN("plan") }

data class TurnRequest(
    val session: String,
    val projectDir: String,
    val prompt: String,
    val resumeSessionId: String? = null,
    /** Tools the user explicitly approved for this turn, e.g. `Bash(npm test)`. */
    val allowedTools: List<String> = emptyList(),
    val permissionMode: ClaudePermissionMode = ClaudePermissionMode.DEFAULT,
    val includePartialMessages: Boolean = true,
    /** Model name passed with `--model`; null uses the server's default. */
    val model: String? = null,
)

data class TurnFiles(val dir: String, val turnId: String) {
    val prompt get() = "$dir/$turnId.prompt"
    val script get() = "$dir/$turnId.sh"
    val output get() = "$dir/$turnId.jsonl"
    val errors get() = "$dir/$turnId.err"
    val exit get() = "$dir/$turnId.exit"
}

data class TurnHandle(val session: String, val turnId: String, val files: TurnFiles) {
    val window: String get() = turnId
}

data class TurnStatus(val exitCode: Int?, val windowAlive: Boolean, val outputBytes: Long) {
    val isRunning: Boolean get() = exitCode == null && windowAlive
}

/** A chunk of turn output and the byte offset just after it. */
data class TailChunk(val bytes: ByteArray, val endOffset: Long)

/**
 * Runs Claude Code turns inside tmux and streams their stream-json output.
 *
 * Each turn is a shell script in its own tmux window. Claude writes to a log file on the server, and
 * the phone only reads that file, so losing the connection never interrupts Claude. The prompt is
 * uploaded as a file and fed to `claude -p` on stdin; prompt text never becomes part of a command line.
 */
class ClaudeRunner(
    private val conn: SshConnection,
    private val tmux: TmuxManager,
    private val claudePath: String,
    private val homeDir: String,
    private val tmuxPath: String = "tmux",
    private val tmuxSocket: String? = null,
) {
    fun stateDir(session: String): String {
        TmuxManager.validateName(session)
        return "$homeDir/.vps-claude-console/sessions/$session"
    }

    /** Starts one turn. Not retried automatically: a failure here is reported to the user. */
    suspend fun startTurn(request: TurnRequest, turnId: String = newTurnId()): TurnHandle {
        TmuxManager.validateName(turnId)
        if (!tmux.exists(request.session)) throw TmuxException.NotFound(request.session)
        val files = TurnFiles(stateDir(request.session), turnId)
        val q = ShellQuote::quote

        writeFile(files.prompt, request.prompt.toByteArray(Charsets.UTF_8))
        writeFile(files.script, buildScript(request, files).toByteArray(Charsets.UTF_8))
        tmux.newWindow(request.session, turnId, request.projectDir, "sh ${q(files.script)}")
        return TurnHandle(request.session, turnId, files)
    }

    internal fun buildScript(request: TurnRequest, files: TurnFiles): String {
        val q = ShellQuote::quote
        val args = mutableListOf(claudePath, "-p", "--output-format", "stream-json", "--verbose")
        if (request.includePartialMessages) args += "--include-partial-messages"
        request.resumeSessionId?.let { args += listOf("--resume", it) }
        request.model?.trim()?.takeIf { it.isNotEmpty() && it.none(Char::isISOControl) }?.let { args += listOf("--model", it) }
        if (request.permissionMode != ClaudePermissionMode.DEFAULT) args += listOf("--permission-mode", request.permissionMode.cli)
        if (request.allowedTools.isNotEmpty()) args += listOf("--allowedTools", request.allowedTools.joinToString(","))
        val claudeDir = claudePath.substringBeforeLast('/', "")
        return buildString {
            appendLine("#!/bin/sh")
            appendLine("# VPS Claude Console: one Claude Code turn. Safe to delete after it finishes.")
            // Relative folders (e.g. "proyek") mean "inside the home folder", the same way SFTP resolves them.
            appendLine("cd \"\$HOME\" && cd ${ShellQuote.quotePath(request.projectDir)} || { echo $EXIT_NO_DIRECTORY > ${q(files.exit)}; exit $EXIT_NO_DIRECTORY; }")
            // Remembered so the chat can be restored with the right folder after the app is reinstalled.
            appendLine("pwd > ${q(files.dir + "/project")} 2>/dev/null")
            if (claudeDir.isNotEmpty()) appendLine("PATH=${q(claudeDir)}:\"\$PATH\"; export PATH")
            appendLine("${ShellQuote.join(args)} < ${q(files.prompt)} > ${q(files.output)} 2> ${q(files.errors)}")
            appendLine("code=\$?")
            appendLine("echo \"\$code\" > ${q(files.exit + ".tmp")} && mv ${q(files.exit + ".tmp")} ${q(files.exit)}")
        }
    }

    /**
     * Streams the turn's output from [fromOffset] until the turn has finished and every byte is read.
     * Safe to call again after a reconnect with the last offset: it never re-runs anything.
     */
    fun tail(handle: TurnHandle, fromOffset: Long = 0): Flow<TailChunk> = flow {
        val q = ShellQuote::quote
        val f = handle.files
        val tmuxCmd = ShellQuote.join(listOfNotNull(tmuxPath, tmuxSocket?.let { "-L" }, tmuxSocket))
        val script = """
            f=${q(f.output)}; x=${q(f.exit)}
            i=0; while [ ! -f "${'$'}f" ] && [ ! -f "${'$'}x" ] && [ ${'$'}i -lt 100 ]; do sleep 0.1; i=${'$'}((i+1)); done
            [ -f "${'$'}f" ] || : > "${'$'}f"
            tail -c +${fromOffset + 1} -F "${'$'}f" 2>/dev/null &
            t=${'$'}!
            while [ ! -f "${'$'}x" ]; do
              if ! $tmuxCmd list-windows -t ${q("=" + handle.session)} -F '#{window_name}' 2>/dev/null | grep -qx ${q(handle.window)}; then
                sleep 1; [ -f "${'$'}x" ] || echo 137 > "${'$'}x"
              fi
              sleep 0.3
            done
            sleep 0.5
            kill ${'$'}t 2>/dev/null
            exit 0
        """.trimIndent()
        var offset = fromOffset
        conn.execStream(script).collect { bytes ->
            offset += bytes.size
            emit(TailChunk(bytes, offset))
        }
        // Catch up on anything written after tail was stopped.
        val rest = readFrom(f.output, offset)
        if (rest.isNotEmpty()) {
            offset += rest.size
            emit(TailChunk(rest, offset))
        }
    }

    /** Reads output bytes from [offset] (used for catch-up and for history replay). */
    suspend fun readFrom(path: String, offset: Long, maxBytes: Int = 32 * 1024 * 1024): ByteArray {
        val r = conn.exec(
            "[ -f ${ShellQuote.quote(path)} ] && tail -c +${offset + 1} ${ShellQuote.quote(path)} | base64 | tr -d '\\n'",
            timeoutMs = 120_000,
            maxOutputBytes = maxBytes * 2,
        )
        val text = r.stdout.trim()
        return if (text.isEmpty()) ByteArray(0) else Base64.getDecoder().decode(text)
    }

    suspend fun status(handle: TurnHandle): TurnStatus {
        val q = ShellQuote::quote
        val r = conn.exec(
            "cat ${q(handle.files.exit)} 2>/dev/null; echo; wc -c < ${q(handle.files.output)} 2>/dev/null || echo 0",
        )
        val lines = r.stdout.lines()
        val exit = lines.getOrNull(0)?.trim()?.toIntOrNull()
        val size = lines.drop(1).firstOrNull { it.isNotBlank() }?.trim()?.toLongOrNull() ?: 0
        val alive = exit == null && runCatching { tmux.windowExists(handle.session, handle.window) }.getOrDefault(false)
        return TurnStatus(exit, alive, size)
    }

    /** Last lines of Claude's stderr for a failed turn. */
    suspend fun errorOutput(handle: TurnHandle): String =
        conn.exec("tail -c 4000 ${ShellQuote.quote(handle.files.errors)} 2>/dev/null").stdout.trim()

    /** Stops a running turn: Ctrl+C first, then the window is closed if Claude did not exit. */
    suspend fun cancel(handle: TurnHandle) {
        val target = TmuxManager.windowTarget(handle.session, handle.window)
        runCatching { tmux.sendKey(target, TmuxKey.CTRL_C) }
        repeat(10) {
            delay(200)
            if (!tmux.windowExists(handle.session, handle.window)) return@repeat
        }
        if (tmux.windowExists(handle.session, handle.window)) tmux.killWindow(handle.session, handle.window)
        conn.exec("[ -f ${ShellQuote.quote(handle.files.exit)} ] || echo 130 > ${ShellQuote.quote(handle.files.exit)}")
    }

    /** Turn ids in [session] that have output but no exit marker, oldest first. */
    suspend fun findUnfinishedTurns(session: String): List<String> {
        val dir = ShellQuote.quote(stateDir(session))
        val r = conn.exec("cd $dir 2>/dev/null && for f in *.jsonl; do [ -e \"\$f\" ] || continue; t=\${f%.jsonl}; [ -f \"\$t.exit\" ] || echo \"\$t\"; done")
        return r.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }.sorted()
    }

    fun handle(session: String, turnId: String) = TurnHandle(session, turnId, TurnFiles(stateDir(session), turnId))

    private suspend fun writeFile(path: String, content: ByteArray) {
        val dir = path.substringBeforeLast('/')
        val r = conn.exec(
            "umask 077 && mkdir -p ${ShellQuote.quote(dir)} && cat > ${ShellQuote.quote(path)}",
            stdin = content,
        )
        if (r.exitCode != 0) throw TmuxException.CommandFailed("Could not write $path: ${r.stderr.take(200)}")
    }

    companion object {
        /** Exit code written when the project folder cannot be entered. */
        const val EXIT_NO_DIRECTORY = 98

        fun newTurnId(now: Long = System.currentTimeMillis()): String =
            "turn-$now-" + (1..4).map { "0123456789abcdef"[java.util.concurrent.ThreadLocalRandom.current().nextInt(16)] }.joinToString("")
    }
}
