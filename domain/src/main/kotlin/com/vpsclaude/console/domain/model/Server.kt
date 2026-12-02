package com.vpsclaude.console.domain.model

/** A saved VPS connection profile. Never holds secrets; those live in [ServerCredentials]. */
data class ServerProfile(
    val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val authMethod: AuthMethod,
    val defaultDirectory: String? = null,
    /** Optional absolute path to the `claude` binary when it is not on the login PATH. */
    val claudePath: String? = null,
    val createdAt: Long = 0,
    val lastConnectedAt: Long? = null,
) {
    val endpointLabel: String get() = if (port == 22) "$username@$host" else "$username@$host:$port"
}

enum class AuthMethod { PRIVATE_KEY, PASSWORD }

/**
 * Secret material for one server. Only ever held in memory while connecting.
 * [toString] is redacted so secrets cannot leak through logs or crash reports.
 */
class ServerCredentials(
    val privateKey: String? = null,
    val passphrase: String? = null,
    val password: String? = null,
) {
    val hasPrivateKey: Boolean get() = !privateKey.isNullOrBlank()
    val hasPassword: Boolean get() = !password.isNullOrEmpty()

    override fun toString(): String =
        "ServerCredentials(privateKey=${if (hasPrivateKey) "<redacted>" else "none"}, " +
            "passphrase=${if (passphrase.isNullOrEmpty()) "none" else "<redacted>"}, " +
            "password=${if (hasPassword) "<redacted>" else "none"})"
}

/** A host key the user explicitly trusted (Trust On First Use). */
data class KnownHost(
    val host: String,
    val port: Int,
    val keyType: String,
    /** OpenSSH style fingerprint, e.g. `SHA256:abc...`. */
    val fingerprint: String,
    val publicKeyBase64: String,
    val addedAt: Long,
)

/** Live statistics read from the server. Only shown when actually read. */
data class ServerStats(
    val load1: Double,
    val load5: Double,
    val load15: Double,
    val memTotalBytes: Long,
    val memAvailableBytes: Long,
    val diskTotalBytes: Long,
    val diskAvailableBytes: Long,
    val uptimeSeconds: Long,
)
