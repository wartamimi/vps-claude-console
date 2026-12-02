package com.vpsclaude.console.remote.testing

import com.vpsclaude.console.domain.model.KnownHost
import com.vpsclaude.console.remote.ssh.Fingerprints
import com.vpsclaude.console.remote.ssh.SshAuth
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.ssh.SshConnector
import com.vpsclaude.console.remote.ssh.SshOptions
import com.vpsclaude.console.remote.ssh.SshTarget
import com.vpsclaude.console.remote.util.ShellQuote
import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.common.file.nativefs.NativeFileSystemFactory
import org.apache.sshd.common.keyprovider.KeyPairProvider
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.server.command.CommandFactory
import org.apache.sshd.server.shell.InvertedShellWrapper
import org.apache.sshd.server.shell.ProcessShell
import org.apache.sshd.sftp.server.SftpFileSystemAccessor
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.sftp.server.SftpSubsystem
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import java.nio.file.FileSystem
import java.io.Closeable
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A real SSH server (Apache MINA SSHD) running inside the test JVM. Exec requests run through
 * `/bin/sh -c` in [home], and SFTP serves the real file system, so tests exercise the actual SSH
 * protocol, real shell commands and real tmux. It is not a stand-in for an Ubuntu VPS.
 */
class TestSshServer(
    val home: Path = Files.createDirectories(Files.createTempDirectory("vcc").resolve(USER)),
    private val hostKey: KeyPair = newHostKey(),
    port: Int = 0,
    sftpAccessor: SftpFileSystemAccessor? = null,
) : Closeable {
    val authorizedKeys = CopyOnWriteArrayList<PublicKey>()
    private val commands = CopyOnWriteArrayList<String>()

    /** Every command line the server was asked to run, for asserting that secrets never appear in one. */
    fun executedCommands(): List<String> = commands.toList()
    private val sshd: SshServer = SshServer.setUpDefaultServer().apply {
        host = "127.0.0.1"
        this.port = port
        keyPairProvider = KeyPairProvider.wrap(hostKey)
        passwordAuthenticator = PasswordAuthenticator { u, p, _ -> u == USER && p == PASSWORD }
        publickeyAuthenticator = PublickeyAuthenticator { u, k, _ -> u == USER && authorizedKeys.any { KeyUtils.compareKeys(it, k) } }
        commandFactory = CommandFactory { _, command ->
            commands += command
            val h = ShellQuote.quote(home.toString())
            InvertedShellWrapper(ProcessShell("/bin/sh", "-c", "HOME=$h; PATH=$BASE_PATH; export HOME PATH; cd $h && exec /bin/sh -c ${ShellQuote.quote(command)}"))
        }
        fileSystemFactory = NativeFileSystemFactory().apply { usersHomeDir = home.parent.toString() }
        subsystemFactories = listOf(HomeSftpFactory(home).apply { sftpAccessor?.let { fileSystemAccessor = it } })
    }

    init {
        // NativeFileSystemFactory resolves the SFTP home as <usersHomeDir>/<user>, which is [home].
        require(home.fileName.toString() == USER)
        sshd.start()
    }

    val port: Int get() = sshd.port
    val target: SshTarget get() = SshTarget("127.0.0.1", port, USER)

    val knownHost: KnownHost
        get() {
            val blob = Fingerprints.encode(hostKey.public)
            return KnownHost("127.0.0.1", port, Fingerprints.keyType(hostKey.public), Fingerprints.sha256(blob),
                Base64.getEncoder().encodeToString(blob), 0)
        }

    suspend fun connect(options: SshOptions = SshOptions(commandTimeoutMs = 20_000)): SshConnection =
        SshConnector().connect(target, SshAuth.Password(PASSWORD), knownHost, options)

    fun stop() = sshd.stop(true)

    override fun close() {
        runCatching { sshd.stop(true) }
    }

    companion object {
        const val USER = "tester"
        const val PASSWORD = "correct horse battery staple"

        /** A typical Ubuntu PATH, so tools installed elsewhere on the test machine stay invisible. */
        const val BASE_PATH = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

        fun newHostKey(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    }
}

/** SFTP subsystem whose "." is the test user's home, like OpenSSH's sftp-server. */
private class HomeSftpFactory(private val home: Path) : SftpSubsystemFactory() {
    override fun createSubsystem(channel: ChannelSession): Command = object : SftpSubsystem(channel, this) {
        override fun setFileSystem(fileSystem: FileSystem) {
            super.setFileSystem(fileSystem)
            defaultDir = home
        }
    }
}
