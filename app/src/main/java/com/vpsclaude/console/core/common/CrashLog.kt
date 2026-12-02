package com.vpsclaude.console.core.common

import android.content.Context
import android.os.Build
import java.io.File

/**
 * Keeps the stack trace of the last crash in the app's private storage so the user can copy it from
 * About. Nothing is uploaded anywhere. Exception messages are cut short and the app's own exceptions
 * never contain credentials (they redact `toString()`), so the file holds no secrets.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(app.noBackupFilesDir, FILE).writeText(format(error, thread.name)) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = runCatching {
        File(context.noBackupFilesDir, FILE).takeIf { it.exists() }?.readText()
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.noBackupFilesDir, FILE).delete() }
    }

    internal fun format(error: Throwable, thread: String): String = buildString {
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Thread: $thread")
        var e: Throwable? = error
        var depth = 0
        while (e != null && depth < 4) {
            if (depth > 0) append("Caused by: ")
            appendLine("${e.javaClass.name}: ${e.message?.take(300).orEmpty()}")
            e.stackTrace.take(40).forEach { appendLine("    at $it") }
            e = e.cause
            depth++
        }
    }
}
