package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.ConnectionErrorKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.sftp.SFTPClient
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * One authenticated SSH connection. All calls are main-safe: blocking I/O runs on [Dispatchers.IO],
 * and cancelling the caller closes the underlying channel so nothing is left running locally.
 *
 * This is internal plumbing for typed services (tmux, Claude, SFTP, probes). Commands passed to
 * [exec] must already be built with [com.vpsclaude.console.remote.util.ShellQuote].
 */
class SshConnection internal constructor(
    private val client: SSHClient,
    val target: SshTarget,
    private val options: SshOptions,
) : Closeable {

    val isConnected: Boolean get() = client.isConnected && client.isAuthenticated

    @Volatile
    private var sftpClient: SFTPClient? = null
    private val sftpLock = Any()

    /**
     * Runs [command] and collects its output. [stdin] (if any) is written then closed (EOF).
     * Output beyond [maxOutputBytes] per stream is dropped to protect memory.
     */
    suspend fun exec(
        command: String,
        stdin: ByteArray? = null,
        timeoutMs: Long = options.commandTimeoutMs,
        maxOutputBytes: Int = 4 * 1024 * 1024,
    ): ExecResult = withContext(Dispatchers.IO) {
        val session = openSession()
        try { closeOnCancel(session) {
            val cmd = runInterruptible { session.exec(command) }
            coroutineScope {
                var timedOut = false
                val timer = launch {
                    delay(timeoutMs)
                    timedOut = true
                    runCatching { session.close() }
                }
                val out = async(Dispatchers.IO) { readCapped(cmd.inputStream, maxOutputBytes) }
                val err = async(Dispatchers.IO) { readCapped(cmd.errorStream, maxOutputBytes) }
                runCatching {
                    runInterruptible { cmd.outputStream.use { os -> if (stdin != null) os.write(stdin) } }
                }
                val stdout = runCatching { out.await() }.getOrDefault(ByteArrayOutputStream())
                val stderr = runCatching { err.await() }.getOrDefault(ByteArrayOutputStream())
                runCatching { runInterruptible { cmd.join(5, TimeUnit.SECONDS) } }
                timer.cancel()
                if (timedOut) throw SshException.CommandTimeout(timeoutMs)
                if (!client.isConnected) {
                    throw SshException.Connection(ConnectionErrorKind.DISCONNECTED, "Connection lost")
                }
                ExecResult(cmd.exitStatus, stdout.toString(Charsets.UTF_8), stderr.toString(Charsets.UTF_8))
            }
        } } finally {
            runCatching { session.close() }
        }
    }

    /**
     * Runs a long-lived [command] (for example `tail -F`) and emits stdout chunks as they arrive.
     * The flow completes when the remote command exits; cancelling the collector closes the channel.
     */
    fun execStream(command: String): Flow<ByteArray> = callbackFlow {
        val session = openSession()
        val cmd = session.exec(command)
        val reader = launch(Dispatchers.IO) {
            val buf = ByteArray(16 * 1024)
            try {
                val input = cmd.inputStream
                while (true) {
                    val n = runInterruptible { input.read(buf) }
                    if (n < 0) break
                    if (n > 0) send(buf.copyOf(n))
                }
                close()
            } catch (t: Throwable) {
                close(if (isConnected) t else mapDisconnect(t))
            }
        }
        // Drain stderr so the channel window never stalls.
        launch(Dispatchers.IO) { runCatching { cmd.errorStream.readBytes() } }
        awaitClose {
            reader.cancel()
            runCatching { session.close() }
        }
    }.flowOn(Dispatchers.IO)

    /** Lazily opened, shared SFTP client for this connection. */
    suspend fun sftp(): SFTPClient = withContext(Dispatchers.IO) {
        sftpClient ?: synchronized(sftpLock) {
            sftpClient ?: client.newSFTPClient().also { sftpClient = it }
        }
    }

    override fun close() {
        runCatching { sftpClient?.close() }
        sftpClient = null
        runCatching { client.disconnect() }
    }

    private fun openSession(): Session = try {
        client.startSession()
    } catch (t: Throwable) {
        throw mapDisconnect(t)
    }

    private fun mapDisconnect(t: Throwable): Throwable =
        if (!client.isConnected) SshException.Connection(ConnectionErrorKind.DISCONNECTED, "Connection lost", t) else t

    private fun readCapped(input: InputStream, max: Int): ByteArrayOutputStream {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            val room = max - out.size()
            if (room > 0) out.write(buf, 0, minOf(n, room))
        }
        return out
    }
}

/** Runs [block]; if the calling coroutine is cancelled meanwhile, [resource] is closed to unblock I/O. */
internal suspend fun <T> closeOnCancel(resource: Closeable, block: suspend () -> T): T = coroutineScope {
    var done = false
    val watcher = launch {
        try {
            awaitCancellation()
        } finally {
            if (!done) runCatching { resource.close() }
        }
    }
    try {
        block().also { done = true }
    } finally {
        watcher.cancel()
    }
}
