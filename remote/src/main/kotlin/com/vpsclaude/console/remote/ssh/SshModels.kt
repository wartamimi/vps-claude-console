package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.ConnectionErrorKind
import com.vpsclaude.console.domain.model.HostKeyChallenge

data class SshTarget(val host: String, val port: Int, val username: String)

/** Authentication material. [toString] never prints secrets. */
sealed interface SshAuth {
    class Password(val password: String) : SshAuth {
        override fun toString() = "SshAuth.Password(<redacted>)"
    }

    class PrivateKey(val privateKeyPem: String, val passphrase: String?) : SshAuth {
        override fun toString() = "SshAuth.PrivateKey(<redacted>)"
    }
}

data class SshOptions(
    val connectTimeoutMs: Int = 15_000,
    /** Socket read timeout. 0 disables it; keepalive detects dead links instead. */
    val readTimeoutMs: Int = 0,
    val keepAliveSeconds: Int = 15,
    val commandTimeoutMs: Long = 30_000,
)

/** Typed SSH failures. Messages never include credentials. */
sealed class SshException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class HostKeyUnknown(val challenge: HostKeyChallenge) :
        SshException("Host key for ${challenge.host}:${challenge.port} is not trusted yet")

    class HostKeyChanged(val challenge: HostKeyChallenge, val expectedFingerprint: String) :
        SshException("Host key for ${challenge.host}:${challenge.port} has changed")

    class AuthenticationFailed(cause: Throwable? = null) : SshException("Authentication failed", cause)

    class InvalidKey(val needsPassphrase: Boolean, cause: Throwable? = null) :
        SshException(if (needsPassphrase) "The private key needs a passphrase" else "The private key could not be read", cause)

    class Connection(val kind: ConnectionErrorKind, message: String, cause: Throwable? = null) : SshException(message, cause)

    class CommandTimeout(val timeoutMs: Long) : SshException("Command timed out after ${timeoutMs}ms")

    /** Whether retrying the same connection can help (network trouble) or not (trust, credentials). */
    val isRetryable: Boolean
        get() = this is Connection && kind in setOf(
            ConnectionErrorKind.TIMEOUT,
            ConnectionErrorKind.UNREACHABLE,
            ConnectionErrorKind.REFUSED,
            ConnectionErrorKind.DISCONNECTED,
            ConnectionErrorKind.NO_NETWORK,
        )
}

data class ExecResult(val exitCode: Int?, val stdout: String, val stderr: String) {
    val isSuccess: Boolean get() = exitCode == 0
}
