package com.vpsclaude.console.remote.claude

import com.vpsclaude.console.domain.model.ClaudeProvider
import com.vpsclaude.console.domain.model.ClaudeProviderConfig
import com.vpsclaude.console.remote.ssh.SshConnection
import com.vpsclaude.console.remote.util.ShellQuote
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

class ClaudeSetupException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { INVALID_URL, MISSING_KEY, INVALID_VALUE, UNREADABLE_SETTINGS, WRITE_FAILED }
}

/**
 * Reads and writes the provider part of Claude Code's user settings (`~/.claude/settings.json`).
 *
 * Only the `env` keys this class owns are touched; every other setting in the file is kept. The file
 * is written through the SSH channel's stdin with mode 600 and an atomic rename, so the API key never
 * appears on a command line, in shell history or in the tmux scrollback.
 */
class ClaudeSetup(private val conn: SshConnection, private val homeDir: String) {
    private val file get() = "$homeDir/.claude/settings.json"

    suspend fun read(): ClaudeProviderConfig = parse(readSettings())

    /**
     * Applies [provider]. [key] null keeps the key already on the server (when switching model or URL);
     * an empty string is rejected for providers that need one.
     */
    suspend fun write(provider: ClaudeProvider, baseUrl: String?, model: String?, key: String?) {
        val current = readSettings()
        val updated = merge(current, provider, baseUrl, model, key)
        val bytes = (pretty.encodeToString(JsonObject.serializer(), updated) + "\n").toByteArray(Charsets.UTF_8)
        val q = ShellQuote::quote
        val tmp = "$file.vcc-tmp"
        val r = conn.exec(
            "umask 077 && mkdir -p ${q("$homeDir/.claude")} && cat > ${q(tmp)} && chmod 600 ${q(tmp)} && mv ${q(tmp)} ${q(file)}",
            stdin = bytes,
        )
        if (r.exitCode != 0) throw ClaudeSetupException(ClaudeSetupException.Kind.WRITE_FAILED, "Could not save Claude settings: ${r.stderr.take(200)}")
    }

    /** Installs Claude Code with Anthropic's official script. Only called after the user confirmed it. */
    suspend fun install(): Pair<Boolean, String> {
        val r = conn.exec("curl -fsSL https://claude.ai/install.sh | bash 2>&1 | tail -n 20", timeoutMs = 600_000)
        return (r.exitCode == 0) to r.stdout.trim()
    }

    /** Runs `claude update`. Only called after the user tapped Update. */
    suspend fun update(claudePath: String): Pair<Boolean, String> {
        val r = conn.exec("${ShellQuote.quote(claudePath)} update 2>&1 | tail -n 20", timeoutMs = 600_000)
        return (r.exitCode == 0) to r.stdout.trim()
    }

    private suspend fun readSettings(): JsonObject {
        val r = conn.exec("cat ${ShellQuote.quote(file)} 2>/dev/null")
        val text = r.stdout.trim()
        if (text.isEmpty()) return JsonObject(emptyMap())
        return runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            // Never overwrite a file we cannot understand: the user may have hand-written settings there.
            ?: throw ClaudeSetupException(ClaudeSetupException.Kind.UNREADABLE_SETTINGS, "~/.claude/settings.json is not valid JSON. Fix or remove it first.")
    }

    companion object {
        const val BASE_URL = "ANTHROPIC_BASE_URL"
        const val AUTH_TOKEN = "ANTHROPIC_AUTH_TOKEN"
        const val API_KEY = "ANTHROPIC_API_KEY"
        const val MODEL = "ANTHROPIC_MODEL"
        private val OWNED = setOf(BASE_URL, AUTH_TOKEN, API_KEY, MODEL)
        private val pretty = Json { prettyPrint = true }

        fun parse(settings: JsonObject): ClaudeProviderConfig {
            val env = settings["env"] as? JsonObject
            fun s(k: String) = (env?.get(k) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            val base = s(BASE_URL)
            val token = s(AUTH_TOKEN) ?: s(API_KEY)
            val provider = when {
                base != null -> ClaudeProvider.THIRD_PARTY
                token != null -> ClaudeProvider.ANTHROPIC_API
                else -> ClaudeProvider.CLAUDE_ACCOUNT
            }
            return ClaudeProviderConfig(provider, base, s(MODEL), token?.let(::hint))
        }

        fun hint(key: String): String = "…" + key.takeLast(4)

        fun validateBaseUrl(url: String): String {
            val u = url.trim().trimEnd('/')
            // https only: the key travels to this URL on every request.
            if (!Regex("^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[^\\s]*)?$").matches(u)) {
                throw ClaudeSetupException(ClaudeSetupException.Kind.INVALID_URL, "Use an https:// address")
            }
            return u
        }

        internal fun merge(current: JsonObject, provider: ClaudeProvider, baseUrl: String?, model: String?, key: String?): JsonObject {
            val oldEnv = current["env"] as? JsonObject ?: JsonObject(emptyMap())
            val oldKey = (oldEnv[AUTH_TOKEN] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                ?: (oldEnv[API_KEY] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            // A key is only carried over within the same provider; a third-party key must never be sent to Anthropic.
            val newKey = key?.trim()?.takeIf { it.isNotEmpty() } ?: oldKey.takeIf { parse(current).provider == provider }
            if (key != null && key.any { it.isISOControl() }) throw ClaudeSetupException(ClaudeSetupException.Kind.INVALID_VALUE, "The key contains invalid characters")
            val m = model?.trim()?.takeIf { it.isNotEmpty() }
            if (m != null && (m.length > 200 || m.any { it.isISOControl() })) throw ClaudeSetupException(ClaudeSetupException.Kind.INVALID_VALUE, "Invalid model name")
            val env = buildJsonObject {
                oldEnv.filterKeys { it !in OWNED }.forEach { (k, v) -> put(k, v) }
                when (provider) {
                    ClaudeProvider.CLAUDE_ACCOUNT -> Unit
                    ClaudeProvider.ANTHROPIC_API -> {
                        put(API_KEY, JsonPrimitive(newKey ?: throw ClaudeSetupException(ClaudeSetupException.Kind.MISSING_KEY, "Enter an API key")))
                    }
                    ClaudeProvider.THIRD_PARTY -> {
                        put(BASE_URL, JsonPrimitive(validateBaseUrl(baseUrl ?: "")))
                        put(AUTH_TOKEN, JsonPrimitive(newKey ?: throw ClaudeSetupException(ClaudeSetupException.Kind.MISSING_KEY, "Enter an API key")))
                    }
                }
                if (m != null) put(MODEL, JsonPrimitive(m))
            }
            return JsonObject(current.toMutableMap().apply { if (env.isEmpty()) remove("env") else put("env", env) })
        }
    }
}
