package com.pixel.powerguard.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-wide runtime state shared between the accessibility service and the
 * UI: the grace window after a correct PIN and a heartbeat that says the
 * service is alive.
 *
 * A singleton works because a11y services and activities live in the same
 * process by default (the manifest declares no android:process attributes).
 */
@Singleton
class GuardState @Inject constructor() {

    data class Snapshot(
        val serviceRunning: Boolean = false,
        /** Epoch millis until which the power menu is allowed (grace window). */
        val allowedUntilMillis: Long = 0L,
        /** True while the AuthActivity challenge is on screen. */
        val challengeActive: Boolean = false,
        /** Monotonic counter bumped when the service (re)connects. */
        val serviceStartCount: Long = 0,
    )

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state.asStateFlow()

    var allowedUntilMillis: Long
        get() = _state.value.allowedUntilMillis
        set(value) { _state.value = _state.value.copy(allowedUntilMillis = value) }

    var challengeActive: Boolean
        get() = _state.value.challengeActive
        set(value) { _state.value = _state.value.copy(challengeActive = value) }

    fun markServiceStarted() {
        _state.value = _state.value.copy(serviceRunning = true, serviceStartCount = _state.value.serviceStartCount + 1)
    }

    fun markServiceStopped() {
        _state.value = _state.value.copy(serviceRunning = false)
    }

    /** True while the grace window is open. */
    fun isWithinGrace(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis < _state.value.allowedUntilMillis
}
