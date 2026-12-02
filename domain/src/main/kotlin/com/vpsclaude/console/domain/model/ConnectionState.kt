package com.vpsclaude.console.domain.model

/** Connection state of one server, as shown on server cards and chat headers. */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val since: Long) : ConnectionState
    data class Reconnecting(val attempt: Int, val maxAttempts: Int, val nextDelayMs: Long) : ConnectionState
    data object AuthenticationFailed : ConnectionState

    /** First connection to this host: the user must look at the fingerprint and decide. */
    data class HostKeyUnknown(val challenge: HostKeyChallenge) : ConnectionState

    /** The presented key does not match the trusted one. Never accepted automatically. */
    data class HostKeyChanged(val challenge: HostKeyChallenge, val expectedFingerprint: String) : ConnectionState
    data class Error(val kind: ConnectionErrorKind, val detail: String? = null) : ConnectionState

    val isConnected: Boolean get() = this is Connected
    val isBusy: Boolean get() = this is Connecting || this is Reconnecting
}

data class HostKeyChallenge(
    val host: String,
    val port: Int,
    val keyType: String,
    val fingerprint: String,
    val publicKeyBase64: String,
)

enum class ConnectionErrorKind {
    TIMEOUT,
    UNREACHABLE,
    UNKNOWN_HOST,
    REFUSED,
    NO_NETWORK,
    INVALID_KEY,
    KEY_PASSPHRASE,
    PROTOCOL,
    DISCONNECTED,
    UNKNOWN,
}
