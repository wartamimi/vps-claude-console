package com.vpsclaude.console.remote.tmux

import com.vpsclaude.console.domain.model.TmuxInfo
import com.vpsclaude.console.domain.model.TmuxSession
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.util.ShellQuote
import java.security.SecureRandom

sealed class TmuxException(message: String) : Exception(message) {
    class NotInstalled : TmuxException("tmux is not installed on the server")
    class AlreadyExists(val name: String) : TmuxException("A tmux session named $name already exists")
    class NotFound(val name: String) : TmuxException("tmux session $name no longer exists")
    class InvalidName(val name: String) : TmuxException("Invalid tmux session name")
    class DirectoryNotFound(val path: String) : TmuxException("Directory not found: $path")
    class CommandFailed(val stderr: String) : TmuxException("tmux failed: ${stderr.take(200)}")
}

/** Keys that the terminal quick controls can send. Y and N are sent as literal text. */
enum class TmuxKey(val tmuxName: String) {
    ENTER("Enter"), ESCAPE("Escape"), CTRL_C("C-c"), CTRL_D("C-d"), TAB("Tab"),
    UP("Up"), DOWN("Down"), LEFT("Left"), RIGHT("Right"), BACKSPACE("BSpace"),
}

/**
 * tmux operations over SSH. Every argument is quoted with [ShellQuote]; session names are validated
 * against tmux's own rules, and targets use `=name` so a prefix never matches another session.
 *
 * [socketName] selects a private tmux server (`tmux -L`), used by tests to stay isolated.
 */
