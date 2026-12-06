package com.pixel.powerguard.data

import android.content.Context
import com.pixel.powerguard.security.KeystoreEnvelope
import com.pixel.powerguard.security.LockoutPolicy
import com.pixel.powerguard.security.PinHasher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores the PIN hash and lockout counters.
 *
 * Layout in filesDir:
 *   pin_hash.enc      – PBKDF2 hash, Keystore-wrapped (KeystoreEnvelope)
 *   lockout.json      – wrong-attempt counters + lockout deadline (not secret)
 *   attempts_today    – failed-attempt counter for the intruder log
 *
 * Keystore wrap: before first unlock after reboot the Keystore key cannot be
 * used, so [pinHash] returns null and the service treats the situation as
 * "cannot verify" (see GuardCoordinator). This is the documented direct-boot
 * limitation: the app does not declare directBootAware, so the service is
 * simply not running until first unlock anyway.
 */
@Singleton
class SecurityRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val envelope = KeystoreEnvelope()
    private val io = Dispatchers.IO
    private val mutex = Mutex()

    private val hashFile: File get() = File(context.filesDir, "pin_hash.enc")
    private val lockoutFile: File get() = File(context.filesDir, "lockout.json")

    // ---- in-process lockout state (mirrored to disk for reboot survival) ----
    private val policy = LockoutPolicy()
    private var persistedLockoutLoaded = false

    /** True when a PIN (or password) hash exists. */
    fun hasPin(): Boolean = hashFile.exists()

    /** Reads and unwraps the stored hash; null when absent or before first unlock. */
    fun pinHash(): String? {
        val bytes = envelope.unseal(hashFile) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    /** Hashes [pin] and stores it Keystore-wrapped. */
    suspend fun setPin(pin: String) = withContext(io) {
        val hash = PinHasher.hash(pin)
        envelope.seal(hash.serialize().toByteArray(Charsets.UTF_8), hashFile)
    }

    /** Verifies a candidate PIN against the stored hash (constant-time inside). */
    fun verifyPin(candidate: String): Boolean {
        val stored = pinHash() ?: return false
        return PinHasher.verify(candidate, stored)
    }

    // ---------------- Lockout (mirrors LockoutPolicy to disk) ----------------

    suspend fun recordWrongAttempt(nowMillis: Long = System.currentTimeMillis()): LockoutState =
        mutex.withLock {
            loadPersistedLockout()
            val state = policy.onWrongAttempt(nowMillis)
            persistLockout()
            LockoutState.from(state, nowMillis)
        }

    suspend fun recordCorrectPin(nowMillis: Long = System.currentTimeMillis()): LockoutState =
        mutex.withLock {
            loadPersistedLockout()
            val state = policy.onCorrectPin(nowMillis)
            persistLockout()
            LockoutState.from(state, nowMillis)
        }

    suspend fun currentLockout(nowMillis: Long = System.currentTimeMillis()): LockoutState =
        mutex.withLock {
            loadPersistedLockout()
            LockoutState.from(policy.state, nowMillis)
        }

    suspend fun resetLockout() = mutex.withLock {
        policy.reset()
        persistLockout()
    }

    /** Failed-attempt count within the current day, for the intruder log. */
    fun failedToday(nowMillis: Long = System.currentTimeMillis()): Int {
        val file = File(context.filesDir, "attempts_today")
        if (!file.exists()) return 0
        val parts = file.readText().split("|")
        val day = parts.getOrNull(0)?.toLongOrNull() ?: return 0
        val count = parts.getOrNull(1)?.toIntOrNull() ?: 0
        // Day boundary: compare against the local midnight of "now".
        val midnight = nowMillis - (nowMillis + java.util.TimeZone.getDefault().getOffset(nowMillis)) % 86_400_000L
        return if (day == midnight) count else 0
    }

    fun incrementFailedToday(nowMillis: Long = System.currentTimeMillis()) {
        val file = File(context.filesDir, "attempts_today")
        val midnight = nowMillis - (nowMillis + java.util.TimeZone.getDefault().getOffset(nowMillis)) % 86_400_000L
        val current = if (file.exists()) {
            val parts = file.readText().split("|")
            if (parts.getOrNull(0)?.toLongOrNull() == midnight) parts.getOrNull(1)?.toIntOrNull() ?: 0 else 0
        } else 0
        file.writeText("$midnight|${current + 1}")
    }

    // ---- persistence helpers ----

    private fun loadPersistedLockout() {
        if (persistedLockoutLoaded) return
        persistedLockoutLoaded = true
        if (!lockoutFile.exists()) return
        val parts = lockoutFile.readText().split(",")
        if (parts.size == 3) {
            val wrong = parts[0].toIntOrNull() ?: 0
            val level = parts[1].toIntOrNull() ?: 0
            val until = parts[2].toLongOrNull() ?: 0L
            policy.state = LockoutPolicy.State(wrong, level, until)
        }
    }

    private fun persistLockout() {
        val s = policy.state
        lockoutFile.writeText("${s.wrongAttempts},${s.lockoutLevel},${s.lockedUntilMillis}")
    }

    /** UI-facing lockout snapshot. */
    data class LockoutState(
        val isLocked: Boolean,
        val remainingMillis: Long,
        val wrongAttempts: Int,
        val lockoutLevel: Int,
    ) {
        companion object {
            fun from(state: LockoutPolicy.State, now: Long) = LockoutState(
                isLocked = state.lockedUntilMillis > now,
                remainingMillis = (state.lockedUntilMillis - now).coerceAtLeast(0),
                wrongAttempts = state.wrongAttempts,
                lockoutLevel = state.lockoutLevel,
            )
        }
    }
}
