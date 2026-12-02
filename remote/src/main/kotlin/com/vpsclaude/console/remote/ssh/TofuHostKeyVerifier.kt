package com.vpsclaude.console.remote.ssh

import com.vpsclaude.console.domain.model.HostKeyChallenge
import com.vpsclaude.console.domain.model.KnownHost
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.security.PublicKey
import java.util.Base64

/**
 * Trust On First Use verifier.
 *
 * SSHJ calls [verify] on its transport thread, so the decision has to be synchronous. The verifier
 * therefore never asks the user mid-handshake: it accepts only a key that matches [trusted] exactly,
 * and otherwise rejects the handshake and records what it saw in [outcome]. The caller turns that
 * into [SshException.HostKeyUnknown] or [SshException.HostKeyChanged], the user decides, and the
 * app reconnects with the newly trusted key. A changed key is never accepted silently.
 */
class TofuHostKeyVerifier(
    private val trusted: KnownHost?,
) : HostKeyVerifier {

    sealed interface Outcome {
        data object Matched : Outcome
        data class Unknown(val challenge: HostKeyChallenge) : Outcome
        data class Changed(val challenge: HostKeyChallenge, val expectedFingerprint: String) : Outcome
    }

    @Volatile
    var outcome: Outcome? = null
        private set

    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
        val blob = Fingerprints.encode(key)
        val challenge = HostKeyChallenge(
            host = trusted?.host ?: hostname,
            port = trusted?.port ?: port,
            keyType = Fingerprints.keyType(key),
            fingerprint = Fingerprints.sha256(blob),
            publicKeyBase64 = Base64.getEncoder().encodeToString(blob),
        )
        val result = when {
            trusted == null -> Outcome.Unknown(challenge)
            trusted.publicKeyBase64 == challenge.publicKeyBase64 -> Outcome.Matched
            else -> Outcome.Changed(challenge, trusted.fingerprint)
        }
        outcome = result
        return result == Outcome.Matched
    }

    /** Lets SSHJ prefer the algorithm of the key we already trust, so key exchange does not flap. */
    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> =
        // RSA keys are negotiated as rsa-sha2-256/512, so a plain "ssh-rsa" hint would be wrong.
        trusted?.keyType?.takeUnless { it.startsWith("ssh-rsa") }?.let { listOf(it) } ?: emptyList()
}
