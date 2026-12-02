package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.ConnectionErrorKind
import com.vpsclaude.console.remote.testing.TestSshServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import net.schmizz.sshj.common.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket
import java.util.Base64
import kotlin.concurrent.thread

/** Integration tests against a real embedded SSH server. */
class SshConnectorTest {
    private lateinit var server: TestSshServer
    private val connector = SshConnector()

    @Before fun setUp() { server = TestSshServer() }
    @After fun tearDown() { server.close() }

    @Test fun `trusted host key and correct password connect`() = runBlocking {
        server.connect().use { conn ->
            assertTrue(conn.isConnected)
            val r = conn.exec("echo hello; echo oops >&2; exit 3")
            assertEquals(3, r.exitCode)
            assertEquals("hello\n", r.stdout)
            assertEquals("oops\n", r.stderr)
        }
    }

    @Test fun `first connection reports an unknown host key with its fingerprint`() = runBlocking {
        try {
            connector.connect(server.target, SshAuth.Password(TestSshServer.PASSWORD), trustedHostKey = null)
            fail("expected HostKeyUnknown")
        } catch (e: SshException.HostKeyUnknown) {
            assertEquals(server.knownHost.fingerprint, e.challenge.fingerprint)
            assertTrue(e.challenge.fingerprint.startsWith("SHA256:"))
            // Trusting exactly what was shown lets the next connection through.
            val trusted = server.knownHost.copy(publicKeyBase64 = e.challenge.publicKeyBase64)
            connector.connect(server.target, SshAuth.Password(TestSshServer.PASSWORD), trusted).use { assertTrue(it.isConnected) }
        }
    }

    @Test fun `changed host key is refused`() = runBlocking {
        val otherKey = TestSshServer.newHostKey().public
        val blob = Buffer.PlainBuffer().putPublicKey(otherKey).compactData
        val stale = server.knownHost.copy(
            publicKeyBase64 = Base64.getEncoder().encodeToString(blob),
            fingerprint = Fingerprints.sha256(blob),
        )
        try {
            connector.connect(server.target, SshAuth.Password(TestSshServer.PASSWORD), stale)
            fail("expected HostKeyChanged")
        } catch (e: SshException.HostKeyChanged) {
            assertEquals(stale.fingerprint, e.expectedFingerprint)
            assertEquals(server.knownHost.fingerprint, e.challenge.fingerprint)
        }
    }

    @Test fun `wrong password is an authentication failure`() = runBlocking {
        try {
            connector.connect(server.target, SshAuth.Password("nope"), server.knownHost)
            fail("expected AuthenticationFailed")
        } catch (e: SshException.AuthenticationFailed) {
            assertFalse(e.isRetryable)
            assertFalse("message must not echo the password", e.message!!.contains("nope"))
        }
    }

    @Test fun `generated ed25519 key authenticates`() = runBlocking {
        val pair = SshKeyGenerator.generateEd25519("test@phone")
        assertTrue(pair.privateKeyOpenSsh.startsWith("-----BEGIN OPENSSH PRIVATE KEY-----"))
        assertTrue(pair.publicKeyOpenSsh.startsWith("ssh-ed25519 "))
        val pubBlob = Base64.getDecoder().decode(pair.publicKeyOpenSsh.split(" ")[1])
        server.authorizedKeys += Buffer.PlainBuffer(pubBlob).readPublicKey()
        connector.connect(server.target, SshAuth.PrivateKey(pair.privateKeyOpenSsh, null), server.knownHost).use {
            assertEquals("ok", it.exec("printf ok").stdout)
        }
    }

    @Test fun `key not in authorized keys is rejected`() = runBlocking {
        val pair = SshKeyGenerator.generateEd25519()
        try {
            connector.connect(server.target, SshAuth.PrivateKey(pair.privateKeyOpenSsh, null), server.knownHost)
            fail()
        } catch (e: SshException.AuthenticationFailed) { /* expected */ }
    }

    @Test fun `garbage private key is reported as invalid key`() = runBlocking {
        try {
            connector.connect(server.target, SshAuth.PrivateKey("not a key", null), server.knownHost)
            fail()
        } catch (e: SshException.InvalidKey) { /* expected */ }
    }

    @Test fun `silent server times out`() = runBlocking {
        ServerSocket(0).use { silent ->
            val acceptor = thread { runCatching { silent.accept().use { Thread.sleep(5_000) } } }
            val started = System.currentTimeMillis()
            try {
                connector.connect(
                    SshTarget("127.0.0.1", silent.localPort, "u"), SshAuth.Password("p"), null,
                    SshOptions(connectTimeoutMs = 1_000, readTimeoutMs = 1_000),
                )
                fail()
            } catch (e: SshException.Connection) {
                assertTrue("kind was ${e.kind}", e.kind == ConnectionErrorKind.TIMEOUT || e.kind == ConnectionErrorKind.PROTOCOL)
                assertTrue(e.isRetryable || e.kind == ConnectionErrorKind.PROTOCOL)
            }
            assertTrue(System.currentTimeMillis() - started < 4_000)
            acceptor.interrupt()
        }
    }

    @Test fun `closed port is connection refused`() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        try {
            connector.connect(SshTarget("127.0.0.1", port, "u"), SshAuth.Password("p"), null)
            fail()
        } catch (e: SshException.Connection) {
            assertEquals(ConnectionErrorKind.REFUSED, e.kind)
            assertTrue(e.isRetryable)
        }
    }

    @Test fun `stdin is delivered and closed`() = runBlocking {
        server.connect().use { conn ->
            val r = conn.exec("cat | wc -c", stdin = "12345".toByteArray())
            assertEquals("5", r.stdout.trim())
        }
    }

    @Test fun `long command times out`() = runBlocking {
        server.connect().use { conn ->
            try {
                conn.exec("sleep 10", timeoutMs = 500)
                fail()
            } catch (e: SshException.CommandTimeout) { /* expected */ }
            // The connection stays usable afterwards.
            assertEquals("still here", conn.exec("printf 'still here'").stdout)
        }
    }

    @Test fun `streaming exec emits output as it is produced`() = runBlocking {
        server.connect().use { conn ->
            val chunks = conn.execStream("for i in 1 2 3; do echo line\$i; sleep 0.2; done").toList()
            assertEquals("line1\nline2\nline3\n", chunks.joinToString("") { it.toString(Charsets.UTF_8) })
            assertTrue("expected incremental chunks", chunks.size >= 2)
        }
    }
}
