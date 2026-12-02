package com.vpsclaude.console.remote.ssh

import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import java.security.MessageDigest
import java.security.PublicKey
import java.util.Base64

object Fingerprints {
    /** OpenSSH-compatible `SHA256:<base64 without padding>` fingerprint of a public key. */
    fun sha256(key: PublicKey): String = sha256(encode(key))

    fun sha256(keyBlob: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBlob)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    /** The SSH wire encoding of the key, as stored in known_hosts / authorized_keys. */
    fun encode(key: PublicKey): ByteArray = Buffer.PlainBuffer().putPublicKey(key).compactData

    fun keyType(key: PublicKey): String = KeyType.fromKey(key).toString()
}
