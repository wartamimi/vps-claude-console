package com.vpsclaude.console.remote.server

import com.vpsclaude.console.domain.model.ClaudeInfo
import com.vpsclaude.console.domain.model.ServerCapabilities
import com.vpsclaude.console.domain.model.ServerStats
import com.vpsclaude.console.domain.model.TmuxInfo
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.util.ShellQuote

/** Read-only checks of what a server has installed, and live resource figures. */
class ServerProbe(private val conn: SshConnection) {

    suspend fun capabilities(claudeOverride: String? = null): ServerCapabilities {
        val override = ShellQuote.quote(claudeOverride ?: "")
        val script = """
            printf 'HOME=%s\n' "${'$'}HOME"
            t=${'$'}(command -v tmux 2>/dev/null || bash -lc 'command -v tmux' 2>/dev/null)
            [ -n "${'$'}t" ] && printf 'TMUX_PATH=%s\nTMUX_VERSION=%s\n' "${'$'}t" "${'$'}(${'$'}t -V 2>/dev/null)"
            c=$override
            [ -z "${'$'}c" ] && c=${'$'}(command -v claude 2>/dev/null)
            [ -z "${'$'}c" ] && c=${'$'}(bash -lc 'command -v claude' 2>/dev/null)
            found=
            for p in "${'$'}c" "${'$'}HOME/.local/bin/claude" "${'$'}HOME/.claude/local/claude" "${'$'}HOME/.npm-global/bin/claude" /usr/local/bin/claude /usr/bin/claude ${'$'}HOME/.nvm/versions/node/*/bin/claude; do
              if [ -n "${'$'}p" ] && [ -x "${'$'}p" ]; then found="${'$'}p"; break; fi
            done
            if [ -n "${'$'}found" ]; then
              PATH="${'$'}(dirname "${'$'}found"):${'$'}PATH"; export PATH
              printf 'CLAUDE_PATH=%s\n' "${'$'}found"
              printf 'CLAUDE_VERSION=%s\n' "${'$'}("${'$'}found" --version 2>/dev/null | head -n 1)"
              h=${'$'}("${'$'}found" --help 2>/dev/null)
              case "${'$'}h" in *include-partial-messages*) echo PARTIAL=1;; esac
              case "${'$'}h" in *stream-json*) echo STREAMJSON=1;; esac
            fi
            sudo -n true 2>/dev/null && echo SUDO=1
            exit 0
        """.trimIndent()
        val out = conn.exec(script, timeoutMs = 45_000).stdout
        val kv = out.lines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1).trim()
        }.toMap()
        val tmuxVersion = kv["TMUX_VERSION"]?.removePrefix("tmux ")?.takeIf { it.isNotBlank() }
        val claudePath = kv["CLAUDE_PATH"]?.takeIf { it.isNotBlank() }
        return ServerCapabilities(
            tmux = TmuxInfo(installed = kv["TMUX_PATH"] != null, version = tmuxVersion, path = kv["TMUX_PATH"]),
            claude = ClaudeInfo(
                installed = claudePath != null,
                path = claudePath,
                version = kv["CLAUDE_VERSION"]?.takeIf { it.isNotBlank() },
                // Older builds may not list stream-json in --help but still support it.
                supportsStreamJson = claudePath != null,
                supportsPartialMessages = kv["PARTIAL"] == "1",
            ),
            homeDirectory = kv["HOME"]?.takeIf { it.isNotBlank() } ?: "~",
            canSudoWithoutPassword = kv["SUDO"] == "1",
        )
    }

    suspend fun stats(): ServerStats? {
        val r = conn.exec(
            "cat /proc/loadavg; grep -E '^(MemTotal|MemAvailable):' /proc/meminfo; df -Pk / | tail -n 1; cat /proc/uptime",
        )
        if (r.exitCode != 0) return null
        return parseStats(r.stdout)
    }

    /**
     * Installs tmux with apt. Only called after the user confirmed it, and only works where sudo
     * does not need a password; otherwise the app shows the manual command.
     */
    suspend fun installTmux(): Boolean {
        val r = conn.exec(
            "sudo -n apt-get update -qq && sudo -n env DEBIAN_FRONTEND=noninteractive apt-get install -y tmux",
            timeoutMs = 300_000,
        )
        return r.exitCode == 0
    }

    companion object {
        internal fun parseStats(text: String): ServerStats? {
            val lines = text.lines().filter { it.isNotBlank() }
            val load = lines.getOrNull(0)?.split(Regex("\\s+")) ?: return null
            fun memKb(key: String) = lines.firstOrNull { it.startsWith("$key:") }
                ?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()?.times(1024)
            val df = lines.firstOrNull { it.startsWith("/") }?.split(Regex("\\s+"))
            val uptime = lines.lastOrNull()?.split(' ')?.firstOrNull()?.toDoubleOrNull()
            return ServerStats(
                load1 = load.getOrNull(0)?.toDoubleOrNull() ?: return null,
                load5 = load.getOrNull(1)?.toDoubleOrNull() ?: 0.0,
                load15 = load.getOrNull(2)?.toDoubleOrNull() ?: 0.0,
                memTotalBytes = memKb("MemTotal") ?: 0,
                memAvailableBytes = memKb("MemAvailable") ?: 0,
                diskTotalBytes = df?.getOrNull(1)?.toLongOrNull()?.times(1024) ?: 0,
                diskAvailableBytes = df?.getOrNull(3)?.toLongOrNull()?.times(1024) ?: 0,
                uptimeSeconds = uptime?.toLong() ?: 0,
            )
        }
    }
}
