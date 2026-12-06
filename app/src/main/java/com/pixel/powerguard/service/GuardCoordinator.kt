package com.pixel.powerguard.service

import com.pixel.powerguard.data.EventRepository
import com.pixel.powerguard.data.GuardSettings
import com.pixel.powerguard.data.SecurityRepository
import com.pixel.powerguard.data.SettingsRepository
import com.pixel.powerguard.detection.DetectionRulesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decision core of the guard, separated from the AccessibilityService so it
 * can be reasoned about (and later tested) without Android service plumbing.
 *
 * Flow for every SystemUI window event:
 *   1. If the challenge screen is already up → nothing to do.
 *   2. If we are inside the grace window → let the menu through.
 *   3. Match the event against the detection rules.
 *   4. On a match: record the event, dismiss the menu (BACK, HOME fallback),
 *      then start AuthActivity.
 *
 * "Cannot verify PIN" (Keystore locked before first unlock after reboot) is
 * treated as *fail-open for detection but fail-closed for the menu*: the menu
 * is still dismissed, but the challenge cannot verify, so it shows a lockout
 * notice instead of a bypass. See Help screen for the direct-boot limitation.
 */
@Singleton
class GuardCoordinator @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val securityRepository: SecurityRepository,
    private val eventRepository: EventRepository,
    private val rulesRepository: DetectionRulesRepository,
    val guardState: GuardState,
) {

    /** What the service should do after processing an event. */
    sealed interface Action {
        data object None : Action
        data object DismissAndChallenge : Action
        data object Allow : Action
    }

    /**
     * Called by the service on a candidate event (already filtered to SystemUI).
     * [isMatch] comes from the PowerMenuMatcher.
     */
    suspend fun onPowerMenuEvent(isMatch: Boolean, detail: String): Action {
        if (guardState.challengeActive) return Action.None
        if (!isMatch) return Action.None

        val settings: GuardSettings = settingsRepository.current()
        if (!settings.protectionEnabled) return Action.None

        if (guardState.isWithinGrace()) {
            eventRepository.recordAllowed("grace ${settings.gracePeriodSeconds}s")
            return Action.Allow
        }
        eventRepository.recordDetected(detail)
        return Action.DismissAndChallenge
    }

    /** Called by AuthActivity after a successful PIN/biometric entry. */
    fun onAuthSucceeded(scope: CoroutineScope, gracePeriodSeconds: Int) {
        scope.launch {
            securityRepository.recordCorrectPin()
            eventRepository.recordAllowed("PIN ok, grace ${gracePeriodSeconds}s")
        }
        guardState.allowedUntilMillis = System.currentTimeMillis() + gracePeriodSeconds * 1000L
    }

    /** Called by AuthActivity after a wrong PIN (lockout accounting happens there too). */
    fun onAuthFailed(scope: CoroutineScope) {
        scope.launch {
            securityRepository.incrementFailedToday()
            eventRepository.recordBlocked("wrong PIN")
        }
    }

    /** Called by AuthActivity when the user cancels the challenge. */
    fun onAuthCancelled(scope: CoroutineScope) {
        scope.launch {
            eventRepository.recordBlocked("cancelled")
        }
    }

    /** True when the rules could not be loaded (never expected; defensive). */
    fun rulesAvailable(): Boolean = rulesRepository.current().allTextKeywords.isNotEmpty()
}