class TmuxManager(
    private val conn: SshConnection,
    private val tmuxPath: String = "tmux",
    private val socketName: String? = null,
) {
    private fun cmd(vararg args: String): String {
        val base = mutableListOf(tmuxPath)
        if (socketName != null) base += listOf("-L", socketName)
        return ShellQuote.join(base + args)
    }

    suspend fun info(): TmuxInfo {
        val r = conn.exec("${ShellQuote.quote(tmuxPath)} -V 2>/dev/null; command -v ${ShellQuote.quote(tmuxPath)}")
        val lines = r.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val version = lines.firstOrNull { it.startsWith("tmux") }
        val path = lines.firstOrNull { it.startsWith("/") }
        return TmuxInfo(installed = version != null, version = version?.removePrefix("tmux ")?.trim(), path = path)
    }

    suspend fun list(): List<TmuxSession> {
        val r = conn.exec(cmd("list-sessions", "-F", FORMAT))
        if (r.exitCode != 0) {
            if (isNoServer(r.stderr)) return emptyList()
            if (isNotInstalled(r.exitCode, r.stderr)) throw TmuxException.NotInstalled()
            throw TmuxException.CommandFailed(r.stderr)
        }
        return r.stdout.lineSequence().filter { it.isNotBlank() }.mapNotNull(::parseSession).toList()
    }

    suspend fun exists(name: String): Boolean {
        validateName(name)
        val r = conn.exec(cmd("has-session", "-t", "=$name"))
        if (isNotInstalled(r.exitCode, r.stderr)) throw TmuxException.NotInstalled()
        return r.exitCode == 0
    }

    /**
     * Creates a detached session in [directory]. Refuses to create a duplicate: the existence check
     * and creation run as one remote command so two taps cannot race into two sessions.
     */
    suspend fun create(name: String, directory: String): TmuxSession {
        validateName(name)
        val dir = ShellQuote.quotePath(directory)
        val script = buildString {
            append("[ -d $dir ] || { echo NO_DIR; exit 3; }; ")
            append("if ${cmd("has-session", "-t", "=$name")} 2>/dev/null; then echo EXISTS; exit 4; fi; ")
            append("cd $dir && ${cmd("new-session", "-d", "-s", name, "-x", "200", "-y", "50")}")
        }
        val r = conn.exec(script)
        when {
            r.exitCode == 0 -> Unit
            "NO_DIR" in r.stdout -> throw TmuxException.DirectoryNotFound(directory)
            "EXISTS" in r.stdout -> throw TmuxException.AlreadyExists(name)
            isNotInstalled(r.exitCode, r.stderr) -> throw TmuxException.NotInstalled()
            else -> throw TmuxException.CommandFailed(r.stderr)
        }
        return list().firstOrNull { it.name == name } ?: throw TmuxException.NotFound(name)
    }

    suspend fun kill(name: String) {
        validateName(name)
        val r = conn.exec(cmd("kill-session", "-t", "=$name"))
        if (r.exitCode != 0 && !isMissing(r.stderr)) throw TmuxException.CommandFailed(r.stderr)
    }

    /** Starts [shellCommand] in a new background window; the window closes when the command ends. */
    suspend fun newWindow(session: String, window: String, directory: String, shellCommand: String) {
        validateName(session)
        validateName(window)
        val r = conn.exec(
            "cd ${ShellQuote.quotePath(directory)} 2>/dev/null || { echo NO_DIR; exit 3; }; " +
                cmd("new-window", "-d", "-t", "=$session", "-n", window, shellCommand),
        )
        if (r.exitCode != 0) {
            if ("NO_DIR" in r.stdout) throw TmuxException.DirectoryNotFound(directory)
            if (isMissing(r.stderr)) throw TmuxException.NotFound(session)
            throw TmuxException.CommandFailed(r.stderr)
        }
    }

    suspend fun windowExists(session: String, window: String): Boolean {
        val r = conn.exec(cmd("list-windows", "-t", "=$session", "-F", "#{window_name}"))
        return r.exitCode == 0 && r.stdout.lines().any { it.trim() == window }
    }

    suspend fun killWindow(session: String, window: String) {
        conn.exec(cmd("kill-window", "-t", "=$session:=$window"))
    }

    /** Types [text] literally into the pane (no key-name interpretation). */
    suspend fun sendText(target: String, text: String) {
        if (text.isEmpty()) return
        val r = conn.exec(cmd("send-keys", "-t", target, "-l", "--", text))
        if (r.exitCode != 0) failTarget(target, r.stderr)
    }

    suspend fun sendKey(target: String, key: TmuxKey) {
        val r = conn.exec(cmd("send-keys", "-t", target, key.tmuxName))
        if (r.exitCode != 0) failTarget(target, r.stderr)
    }

    /** Returns the visible screen plus [historyLines] of scrollback, with ANSI colour codes kept. */
    suspend fun capture(target: String, historyLines: Int = 200): String {
        val r = conn.exec(cmd("capture-pane", "-p", "-e", "-J", "-t", target, "-S", "-$historyLines"))
        if (r.exitCode != 0) failTarget(target, r.stderr)
        return r.stdout
    }

    /** Fits the session's window to the phone's terminal size. */
    suspend fun resize(session: String, columns: Int, rows: Int) {
        conn.exec(cmd("resize-window", "-t", "=$session", "-x", columns.coerceIn(20, 500).toString(), "-y", rows.coerceIn(5, 200).toString()))
    }

    private fun failTarget(target: String, stderr: String): Nothing {
        if (isMissing(stderr)) throw TmuxException.NotFound(target.removePrefix("=").substringBefore(':'))
        throw TmuxException.CommandFailed(stderr)
    }

    companion object {
        private const val SEP = "|"
        private val FORMAT = listOf(
            "#{session_name}", "#{session_created}", "#{session_attached}", "#{session_windows}",
            "#{session_activity}", "#{pane_current_path}",
        ).joinToString(SEP)
        private val NAME = Regex("^[A-Za-z0-9_-]{1,64}$")
        private val random = SecureRandom()

        fun validateName(name: String) {
            if (!NAME.matches(name)) throw TmuxException.InvalidName(name)
        }

        /** `vcc-<folder>-<random>`: readable, unique, and always a valid tmux name. */
        fun newSessionName(projectPath: String): String {
            val folder = projectPath.trimEnd('/').substringAfterLast('/').ifBlank { "home" }
            val slug = folder.lowercase().replace(Regex("[^a-z0-9_-]"), "-").trim('-').take(24).ifBlank { "project" }
            val suffix = (1..6).map { "0123456789abcdef"[random.nextInt(16)] }.joinToString("")
            return "${TmuxSession.SESSION_PREFIX}$slug-$suffix"
        }

        /** Pane target for a session's current window. The trailing colon is required for pane commands. */
        fun sessionTarget(session: String) = "=$session:"
        fun windowTarget(session: String, window: String) = "=$session:=$window"

        internal fun parseSession(line: String): TmuxSession? {
            val parts = line.split(SEP, limit = 6)
            if (parts.size < 5) return null
            return TmuxSession(
                name = parts[0],
                createdAtEpochSec = parts[1].toLongOrNull(),
                attachedClients = parts[2].toIntOrNull() ?: 0,
                windows = parts[3].toIntOrNull() ?: 1,
                lastActivityEpochSec = parts[4].toLongOrNull(),
                currentPath = parts.getOrNull(5)?.takeIf { it.isNotBlank() },
            )
        }

        private fun isNoServer(stderr: String) =
            "no server running" in stderr || "error connecting to" in stderr || "No such file or directory" in stderr

        private fun isMissing(stderr: String) =
            "can't find" in stderr || "no server running" in stderr || "session not found" in stderr

        private fun isNotInstalled(exitCode: Int?, stderr: String) =
            exitCode == 127 || "command not found" in stderr || "not found" in stderr && "tmux" in stderr && "can't find" !in stderr
    }
}
