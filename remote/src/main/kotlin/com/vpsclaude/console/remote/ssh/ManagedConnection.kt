package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.ConnectionErrorKind
import com.vpsclaude.console.domain.model.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns the SSH connection to one server: connects on demand, watches the link, and reconnects
 * with exponential backoff when it drops (but never after trust or credential failures, which need
 * the user). Each reconnect goes through [connectFn] again, so the host key is re-verified.
 *
 * Only idempotent work is retried by callers after a reconnect; sending a prompt is not.
 */
class ManagedConnection(
    private val scope: CoroutineScope,
    private val connectFn: suspend () -> SshConnection,
    private val policy: ReconnectPolicy = ReconnectPolicy(),
    private val autoReconnect: () -> Boolean = { true },
    private val networkAvailable: Flow<Boolean> = flowOf(true),
    private val clock: () -> Long = System::currentTimeMillis,
    private val healthCheckIntervalMs: Long = 2_000,
    private val onConnected: suspend (SshConnection) -> Unit = {},
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val mutex = Mutex()

    @Volatile
    private var current: SshConnection? = null
    private var watchdog: Job? = null

    @Volatile
    private var userWantsConnection = false

    /** Returns a live connection, connecting first if needed. Throws [SshException] on failure. */
    suspend fun get(): SshConnection {
        current?.takeIf { it.isConnected }?.let { return it }
        return mutex.withLock {
            current?.takeIf { it.isConnected }?.let { return@withLock it }
            userWantsConnection = true
            connectOnce(reconnecting = false).also { startWatchdog() }
        }
    }

    suspend fun <T> use(block: suspend (SshConnection) -> T): T = block(get())

    fun disconnect() {
        userWantsConnection = false
        watchdog?.cancel()
        watchdog = null
        current?.close()
        current = null
        _state.value = ConnectionState.Disconnected
    }

    private suspend fun connectOnce(reconnecting: Boolean): SshConnection {
        if (!reconnecting) _state.value = ConnectionState.Connecting
        try {
            val conn = connectFn()
            current?.close()
            current = conn
            _state.value = ConnectionState.Connected(clock())
            onConnected(conn)
            return conn
        } catch (e: SshException) {
            _state.value = e.toState()
            throw e
        }
    }

    private fun startWatchdog() {
        watchdog?.cancel()
        watchdog = scope.launch {
            while (isActive) {
                delay(healthCheckIntervalMs)
                val conn = current ?: break
                if (!userWantsConnection) break
                if (!conn.isConnected) {
                    conn.close()
                    if (!autoReconnect()) {
                        _state.value = ConnectionState.Error(ConnectionErrorKind.DISCONNECTED)
                        break
                    }
                    if (!reconnectLoop()) break
                }
            }
        }
    }

    /** Returns true once reconnected; false when giving up. */
    private suspend fun reconnectLoop(): Boolean {
        for (attempt in 1..policy.maxAttempts) {
            if (!userWantsConnection) return false
            val wait = policy.delayFor(attempt)
            _state.value = ConnectionState.Reconnecting(attempt, policy.maxAttempts, wait)
            delay(wait)
            // Do not burn attempts while the device has no network at all.
            networkAvailable.first { it }
            val result = runCatching { mutex.withLock { connectOnce(reconnecting = true) } }
            if (result.isSuccess) return true
            val error = result.exceptionOrNull()
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (error is SshException && !error.isRetryable) return false // state already set (auth / host key)
        }
        _state.value = ConnectionState.Error(ConnectionErrorKind.DISCONNECTED, "Gave up after ${policy.maxAttempts} attempts")
        return false
    }
}

fun SshException.toState(): ConnectionState = when (this) {
    is SshException.HostKeyUnknown -> ConnectionState.HostKeyUnknown(challenge)
    is SshException.HostKeyChanged -> ConnectionState.HostKeyChanged(challenge, expectedFingerprint)
    is SshException.AuthenticationFailed -> ConnectionState.AuthenticationFailed
    is SshException.InvalidKey -> ConnectionState.Error(
        if (needsPassphrase) ConnectionErrorKind.KEY_PASSPHRASE else ConnectionErrorKind.INVALID_KEY,
    )
    is SshException.Connection -> ConnectionState.Error(kind)
    is SshException.CommandTimeout -> ConnectionState.Error(ConnectionErrorKind.TIMEOUT)
}
