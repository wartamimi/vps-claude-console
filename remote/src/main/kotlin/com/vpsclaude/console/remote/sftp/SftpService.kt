package com.vpsclaude.console.remote.sftp

import com.vpsclaude.console.domain.model.FilePreview
import com.vpsclaude.console.domain.model.RemoteFile
import com.vpsclaude.console.domain.model.RemoteFsException
import com.vpsclaude.console.remote.ssh.SshConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.schmizz.sshj.sftp.FileAttributes
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.Response
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.sftp.SFTPException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.EnumSet
import kotlin.coroutines.coroutineContext

/**
 * SFTP file operations. Transfers are streamed in fixed-size chunks, so large files never sit in
 * memory, and every call maps SFTP status codes to [RemoteFsException].
 */
class SftpService(private val conn: SshConnection) {
    private val lock = Mutex()

    private suspend fun <T> sftp(block: suspend (SFTPClient) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                block(conn.sftp())
            } catch (e: SFTPException) {
                throw e.toFsException()
            }
        }
    }

    /** Absolute path of the login directory. */
    suspend fun home(): String = sftp { it.canonicalize(".") }

    suspend fun canonicalize(path: String): String = sftp { it.canonicalize(expandHome(it, path)) }

    /** Lists [path]: folders first, then files, each alphabetically (case-insensitive). */
    suspend fun list(path: String, showHidden: Boolean = true): List<RemoteFile> = sftp { client ->
        val dir = expandHome(client, path)
        client.ls(dir).asSequence()
            .filter { it.name != "." && it.name != ".." }
            .map { info -> toRemoteFile(client, info.name, info.path, info.attributes) }
            .filter { showHidden || !it.isHidden }
            .sortedWith(compareBy<RemoteFile>({ !it.isDirectory }, { it.name.lowercase() }))
            .toList()
    }

    suspend fun stat(path: String): RemoteFile = sftp { client ->
        val p = expandHome(client, path)
        toRemoteFile(client, p.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }, p, client.stat(p))
    }

    suspend fun exists(path: String): Boolean = sftp { client -> client.statExistence(expandHome(client, path)) != null }

    /**
     * Reads at most [maxBytes] from the start of a file for preview. Binary content (NUL bytes or
     * invalid UTF-8) is reported as binary instead of being decoded into garbage.
     */
    suspend fun preview(path: String, maxBytes: Int = 512 * 1024): FilePreview = sftp { client ->
        val p = expandHome(client, path)
        val size = client.stat(p).size
        client.open(p, EnumSet.of(OpenMode.READ)).use { file ->
            val buf = ByteArray(minOf(size, maxBytes.toLong()).toInt())
            var read = 0
            while (read < buf.size) {
                val n = file.read(read.toLong(), buf, read, buf.size - read)
                if (n <= 0) break
                read += n
            }
            val bytes = if (read == buf.size) buf else buf.copyOf(read)
            val truncated = size > read
            val text = decodeText(bytes, truncated)
            FilePreview(path = p, text = text, isBinary = text == null, truncated = truncated, totalSize = size)
        }
    }

    /** Uploads [input] to [remotePath], replacing it. Reports progress in bytes. */
    suspend fun upload(input: InputStream, remotePath: String, onProgress: (Long) -> Unit = {}) = sftp { client ->
        val p = expandHome(client, remotePath)
        client.open(p, EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)).use { file ->
            val buf = ByteArray(CHUNK)
            var offset = 0L
            while (true) {
                coroutineContext.ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                file.write(offset, buf, 0, n)
                offset += n
                onProgress(offset)
            }
        }
    }

    /** Streams [remotePath] into [output]. Returns the number of bytes copied. */
    suspend fun download(remotePath: String, output: OutputStream, onProgress: (Long, Long) -> Unit = { _, _ -> }): Long =
        sftp { client ->
            val p = expandHome(client, remotePath)
            val total = client.stat(p).size
            client.open(p, EnumSet.of(OpenMode.READ)).use { file ->
                val buf = ByteArray(CHUNK)
                var offset = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val n = file.read(offset, buf, 0, buf.size)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    offset += n
                    onProgress(offset, total)
                }
                output.flush()
                offset
            }
        }

    suspend fun mkdir(path: String) = sftp { client ->
        val p = expandHome(client, path)
        if (client.statExistence(p) != null) throw RemoteFsException.AlreadyExists(p)
        client.mkdir(p)
    }

    suspend fun rename(from: String, to: String) = sftp { client ->
        val src = expandHome(client, from)
        val dst = expandHome(client, to)
        if (client.statExistence(dst) != null) throw RemoteFsException.AlreadyExists(dst)
        client.rename(src, dst)
    }

    /** Deletes a file, or a directory with everything in it when [recursive]. Callers confirm first. */
    suspend fun delete(path: String, recursive: Boolean = false) = sftp { client ->
        val p = expandHome(client, path)
        require(p != "/" && p.isNotBlank()) { "Refusing to delete the root directory" }
        val attrs = client.lstat(p)
        if (attrs.type == FileMode.Type.DIRECTORY) {
            if (recursive) deleteTree(client, p) else {
                if (client.ls(p).any { it.name != "." && it.name != ".." }) throw RemoteFsException.NotEmpty(p)
                client.rmdir(p)
            }
        } else {
            client.rm(p)
        }
    }

    private suspend fun deleteTree(client: SFTPClient, dir: String) {
        for (entry in client.ls(dir)) {
            coroutineContext.ensureActive()
            if (entry.name == "." || entry.name == "..") continue
            if (entry.attributes.type == FileMode.Type.DIRECTORY) deleteTree(client, entry.path) else client.rm(entry.path)
        }
        client.rmdir(dir)
    }

    private fun toRemoteFile(client: SFTPClient, name: String, path: String, attrs: FileAttributes): RemoteFile {
        val isLink = attrs.type == FileMode.Type.SYMLINK
        val isDir = when {
            attrs.type == FileMode.Type.DIRECTORY -> true
            isLink -> runCatching { client.stat(path).type == FileMode.Type.DIRECTORY }.getOrDefault(false)
            else -> false
        }
        return RemoteFile(
            name = name,
            path = path,
            isDirectory = isDir,
            isSymlink = isLink,
            size = attrs.size,
            modifiedEpochSec = attrs.mtime.takeIf { it > 0 },
            permissions = attrs.mode?.let { formatPermissions(it.permissionsMask, isDir, isLink) },
        )
    }

    private fun expandHome(client: SFTPClient, path: String): String = when {
        path.isBlank() || path == "~" -> client.canonicalize(".")
        path.startsWith("~/") -> client.canonicalize(".").trimEnd('/') + "/" + path.removePrefix("~/")
        else -> path
    }

    companion object {
        private const val CHUNK = 32 * 1024

        /** Returns null for binary content. Allows a multi-byte character cut off at a truncation point. */
        fun decodeText(bytes: ByteArray, truncated: Boolean): String? {
            val sample = bytes.size.coerceAtMost(8192)
            for (i in 0 until sample) if (bytes[i] == 0.toByte()) return null
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            var end = bytes.size
            if (truncated) {
                // Drop at most 3 trailing bytes of a partial UTF-8 sequence.
                var k = 0
                while (k < 3 && end > 0 && (bytes[end - 1].toInt() and 0xC0) == 0x80) { end--; k++ }
                if (end > 0 && (bytes[end - 1].toInt() and 0xC0) == 0xC0) end--
            }
            return try {
                decoder.decode(ByteBuffer.wrap(bytes, 0, end)).toString()
            } catch (e: CharacterCodingException) {
                null
            }
        }

        fun formatPermissions(mask: Int, dir: Boolean, link: Boolean): String {
            val chars = "rwxrwxrwx"
            val sb = StringBuilder(if (link) "l" else if (dir) "d" else "-")
            for (i in 0 until 9) sb.append(if (mask and (1 shl (8 - i)) != 0) chars[i] else '-')
            return sb.toString()
        }

        fun SFTPException.toFsException(): RemoteFsException {
            val msg = message ?: "SFTP error"
            return when (statusCode) {
                Response.StatusCode.NO_SUCH_FILE, Response.StatusCode.NO_SUCH_PATH -> RemoteFsException.NotFound(msg)
                Response.StatusCode.PERMISSION_DENIED -> RemoteFsException.PermissionDenied(msg)
                Response.StatusCode.FILE_ALREADY_EXISTS -> RemoteFsException.AlreadyExists(msg)
                Response.StatusCode.DIR_NOT_EMPTY -> RemoteFsException.NotEmpty(msg)
                else -> RemoteFsException.Failure(msg)
            }
        }
    }
}
