package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.remote.terminal.AnsiParser
import com.vpsclaude.console.remote.tmux.TmuxKey
import com.vpsclaude.console.remote.tmux.TmuxManager
import com.vpsclaude.console.remote.util.ShellQuote
import kotlinx.coroutines.delay

/**
 * Drives Claude Code's own interactive `/login` in a private tmux session, so the user signs in from
 * the app: the sign-in link is shown as a button and the code is typed into a dialog. The app never
 * sees the user's password; the sign-in happens in their browser and Claude Code stores the result.
 *
 * This follows Claude Code's interactive screens, which can change between versions. When a screen
 * is not recognised, [Outcome.Unrecognised] carries the screen text and the user can finish in the terminal.
 */
class ClaudeLogin(private val tmux: TmuxManager, private val claudePath: String, private val homeDir: String) {
    sealed interface Outcome {
        data class Link(val url: String) : Outcome
        data object Done : Outcome
        data class Unrecognised(val screen: String) : Outcome
    }

    suspend fun start(): Outcome {
        runCatching { tmux.kill(SESSION) }
        tmux.create(SESSION, homeDir)
        val t = TmuxManager.sessionTarget(SESSION)
        tmux.sendText(t, ShellQuote.quote(claudePath))
        tmux.sendKey(t, TmuxKey.ENTER)
        // Wait for Claude's prompt, then open the login menu and take the first option (Claude account).
        if (!waitFor(15_000) { it.contains("/help") || it.contains("❯") || it.contains(">") }) return Outcome.Unrecognised(screen())
        tmux.sendText(t, "/login")
        delay(400)
        tmux.sendKey(t, TmuxKey.ENTER)
        if (waitFor(10_000) { it.contains("Select login method", ignoreCase = true) || findUrl(it) != null }) {
            if (findUrl(screen()) == null) tmux.sendKey(t, TmuxKey.ENTER)
        }
        var url: String? = null
        waitFor(30_000) { s -> findUrl(s)?.also { url = it } != null }
        return url?.let { Outcome.Link(it) } ?: Outcome.Unrecognised(screen())
    }

    /** Types the code the browser showed and waits for Claude Code to confirm. */
    suspend fun submitCode(code: String): Outcome {
        val clean = code.trim()
        require(clean.isNotEmpty() && clean.length < 2_000 && clean.none { it.isISOControl() }) { "Invalid code" }
        val t = TmuxManager.sessionTarget(SESSION)
        tmux.sendText(t, clean)
        tmux.sendKey(t, TmuxKey.ENTER)
        val ok = waitFor(45_000) { s ->
            s.contains("Login successful", true) || s.contains("Logged in", true) || s.contains("successfully", true)
        }
        if (!ok) return Outcome.Unrecognised(screen())
        // Leave Claude's prompts gracefully, then close the helper session.
        repeat(3) { runCatching { tmux.sendKey(t, TmuxKey.ENTER) }; delay(300) }
        cancel()
        return Outcome.Done
    }

    suspend fun cancel() {
        runCatching { tmux.kill(SESSION) }
    }

    private suspend fun screen(): String = runCatching { AnsiParser.stripAnsi(tmux.capture(TmuxManager.sessionTarget(SESSION), 100)) }.getOrDefault("")

    private suspend fun waitFor(timeoutMs: Long, predicate: (String) -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (predicate(screen())) return true
            delay(700)
        }
        return false
    }

    companion object {
        const val SESSION = "vcc-login"

        /** The sign-in link Claude Code prints; long links are joined by capture-pane -J. */
        fun findUrl(screen: String): String? =
            Regex("https://[^\\s\"'<>]*(oauth|authorize|login)[^\\s\"'<>]*").find(screen)?.value
    }
}
