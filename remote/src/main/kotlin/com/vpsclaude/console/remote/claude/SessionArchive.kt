package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.ChatMessage
import com.vpsclaude.console.domain.model.MessageRole
import com.vpsclaude.console.domain.model.MessageStatus
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.tmux.TmuxManager
import com.vpsclaude.console.remote.util.ShellQuote

/** One chat's files on the server, found under `~/.vps-claude-console/sessions/<session>`. */
data class ArchivedSession(
    val session: String,
    /** Absolute project folder recorded by the turn script, if any (older turns did not record it). */
    val projectDir: String?,
    /** Turn ids, oldest first. */
    val turnIds: List<String>,
)

class ArchivedTurn(val turnId: String, val prompt: String, val output: ByteArray, val exitCode: Int?)

/** What a turn looks like once replayed. */
data class ReplayedTurn(
    val messages: List<ChatMessage>,
    val claudeSessionId: String?,
    val cwd: String?,
    val startedAt: Long,
)

/**
 * Reads chats back from the files Claude turns leave on the server, so history survives the app
 * being uninstalled. Nothing here writes to the server or runs Claude; it only lists and reads.
 */
class SessionArchive(private val conn: SshConnection, private val runner: ClaudeRunner, private val homeDir: String) {
    private val root get() = "$homeDir/.vps-claude-console/sessions"

    suspend fun list(): List<ArchivedSession> {
        val script = """
            cd ${ShellQuote.quote(root)} 2>/dev/null || exit 0
            for d in */; do
              d=${'$'}{d%/}; [ -d "${'$'}d" ] || continue
              printf 'S\t%s\t' "${'$'}d"
              [ -f "${'$'}d/project" ] && head -c 4096 "${'$'}d/project" | tr -d '\n\t\r'
              printf '\n'
              for p in "${'$'}d"/*.prompt; do [ -e "${'$'}p" ] || continue; t=${'$'}{p##*/}; printf 'T\t%s\n' "${'$'}{t%.prompt}"; done
            done
        """.trimIndent()
        return parseListing(conn.exec(script, timeoutMs = 60_000).stdout)
    }

    suspend fun read(session: String, turnId: String): ArchivedTurn {
        TmuxManager.validateName(turnId)
        val files = runner.handle(session, turnId).files
        val prompt = runner.readFrom(files.prompt, 0, maxBytes = 1024 * 1024).toString(Charsets.UTF_8)
        val output = runner.readFrom(files.output, 0)
        val exit = conn.exec("cat ${ShellQuote.quote(files.exit)} 2>/dev/null").stdout.trim().toIntOrNull()
        return ArchivedTurn(turnId, prompt, output, exit)
    }

    companion object {
        internal fun parseListing(text: String): List<ArchivedSession> {
            val out = mutableListOf<ArchivedSession>()
            var name: String? = null
            var project: String? = null
            val turns = mutableListOf<String>()
            fun flush() {
                val n = name ?: return
                if (turns.isNotEmpty()) out += ArchivedSession(n, project, turns.sortedBy { turnStartedAt(it) ?: 0L })
                turns.clear()
            }
            for (line in text.lineSequence()) {
                val parts = line.split('\t')
                when (parts[0]) {
                    "S" -> {
                        flush()
                        val n = parts.getOrNull(1)
                        name = n?.takeIf { runCatching { TmuxManager.validateName(it) }.isSuccess }
                        project = parts.getOrNull(2)?.trim()?.takeIf { it.startsWith("/") }
                    }
                    "T" -> parts.getOrNull(1)?.takeIf { name != null && runCatching { TmuxManager.validateName(it) }.isSuccess }?.let { turns += it }
                }
            }
            flush()
            return out
        }

        /** Turn ids look like `turn-<epoch ms>-<hex>`. */
        fun turnStartedAt(turnId: String): Long? = turnId.split('-').getOrNull(1)?.toLongOrNull()

        /**
         * Rebuilds the chat messages of one finished turn. Ids match the ones a live turn produces,
         * so restoring twice, or restoring a chat that is still on the phone, never duplicates anything.
         * [interruptedReason] gives the text for a turn without a result (cancelled or failed), or null to add nothing.
         */
        fun replay(conversationId: String, turn: ArchivedTurn, interruptedReason: (exitCode: Int?) -> Pair<String, Boolean>?): ReplayedTurn {
            val start = turnStartedAt(turn.turnId) ?: 0L
            var tick = start
            val assembler = TurnAssembler(conversationId, turn.turnId, clock = { ++tick })
            val user = ChatMessage(
                id = "${turn.turnId}:user", conversationId = conversationId, role = MessageRole.USER,
                content = turn.prompt.trim(), timestamp = start, status = MessageStatus.COMPLETE, turnId = turn.turnId,
            )
            val parser = StreamJsonParser()
            var cwd: String? = null
            (parser.feed(turn.output) + parser.finish()).forEach { e ->
                if (e is ClaudeEvent.SystemInit && cwd == null) cwd = e.cwd
                assembler.apply(e)
            }
            if (assembler.result == null) {
                interruptedReason(turn.exitCode)?.let { (reason, cancelled) -> assembler.markInterrupted(reason, cancelled) }
            }
            val messages = listOf(user) + assembler.messages().map {
                if (it.status == MessageStatus.STREAMING) it.copy(status = MessageStatus.COMPLETE) else it
            }
            return ReplayedTurn(messages, assembler.claudeSessionId, cwd, start)
        }
    }
}
