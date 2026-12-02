package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.remote.testing.TestSshServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ManagedConnectionTest {
    @Test fun `reconnects after the server restarts and re-verifies the host key`() = runBlocking {
        val hostKey = TestSshServer.newHostKey()
        var server = TestSshServer(hostKey = hostKey)
        val port = server.port
        val home = server.home
        val trusted = server.knownHost
        var connects = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val managed = ManagedConnection(
            scope = scope,
            connectFn = {
                connects++
                SshConnector().connect(server.target, SshAuth.Password(TestSshServer.PASSWORD), trusted)
            },
            policy = ReconnectPolicy(initialDelayMs = 200, maxDelayMs = 400, maxAttempts = 20),
            healthCheckIntervalMs = 100,
        )
        try {
            assertEquals("1", managed.get().exec("printf 1").stdout)
            assertTrue(managed.state.value is ConnectionState.Connected)

            server.stop()
            withTimeout(10_000) { managed.state.first { it is ConnectionState.Reconnecting } }

            server = TestSshServer(home = home, hostKey = hostKey, port = port)
            withTimeout(15_000) { managed.state.first { it is ConnectionState.Connected } }
            assertEquals("2", managed.get().exec("printf 2").stdout)
            assertTrue(connects >= 2)
        } finally {
            managed.disconnect()
            server.close()
            scope.cancel()
        }
    }

    @Test fun `does not retry when the host key changed`() = runBlocking {
        val server = TestSshServer()
        val wrongTrust = TestSshServer().use { it.knownHost }.copy(host = "127.0.0.1", port = server.port)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var attempts = 0
        val managed = ManagedConnection(scope, {
            attempts++
            SshConnector().connect(server.target, SshAuth.Password(TestSshServer.PASSWORD), wrongTrust)
        }, ReconnectPolicy(initialDelayMs = 10, maxAttempts = 5))
        try {
            managed.get()
            fail()
        } catch (e: SshException.HostKeyChanged) {
            assertTrue(managed.state.value is ConnectionState.HostKeyChanged)
            assertEquals(1, attempts)
        } finally {
            managed.disconnect(); server.close(); scope.cancel()
        }
    }
}
