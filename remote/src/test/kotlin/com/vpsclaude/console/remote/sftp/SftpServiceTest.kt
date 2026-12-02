package com.vpsclaude.console.remote.sftp

import com.vpsclaude.console.domain.model.RemoteFsException
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.testing.TestSshServer
import kotlinx.coroutines.runBlocking
import org.apache.sshd.sftp.server.DirectoryHandle
import org.apache.sshd.sftp.server.FileHandle
import org.apache.sshd.sftp.server.SftpFileSystemAccessor
import org.apache.sshd.sftp.server.SftpSubsystemProxy
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.channels.SeekableByteChannel
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.attribute.FileAttribute
import kotlin.random.Random

class SftpServiceTest {
    private lateinit var server: TestSshServer
    private lateinit var conn: SshConnection
    private lateinit var sftp: SftpService
    private val home get() = server.home

    /** Tests run as root locally, so permission errors are injected for paths named "forbidden". */
    private val denyingAccessor = object : SftpFileSystemAccessor {
        override fun openFile(
            subsystem: SftpSubsystemProxy, fileHandle: FileHandle, file: Path, handle: String,
            options: Set<OpenOption>, vararg attrs: FileAttribute<*>,
        ): SeekableByteChannel {
            if ("forbidden" in file.toString()) throw AccessDeniedException(file.toString())
            return super.openFile(subsystem, fileHandle, file, handle, options, *attrs)
        }

        override fun openDirectory(
            subsystem: SftpSubsystemProxy, dirHandle: DirectoryHandle, dir: Path, handle: String, vararg linkOptions: LinkOption,
        ): DirectoryStream<Path> {
            if ("forbidden" in dir.toString()) throw AccessDeniedException(dir.toString())
            return super.openDirectory(subsystem, dirHandle, dir, handle, *linkOptions)
        }
    }

    @Before fun setUp() = runBlocking {
        server = TestSshServer(sftpAccessor = denyingAccessor)
        conn = server.connect()
        sftp = SftpService(conn)
    }

    @After fun tearDown() { conn.close(); server.close() }

    @Test fun `home resolves to the login directory`() = runBlocking {
        assertEquals(home.toRealPath().toString(), sftp.home())
        assertEquals(home.toRealPath().resolve("x").toString(), sftp.canonicalize("~").let { "$it/x" })
    }

    @Test fun `lists folders first, hidden files optional`() = runBlocking {
        Files.createDirectories(home.resolve("src"))
        Files.writeString(home.resolve("b.txt"), "b")
        Files.writeString(home.resolve("A.md"), "a")
        Files.writeString(home.resolve(".env"), "secret")
        val all = sftp.list(home.toString())
        assertEquals(listOf("src", ".env", "A.md", "b.txt"), all.map { it.name })
        assertTrue(all.first().isDirectory)
        assertEquals(1L, all.single { it.name == "b.txt" }.size)
        assertEquals(listOf("src", "A.md", "b.txt"), sftp.list(home.toString(), showHidden = false).map { it.name })
        assertTrue(all.first().permissions!!.startsWith("d"))
    }

    @Test fun `previews text, truncates large files, and flags binary`() = runBlocking {
        Files.writeString(home.resolve("hello.kt"), "fun main() = println(\"hi ✓\")\n")
        val text = sftp.preview(home.resolve("hello.kt").toString())
        assertEquals("fun main() = println(\"hi ✓\")\n", text.text)
        assertFalse(text.isBinary)
        assertFalse(text.truncated)

        Files.writeString(home.resolve("big.log"), "x".repeat(10_000))
        val big = sftp.preview(home.resolve("big.log").toString(), maxBytes = 1_000)
        assertEquals(1_000, big.text!!.length)
        assertTrue(big.truncated)
        assertEquals(10_000L, big.totalSize)

        Files.write(home.resolve("img.png"), byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0, 1, 2))
        val bin = sftp.preview(home.resolve("img.png").toString())
        assertTrue(bin.isBinary)
        assertNull(bin.text)
    }

    @Test fun `upload then download round-trips a large file in chunks`() = runBlocking {
        val data = Random(42).nextBytes(300_000)
        var lastProgress = 0L
        sftp.upload(ByteArrayInputStream(data), home.resolve("up.bin").toString()) { lastProgress = it }
        assertEquals(data.size.toLong(), lastProgress)
        assertArrayEquals(data, Files.readAllBytes(home.resolve("up.bin")))

        val out = ByteArrayOutputStream()
        val copied = sftp.download(home.resolve("up.bin").toString(), out)
        assertEquals(data.size.toLong(), copied)
        assertArrayEquals(data, out.toByteArray())
    }

    @Test fun `mkdir, rename and delete`() = runBlocking {
        val dir = home.resolve("newdir").toString()
        sftp.mkdir(dir)
        assertTrue(Files.isDirectory(home.resolve("newdir")))
        try { sftp.mkdir(dir); fail() } catch (e: RemoteFsException.AlreadyExists) { /* expected */ }

        Files.writeString(home.resolve("newdir/a.txt"), "a")
        sftp.rename(home.resolve("newdir/a.txt").toString(), home.resolve("newdir/b.txt").toString())
        assertTrue(Files.exists(home.resolve("newdir/b.txt")))

        try { sftp.delete(dir); fail() } catch (e: RemoteFsException.NotEmpty) { /* expected */ }
        sftp.delete(dir, recursive = true)
        assertFalse(Files.exists(home.resolve("newdir")))
    }

    @Test fun `missing paths and permission errors are typed`() = runBlocking {
        try { sftp.list(home.resolve("nope").toString()); fail() } catch (e: RemoteFsException.NotFound) { /* expected */ }

        Files.createDirectories(home.resolve("forbidden-dir"))
        try { sftp.list(home.resolve("forbidden-dir").toString()); fail() } catch (e: RemoteFsException.PermissionDenied) { /* expected */ }

        Files.writeString(home.resolve("forbidden.txt"), "no")
        try { sftp.preview(home.resolve("forbidden.txt").toString()); fail() } catch (e: RemoteFsException.PermissionDenied) { /* expected */ }
    }

    @Test fun `refuses to delete the root directory`() = runBlocking {
        try { sftp.delete("/", recursive = true); fail() } catch (e: IllegalArgumentException) { /* expected */ }
    }

    @Test fun `binary detection handles UTF-8 cut at the preview limit`() {
        val bytes = "ab✓".toByteArray()
        assertEquals("ab", SftpService.decodeText(bytes.copyOf(bytes.size - 1), truncated = true))
        assertNull(SftpService.decodeText(byteArrayOf(0xC3.toByte(), 0x28), truncated = false))
    }
}
