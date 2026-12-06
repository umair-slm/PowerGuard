package com.pixel.powerguard.data

/** User-visible settings, persisted via DataStore. All defaults are safe. */
data class GuardSettings(
    val protectionEnabled: Boolean = true,
    /** Seconds the power menu stays usable after a correct PIN. */
    val gracePeriodSeconds: Int = 15,
    val biometricEnabled: Boolean = false,
    /** Wrong entries before lockout. */
    val maxAttempts: Int = 3,
    /** True when the user finished PIN setup. */
    val pinSetupComplete: Boolean = false,
    /** True when the secret is an alphanumeric password rather than a digit PIN. */
    val usesPassword: Boolean = false,
    /** True when the onboarding disclosure has been accepted. */
    val disclosureAccepted: Boolean = false,
    /** True when the user skipped the battery-optimization request. */
    val batterySkipDismissed: Boolean = false,
    /** Optional recovery question (plain: not a secret). */
    val recoveryQuestion: String = "",
    /** Recovery answer stored as a salted hash, like the PIN. */
    val recoveryAnswerHash: String = "",
)

/** One entry of the recent-events log. The PIN is never recorded. */
data class GuardEvent(
    val timestampMillis: Long,
    val kind: Kind,
    val detail: String = "",
) {
    enum class Kind { DETECTED, BLOCKED, ALLOWED, LOCKOUT, INFO }
}
