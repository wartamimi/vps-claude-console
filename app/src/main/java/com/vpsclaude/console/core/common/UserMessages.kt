package com.vpsclaude.console.core.common

import androidx.annotation.StringRes
import com.vpsclaude.console.R
import com.vpsclaude.console.domain.model.ConnectionErrorKind
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.RemoteFsException
import com.vpsclaude.console.remote.ssh.SshException
import com.vpsclaude.console.remote.tmux.TmuxException

/**
 * Maps failures to user-facing string resources. Raw exception messages are never shown, so
 * nothing the user typed (passwords, prompts, paths) can be echoed back through an error.
 */
object UserMessages {
    @StringRes
    fun forThrowable(t: Throwable): Int = when (t) {
        is SshException.HostKeyUnknown -> R.string.error_host_key_unknown
        is SshException.HostKeyChanged -> R.string.error_host_key_changed
        is SshException.AuthenticationFailed -> R.string.error_auth_failed
        is SshException.InvalidKey -> if (t.needsPassphrase) R.string.error_key_passphrase else R.string.error_invalid_key
        is SshException.CommandTimeout -> R.string.error_timeout
        is SshException.Connection -> forKind(t.kind)
        is TmuxException.NotInstalled -> R.string.error_tmux_missing
        is TmuxException.AlreadyExists -> R.string.error_session_exists
        is TmuxException.NotFound -> R.string.error_session_gone
        is TmuxException.DirectoryNotFound -> R.string.error_directory_missing
        is TmuxException -> R.string.error_tmux_failed
        is RemoteFsException.NotFound -> R.string.error_file_not_found
        is RemoteFsException.PermissionDenied -> R.string.error_permission_denied
        is RemoteFsException.AlreadyExists -> R.string.error_file_exists
        is RemoteFsException.NotEmpty -> R.string.error_dir_not_empty
        is RemoteFsException -> R.string.error_file_operation
        is MissingCredentialsException -> R.string.error_missing_credentials
        is ClaudeNotInstalledException -> R.string.error_claude_missing
        is com.vpsclaude.console.remote.claude.ClaudeSetupException -> when (t.kind) {
            com.vpsclaude.console.remote.claude.ClaudeSetupException.Kind.INVALID_URL -> R.string.provider_error_url
            com.vpsclaude.console.remote.claude.ClaudeSetupException.Kind.MISSING_KEY -> R.string.provider_error_key
            com.vpsclaude.console.remote.claude.ClaudeSetupException.Kind.INVALID_VALUE -> R.string.provider_error_value
            com.vpsclaude.console.remote.claude.ClaudeSetupException.Kind.UNREADABLE_SETTINGS -> R.string.provider_error_unreadable
            com.vpsclaude.console.remote.claude.ClaudeSetupException.Kind.WRITE_FAILED -> R.string.provider_error_write
        }
        else -> R.string.error_generic
    }

    @StringRes
    fun forKind(kind: ConnectionErrorKind): Int = when (kind) {
        ConnectionErrorKind.TIMEOUT -> R.string.error_timeout
        ConnectionErrorKind.UNREACHABLE -> R.string.error_unreachable
        ConnectionErrorKind.UNKNOWN_HOST -> R.string.error_unknown_host
        ConnectionErrorKind.REFUSED -> R.string.error_refused
        ConnectionErrorKind.NO_NETWORK -> R.string.error_no_network
        ConnectionErrorKind.INVALID_KEY -> R.string.error_invalid_key
        ConnectionErrorKind.KEY_PASSPHRASE -> R.string.error_key_passphrase
        ConnectionErrorKind.PROTOCOL -> R.string.error_protocol
        ConnectionErrorKind.DISCONNECTED -> R.string.error_disconnected
        ConnectionErrorKind.UNKNOWN -> R.string.error_generic
    }

    @StringRes
    fun forState(state: ConnectionState): Int = when (state) {
        ConnectionState.Disconnected -> R.string.status_disconnected
        ConnectionState.Connecting -> R.string.status_connecting
        is ConnectionState.Connected -> R.string.status_connected
        is ConnectionState.Reconnecting -> R.string.status_reconnecting
        ConnectionState.AuthenticationFailed -> R.string.status_auth_failed
        is ConnectionState.HostKeyUnknown -> R.string.status_host_key_unknown
        is ConnectionState.HostKeyChanged -> R.string.status_host_key_changed
        is ConnectionState.Error -> R.string.status_error
    }
}

class MissingCredentialsException : Exception("No stored credentials for this server")
class ClaudeNotInstalledException : Exception("Claude Code was not found on the server")
