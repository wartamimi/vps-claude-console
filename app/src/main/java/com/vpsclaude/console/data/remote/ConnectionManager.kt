package com.vpsclaude.console.data.remote

import com.vpsclaude.console.core.common.ApplicationScope
import com.vpsclaude.console.core.common.MissingCredentialsException
import com.vpsclaude.console.core.network.NetworkMonitor
import com.vpsclaude.console.domain.model.AppSettings
import com.vpsclaude.console.domain.model.AuthMethod
import com.vpsclaude.console.domain.model.ConnectionState
import com.vpsclaude.console.domain.model.FilePreview
import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.domain.model.KnownHost
import com.vpsclaude.console.domain.model.RemoteFile
import com.vpsclaude.console.domain.model.ServerCapabilities
import com.vpsclaude.console.domain.model.ServerProfile
import com.vpsclaude.console.domain.model.ServerStats
import com.vpsclaude.console.domain.model.TmuxSession
import com.vpsclaude.console.domain.repository.CommandOutput
import com.vpsclaude.console.domain.repository.ConnectionRepository
import com.vpsclaude.console.domain.repository.KnownHostRepository
import com.vpsclaude.console.domain.repository.RemoteFileRepository
import com.vpsclaude.console.domain.repository.ServerRepository
import com.vpsclaude.console.domain.repository.SessionRepository
import com.vpsclaude.console.domain.repository.SettingsRepository
import com.vpsclaude.console.domain.repository.TerminalKey
import com.vpsclaude.console.domain.repository.TerminalRepository
import com.vpsclaude.console.remote.claude.ClaudeRunner
import com.vpsclaude.console.remote.server.ServerProbe
import com.vpsclaude.console.remote.sftp.SftpService
import com.vpsclaude.console.remote.ssh.ManagedConnection
import com.vpsclaude.console.remote.ssh.ReconnectPolicy
import com.vpsclaude.console.remote.ssh.SshAuth
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.ssh.SshConnector
import com.vpsclaude.console.remote.ssh.SshException
import com.vpsclaude.console.remote.ssh.SshOptions
import com.vpsclaude.console.remote.ssh.SshTarget
import com.vpsclaude.console.remote.ssh.toState
import com.vpsclaude.console.remote.tmux.TmuxKey
import com.vpsclaude.console.remote.tmux.TmuxManager
import com.vpsclaude.console.remote.util.ShellQuote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns one [ManagedConnection] per server and exposes typed remote services on top of it.
 * This is the only class in the app that turns stored credentials into an SSH connection.
 */
