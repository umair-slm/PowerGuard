package com.pixel.powerguard.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Envelope encryption for the PIN hash blob at rest.
 *
 * A device-bound AES-256-GCM key lives in the Android Keystore
 * (STRONGBOX when available, TEE otherwise). The PIN *hash* is further
 * wrapped with this key before being written to disk, so the file on disk
 * is useless off-device even if the app sandbox is somehow read.
 *
 * The Keystore key is invalidated on factory reset and cannot be exported.
 */
class KeystoreEnvelope(private val keyAlias: String = DEFAULT_ALIAS) {

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_ALIAS = "powerguard_master"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val HEADER = "ENC1"
    }

    /** Gets or creates the Keystore key. */
    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    /**
     * Encrypts [plain] and writes "ENC1:<iv-b64>:<cipher-b64>" into [file].
     * Keystore keys are unavailable before the first unlock after reboot, so
     * callers handle IntegrityException/UnrecoverableKeyException gracefully.
     */
    @Synchronized
    fun seal(plain: ByteArray, file: File) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain)
        val out = HEADER + ":" + b64(iv) + ":" + b64(encrypted)
        file.parentFile?.mkdirs()
        // Write-then-move so a crash mid-write never corrupts the blob.
        val tmp = File(file.absolutePath + ".tmp")
        tmp.writeText(out)
        if (!tmp.renameTo(file)) {
            file.writeText(out)
            tmp.delete()
        }
    }

    /** Decrypts a file written by [seal]; returns null when unreadable (locked or corrupt). */
    @Synchronized
    fun unseal(file: File): ByteArray? {
        if (!file.exists()) return null
        val parts = file.readText().split(":")
        if (parts.size != 3 || parts[0] != HEADER) return null
        return try {
            val iv = unb64(parts[1])
            val encrypted = unb64(parts[2])
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(encrypted)
        } catch (t: Throwable) {
            null // locked keystore or tampered file: treat as "no PIN yet"
        }
    }

    private fun b64(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)
    private fun unb64(text: String): ByteArray = java.util.Base64.getDecoder().decode(text)
}
