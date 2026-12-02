package com.vpsclaude.console.remote.ssh

import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil
import org.bouncycastle.crypto.util.OpenSSHPublicKeyUtil
import java.security.SecureRandom
import java.util.Base64

/** A freshly generated key pair. The private key is OpenSSH format (unencrypted, kept in the Keystore vault). */
class GeneratedKeyPair(val privateKeyOpenSsh: String, val publicKeyOpenSsh: String, val fingerprint: String) {
    override fun toString() = "GeneratedKeyPair(public=$publicKeyOpenSsh)"
}

/**
 * Generates Ed25519 keys on the device. SSHJ cannot generate keys, so BouncyCastle does it and the
 * result is written in the standard `openssh-key-v1` format that both SSHJ and OpenSSH read.
 */
object SshKeyGenerator {
    fun generateEd25519(comment: String = "vps-claude-console"): GeneratedKeyPair {
        CryptoProviders.ensureInstalled()
        val gen = Ed25519KeyPairGenerator()
        gen.init(Ed25519KeyGenerationParameters(SecureRandom()))
        val pair = gen.generateKeyPair()
        val priv = pair.private as Ed25519PrivateKeyParameters
        val pub = pair.public as Ed25519PublicKeyParameters

        val privBlob = OpenSSHPrivateKeyUtil.encodePrivateKey(priv)
        val body = Base64.getEncoder().encodeToString(privBlob).chunked(70).joinToString("\n")
        val pem = "-----BEGIN OPENSSH PRIVATE KEY-----\n$body\n-----END OPENSSH PRIVATE KEY-----\n"

        val pubBlob = OpenSSHPublicKeyUtil.encodePublicKey(pub)
        val safeComment = comment.replace(Regex("[^A-Za-z0-9@._-]"), "-")
        val publicLine = "ssh-ed25519 ${Base64.getEncoder().encodeToString(pubBlob)} $safeComment"
        return GeneratedKeyPair(pem, publicLine, Fingerprints.sha256(pubBlob))
    }
}
