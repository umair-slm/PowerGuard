package com.pixel.powerguard.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN / password hashing.
 *
 * PBKDF2-HMAC-SHA256 with a 16-byte random salt and 210,000 iterations
 * (OWASP 2023 guidance for PBKDF2-SHA256). The PIN itself is never stored,
 * never logged and never put into an Intent.
 *
 * Output format:  v1:<iterations>:<salt-b64>:<hash-b64>
 * The version prefix lets us migrate the parameters later without breaking
 * existing stored hashes (verify then re-hash on next change).
 */
object PinHasher {

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val KEY_LENGTH_BITS = 256
    const val DEFAULT_ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val FORMAT_VERSION = "v1"

    data class HashResult(
        val formatVersion: String,
        val iterations: Int,
        val saltBase64: String,
        val hashBase64: String,
    ) {
        /** Serialised form kept in secure storage. */
        fun serialize(): String = "$formatVersion:$iterations:$saltBase64:$hashBase64"
    }

    /** Generates a fresh random salt and hashes [pin] with it. */
    fun hash(pin: String, iterations: Int = DEFAULT_ITERATIONS): HashResult {
        require(iterations > 0) { "iterations must be positive" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt, iterations)
        return HashResult(
            formatVersion = FORMAT_VERSION,
            iterations = iterations,
            saltBase64 = encode(salt),
            hashBase64 = encode(hash),
        )
    }

    /**
     * Constant-time verification of a candidate [pin] against a serialized
     * hash produced by ash]. Returns false for malformed input instead of
     * throwing, so a corrupted store never crashes the auth flow.
     */
    fun verify(pin: String, serialized: String): Boolean {
        val parts = serialized.split(":")
        if (parts.size != 4 || parts[0] != FORMAT_VERSION) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations <= 0) return false
        val salt = runCatching { decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { decode(parts[3]) }.getOrNull() ?: return false
        val candidate = pbkdf2(pin, salt, iterations)
        return MessageDigest.isEqual(candidate, expected) // constant-time comparison
    }

    private fun pbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance(ALGORITHM)
        return factory.generateSecret(spec).encoded
    }

    private fun encode(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String): ByteArray =
        Base64.getDecoder().decode(text)

    // java.util.Base64 (API 26+, minSdk 29) keeps this object usable in JVM unit tests.

    /** True when the candidate PIN passes basic strength rules (4–8 digits, not trivial). */
    fun isAcceptablePin(pin: String): Boolean {
        if (pin.length !in 4..8) return false
        if (pin.any { !it.isDigit() }) return false
        if (pin.toSet().size == 1) return false                       // 1111, 2222 …
        if (pin == "1234" || pin == "4321" || pin == "0123" || pin == "1230") return false
        // ascending or descending runs of the whole pin
        val ascending = pin.zipWithNext().all { (a, b) -> b - a == 1 }
        val descending = pin.zipWithNext().all { (a, b) -> a - b == 1 }
        return !(ascending || descending)
    }

    /** Alphanumeric password rule: at least 6 characters. */
    fun isAcceptablePassword(password: String): Boolean =
        password.length >= 6 && password.any { it.isLetter() || it.isDigit() }
}
