package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.ConnectionErrorKind
import com.vpsclaude.console.domain.model.KnownHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.DisconnectReason
import net.schmizz.sshj.transport.TransportException
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.keyprovider.KeyProvider
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Opens authenticated SSH connections with strict host key checking (see [TofuHostKeyVerifier]).
 */
class SshConnector(private val configFactory: () -> DefaultConfig = { DefaultConfig() }) {

    suspend fun connect(
        target: SshTarget,
        auth: SshAuth,
        trustedHostKey: KnownHost?,
        options: SshOptions = SshOptions(),
    ): SshConnection = withContext(Dispatchers.IO) {
        CryptoProviders.ensureInstalled()
        val client = SSHClient(configFactory())
        val verifier = TofuHostKeyVerifier(trustedHostKey)
        client.addHostKeyVerifier(verifier)
        client.connectTimeout = options.connectTimeoutMs
        client.timeout = options.readTimeoutMs
        try {
            // Parse the key before touching the network so key errors are reported as such.
            val keyProvider = (auth as? SshAuth.PrivateKey)?.let { loadKey(client, it) }
            closeOnCancel(client) {
                runInterruptible { client.connect(target.host, target.port) }
                if (options.keepAliveSeconds > 0) {
                    client.connection.keepAlive.keepAliveInterval = options.keepAliveSeconds
                }
                runInterruptible {
                    when (auth) {
                        is SshAuth.Password -> client.authPassword(target.username, auth.password)
                        is SshAuth.PrivateKey -> client.authPublickey(target.username, keyProvider)
                    }
                }
            }
            SshConnection(client, target, options)
        } catch (t: Throwable) {
            runCatching { client.disconnect() }
            throw mapFailure(t, verifier)
        }
    }

    private fun loadKey(client: SSHClient, auth: SshAuth.PrivateKey): KeyProvider {
        val finder = auth.passphrase?.takeIf { it.isNotEmpty() }?.let { pass ->
            object : PasswordFinder {
                override fun reqPassword(resource: Resource<*>?): CharArray = pass.toCharArray()
                override fun shouldRetry(resource: Resource<*>?): Boolean = false
            }
        }
        val normalized = auth.privateKeyPem.replace("\r\n", "\n").trim() + "\n"
        try {
            val provider = client.loadKeys(normalized, null, finder)
            provider.private // forces decryption now
            return provider
        } catch (t: Throwable) {
            val msg = (t.message ?: "").lowercase()
            val needsPassphrase = auth.passphrase.isNullOrEmpty() &&
                ("encrypt" in msg || "passphrase" in msg || "password" in msg || "decrypt" in msg)
            val wrongPassphrase = !auth.passphrase.isNullOrEmpty() &&
                ("decrypt" in msg || "passphrase" in msg || "password" in msg || "padding" in msg || "checkint" in msg)
            throw SshException.InvalidKey(needsPassphrase || wrongPassphrase, t)
        }
    }

    private fun mapFailure(t: Throwable, verifier: TofuHostKeyVerifier): Throwable {
        when (val outcome = verifier.outcome) {
            is TofuHostKeyVerifier.Outcome.Unknown -> return SshException.HostKeyUnknown(outcome.challenge)
            is TofuHostKeyVerifier.Outcome.Changed ->
                return SshException.HostKeyChanged(outcome.challenge, outcome.expectedFingerprint)
            else -> Unit
        }
        if (t is SshException) return t
        val root = generateSequence(t) { it.cause }.toList()
        return when {
            root.any { it is UserAuthException } -> SshException.AuthenticationFailed(t)
            root.any { it is UnknownHostException } ->
                SshException.Connection(ConnectionErrorKind.UNKNOWN_HOST, "Unknown host", t)
            root.any { it is SocketTimeoutException } ->
                SshException.Connection(ConnectionErrorKind.TIMEOUT, "Connection timed out", t)
            root.any { it is ConnectException } ->
                SshException.Connection(ConnectionErrorKind.REFUSED, "Connection refused", t)
            root.any { it is NoRouteToHostException } ->
                SshException.Connection(ConnectionErrorKind.UNREACHABLE, "Host unreachable", t)
            t is TransportException && t.disconnectReason == DisconnectReason.HOST_KEY_NOT_VERIFIABLE ->
                SshException.Connection(ConnectionErrorKind.PROTOCOL, "Host key could not be verified", t)
            t is TransportException ->
                SshException.Connection(ConnectionErrorKind.PROTOCOL, "SSH negotiation failed", t)
            t is IOException -> SshException.Connection(ConnectionErrorKind.UNREACHABLE, "Network error", t)
            else -> t
        }
    }
}
