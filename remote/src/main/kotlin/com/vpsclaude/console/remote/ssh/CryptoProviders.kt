package com.vpsclaude.console.remote.ssh

import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

/**
 * Android ships a stripped-down provider registered as "BC". SSHJ needs the full BouncyCastle
 * (Ed25519, ChaCha20-Poly1305, OpenSSH key parsing), so we replace it once per process.
 */
object CryptoProviders {
    @Volatile
    private var installed = false

    @Synchronized
    fun ensureInstalled() {
        if (installed) return
        val current = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME)
        if (current == null || current.javaClass != BouncyCastleProvider::class.java) {
            Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
            Security.insertProviderAt(BouncyCastleProvider(), 1)
        }
        installed = true
    }
}
