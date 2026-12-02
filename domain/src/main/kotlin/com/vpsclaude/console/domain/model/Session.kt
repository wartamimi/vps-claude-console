package com.vpsclaude.console.domain.model

/** A tmux session that exists on the server right now. */
data class TmuxSession(
    val name: String,
    val createdAtEpochSec: Long?,
    val attachedClients: Int,
    val windows: Int,
    val lastActivityEpochSec: Long?,
    val currentPath: String?,
) {
    /** Sessions created by this app carry the `vcc-` prefix. */
    val isManagedByApp: Boolean get() = name.startsWith(SESSION_PREFIX)

    companion object {
        const val SESSION_PREFIX = "vcc-"
    }
}

data class TmuxInfo(val installed: Boolean, val version: String?, val path: String?)

data class ClaudeInfo(
    val installed: Boolean,
    val path: String?,
    val version: String?,
    val supportsStreamJson: Boolean,
    val supportsPartialMessages: Boolean,
)

/** What a server offers, probed once per connection. */
data class ServerCapabilities(
    val tmux: TmuxInfo,
    val claude: ClaudeInfo,
    val homeDirectory: String,
    val canSudoWithoutPassword: Boolean,
)

/** Where Claude Code on a server gets its model from. */
enum class ClaudeProvider { CLAUDE_ACCOUNT, ANTHROPIC_API, THIRD_PARTY }

/**
 * Provider settings read from `~/.claude/settings.json` on the server. The key itself is never kept
 * on the phone; [keyHint] holds only its last characters so the user can tell which key is set.
 */
data class ClaudeProviderConfig(
    val provider: ClaudeProvider,
    val baseUrl: String? = null,
    val model: String? = null,
    val keyHint: String? = null,
)

/** Steps of signing in to a Claude account from the app. */
sealed interface ClaudeLoginState {
    data object Idle : ClaudeLoginState
    data object Starting : ClaudeLoginState
    data class WaitingForCode(val url: String) : ClaudeLoginState
    data object Verifying : ClaudeLoginState
    data object Success : ClaudeLoginState
    data class Failed(val screen: String) : ClaudeLoginState
}
