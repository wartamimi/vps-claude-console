package com.vpsclaude.console.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted storage for secrets (private keys, passphrases, passwords).
 *
 * Each secret is encrypted with AES-256-GCM under a non-exportable key that lives in the Android
 * Keystore, and written to `noBackupFilesDir`, which is never included in backups. Plaintext only
 * exists in memory while a connection is being made. Nothing here is logged.
 */
@Singleton
class SecretVault @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir: File get() = File(context.noBackupFilesDir, "vault").apply { mkdirs() }

    suspend fun put(alias: String, plaintext: ByteArray) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val sealed = cipher.doFinal(plaintext)
        val blob = ByteBuffer.allocate(1 + 1 + iv.size + sealed.size)
            .put(FORMAT_VERSION).put(iv.size.toByte()).put(iv).put(sealed).array()
        val target = file(alias)
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    suspend fun get(alias: String): ByteArray? = withContext(Dispatchers.IO) {
        val f = file(alias)
        if (!f.exists()) return@withContext null
        val buf = ByteBuffer.wrap(f.readBytes())
        if (buf.get() != FORMAT_VERSION) return@withContext null
        val iv = ByteArray(buf.get().toInt()).also { buf.get(it) }
        val sealed = ByteArray(buf.remaining()).also { buf.get(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        runCatching { cipher.doFinal(sealed) }.getOrNull()
    }

    suspend fun contains(alias: String): Boolean = withContext(Dispatchers.IO) { file(alias).exists() }

    suspend fun delete(alias: String) = withContext(Dispatchers.IO) { file(alias).delete(); Unit }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
        Unit
    }

    private fun file(alias: String): File {
        require(alias.matches(Regex("[A-Za-z0-9_.-]{1,80}"))) { "Invalid secret alias" }
        return File(dir, "$alias.bin")
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    @Synchronized
    private fun key(): SecretKey {
        val ks = keyStore()
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "vcc_secret_vault_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val FORMAT_VERSION: Byte = 1
    }
}
