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
