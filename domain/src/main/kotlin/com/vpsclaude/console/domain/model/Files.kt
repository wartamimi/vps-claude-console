package com.vpsclaude.console.domain.model

data class RemoteFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val size: Long,
    val modifiedEpochSec: Long?,
    val permissions: String?,
) {
    val isHidden: Boolean get() = name.startsWith(".")
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
}

/** Result of reading the start of a remote file for preview. */
data class FilePreview(
    val path: String,
    val text: String?,
    val isBinary: Boolean,
    val truncated: Boolean,
    val totalSize: Long,
)

/** Remote file system failures, mapped from SFTP status codes. */
sealed class RemoteFsException(message: String) : Exception(message) {
    class NotFound(val path: String) : RemoteFsException("No such file or directory: $path")
    class PermissionDenied(val path: String) : RemoteFsException("Permission denied: $path")
    class AlreadyExists(val path: String) : RemoteFsException("Already exists: $path")
    class NotEmpty(val path: String) : RemoteFsException("Directory not empty: $path")
    class Failure(message: String) : RemoteFsException(message)
}

object TextFileTypes {
    val previewable = setOf(
        "txt", "md", "json", "xml", "yaml", "yml", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx",
        "html", "css", "sh", "bash", "toml", "properties", "gradle", "sql", "log", "env", "ini", "conf",
        "cfg", "csv", "go", "rs", "c", "h", "cpp", "rb", "php", "swift", "dockerfile", "gitignore",
    )

    fun isLikelyText(file: RemoteFile): Boolean =
        file.extension in previewable || file.name in setOf("Dockerfile", "Makefile", "README", "LICENSE", ".gitignore", ".env")
}
