package com.vpsclaude.console.remote.util

/**
 * POSIX shell quoting. Every argument that reaches a remote shell goes through [quote];
 * commands are never assembled by concatenating raw user text.
 */
object ShellQuote {
    /** Wraps [arg] in single quotes, escaping embedded single quotes as '\''. Rejects NUL bytes. */
    fun quote(arg: String): String {
        require(arg.indexOf('\u0000') < 0) { "Shell arguments cannot contain NUL bytes" }
        if (arg.isNotEmpty() && arg.all { it.isLetterOrDigit() && it.code < 128 || it in SAFE }) return arg
        return "'" + arg.replace("'", "'\\''") + "'"
    }

    /** Joins a program and its arguments into one safely quoted command line. */
    fun join(vararg args: String): String = args.joinToString(" ") { quote(it) }

    fun join(args: List<String>): String = args.joinToString(" ") { quote(it) }

    /**
     * Quotes a path that may start with `~/`, keeping the tilde expandable by the remote shell
     * (`"$HOME"/rest`), while the rest stays literal.
     */
    fun quotePath(path: String): String = when {
        path == "~" -> "\"\$HOME\""
        path.startsWith("~/") -> "\"\$HOME\"/" + quote(path.removePrefix("~/"))
        else -> quote(path)
    }

    private const val SAFE = "@%+=:,./-_"
}
