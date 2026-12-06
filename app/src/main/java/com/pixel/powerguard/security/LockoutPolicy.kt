package com.pixel.powerguard.security

/**
 * Pure, clock-injected lockout state machine. No Android imports so it is
 * trivially unit-testable and shared by AuthActivity and the service.
 *
 * Rules:
 *  - After axAttempts] consecutive wrong PINs the challenge locks for a
 *    duration that escalates: 1st lockout 30 s, 2nd 1 min, 3rd and later 5 min.
 *  - A correct PIN resets the wrong-attempt counter but NOT the lockout level:
 *    repeated lockouts keep escalating until a fully successful, unlocked
 *    authentication occurs.
 *  - All durations and the attempt threshold are configurable.
 */
class LockoutPolicy(
    private val maxAttempts: Int = 3,
    private val schedule: List<Long> = DEFAULT_SCHEDULE,
) {
    companion object {
        /** Escalating lockout durations in milliseconds: 30 s, 1 min, 5 min. */
        val DEFAULT_SCHEDULE: List<Long> = listOf(30_000L, 60_000L, 300_000L)

        /** Formats a duration for display, e.g. "4 s" or "3 min 5 s" or "45 s". */
        fun formatDuration(millis: Long): String {
            val totalSeconds = millis / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            return when {
                minutes <= 0 -> "${seconds}s"
                seconds == 0L -> "${minutes} min"
                else -> "${minutes} min ${seconds}s"
            }
        }
    }

    /** Immutable snapshot exposed to UI. */
    data class State(
        val wrongAttempts: Int,
        val lockoutLevel: Int,
        val lockedUntilMillis: Long,
    ) {
        val isLocked: Boolean get() = lockedUntilMillis > 0L
    }

    var state: State = State(0, 0, 0L)
        private set

    /** Records a wrong attempt. Returns the new state; locked when the threshold is hit. */
    fun onWrongAttempt(nowMillis: Long): State {
        val attempts = state.wrongAttempts + 1
        if (attempts >= maxAttempts) {
            val level = (state.lockoutLevel + 1).coerceAtLeast(1)
            val duration = schedule.getOrElse(level - 1) { schedule.last() }
            state = State(0, level, nowMillis + duration)
        } else {
            state = state.copy(wrongAttempts = attempts)
        }
        return state
    }

    /**
     * Records a correct PIN. Clears counters; resets escalation only when the
     * lockout had fully expired (a correct entry during an active lockout is
     * not possible from the UI, but the service calls this defensively).
     */
    fun onCorrectPin(nowMillis: Long): State {
        val stillLocked = state.lockedUntilMillis > nowMillis
        state = if (stillLocked) {
            state.copy(wrongAttempts = 0)
        } else {
            State(0, 0, 0L)
        }
        return state
    }

    /** Milliseconds remaining in the current lockout, or 0. */
    fun remainingLockoutMillis(nowMillis: Long): Long =
        (state.lockedUntilMillis - nowMillis).coerceAtLeast(0L)

    /** True while a lockout is active. */
    fun isLocked(nowMillis: Long): Boolean = remainingLockoutMillis(nowMillis) > 0L

    /** Clears all state (used after a PIN change or app reset). */
    fun reset() {
        state = State(0, 0, 0L)
    }
}