@Singleton
class ConnectionManager @Inject constructor(
    private val servers: ServerRepository,
    private val knownHosts: KnownHostRepository,
    settingsRepository: SettingsRepository,
    private val network: NetworkMonitor,
    @ApplicationScope private val scope: CoroutineScope,
) : ConnectionRepository, SessionRepository, RemoteFileRepository, TerminalRepository {

    private val connector = SshConnector()
    private val managed = ConcurrentHashMap<Long, ManagedConnection>()
    private val capabilitiesCache = ConcurrentHashMap<Long, ServerCapabilities>()
    private val sftpCache = ConcurrentHashMap<SshConnection, SftpService>()
    private val _states = MutableStateFlow<Map<Long, ConnectionState>>(emptyMap())

    private val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())

    override fun states(): Flow<Map<Long, ConnectionState>> = _states.asStateFlow()
    override fun state(serverId: Long): Flow<ConnectionState> =
        _states.map { it[serverId] ?: ConnectionState.Disconnected }

    private fun managedFor(serverId: Long): ManagedConnection = managed.getOrPut(serverId) {
        ManagedConnection(
            scope = scope,
            connectFn = { openConnection(serverId) },
            policy = ReconnectPolicy(maxAttempts = settings.value.maxReconnectAttempts),
            autoReconnect = { settings.value.autoReconnect },
            networkAvailable = network.isOnline,
            onConnected = { servers.markConnected(serverId, System.currentTimeMillis()) },
        ).also { m ->
            scope.launch { m.state.collect { s -> _states.update { it + (serverId to s) } } }
        }
    }

    private suspend fun options() = settings.value.let {
        SshOptions(connectTimeoutMs = it.connectTimeoutSeconds * 1000, keepAliveSeconds = it.keepAliveSeconds)
    }

    private suspend fun openConnection(serverId: Long): SshConnection {
        val profile = servers.getServer(serverId) ?: throw IllegalStateException("Server was deleted")
        val auth = authFor(profile)
        val trusted = knownHosts.find(profile.host, profile.port)
        capabilitiesCache.remove(serverId)
        return connector.connect(SshTarget(profile.host, profile.port, profile.username), auth, trusted, options())
    }

    private suspend fun authFor(profile: ServerProfile): SshAuth {
        val creds = servers.loadCredentials(profile.id) ?: throw MissingCredentialsException()
        return when (profile.authMethod) {
            AuthMethod.PRIVATE_KEY -> SshAuth.PrivateKey(creds.privateKey ?: throw MissingCredentialsException(), creds.passphrase)
            AuthMethod.PASSWORD -> SshAuth.Password(creds.password ?: throw MissingCredentialsException())
        }
    }

    suspend fun connection(serverId: Long): SshConnection = managedFor(serverId).get()

    override suspend fun connect(serverId: Long) {
        connection(serverId)
    }

    override fun disconnect(serverId: Long) {
        managed.remove(serverId)?.disconnect()
        capabilitiesCache.remove(serverId)
        _states.update { it + (serverId to ConnectionState.Disconnected) }
    }

    fun disconnectAll() = managed.keys.toList().forEach(::disconnect)

    override suspend fun testConnection(serverId: Long): ConnectionState {
        val profile = servers.getServer(serverId) ?: return ConnectionState.Disconnected
        return try {
            connector.connect(
                SshTarget(profile.host, profile.port, profile.username),
                authFor(profile),
                knownHosts.find(profile.host, profile.port),
                options(),
            ).use { conn ->
                conn.exec("true")
                ConnectionState.Connected(System.currentTimeMillis())
            }
        } catch (e: SshException) {
            e.toState()
        }
    }

    override suspend fun trustHostKey(serverId: Long, challenge: HostKeyChallenge) {
        val profile = servers.getServer(serverId) ?: return
        knownHosts.trust(
            KnownHost(profile.host, profile.port, challenge.keyType, challenge.fingerprint, challenge.publicKeyBase64, System.currentTimeMillis()),
        )
    }

    override suspend fun capabilities(serverId: Long, refresh: Boolean): ServerCapabilities {
        if (!refresh) capabilitiesCache[serverId]?.let { return it }
        val profile = servers.getServer(serverId)
        val caps = ServerProbe(connection(serverId)).capabilities(profile?.claudePath)
        capabilitiesCache[serverId] = caps
        return caps
    }

    override suspend fun stats(serverId: Long): ServerStats? = ServerProbe(connection(serverId)).stats()

    override suspend fun runUserCommand(serverId: Long, command: String): CommandOutput {
        // The user's own command runs in a login shell, quoted as one argument.
        val r = connection(serverId).exec("bash -lc ${ShellQuote.quote(command)}", timeoutMs = 120_000)
        return CommandOutput(r.exitCode, r.stdout, r.stderr)
    }

    override suspend fun installTmux(serverId: Long): Boolean {
        val ok = ServerProbe(connection(serverId)).installTmux()
        capabilitiesCache.remove(serverId)
        return ok
    }

    // --- tmux ---

    suspend fun tmux(serverId: Long): TmuxManager {
        val conn = connection(serverId)
        val caps = capabilities(serverId)
        return TmuxManager(conn, caps.tmux.path ?: "tmux")
    }

    suspend fun claudeRunner(serverId: Long): ClaudeRunner {
        val conn = connection(serverId)
        val caps = capabilities(serverId)
        val claude = caps.claude.path ?: throw com.vpsclaude.console.core.common.ClaudeNotInstalledException()
        val tmuxPath = caps.tmux.path ?: "tmux"
        return ClaudeRunner(conn, TmuxManager(conn, tmuxPath), claude, caps.homeDirectory, tmuxPath)
    }

    /** Read-only access to the chat files on the server; does not need Claude Code to be installed. */
    suspend fun sessionArchive(serverId: Long): com.vpsclaude.console.remote.claude.SessionArchive {
        val conn = connection(serverId)
        val caps = capabilities(serverId)
        val tmuxPath = caps.tmux.path ?: "tmux"
        val runner = ClaudeRunner(conn, TmuxManager(conn, tmuxPath), caps.claude.path ?: "claude", caps.homeDirectory, tmuxPath)
        return com.vpsclaude.console.remote.claude.SessionArchive(conn, runner, caps.homeDirectory)
    }

    override suspend fun list(serverId: Long): List<TmuxSession> = tmux(serverId).list()
    override suspend fun exists(serverId: Long, name: String): Boolean = tmux(serverId).exists(name)
    override suspend fun kill(serverId: Long, name: String) = tmux(serverId).kill(name)

    // --- terminal ---

    override suspend fun capture(serverId: Long, session: String): String =
        tmux(serverId).capture(TmuxManager.sessionTarget(session), historyLines = 300)

    override suspend fun sendText(serverId: Long, session: String, text: String) =
        tmux(serverId).sendText(TmuxManager.sessionTarget(session), text)

    override suspend fun sendKey(serverId: Long, session: String, key: TerminalKey) =
        tmux(serverId).sendKey(TmuxManager.sessionTarget(session), TmuxKey.valueOf(key.name))

    override suspend fun resize(serverId: Long, session: String, columns: Int, rows: Int) =
        tmux(serverId).resize(session, columns, rows)

    // --- files ---

    private suspend fun sftp(serverId: Long): SftpService {
        val conn = connection(serverId)
        sftpCache.keys.filter { !it.isConnected }.forEach { sftpCache.remove(it) }
        return sftpCache.getOrPut(conn) { SftpService(conn) }
    }

    override suspend fun home(serverId: Long): String = sftp(serverId).home()
    override suspend fun list(serverId: Long, path: String, showHidden: Boolean): List<RemoteFile> =
        sftp(serverId).list(path, showHidden)
    override suspend fun preview(serverId: Long, path: String): FilePreview = sftp(serverId).preview(path)
    override suspend fun upload(serverId: Long, input: InputStream, remotePath: String, onProgress: (Long) -> Unit) =
        sftp(serverId).upload(input, remotePath, onProgress)
    override suspend fun download(serverId: Long, remotePath: String, output: OutputStream, onProgress: (Long, Long) -> Unit): Long =
        sftp(serverId).download(remotePath, output, onProgress)
    override suspend fun mkdir(serverId: Long, path: String) = sftp(serverId).mkdir(path)
    override suspend fun rename(serverId: Long, from: String, to: String) = sftp(serverId).rename(from, to)
    override suspend fun delete(serverId: Long, path: String, recursive: Boolean) = sftp(serverId).delete(path, recursive)

    /** Waits until the server is connected again (used to resume following a turn). */
    suspend fun awaitConnected(serverId: Long): Boolean {
        val s = managedFor(serverId).state.first {
            it is ConnectionState.Connected || it is ConnectionState.Error || it is ConnectionState.AuthenticationFailed ||
                it is ConnectionState.HostKeyChanged || it is ConnectionState.HostKeyUnknown || it is ConnectionState.Disconnected
        }
        return s is ConnectionState.Connected
    }
}
